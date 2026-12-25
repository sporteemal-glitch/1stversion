package kr.putt.analysis

import org.opencv.calib3d.Calib3d
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint2f
import org.opencv.core.MatOfPoint3f
import org.opencv.core.Point
import org.opencv.core.Point3
import org.opencv.objdetect.ArucoDetector
import org.opencv.objdetect.DetectorParameters
import org.opencv.objdetect.Objdetect
import kotlin.math.abs
import kotlin.math.sqrt

/** Accumulates ArUco (4x4_50) corners over frames; median corners per id. */
class MarkerAccumulator {
    private val det: ArucoDetector = run {
        val p = DetectorParameters()
        p.set_cornerRefinementMethod(Objdetect.CORNER_REFINE_SUBPIX)
        ArucoDetector(Objdetect.getPredefinedDictionary(Objdetect.DICT_4X4_50), p)
    }
    private val acc = HashMap<Int, MutableList<DoubleArray>>()
    fun add(gray: Mat) {
        val corners = ArrayList<Mat>()
        val ids = Mat()
        det.detectMarkers(gray, corners, ids)
        for (i in 0 until ids.rows()) {
            val id = ids.get(i, 0)[0].toInt()
            val c = corners[i]
            val a = DoubleArray(8)
            for (j in 0 until 4) {
                val p = c.get(0, j)
                a[2 * j] = p[0]; a[2 * j + 1] = p[1]
            }
            acc.getOrPut(id) { ArrayList() }.add(a)
            c.release()
        }
        ids.release()
    }

    fun counts(): Map<Int, Int> = acc.mapValues { it.value.size }

    fun hasAll(minEach: Int): Boolean = (0..3).all { (acc[it]?.size ?: 0) >= minEach }

    /** id -> 4 corners (x0,y0,...,x3,y3), median over frames. */
    fun medianCorners(): Map<Int, DoubleArray> = acc.mapValues { (_, list) ->
        DoubleArray(8) { k -> median(list.map { it[k] }) }
    }
}

internal fun median(xs: List<Double>): Double {
    val s = xs.sorted()
    val n = s.size
    return if (n % 2 == 1) s[n / 2] else 0.5 * (s[n / 2 - 1] + s[n / 2])
}

/**
 * Plane calibration from four square markers (ids 0..3) of known size, without tape measurements:
 * each marker's pose (IPPE square) gives its centre in camera coordinates; the consistent
 * choice of the two IPPE solutions defines the mat plane.
 * Plane frame: x from the 0/3 pair to the 1/2 pair (target direction), y toward marker 0.
 */
