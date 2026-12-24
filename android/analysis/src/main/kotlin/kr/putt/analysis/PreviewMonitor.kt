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
 * Maps recorded-video pixels to preview-bitmap pixels with an affine transform (rotation, mirror,
 * crop and unequal scaling of the on-screen preview are all covered). Found from matched image
 * features between one recorded frame and one preview frame; if too few features match, the
 * 8 whole-frame rotations/flips are compared instead.
 */
class PreviewMapping private constructor(
    /** video -> preview, row-major 2x3 */
    private val a: DoubleArray,
    val pw: Int, val ph: Int,
    val score: Double,
) {
    private val inv: DoubleArray = run {
        val det = a[0] * a[4] - a[1] * a[3]
        val i0 = a[4] / det; val i1 = -a[1] / det; val i3 = -a[3] / det; val i4 = a[0] / det
        doubleArrayOf(i0, i1, -(i0 * a[2] + i1 * a[5]), i3, i4, -(i3 * a[2] + i4 * a[5]))
    }

    fun toPreview(u: Double, v: Double): DoubleArray = doubleArrayOf(a[0] * u + a[1] * v + a[2], a[3] * u + a[4] * v + a[5])
    fun toVideo(x: Double, y: Double): DoubleArray = doubleArrayOf(inv[0] * x + inv[1] * y + inv[2], inv[3] * x + inv[4] * y + inv[5])

    /**
     * True if the preview bitmap stretches the picture unevenly (e.g. a rotated frame squeezed into a
     * landscape bitmap): balls would look like flat ellipses. The bitmap should then be taken with
     * its width and height swapped.
     */
    val uneven: Boolean get() {
        val sx = kotlin.math.hypot(a[0], a[3]); val sy = kotlin.math.hypot(a[1], a[4])
        return kotlin.math.abs(kotlin.math.ln(sx / sy)) > 0.4
    }

    /** Video-pixel length -> preview-pixel length (geometric mean of the two axes). */
    fun scale(): Double = kotlin.math.sqrt(kotlin.math.abs(a[0] * a[4] - a[1] * a[3]))

    companion object {
        private const val NONE = -1

        /**
         * The preview bitmap (TextureView.getBitmap) is the whole camera frame, rotated by a multiple of
         * 90° and stretched to the bitmap size (the view's own transform is not applied), so the
         * whole-frame comparison is exact; features are only a fallback.
         */
        fun find(videoGray: Mat, previewGray: Mat): PreviewMapping {
            val w = byWholeFrame(videoGray, previewGray)
            if (w.score >= 0.5) return w
            return byFeatures(videoGray, previewGray)?.takeIf { it.score > w.score } ?: w
        }

        private fun byFeatures(videoGray: Mat, previewGray: Mat): PreviewMapping? = runCatching {
            val sv = 960.0 / videoGray.cols()
            val vs = Mat(); Imgproc.resize(videoGray, vs, Size(), sv, sv, Imgproc.INTER_AREA)
            val orb = org.opencv.features2d.ORB.create(1500)
            val k1 = org.opencv.core.MatOfKeyPoint(); val d1 = Mat()
            val k2 = org.opencv.core.MatOfKeyPoint(); val d2 = Mat()
            orb.detectAndCompute(vs, Mat(), k1, d1)
            orb.detectAndCompute(previewGray, Mat(), k2, d2)
            if (d1.empty() || d2.empty()) return@runCatching null
            val matches = ArrayList<org.opencv.core.MatOfDMatch>()
            org.opencv.features2d.BFMatcher.create(Core.NORM_HAMMING).knnMatch(d1, d2, matches, 2)
            val p1 = k1.toArray(); val p2 = k2.toArray()
            val src = ArrayList<org.opencv.core.Point>(); val dst = ArrayList<org.opencv.core.Point>()
            for (m in matches) {
                val mm = m.toArray()
                if (mm.size == 2 && mm[0].distance < 0.8 * mm[1].distance) {
                    val q = p1[mm[0].queryIdx].pt; src.add(org.opencv.core.Point(q.x / sv, q.y / sv)); dst.add(p2[mm[0].trainIdx].pt)
                }
            }
            if (src.size < 12) return@runCatching null
            val inl = Mat()
            val af = org.opencv.calib3d.Calib3d.estimateAffine2D(
                org.opencv.core.MatOfPoint2f(*src.toTypedArray()), org.opencv.core.MatOfPoint2f(*dst.toTypedArray()),
                inl, org.opencv.calib3d.Calib3d.RANSAC, 4.0,
            )
            if (af.empty()) return@runCatching null
            val n = Core.countNonZero(inl)
            if (n < 20) return@runCatching null
            val a = DoubleArray(6) { af.get(it / 3, it % 3)[0] }
            PreviewMapping(a, previewGray.cols(), previewGray.rows(), min(1.0, n / 40.0))
        }.getOrNull()

        /** Old method: the preview shows the whole frame, rotated by a multiple of 90° and maybe mirrored. */
        private fun byWholeFrame(videoGray: Mat, previewGray: Mat): PreviewMapping {
            val sz = Size(160.0, 90.0)
            val p = Mat(); Imgproc.resize(previewGray, p, sz, 0.0, 0.0, Imgproc.INTER_AREA)
            var bestScore = -2.0; var bestCode = NONE; var bestFlip = false
            for (code in listOf(NONE, Core.ROTATE_180, Core.ROTATE_90_CLOCKWISE, Core.ROTATE_90_COUNTERCLOCKWISE)) for (flip in listOf(false, true)) {
                val r = Mat()
                if (code == NONE) videoGray.copyTo(r) else Core.rotate(videoGray, r, code)
                if (flip) Core.flip(r, r, 1)
                val s = Mat(); Imgproc.resize(r, s, sz, 0.0, 0.0, Imgproc.INTER_AREA)
                val res = Mat()
                Imgproc.matchTemplate(p, s, res, Imgproc.TM_CCOEFF_NORMED)
                val score = res.get(0, 0)[0]
                if (score > bestScore) { bestScore = score; bestCode = code; bestFlip = flip }
                r.release(); s.release(); res.release()
            }
            val vw = videoGray.cols().toDouble(); val vh = videoGray.rows().toDouble()
            val pw = previewGray.cols().toDouble(); val ph = previewGray.rows().toDouble()
            fun map(u: Double, v: Double): DoubleArray {
                val aa = u / vw; val bb = v / vh
                var (x, y) = when (bestCode) {
                    Core.ROTATE_180 -> (1 - aa) to (1 - bb)
                    Core.ROTATE_90_CLOCKWISE -> (1 - bb) to aa
                    Core.ROTATE_90_COUNTERCLOCKWISE -> bb to (1 - aa)
                    else -> aa to bb
                }
                if (bestFlip) x = 1 - x
                return doubleArrayOf(x * pw, y * ph)
            }
            val o = map(0.0, 0.0); val ux = map(1.0, 0.0); val uy = map(0.0, 1.0)
            val a = doubleArrayOf(ux[0] - o[0], uy[0] - o[0], o[0], ux[1] - o[1], uy[1] - o[1], o[1])
            return PreviewMapping(a, previewGray.cols(), previewGray.rows(), bestScore)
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
    private var goneFrames = 0
    private var nudge: DoubleArray? = null
    private var nudgeSince = 0L
    /** Recording kept after the putt start for analysis. */
    var windowMs = 1300L
    private var seenMoving = false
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
                val b = find(search, if (pmask != null) 4000.0 else searchR, centreOnly = pmask != null)
                val r = rest
                if (b != null && r != null && hypot(b[0] - r[0], b[1] - r[1]) < 0.4 * ballD) {
                    if (now - stableSince > 1000) { lastAtRest = now; goneFrames = 0; nudge = null; set(State.READY, l) }
                } else { rest = b; stableSince = now }
            }
            State.READY -> {
                val r = rest!!
                val b = find(r, 6 * ballD)
                val d = b?.let { hypot(it[0] - r[0], it[1] - r[1]) } ?: Double.MAX_VALUE
                if (d < 0.5 * ballD) { lastAtRest = now; goneFrames = 0; nudge = null; return }
                if (b != null && d < 1.5 * ballD) {
                    // moved a little: a nudge at address if it settles at the new spot, a putt if it goes on
                    val n = nudge
                    if (n != null && hypot(b[0] - n[0], b[1] - n[1]) < 0.3 * ballD) {
                        if (now - nudgeSince > 300) { rest = b; lastAtRest = now; nudge = null }
                    } else { nudge = b; nudgeSince = now }
                    goneFrames = 0
                    return
                }
                // A rolling ball is a blurred streak in the preview and is often not found at all, so the
                // putt starts when the ball has left its rest spot (two frames in a row); the 240 fps
                // recording follows the roll.
                if (find(r, 0.6 * ballD) != null) { lastAtRest = now; goneFrames = 0; return }
                if (++goneFrames < 2) return
                startMs = lastAtRest; last = b; seenMoving = false; lastSeen = now; stillSince = now; startRest = r; nudge = null
                set(State.MOVING, l)
            }
            State.MOVING -> {
                val p = last ?: startRest!!
                val b = find(p, 10 * ballD)
                if (b != null && hypot(b[0] - startRest!![0], b[1] - startRest!![1]) > 1.0 * ballD) {
                    if (hypot(b[0] - p[0], b[1] - p[1]) > 0.3 * ballD) stillSince = now
                    if (last != null) seenMoving = true
                    last = b; lastSeen = now
                }
                val stopped = seenMoving && now - stillSince > 600
                val gone = seenMoving && now - lastSeen > 800
                // launch, skid and deceleration come from the first [windowMs] of the 240 fps
                // recording; the rest of the roll is predicted, so the result is ready right after
                if (stopped || gone || now - startMs >= windowMs) {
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

    /** Why the last full-mat search found no ball: threshold and the largest blobs with their checks. */
    @Volatile var diag: String = ""
        private set

    /** Blob area / area of its smallest enclosing circle: ball 0.8-0.9, putter head seen from the side ~0.3. */
    private fun roundness(k: Int, st: IntArray): Double {
        val bx = st[k * 5 + Imgproc.CC_STAT_LEFT]; val by = st[k * 5 + Imgproc.CC_STAT_TOP]
        val bw = st[k * 5 + Imgproc.CC_STAT_WIDTH]; val bh = st[k * 5 + Imgproc.CC_STAT_HEIGHT]
        val sub = labels.submat(Rect(bx, by, bw, bh))
        val m = Mat(); org.opencv.core.Core.compare(sub, org.opencv.core.Scalar(k.toDouble()), m, org.opencv.core.Core.CMP_EQ)
        sub.release()
        val cs = ArrayList<org.opencv.core.MatOfPoint>()
        Imgproc.findContours(m, cs, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_NONE)
        m.release()
        val c = cs.maxByOrNull { Imgproc.contourArea(it) } ?: return 0.0
        val center = org.opencv.core.Point(); val r = FloatArray(1)
        Imgproc.minEnclosingCircle(org.opencv.core.MatOfPoint2f(*c.toArray()), center, r)
        val area = st[k * 5 + Imgproc.CC_STAT_AREA].toDouble()
        return if (r[0] > 0) area / (PI * r[0] * r[0]) else 0.0
    }

    /** Brightest unsaturated blob of about ball size near (cu, cv), in preview pixels. */
    private fun find(c: DoubleArray, rad: Double, centreOnly: Boolean = false): DoubleArray? {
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
        // relative to the brightest pixels too: on dark mats the green panels are 'whiter' than the median
        val thr = maxOf(1.08f, 1.35f * sorted[sorted.size / 2], 0.6f * sorted[(sorted.size * 0.995).toInt().coerceAtMost(sorted.size - 1)])
        mask.create(h, w, CvType.CV_8U)
        mask.put(0, 0, ByteArray(w * h) { if (white[it] > thr && on(it)) 1 else 0 })
        // cut thin white lines (aim lines on mats) off the ball
        // close gaps left by printed stripes on the ball, then cut thin lines off
        val kc = (max(3.0, 0.25 * ballD).toInt()) or 1
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(kc.toDouble(), kc.toDouble())))
        val k = (max(3.0, 0.45 * ballD).toInt()) or 1
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(k.toDouble(), k.toDouble())))
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents, 8, CvType.CV_32S)
        val full = rad > 1000
        if (n < 2) { if (full) diag = "흰 영역 없음 · thr %.2f · 화소 %d".format(thr, sorted.size); return null }
        val notes = ArrayList<Pair<Double, String>>()
        val st = IntArray(n * 5); stats.get(0, 0, st)
        val ce = DoubleArray(n * 2); cents.get(0, 0, ce)
        var best: DoubleArray? = null; var bestD = Double.MAX_VALUE
        for (k in 1 until n) {
            val area = st[k * 5 + Imgproc.CC_STAT_AREA].toDouble()
            if (area < 3) continue
            val bw = st[k * 5 + Imgproc.CC_STAT_WIDTH].toDouble(); val bh = st[k * 5 + Imgproc.CC_STAT_HEIGHT].toDouble()
            val u = ce[k * 2] + x0; val v = ce[k * 2 + 1] + y0
            val vp = map.toVideo(u, v)
            val pp = cal.pixelToPlane(vp[0], vp[1])
            val dExp = cal.ballPxDiameter(pp[0], pp[1]) * map.scale()
            val expArea = PI * dExp * dExp / 4
            val asp = min(bw, bh) / max(bw, bh); val fill = area / (bw * bh); val ar = area / expArea
            val md = cal.distanceToNearestMarker(pp[0], pp[1]) / cal.scale
            val circ = if (asp >= 0.4 && fill >= 0.4 && ar in 0.45..2.0) roundness(k, st) else 1.0
            val why = when {
                asp < 0.4 -> "모양"
                fill < 0.4 -> "속빈"
                ar < 0.45 -> "작음"
                ar > 2.0 -> "큼"
                circ < 0.55 -> "각짐"
                md < cal.exclusionMm -> "기준점"
                centreOnly && kotlin.math.abs(pp[1] / cal.scale) > 150.0 -> "가장자리"
                else -> null
            }
            if (full && area >= 0.2 * expArea) notes.add(area to "(%d,%d) 크기%.2f 원%.2f 채움%.2f 둥근%.2f 기준%.0fmm %s".format(u.toInt(), v.toInt(), ar, asp, fill, circ, md, why ?: "OK"))
            if (why != null) continue
            val d = hypot(u - c[0], v - c[1])
            if (d <= rad && d < bestD) { bestD = d; best = doubleArrayOf(u, v) }
        }
        if (full) diag = "thr %.2f · 예상 볼 %.0fpx · 화면 %dx%d\n".format(thr, ballD, bgr.cols(), bgr.rows()) +
            notes.sortedByDescending { it.first }.take(4).joinToString("\n") { it.second }
        return best
    }
}
