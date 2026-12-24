package kr.putt.analysis

import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.core.Rect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Calibration from four printed points on a putting mat instead of ArUco markers.
 * Points are numbered like the markers: 0 rear/golfer side, 1 front/golfer side,
 * 2 front/far side, 3 rear/far side. Distances (mm, centre to centre):
 * a = 0–3, b = 1–2, c = 0–1, d = 3–2, e = 0–2 (diagonal; if null a rectangle is assumed).
 */
data class MatLayout(val a: Double, val b: Double, val c: Double, val d: Double, val e: Double? = null) {
    /** Diagonal implied by a rectangle with the mean side lengths. */
    val rectDiagonal: Double get() = hypot((a + b) / 2, (c + d) / 2)

    /** Relative difference between the entered diagonal and the rectangle diagonal (0 if none entered). */
    val diagonalMismatch: Double get() = e?.let { abs(it - rectDiagonal) / rectDiagonal } ?: 0.0

    /**
     * Plane coordinates (mm) of points 0..3 in the analysis frame: origin at the 0/3 midpoint,
     * x toward the 1/2 midpoint (target direction), y toward point 0.
     */
    fun planeXY(): Map<Int, DoubleArray> {
        val ee = e ?: rectDiagonal
        // temporary frame: P0 = (0, 0), P3 = (0, -a); 2 and 1 on the +x side
        val p0 = doubleArrayOf(0.0, 0.0)
        val p3 = doubleArrayOf(0.0, -a)
        val p2 = trilaterate(p0, ee, p3, d, pickPositiveX = true)
        val p1 = trilaterate(p0, c, p2, b, pickPositiveX = null, awayFrom = p3)
        val o = mid(p0, p3); val f = mid(p1, p2)
        var ex = doubleArrayOf(f[0] - o[0], f[1] - o[1]); val n = hypot(ex[0], ex[1]); ex = doubleArrayOf(ex[0] / n, ex[1] / n)
        var ey = doubleArrayOf(-ex[1], ex[0])
        if ((p0[0] - o[0]) * ey[0] + (p0[1] - o[1]) * ey[1] < 0) ey = doubleArrayOf(-ey[0], -ey[1])
        fun tr(p: DoubleArray) = doubleArrayOf((p[0] - o[0]) * ex[0] + (p[1] - o[1]) * ex[1], (p[0] - o[0]) * ey[0] + (p[1] - o[1]) * ey[1])
        return mapOf(0 to tr(p0), 1 to tr(p1), 2 to tr(p2), 3 to tr(p3))
    }

