package kr.putt.cli

import kr.putt.analysis.AnalysisConfig
import kr.putt.analysis.Analyzer
import kr.putt.analysis.MatAuto
import kr.putt.analysis.MatLayout
import kr.putt.analysis.Metrics
import nu.pattern.OpenCV
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Mat-mode analysis of a phone clip, as the app does it.
 * args: video calibSec fromSec lenSec [startU startV] [quadIndex]
 */
fun main(args: Array<String>) {
    OpenCV.loadLocally()
    val video = args[0]
    val calibSec = args[1].toDouble(); val fromSec = args[2].toDouble(); val lenSec = args[3].toDouble()
    val sp = if (args.size >= 6) doubleArrayOf(args[4].toDouble(), args[5].toDouble()) else null
    val qi = args.getOrNull(6)?.toInt() ?: 0
    val probe = FfmpegFrameSource(video, 0, 1)
    val fps = probe.captureFps; probe.close()
    val src = FfmpegFrameSource(video, (calibSec * fps).toInt(), 1)
    val f = src.next(true)!!; val g = Mat(); f.data!!.gray(g); src.close()
    val cfg = AnalysisConfig()
    val lay = MatLayout(350.0, 350.0, 450.0, 450.0, 570.0)
    val qs = MatAuto.quads(g, lay, cfg)
    qs.take(12).forEachIndexed { i, q -> println("quad $i err %.1f h %.0f ".format(q.errPx, q.cal.cameraHeightMm) + (0..3).joinToString(" ") { "$it=(%.0f,%.0f)".format(q.px.getValue(it)[0], q.px.getValue(it)[1]) }) }
    val q = qs[qi]
    System.getenv("POINTS")?.split(";")?.forEach { t ->
        val (u, v) = t.split(",").map { it.toDouble() }
        val r = kr.putt.analysis.MatPoints.refineCircle(g, u, v) ?: doubleArrayOf(u, v)
        val pg = q.cal.pixelToPlane(r[0], r[1], 0.0)
        println("point (%.0f,%.0f) -> (%.1f,%.1f) plane (%.1f, %.1f) mm".format(u, v, r[0], r[1], pg[0], pg[1]))
    }
    System.getenv("BALL")?.let { t ->
        val (u, v) = t.split(",").map { it.toDouble() }
        val pp = q.cal.pixelToPlane(u, v)
        println("ball at (%.0f,%.0f): expected diameter %.1f px".format(u, v, q.cal.ballPxDiameter(pp[0], pp[1])))
    }
    val c = Analyzer.Calibrated(q.cal, emptyMap(), g, g.cols(), g.rows())
    val a = Analyzer(cfg)
    val r = a.analyzeWith(c, { FfmpegFrameSource(video, (fromSec * fps).toInt(), (lenSec * fps).toInt()) }, startPx = sp)
    println("dropped in file: ${FfmpegFrameSource(video, 0, 1).also { it.close() }.droppedFrames}")
    println("frames ${a.lastFrames} putts ${r.putts.size} ${r.message ?: ""}")
    for (p in r.putts) {
        println("impact %.3f s dir %.2f° speed %.3f m/s skid %s mm aRoll %s tracked %.0f mm stopped %s total %s rms %.2f ballPx %.1f pts %d".format(
            p.impactTimeSec, p.startDirectionDeg, p.launchSpeedMps, p.skidDistanceMm, p.rollDecelMps2?.let { "%.3f".format(it) },
            p.trackedDistanceMm, p.stoppedInView, p.totalDistanceMm?.let { "%.0f".format(it) }, p.fitRmsMm, p.ballPx, p.track.size))
        val last = p.track.last()
        println("  last point t=%.3f x=%.0f y=%.0f px=(%.0f,%.0f) at clip time %.3f".format(last.tSec, last.xMm, last.yMm, last.u, last.v, p.impactTimeSec + last.tSec))
        if (System.getenv("PROFILE") != null) {
            println("  profile (mm, m/s): " + p.speedProfile.joinToString(" ") { "%.0f:%.3f".format(it[0], it[1]) })
            println("  track t,d: " + p.track.joinToString(" ") { "%.4f:%.0f".format(it.tSec, it.dMm) })
            println("  trackpx: " + p.track.joinToString(" ") { "%.5f:%.2f:%.2f".format(it.tSec + p.impactTimeSec, it.u, it.v) })
        }
        println("  entry@1.8m %s".format(Metrics.speedAt(p, 1800.0)))
    }
}
