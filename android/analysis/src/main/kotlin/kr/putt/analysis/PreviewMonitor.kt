package kr.putt.analysis

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Maps recorded-video pixels to preview-bitmap pixels. The preview may be rotated or mirrored
 * relative to the recording (sensor orientation, TextureView transform), so the mapping is found
 * by comparing one recorded frame with one preview frame under the 8 rotations/flips.
 */
class PreviewMapping private constructor(
    private val code: Int, private val flipX: Boolean,
    private val vw: Int, private val vh: Int, val pw: Int, val ph: Int,
    val score: Double,
) {
    fun toPreview(u: Double, v: Double): DoubleArray {
        val a = u / vw; val b = v / vh
        var (x, y) = when (code) {
            ROT_180 -> (1 - a) to (1 - b)
            ROT_CW -> (1 - b) to a
            ROT_CCW -> b to (1 - a)
            else -> a to b
        }
        if (flipX) x = 1 - x
        return doubleArrayOf(x * pw, y * ph)
    }

    fun toVideo(x: Double, y: Double): DoubleArray {
        var a = x / pw; val b = y / ph
        if (flipX) a = 1 - a
        val (u, v) = when (code) {
            ROT_180 -> (1 - a) to (1 - b)
            ROT_CW -> b to (1 - a)
            ROT_CCW -> (1 - b) to a
            else -> a to b
        }
        return doubleArrayOf(u * vw, v * vh)
    }

    /** Video-pixel length -> preview-pixel length (average of the two axes). */
    fun scale(): Double = if (code == ROT_CW || code == ROT_CCW) (pw.toDouble() / vh + ph.toDouble() / vw) / 2
    else (pw.toDouble() / vw + ph.toDouble() / vh) / 2

    companion object {
        private const val NONE = -1
        private const val ROT_180 = Core.ROTATE_180
        private const val ROT_CW = Core.ROTATE_90_CLOCKWISE
        private const val ROT_CCW = Core.ROTATE_90_COUNTERCLOCKWISE

        fun find(videoGray: Mat, previewGray: Mat): PreviewMapping {
            val sz = Size(160.0, 90.0)
            val p = Mat(); Imgproc.resize(previewGray, p, sz, 0.0, 0.0, Imgproc.INTER_AREA)
            var best: PreviewMapping? = null
            for (code in listOf(NONE, ROT_180, ROT_CW, ROT_CCW)) for (flip in listOf(false, true)) {
                val r = Mat()
                if (code == NONE) videoGray.copyTo(r) else Core.rotate(videoGray, r, code)
                if (flip) Core.flip(r, r, 1)
                val s = Mat(); Imgproc.resize(r, s, sz, 0.0, 0.0, Imgproc.INTER_AREA)
                val res = Mat()
                Imgproc.matchTemplate(p, s, res, Imgproc.TM_CCOEFF_NORMED)
                val score = res.get(0, 0)[0]
                if (best == null || score > best.score) {
                    best = PreviewMapping(code, flip, videoGray.cols(), videoGray.rows(), previewGray.cols(), previewGray.rows(), score)
                }
                r.release(); s.release(); res.release()
            }
            return best!!
        }
    }
}

/**
 * Watches the ball on preview bitmaps (about 20 per second) and reports a putt:
 * ball at rest -> ball displaced from its spot (start) -> ball stopped or gone (end).
 * Works in preview pixels; the start search point and ball size come from the video calibration.
 */
class PreviewMonitor(c: Analyzer.Calibrated, private val map: PreviewMapping) {
    private val cal = c.cal
    enum class State { WAIT_BALL, READY, MOVING, COOLDOWN }

    interface Listener {
        fun onState(s: State)
        /** [startMs]/[endMs]: elapsedRealtime of the first displaced sighting and of the end. */
        fun onPutt(startMs: Long, endMs: Long)
    }

    private val search: DoubleArray
    private val ballD: Double
    private val searchR: Double
    private val pmask: Mat?
    private var pmaskBuf: ByteArray? = null