    private fun mid(p: DoubleArray, q: DoubleArray) = doubleArrayOf((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)

    /** Point at distance ra from A and rb from B; picks x > 0, or the solution farther from [awayFrom]. */
    private fun trilaterate(pa: DoubleArray, ra: Double, pb: DoubleArray, rb: Double, pickPositiveX: Boolean?, awayFrom: DoubleArray? = null): DoubleArray {
        val dx = pb[0] - pa[0]; val dy = pb[1] - pa[1]
        val dd = hypot(dx, dy)
        if (dd > ra + rb || dd < abs(ra - rb)) throw AnalysisException("매트 기준점 거리 값이 서로 맞지 않습니다 (삼각형이 되지 않음)")
        val l = (ra * ra - rb * rb + dd * dd) / (2 * dd)
        val h = sqrt(max(0.0, ra * ra - l * l))
        val mx = pa[0] + l * dx / dd; val my = pa[1] + l * dy / dd
        val s1 = doubleArrayOf(mx + h * dy / dd, my - h * dx / dd)
        val s2 = doubleArrayOf(mx - h * dy / dd, my + h * dx / dd)
        return when {
            pickPositiveX == true -> if (s1[0] >= s2[0]) s1 else s2
            awayFrom != null -> if (hypot(s1[0] - awayFrom[0], s1[1] - awayFrom[1]) >= hypot(s2[0] - awayFrom[0], s2[1] - awayFrom[1])) s1 else s2
            else -> s1
        }
    }
}

object MatPoints {
    /**
     * Refines a tap to the centre of the printed circle near it: edges -> contours -> ellipse fits;
     * the concentric ellipses closest to the tap are averaged. Returns null if no circle is found.
     */
    fun refineCircle(gray: Mat, u: Double, v: Double, radius: Int = 45): DoubleArray? {
        val x0 = max(0, (u - radius).toInt()); val y0 = max(0, (v - radius).toInt())
        val x1 = min(gray.cols(), (u + radius).toInt()); val y1 = min(gray.rows(), (v + radius).toInt())
        if (x1 - x0 < 10 || y1 - y0 < 10) return null
        val crop = Mat(gray, Rect(x0, y0, x1 - x0, y1 - y0))
        val blur = Mat(); Imgproc.GaussianBlur(crop, blur, Size(3.0, 3.0), 0.0)
        val edges = Mat(); Imgproc.Canny(blur, edges, 25.0, 75.0)
        val contours = ArrayList<MatOfPoint>()
        Imgproc.findContours(edges, contours, Mat(), Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_NONE)
        data class E(val cx: Double, val cy: Double, val size: Double)
        val es = ArrayList<E>()
        for (c in contours) {
            if (c.rows() < 12) continue
            val pts = MatOfPoint2f(*c.toArray())
            val r = Imgproc.fitEllipse(pts)
            val ma = max(r.size.width, r.size.height); val mi = min(r.size.width, r.size.height)
            if (mi < 4 || ma > 2.0 * radius || mi / ma < 0.2) continue
            // contour must actually lie on the ellipse (reject lines / text)
            val cx = r.center.x; val cy = r.center.y
            if (hypot(cx + x0 - u, cy + y0 - v) > radius * 0.8) continue
            if (c.rows() < 0.35 * Math.PI * (ma + mi) / 2) continue
            es.add(E(cx + x0, cy + y0, ma))
        }
        if (es.isEmpty()) return null
        // cluster: centre agreed by the most ellipses (concentric rings), ties -> nearer the tap
        val best = es.maxBy { e -> es.count { hypot(it.cx - e.cx, it.cy - e.cy) < 3.0 } * 1000 - hypot(e.cx - u, e.cy - v) }
        val grp = es.filter { hypot(it.cx - best.cx, it.cy - best.cy) < 3.0 }
        return doubleArrayOf(grp.map { it.cx }.average(), grp.map { it.cy }.average())
    }
}

/** Calibration from four image points with known plane positions (mm); focal length as for the markers. */
fun PlaneCalibration.Companion.fromPoints(
    px: Map<Int, DoubleArray>, layout: MatLayout, width: Int, height: Int, cfg: AnalysisConfig,
): PlaneCalibration {
    val xy = layout.planeXY()
    val f = cfg.focalPx ?: (0.651 * width)
    val cx = width / 2.0; val cy = height / 2.0
    val k = Mat(3, 3, CvType.CV_64F); k.put(0, 0, f, 0.0, cx, 0.0, f, cy, 0.0, 0.0, 1.0)
    val obj = MatOfPoint3f(*Array(4) { val p = xy.getValue(it); Point3(p[0], p[1], 0.0) })
    val img = MatOfPoint2f(*Array(4) { val p = px.getValue(it); Point(p[0], p[1]) })
    val rv = Mat(); val tv = Mat()
    if (!Calib3d.solvePnP(obj, img, k, MatOfDouble(0.0, 0.0, 0.0, 0.0, 0.0), rv, tv, false, Calib3d.SOLVEPNP_IPPE))
        throw AnalysisException("매트 기준점으로 바닥면을 계산하지 못했습니다")
    val r = Mat(); Calib3d.Rodrigues(rv, r)
    fun col(j: Int) = V3(r.get(0, j)[0], r.get(1, j)[0], r.get(2, j)[0])
    val origin = V3(tv.get(0, 0)[0], tv.get(1, 0)[0], tv.get(2, 0)[0])
    if (origin.z <= 0) throw AnalysisException("매트 기준점 순서가 잘못되었습니다 (0→1→2→3 순서로 다시 지정)")
    var n = col(2); if ((n dot origin) > 0) n = n * -1.0
    // reprojection check
    val cal = create(f, f, cx, cy, origin, col(0), col(1), n, xy, abs(origin dot n), 1.0, 1.0, exclusionMm = 40.0)
    val err = (0..3).maxOf { i -> val p = xy.getValue(i); val q = cal.planeToPixel(p[0], p[1]); hypot(q[0] - px.getValue(i)[0], q[1] - px.getValue(i)[1]) }
    if (err > 15) throw AnalysisException("기준점 위치와 입력한 거리가 맞지 않습니다 (오차 ${"%.0f".format(err)} px). 거리 값과 점 순서를 확인하세요")
    return cal
}
