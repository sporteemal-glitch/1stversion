package kr.putt.cli

import kr.putt.analysis.AnalysisConfig
import kr.putt.analysis.MatLayout
import kr.putt.analysis.MatPoints
import kr.putt.analysis.PlaneCalibration
import kr.putt.analysis.fromPoints
import nu.pattern.OpenCV
import org.opencv.imgcodecs.Imgcodecs

/** args: image u0 v0 u1 v1 u2 v2 u3 v3 a b c d [e] */
fun main(args: Array<String>) {
    OpenCV.loadLocally()
    val g = Imgcodecs.imread(args[0], Imgcodecs.IMREAD_GRAYSCALE)
    val taps = (0..3).associateWith { doubleArrayOf(args[1 + 2 * it].toDouble(), args[2 + 2 * it].toDouble()) }
    val px = taps.mapValues { (i, t) ->
        val r = MatPoints.refineCircle(g, t[0], t[1])
        println("point $i tap (%.0f, %.0f) -> %s".format(t[0], t[1], r?.let { "(%.1f, %.1f)".format(it[0], it[1]) } ?: "none"))
        r ?: t
    }
    val n = args.drop(9).map { it.toDouble() }
    val lay = MatLayout(n[0], n[1], n[2], n[3], n.getOrNull(4))
    println("layout " + lay.planeXY().toSortedMap().map { "${it.key}=(%.0f,%.0f)".format(it.value[0], it.value[1]) } + " diag mismatch %.1f%%".format(lay.diagonalMismatch * 100))
    for (fr in listOf(0.6, 0.7, 0.78, 0.9, 1.0)) {
        val r = runCatching { PlaneCalibration.fromPoints(px, lay, g.cols(), g.rows(), AnalysisConfig(focalPx = fr * g.cols())) }
        println("focal %.2f w: ".format(fr) + r.fold({ "height %.0f mm".format(it.cameraHeightMm) }, { it.message }))
    }
}