    init {
        val xMin = (0..3).minOf { c.cal.markerXY.getValue(it)[0] }
        val sx = xMin + 100 * c.cal.scale
        val sv = c.cal.planeToPixel(sx, 0.0)
        search = map.toPreview(sv[0], sv[1])
        ballD = max(c.cal.ballPxDiameter(sx, 0.0) * map.scale(), 4.0)
        searchR = 300 * map.scale()
        pmask = c.cal.matMask(c.width, c.height)?.let { vm ->
            // project the mat polygon into preview pixels
            val poly = c.cal.matPolygon(c.width, c.height)!!.map { map.toPreview(it[0], it[1]) }
            Mat.zeros(map.ph, map.pw, CvType.CV_8U).also { m ->
                Imgproc.fillConvexPoly(m, org.opencv.core.MatOfPoint(*poly.map { org.opencv.core.Point(it[0], it[1]) }.toTypedArray()), org.opencv.core.Scalar(255.0))
                vm.release()
            }
        }
    }

    var state = State.WAIT_BALL
        private set
    private var rest: DoubleArray? = null
    private var startRest: DoubleArray? = null
    private var stableSince = 0L
    private var lastAtRest = 0L
    private var startMs = 0L
    private var last: DoubleArray? = null
    private var lastSeen = 0L
    private var stillSince = 0L
    private var cooldownUntil = 0L
    private var bgr = Mat()
    private val hsv = Mat()
    private val mask = Mat()
    private val labels = Mat()
    private val stats = Mat()
    private val cents = Mat()

    private fun set(s: State, l: Listener) { if (state != s) { state = s; l.onState(s) } }

    /** [frame]: preview image (BGR, preview pixels); [now]: its time in ms. */
    fun process(frame: Mat, now: Long, l: Listener) {
        bgr = frame
        when (state) {
            State.WAIT_BALL -> {
                // mat mode: anywhere on the mat, nearest the usual start spot
                val b = find(search, if (pmask != null) 4000.0 else searchR)
                val r = rest
                if (b != null && r != null && hypot(b[0] - r[0], b[1] - r[1]) < 0.4 * ballD) {
                    if (now - stableSince > 500) { lastAtRest = now; set(State.READY, l) }
                } else { rest = b; stableSince = now }
            }
            State.READY -> {
                val r = rest!!
                val b = find(r, 6 * ballD)
                if (b == null) { if (now - lastAtRest > 3000) { rest = null; set(State.WAIT_BALL, l) }; return }
                val d = hypot(b[0] - r[0], b[1] - r[1])
                if (d < 0.5 * ballD) { lastAtRest = now; return }
                // displaced by more than one ball diameter and nothing left at the rest spot
                if (d > 1.0 * ballD && find(r, 0.6 * ballD) == null) {
                    startMs = now; last = b; lastSeen = now; stillSince = now; startRest = r
                    set(State.MOVING, l)
                }
            }
            State.MOVING -> {
                val p = last!!
                val b = find(p, 10 * ballD)
                if (b != null) {
                    if (hypot(b[0] - p[0], b[1] - p[1]) > 0.3 * ballD) stillSince = now
                    last = b; lastSeen = now
                }
                val gone = now - lastSeen > 400
                val stopped = now - stillSince > 500
                if (gone || stopped || now - startMs > 4000) {
                    l.onPutt(startMs, now)
                    cooldownUntil = now + 800; rest = null
                    set(State.COOLDOWN, l)
                }
            }
            State.COOLDOWN -> if (now > cooldownUntil) set(State.WAIT_BALL, l)
        }
    }

    /** Ball marker for the overlay, in preview pixels. */
    fun ballOverlay(): DoubleArray? = when (state) { State.MOVING -> last; State.READY -> rest; else -> null }
    fun searchPoint(): DoubleArray = search
    /** Rest position of the ball in video pixels (for the analysis start), if known. */
    fun restVideo(): DoubleArray? = (rest ?: startRest)?.let { map.toVideo(it[0], it[1]) }
    /** Where the last detected putt started, in video pixels. */
    fun puttStartVideo(): DoubleArray? = startRest?.let { map.toVideo(it[0], it[1]) }
    /** For the overlay: a ball candidate seen while waiting. */
    fun candidate(): DoubleArray? = if (state == State.WAIT_BALL) rest else null
    fun ballDiameter(): Double = ballD

