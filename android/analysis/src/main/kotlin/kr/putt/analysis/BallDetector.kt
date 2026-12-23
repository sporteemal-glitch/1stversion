package kr.putt.analysis

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Rect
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
    private val mask = Mat()
    private val labels = Mat()
    private val stats = Mat()
    private val cents = Mat()

    fun find(bgr: Mat, cu: Double, cv: Double, rad: Double): Hit? {
        val x0 = max(cu - rad, 0.0).toInt()
        val y0 = max(cv - rad, 0.0).toInt()
        val x1 = min(cu + rad, bgr.cols().toDouble()).toInt()
        val y1 = min(cv + rad, bgr.rows().toDouble()).toInt()
        val w = x1 - x0
        val h = y1 - y0
        if (w < 8 || h < 8) return null
        val roi = bgr.submat(Rect(x0, y0, w, h))
        Imgproc.cvtColor(roi, hsv, Imgproc.COLOR_BGR2HSV)
        roi.release()
        val buf = ByteArray(w * h * 3)
        hsv.get(0, 0, buf)
        // median V on a sparse grid
        val vs = ArrayList<Double>()
        run {
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) { vs.add((buf[(y * w + x) * 3 + 2].toInt() and 0xff).toDouble()); x += 8 }
                y += 8
            }
        }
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
            while (i < white.size) { ws.add(white[i].toDouble()); i += 3 }
        }
        val thr = max(1.08, 1.35 * median(ws))
        val mb = ByteArray(w * h) { if (white[it] > thr) 1 else 0 }
        mask.create(h, w, CvType.CV_8U)
        mask.put(0, 0, mb)
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents, 8, CvType.CV_32S)
        if (n < 2) return null
        val lab = IntArray(w * h)
        labels.get(0, 0, lab)
        var best: Hit? = null
        var bestDist = Double.MAX_VALUE
        for (i in 1 until n) {
            val area = stats.get(i, Imgproc.CC_STAT_AREA)[0]
            if (area < 15) continue
            val bw = stats.get(i, Imgproc.CC_STAT_WIDTH)[0]
            val bh = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0]
            if (min(bw, bh) / max(bw, bh) < 0.5) continue
            val ccu = cents.get(i, 0)[0] + x0
            val ccv = cents.get(i, 1)[0] + y0
            val pp = cal.pixelToPlane(ccu, ccv)
            val d = cal.ballPxDiameter(pp[0], pp[1])
            val ratio = area / (PI * d * d / 4)
            if (ratio < 0.3 || ratio > 2.2) continue
            if (cal.distanceToNearestMarker(pp[0], pp[1]) < 200 * cal.scale) continue
            // weighted centre
            val bx = stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt()
            val by = stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt()
            var sw = 0.0; var sx = 0.0; var sy = 0.0
            for (yy in by until by + bh.toInt()) for (xx in bx until bx + bw.toInt()) {
                val k = yy * w + xx
                if (lab[k] == i) { val wt = white[k].toDouble(); sw += wt; sx += wt * xx; sy += wt * yy }
            }
            val hu = sx / sw + x0
            val hv = sy / sw + y0
            val dist = (hu - cu) * (hu - cu) + (hv - cv) * (hv - cv)
            if (dist < bestDist) { bestDist = dist; best = Hit(hu, hv, ratio) }
        }
        return best
    }
}