class PlaneCalibration private constructor(
    val fx: Double, val fy: Double, val cx: Double, val cy: Double,
    private val origin: V3, private val ex: V3, private val ey: V3, private val n: V3,
    /** marker id -> plane (x, y) mm */
    val markerXY: Map<Int, DoubleArray>,
    val cameraHeightMm: Double,
    val scale: Double,
    val scaleFromTape: Double?,
    /** Ball candidates closer than this (mm) to a reference point are ignored (white marker paper). */
    val exclusionMm: Double = 200.0,
    /** Mat mode: half width (mm) of the mat around the centre line; ball search stays inside it. */
    val matHalfWidthMm: Double? = null,
) {
    /** Image polygon (convex hull) of the mat strip |y| <= matHalfWidthMm, or null. */
    /** Plane normal in camera coordinates (for comparison with the phone's gravity sensor). */
    fun normalCam(): DoubleArray = doubleArrayOf(n.x, n.y, n.z)

    fun matPolygon(w: Int, h: Int): List<DoubleArray>? {
        val hw = matHalfWidthMm ?: return null
        val pts = ArrayList<org.opencv.core.Point>()
        var x = -1500.0
        while (x <= 6000.0) {
            for (y in doubleArrayOf(-hw, hw)) {
                val pc = origin + ex * (x / scale) + ey * (y / scale)
                if (pc.z <= 1.0) continue
                val q = planeToPixel(x, y)
                if (q[0] > -0.5 * w && q[0] < 1.5 * w && q[1] > -0.5 * h && q[1] < 1.5 * h) pts.add(org.opencv.core.Point(q[0], q[1]))
            }
            x += 50.0
        }
        if (pts.size < 3) return null
        val hull = org.opencv.core.MatOfInt()
        org.opencv.imgproc.Imgproc.convexHull(org.opencv.core.MatOfPoint(*pts.toTypedArray()), hull)
        return hull.toArray().map { doubleArrayOf(pts[it].x, pts[it].y) }
    }

    /** Filled mask (255 inside the mat strip) of size w x h, or null outside mat mode. */
    fun matMask(w: Int, h: Int, map: (DoubleArray) -> DoubleArray = { it }): Mat? {
        val poly = matPolygon(w, h) ?: return null
        val m = Mat.zeros(h, w, CvType.CV_8U)
        val mp = poly.map { map(it) }
        org.opencv.imgproc.Imgproc.fillConvexPoly(m, org.opencv.core.MatOfPoint(*mp.map { org.opencv.core.Point(it[0], it[1]) }.toTypedArray()), org.opencv.core.Scalar(255.0))
        return m
    }

    /** Pixel -> plane coordinates (mm) of a point at height [z] mm above the mat. */
    fun pixelToPlane(u: Double, v: Double, z: Double = BALL_R): DoubleArray {
        val r = V3((u - cx) / fx, (v - cy) / fy, 1.0)
        val t = ((n dot origin) + z) / (n dot r)
        val p = r * t - origin
        return doubleArrayOf((p dot ex) * scale, (p dot ey) * scale)
    }

    fun planeToPixel(x: Double, y: Double, z: Double = 0.0): DoubleArray {
        val p = origin + ex * (x / scale) + ey * (y / scale) + n * z
        return doubleArrayOf(fx * p.x / p.z + cx, fy * p.y / p.z + cy)
    }

    /** +1 if (n x ex) = ey for this frame (n toward the camera), else -1. */
    fun handedness(): Double = if (((n cross ex) dot ey) > 0) 1.0 else -1.0

    /** Expected ball diameter in pixels at plane position (x, y). */
    fun ballPxDiameter(x: Double, y: Double): Double {
        val p = origin + ex * (x / scale) + ey * (y / scale) + n * BALL_R
        return 2 * BALL_R * fx / p.norm()
    }

    fun distanceToNearestMarker(x: Double, y: Double): Double =
        markerXY.values.minOf { sqrt((it[0] - x) * (it[0] - x) + (it[1] - y) * (it[1] - y)) }

    companion object {
        const val BALL_R = 21.335

        internal fun create(
            fx: Double, fy: Double, cx: Double, cy: Double, origin: V3, ex: V3, ey: V3, n: V3,
            markerXY: Map<Int, DoubleArray>, cameraHeightMm: Double, scale: Double, scaleFromTape: Double?, exclusionMm: Double,
            matHalfWidthMm: Double? = null,
        ) = PlaneCalibration(fx, fy, cx, cy, origin, ex, ey, n, markerXY, cameraHeightMm, scale, scaleFromTape, exclusionMm, matHalfWidthMm)

        fun fromMarkers(corners: Map<Int, DoubleArray>, width: Int, height: Int, cfg: AnalysisConfig): PlaneCalibration {
            val missing = (0..3).filter { it !in corners }
            if (missing.isNotEmpty()) throw AnalysisException("마커 ${missing.joinToString(",")}번을 찾지 못했습니다")
            val f = cfg.focalPx ?: (0.651 * width)
            val cx = width / 2.0
            val cy = height / 2.0
            val k = Mat(3, 3, CvType.CV_64F)
            k.put(0, 0, f, 0.0, cx, 0.0, f, cy, 0.0, 0.0, 1.0)
            val dist = MatOfDouble(0.0, 0.0, 0.0, 0.0, 0.0)
            val s = cfg.markerSizeMm
            val obj = MatOfPoint3f(
                Point3(-s / 2, s / 2, 0.0), Point3(s / 2, s / 2, 0.0),
                Point3(s / 2, -s / 2, 0.0), Point3(-s / 2, -s / 2, 0.0),
            )
            // per marker: up to two (normal, centre) solutions
            val sols = HashMap<Int, List<Pair<V3, V3>>>()
            for (id in 0..3) {
                val c = corners.getValue(id)
                val img = MatOfPoint2f(*Array(4) { Point(c[2 * it], c[2 * it + 1]) })
                val rvecs = ArrayList<Mat>()
                val tvecs = ArrayList<Mat>()
                Calib3d.solvePnPGeneric(obj, img, k, dist, rvecs, tvecs, false, Calib3d.SOLVEPNP_IPPE_SQUARE, Mat(), Mat(), Mat())
                val list = ArrayList<Pair<V3, V3>>()
                for (j in rvecs.indices) {
                    val r = Mat()
                    Calib3d.Rodrigues(rvecs[j], r)
                    val nrm = V3(r.get(0, 2)[0], r.get(1, 2)[0], r.get(2, 2)[0])
                    val t = V3(tvecs[j].get(0, 0)[0], tvecs[j].get(1, 0)[0], tvecs[j].get(2, 0)[0])
                    list.add(nrm to t)
                }
                if (list.isEmpty()) throw AnalysisException("마커 ${id}번 자세 계산 실패")
                sols[id] = list
            }
            // choose the combination whose centres lie best on one plane
            var best: Triple<Double, V3, List<V3>>? = null
            val ids = (0..3).toList()
            fun rec(i: Int, chosen: List<Pair<V3, V3>>) {
                if (i == ids.size) {
                    var nn = chosen.fold(V3(0.0, 0.0, 0.0)) { a, p -> a + p.first }.unit()
                    val ts = chosen.map { it.second }
                    val ds = ts.map { it dot nn }
                    val mean = ds.average()
                    val sd = sqrt(ds.sumOf { (it - mean) * (it - mean) } / ds.size)
                    if (best == null || sd < best!!.first) best = Triple(sd, nn, ts)
                    return
                }
                for (sol in sols.getValue(ids[i])) rec(i + 1, chosen + sol)
            }
            rec(0, emptyList())
            var (_, nrm, ts) = best!!
            val cen = ids.zip(ts).toMap()
            val near = (cen.getValue(0) + cen.getValue(3)) * 0.5
            val far = (cen.getValue(1) + cen.getValue(2)) * 0.5
            // normal pointing toward the camera (camera at the origin)
            if ((nrm dot near) > 0) nrm = nrm * -1.0
            var ex = far - near
            ex = (ex - nrm * (ex dot nrm)).unit()
            var ey = (nrm cross ex).unit()
            if ((ey dot (cen.getValue(0) - cen.getValue(3))) < 0) ey = ey * -1.0
            val xy = cen.mapValues { (_, c) -> val p = c - near; doubleArrayOf(p dot ex, p dot ey) }
            // optional scale from tape measurements
            var scale = 1.0
            var tapeScale: Double? = null
            val pairs = cfg.tape.pairs()
            if (pairs.isNotEmpty()) {
                val ratios = pairs.map { (a, b, mm) ->
                    val pa = xy.getValue(a); val pb = xy.getValue(b)
                    mm / sqrt((pa[0] - pb[0]) * (pa[0] - pb[0]) + (pa[1] - pb[1]) * (pa[1] - pb[1]))
                }
                scale = median(ratios); tapeScale = scale
            }
            val scaledXY = xy.mapValues { (_, p) -> doubleArrayOf(p[0] * scale, p[1] * scale) }
            return PlaneCalibration(f, f, cx, cy, near, ex, ey, nrm, scaledXY, abs(near dot nrm) * scale, scale, tapeScale)
        }
    }
}