    /** Brightest unsaturated blob of about ball size near (cu, cv), in preview pixels. */
    private fun find(c: DoubleArray, rad: Double): DoubleArray? {
        val x0 = max(c[0] - rad, 0.0).toInt(); val y0 = max(c[1] - rad, 0.0).toInt()
        val x1 = min(c[0] + rad, bgr.cols().toDouble()).toInt(); val y1 = min(c[1] + rad, bgr.rows().toDouble()).toInt()
        val w = x1 - x0; val h = y1 - y0
        if (w < 6 || h < 6) return null
        val roi = bgr.submat(Rect(x0, y0, w, h))
        Imgproc.cvtColor(roi, hsv, Imgproc.COLOR_BGR2HSV)
        roi.release()
        val buf = ByteArray(w * h * 3); hsv.get(0, 0, buf)
        val pm = pmask?.let { m -> pmaskBuf ?: ByteArray(m.rows() * m.cols()).also { m.get(0, 0, it); pmaskBuf = it } }
        val pmW = pmask?.cols() ?: 0
        fun on(k: Int): Boolean { if (pm == null) return true; val yy = y0 + k / w; val xx = x0 + k % w; return yy < pmask!!.rows() && xx < pmW && pm[yy * pmW + xx].toInt() != 0 }
        val vs = ArrayList<Int>(w * h / 9)
        var i = 0
        while (i < w * h) { if (on(i)) vs.add(buf[i * 3 + 2].toInt() and 0xff); i += 3 }
        if (vs.size < 10) return null
        vs.sort()
        val medV = max(vs[vs.size / 2].toDouble(), 1.0)
        val white = FloatArray(w * h) { k ->
            val s = buf[k * 3 + 1].toInt() and 0xff; val v = buf[k * 3 + 2].toInt() and 0xff
            (v / medV * (1.0 - s / 255.0)).toFloat()
        }
        val sorted = white.filterIndexed { k, _ -> on(k) }.toFloatArray().also { it.sort() }
        val thr = max(1.08f, 1.35f * sorted[sorted.size / 2])
        mask.create(h, w, CvType.CV_8U)
        mask.put(0, 0, ByteArray(w * h) { if (white[it] > thr && on(it)) 1 else 0 })
        // cut thin white lines (aim lines on mats) off the ball
        // close gaps left by printed stripes on the ball, then cut thin lines off
        val kc = (max(3.0, 0.25 * ballD).toInt()) or 1
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(kc.toDouble(), kc.toDouble())))
        val k = (max(3.0, 0.45 * ballD).toInt()) or 1
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(k.toDouble(), k.toDouble())))
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents, 8, CvType.CV_32S)
        if (n < 2) return null
        val st = IntArray(n * 5); stats.get(0, 0, st)
        val ce = DoubleArray(n * 2); cents.get(0, 0, ce)
        var best: DoubleArray? = null; var bestD = Double.MAX_VALUE
        for (k in 1 until n) {
            val area = st[k * 5 + Imgproc.CC_STAT_AREA].toDouble()
            if (area < 3) continue
            val bw = st[k * 5 + Imgproc.CC_STAT_WIDTH].toDouble(); val bh = st[k * 5 + Imgproc.CC_STAT_HEIGHT].toDouble()
            if (min(bw, bh) / max(bw, bh) < 0.4) continue
            if (area / (bw * bh) < 0.4) continue // hollow printed rings
            val u = ce[k * 2] + x0; val v = ce[k * 2 + 1] + y0
            // same checks as the full-resolution detector: size expected at that spot, not on a marker sheet
            val vp = map.toVideo(u, v)
            val pp = cal.pixelToPlane(vp[0], vp[1])
            val dExp = cal.ballPxDiameter(pp[0], pp[1]) * map.scale()
            val expArea = PI * dExp * dExp / 4
            if (area < 0.25 * expArea || area > 3.0 * expArea) continue
            if (cal.distanceToNearestMarker(pp[0], pp[1]) < cal.exclusionMm * cal.scale) continue
            val d = hypot(u - c[0], v - c[1])
            if (d <= rad && d < bestD) { bestD = d; best = doubleArrayOf(u, v) }
        }
        return best
    }
}
