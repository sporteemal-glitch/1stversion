package kr.putt.cli

import kr.putt.analysis.AnalysisConfig
import kr.putt.analysis.Analyzer
import kr.putt.analysis.Frame
import kr.putt.analysis.FrameData
import kr.putt.analysis.FrameSource
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kr.putt.analysis.TapeDistances
import org.opencv.core.CvType
import org.opencv.core.Mat
import java.io.DataInputStream
import java.io.File

/** Desktop frame source: ffmpeg decodes to raw BGR on a pipe. */
class FfmpegFrameSource(path: String, private val startFrame: Int = 0, maxFrames: Int? = null) : FrameSource {
    override val width: Int
    override val height: Int
    override val captureFps: Double
    override val frameCount: Int? = null
    var converted = 0
        private set
    private val proc: Process
    private val inp: DataInputStream
    private val buf: ByteArray
    private val mat: Mat
    private var idx = startFrame
    private val pts: List<Double>
    private val dt: Double
    private var pi = 0
    var droppedFrames = 0
        private set

    init {
        val probe = ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
            "stream=width,height,r_frame_rate:format_tags=com.android.capture.fps", "-of", "default=nw=1", path)
            .redirectErrorStream(true).start().inputStream.bufferedReader().readLines()
        fun tag(k: String) = probe.firstOrNull { it.startsWith("$k=") || it.startsWith("TAG:$k=") }?.substringAfter("=")
        width = tag("width")!!.toInt(); height = tag("height")!!.toInt()
        val cap = tag("com.android.capture.fps")?.toDoubleOrNull()
        val rf = tag("r_frame_rate")!!.split("/").let { it[0].toDouble() / it[1].toDouble() }
        captureFps = cap ?: rf
        // real frame timestamps (no duplication of dropped frames), as the app decoder sees them
        pts = ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time", "-of", "csv=p=0", path)
            .redirectErrorStream(true).start().inputStream.bufferedReader().readLines().mapNotNull { it.trim().trimEnd(',').toDoubleOrNull() }.sorted()
        val steps = (1 until pts.size).map { pts[it] - pts[it - 1] }.filter { it > 0 }.sorted()
        dt = steps.getOrNull(steps.size / 2) ?: (1 / rf)
        val ssSec = startFrame / rf
        val first = pts.firstOrNull() ?: 0.0
        pi = pts.indexOfFirst { it - first >= ssSec - dt / 2 }.coerceAtLeast(0)
        droppedFrames = if (pts.size > 1) maxOf(0, Math.round((pts.last() - first) / dt).toInt() + 1 - pts.size) else 0
        val ss = if (startFrame > 0) listOf("-ss", "%.4f".format(first + ssSec)) else emptyList()
        val lim = if (maxFrames != null) listOf("-frames:v", "$maxFrames") else emptyList()
        proc = ProcessBuilder(listOf("ffmpeg", "-v", "error") + ss + listOf("-i", path) + lim + listOf("-fps_mode", "passthrough", "-f", "rawvideo", "-pix_fmt", "bgr24", "-"))
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        inp = DataInputStream(proc.inputStream.buffered(1 shl 22))
        buf = ByteArray(width * height * 3)
        mat = Mat(height, width, CvType.CV_8UC3)
    }

    private val data = object : FrameData {
        override fun gray(out: Mat) { converted++; Imgproc.cvtColor(mat, out, Imgproc.COLOR_BGR2GRAY) }
        override fun cropBgr(x: Int, y: Int, w: Int, h: Int, out: Mat) { converted++; mat.submat(Rect(x, y, w, h)).copyTo(out) }
    }

    override fun next(decodePixels: Boolean): Frame? {
        try { inp.readFully(buf) } catch (e: java.io.EOFException) { return null }
        if (decodePixels) mat.put(0, 0, buf)
        idx = if (pi < pts.size) Math.round((pts[pi] - pts[0]) / dt).toInt() else idx + 1
        pi++
        val f = Frame(idx, idx / captureFps, if (decodePixels) data else null); return f
    }

    override fun close() { proc.destroy() }
}

private var last: FfmpegFrameSource? = null

fun main(args: Array<String>) {
    nu.pattern.OpenCV.loadLocally()
    val video = args[0]
    if (args.size >= 2 && args[1] == "--monitor") { simulate(video); return }
    if (args.size >= 3 && args[1] == "--window") {
        // calibrate on the first 2 s, then track from the given frame only
        val a = Analyzer()
        val t0 = System.currentTimeMillis()
        val c = a.calibrate { FfmpegFrameSource(video, 0, 480) }
        val t1 = System.currentTimeMillis()
        val r = a.analyzeWith(c, { FfmpegFrameSource(video, args[2].toInt(), args.getOrNull(3)?.toInt()) })
        val t2 = System.currentTimeMillis()
        println("window: calib=${t1 - t0}ms track=${t2 - t1}ms markers=${c.counts} msg=${r.message}")
        r.putts.forEach { p -> println("putt: impact=%.3fs dir=%.2f speed=%.3f skid=%s tracked=%.0f".format(p.impactTimeSec, p.startDirectionDeg, p.launchSpeedMps, p.skidDistanceMm, p.trackedDistanceMm)) }
        return
    }
    val tape = args.drop(1).map { it.toDouble() }
    val cfg = AnalysisConfig(tape = if (tape.size == 5) TapeDistances(tape[0], tape[1], tape[2], tape[3], tape[4]) else TapeDistances())
    val t0 = System.currentTimeMillis()
    var passes = 0; var used = 0; var frames = 0
    val res = Analyzer(cfg).analyze({ passes++; FfmpegFrameSource(video).also { src -> Runtime.getRuntime().addShutdownHook(Thread {}) ; last = src } }) { _, f -> frames = f }
    used = last?.converted ?: 0
    println("file=${File(video).name} markers=${res.markersFound} camH=${"%.0f".format(res.cameraHeightMm)} time=${System.currentTimeMillis() - t0}ms passes=$passes frames=${frames + 1} lastPassConversions=$used msg=${res.message}")
    for ((i, p) in res.putts.withIndex()) {
        println("putt $i: impact=%.3fs dir=%.2f° speed=%.3f m/s decel=%.2f skid=%s mm vSkid=%s aSkid=%s aRoll=%s tracked=%.0f stopped=%s total=%s rms=%.2f ballPx=%.1f".format(
            p.impactTimeSec, p.startDirectionDeg, p.launchSpeedMps, p.launchDecelMps2,
            p.skidDistanceMm?.let { "%.0f".format(it) }, p.speedAtSkidEndMps?.let { "%.2f".format(it) },
            p.skidDecelMps2?.let { "%.2f".format(it) }, p.rollDecelMps2?.let { "%.2f".format(it) },
            p.trackedDistanceMm, p.stoppedInView, p.totalDistanceMm?.let { "%.0f".format(it) }, p.fitRmsMm, p.ballPx))
        if (System.getenv("PROF_DUMP") != null) p.speedProfile.forEach { println("  d=%.0f v=%.3f".format(it[0], it[1])) }
        if (System.getenv("TRACK_DUMP") != null) p.track.filterIndexed { j, _ -> j % 10 == 0 }.forEach {
            println("  t=%.3f d=%.0f x=%.0f y=%.0f px=(%.0f,%.0f)".format(it.tSec, it.dMm, it.xMm, it.yMm, it.u, it.v)) }
    }
}
