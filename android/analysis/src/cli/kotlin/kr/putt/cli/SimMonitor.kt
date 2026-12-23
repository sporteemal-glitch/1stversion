package kr.putt.cli

import kr.putt.analysis.Analyzer
import kr.putt.analysis.PreviewMapping
import kr.putt.analysis.PreviewMonitor
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/** Simulates the phone preview monitor: every 12th frame (20 Hz real time) at 960x540. */
fun simulate(video: String) {
    val a = Analyzer()
    val c = a.calibrate { FfmpegFrameSource(video, 0, 480) }
    val src = FfmpegFrameSource(video)
    val fps = src.captureFps
    val small = Mat(); val gray = Mat(); val full = Mat()
    var monitor: PreviewMonitor? = null
    var tNow = 0L
    val l = object : PreviewMonitor.Listener {
        override fun onState(s: PreviewMonitor.State) { println("  %.2fs state -> $s ball=%s".format(tNow / 1000.0, monitor?.ballOverlay()?.let { "(%.0f,%.0f)".format(it[0], it[1]) })) }
        override fun onPutt(startMs: Long, endMs: Long) { println("  PUTT start=%.3fs end=%.3fs".format(startMs / 1000.0, endMs / 1000.0)) }
    }
    var k = 0
    src.use {
        while (true) {
            val f = src.next(k % 12 == 0) ?: break
            k++
            val d = f.data ?: continue
            d.cropBgr(0, 0, src.width, src.height, full)
            Imgproc.resize(full, small, Size(960.0, 540.0), 0.0, 0.0, Imgproc.INTER_AREA)
            if (monitor == null) {
                Imgproc.cvtColor(small, gray, Imgproc.COLOR_BGR2GRAY)
                val m = PreviewMapping.find(c.sampleGray, gray)
                println("mapping score=%.3f".format(m.score))
                monitor = PreviewMonitor(c, m)
                println("search=(%.0f,%.0f) ballD=%.1f px".format(monitor!!.searchPoint()[0], monitor!!.searchPoint()[1], monitor!!.ballDiameter()))
            }
            val ms = (f.index / fps * 1000).toLong()
            tNow = ms
            val before = monitor!!.state
            monitor!!.process(small, ms, l)
            if (System.getenv("SIM_VERBOSE") != null && monitor!!.state == before) {
                val b = monitor!!.ballOverlay(); if (f.index % 48 == 0) println("  t=%.2f %s ball=%s".format(ms / 1000.0, monitor!!.state, b?.let { "(%.0f,%.0f)".format(it[0], it[1]) }))
            }
        }
    }
}
