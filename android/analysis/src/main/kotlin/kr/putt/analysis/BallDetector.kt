package kr.putt.analysis

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * Finds the golf ball as a bright, unsaturated blob near a predicted pixel position.
 * Whiteness = (V / median V of the search window) x (1 - S/255), thresholded relative to its
 * own median so it survives auto-exposure swings and bright mats.
 */
class BallDetector(private val cal: PlaneCalibration) {
    class Hit(val u: Double, val v: Double, val areaRatio: Double)

    private val hsv = Mat()
    private val crop = Mat()
    private val mask = Mat()
    private val labels = Mat()
    private val stats = Mat()
    private val cents = Mat()
    private var full: ByteArray? = null
    private var fullW = 0

    /** Mat mode: only pixels on the mat count (bright floor around a dark mat hides the ball otherwise). */
    private fun maskFor(imgW: Int, imgH: Int): ByteArray? {
        if (cal.matHalfWidthMm == null) return null
        if (full == null || fullW != imgW) {
            val m = cal.matMask(imgW, imgH) ?: return null
            full = ByteArray(imgW * imgH).also { m.get(0, 0, it) }; fullW = imgW
        }
        return full
    }

    fun find(frame: FrameData, imgW: Int, imgH: Int, cu: Double, cv: Double, rad: Double): Hit? {
        val x0 = max(cu - rad, 0.0).toInt() and 1.inv()
        val y0 = max(cv - rad, 0.0).toInt() and 1.inv()
        val x1 = min(cu + rad, imgW.toDouble()).toInt() and 1.inv()
        val y1 = min(cv + rad, imgH.toDouble()).toInt() and 1.inv()
        val w = x1 - x0
        val h = y1 - y0
        if (w < 8 || h < 8) return null
        frame.cropBgr(x0, y0, w, h, crop)
        Imgproc.cvtColor(crop, hsv, Imgproc.COLOR_BGR2HSV)
        val buf = ByteArray(w * h * 3)
        hsv.get(0, 0, buf)
        val fm = maskFor(imgW, imgH)
        fun on(i: Int): Boolean = fm == null || fm[(y0 + i / w) * imgW + x0 + i % w].toInt() != 0
        // median V on a sparse grid (mat pixels only)
        val vs = ArrayList<Double>()
        run {
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) { if (on(y * w + x)) vs.add((buf[(y * w + x) * 3 + 2].toInt() and 0xff).toDouble()); x += 8 }
                y += 8
            }
        }
        if (vs.size < 10) return null
        val medV = max(median(vs), 1.0)
        val white = FloatArray(w * h)
        for (i in 0 until w * h) {
            val s = (buf[i * 3 + 1].toInt() and 0xff)
            val v = (buf[i * 3 + 2].toInt() and 0xff)
            white[i] = (v / medV * (1.0 - s / 255.0)).toFloat()
        }
        val ws = ArrayList<Double>()
        run {
            var i = 0
            while (i < white.size) { if (on(i)) ws.add(white[i].toDouble()); i += 3 }
        }
        // relative to the brightest pixels too: on dark mats the green panels are 'whiter' than the median
        val top = ws.sorted().let { it[(it.size * 0.995).toInt().coerceAtMost(it.size - 1)] }
        val thr = maxOf(1.08, 1.35 * median(ws), 0.6 * top)
        val mb = ByteArray(w * h) { if (white[it] > thr && on(it)) 1 else 0 }
        mask.create(h, w, CvType.CV_8U)
        mask.put(0, 0, mb)
        // cut thin white lines (aim lines on mats) off the ball
        run {
            val pc = cal.pixelToPlane(cu, cv)
            val bd = cal.ballPxDiameter(pc[0], pc[1])
            // close gaps left by printed stripes on the ball, then cut thin lines off
            val kc = (max(3.0, 0.25 * bd).toInt()) or 1
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(kc.toDouble(), kc.toDouble())))
            val k = (max(3.0, 0.45 * bd).toInt()) or 1
            Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, org.opencv.core.Size(k.toDouble(), k.toDouble())))
        }
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents, 8, CvType.CV_32S)
        if (n < 2) return null
        val lab = IntArray(w * h)
        labels.get(0, 0, lab)
        val st = IntArray(n * 5); stats.get(0, 0, st)
        val ce = DoubleArray(n * 2); cents.get(0, 0, ce)
        var best: Hit? = null
        var bestDist = Double.MAX_VALUE
        for (i in 1 until n) {
            val area = st[i * 5 + Imgproc.CC_STAT_AREA].toDouble()
            if (area < 15) continue
            val bw = st[i * 5 + Imgproc.CC_STAT_WIDTH].toDouble()
            val bh = st[i * 5 + Imgproc.CC_STAT_HEIGHT].toDouble()
            if (min(bw, bh) / max(bw, bh) < 0.5) continue
            if (area / (bw * bh) < 0.45) continue // hollow printed rings
            val ccu = ce[i * 2] + x0
            val ccv = ce[i * 2 + 1] + y0
            val pp = cal.pixelToPlane(ccu, ccv)
            val d = cal.ballPxDiameter(pp[0], pp[1])
            val ratio = area / (PI * d * d / 4)
            if (ratio < 0.3 || ratio > 2.2) continue
            if (cal.distanceToNearestMarker(pp[0], pp[1]) < cal.exclusionMm * cal.scale) continue
            // weighted centre
            val bx = st[i * 5 + Imgproc.CC_STAT_LEFT]
            val by = st[i * 5 + Imgproc.CC_STAT_TOP]
            var sw = 0.0; var sx = 0.0; var sy = 0.0
            for (yy in by until by + bh.toInt()) for (xx in bx until bx + bw.toInt()) {
                val k = yy * w + xx
                if (lab[k] == i) { val wt = max(white[k].toDouble(), thr); sw += wt; sx += wt * xx; sy += wt * yy }
            }
            val hu = sx / sw + x0
            val hv = sy / sw + y0
            val dist = (hu - cu) * (hu - cu) + (hv - cv) * (hv - cv)
            if (dist < bestDist) { bestDist = dist; best = Hit(hu, hv, ratio) }
        }
        return best
    }
}
