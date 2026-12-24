package kr.putt.analysis

import org.opencv.core.Mat
import kotlin.math.hypot

/**
 * One pass over the recording when possible:
 *  - markers on every [AnalysisConfig.calibSampleEvery]-th frame until each marker has been seen
 *    [AnalysisConfig.calibEnoughDetections] times, then the plane is calibrated;
 *  - from then on, an online ball tracker (search rest -> at rest -> tracking).
 * A second pass is made only if the markers never reached that count (calibrate from
 * everything seen) or no putt was found after a late calibration.
 * Only the grey image (markers) and small colour crops around the ball are converted.
 */
class Analyzer(private val cfg: AnalysisConfig = AnalysisConfig()) {

    fun interface Progress { fun update(pass: Int, frame: Int) }

    /** Result of a calibration-only pass; [sampleGray] is one full-resolution grey frame. */
    class Calibrated(val cal: PlaneCalibration, val counts: Map<Int, Int>, val sampleGray: Mat, val width: Int, val height: Int)

    /**
     * Calibration from a short clip with the markers in view. Stops as soon as every marker has
     * [AnalysisConfig.calibEnoughDetections] detections; otherwise uses all it saw.
     * Throws [AnalysisException] naming the missing markers.
     */
    fun calibrate(open: () -> FrameSource): Calibrated {
        val acc = MarkerAccumulator()
        val gray = Mat()
        val sample = Mat()
        var width = 0; var height = 0
        open().use { src ->
            width = src.width; height = src.height
            var i = 0
            while (true) {
                val need = i % cfg.calibSampleEvery == 0
                i++
                val f = src.next(decodePixels = need) ?: break
                val data = f.data ?: continue
                data.gray(gray); acc.add(gray); gray.copyTo(sample)
                if (acc.hasAll(cfg.calibEnoughDetections)) break
            }
        }
        val counts = acc.counts()
        val missing = (0..3).filter { (counts[it] ?: 0) == 0 }
        if (missing.isNotEmpty()) throw AnalysisException("마커 ${missing.joinToString(", ") { "${it}번" }}이 화면에서 인식되지 않습니다")
        return Calibrated(PlaneCalibration.fromMarkers(acc.medianCorners(), width, height, cfg), counts, sample, width, height)
    }

    /** One grey frame (the [at]-th decoded) of a clip, with the clip size. For mat-point calibration. */
    fun sampleFrame(open: () -> FrameSource, at: Int = 30): Triple<Mat, Int, Int> {
        val g = Mat()
        open().use { src ->
            var i = 0
            while (true) {
                val f = src.next(decodePixels = true) ?: break
                f.data?.let { it.gray(g) }
                if (i++ >= at && !g.empty()) break
            }
            if (g.empty()) throw AnalysisException("보정 영상에서 화면을 읽지 못했습니다")
            return Triple(g, src.width, src.height)
        }
    }

    /** Ball tracking only, with a known calibration (camera and markers have not moved). */
    /** Frames read by the last analyzeWith call (for timing reports). */
    var lastFrames = 0
        private set

    /**
     * [skipSec]: frames before this (from the source's first frame) are decoded but not examined;
     * [maxSec]: stop reading after this much video from the source's first frame.
     */
    fun analyzeWith(c: Calibrated, open: () -> FrameSource, stopAfterFirstPutt: Boolean = true, startPx: DoubleArray? = null,
                    skipSec: Double = 0.0, maxSec: Double = Double.MAX_VALUE): AnalysisResult {
        val tr = open().use { src ->
            val tr = BallTracker(c.cal, src.captureFps, src.width, src.height, startPx)
            val skip = (skipSec * src.captureFps).toInt(); val maxN = (maxSec * src.captureFps).toLong().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            var i = 0
            while (i < maxN) {
                val f = src.next(decodePixels = i >= skip && tr.wantsFrame(i)) ?: break
                i++
                if (i <= skip) continue
                f.data?.let { tr.feed(f.index, it) }
                if (stopAfterFirstPutt && tr.hasCompletedPutt(c.cal)) break
            }
            lastFrames = i
            tr
        }
        val putts = tr.finish().mapNotNull { Metrics.compute(it, c.cal) }.filter { it.trackedDistanceMm >= 150 }
        return AnalysisResult(putts, c.counts, c.cal.cameraHeightMm, c.cal.scaleFromTape, if (putts.isEmpty()) "퍼트를 찾지 못했습니다" else null)
    }

    fun analyze(open: () -> FrameSource, progress: Progress? = null): AnalysisResult {
        val acc = MarkerAccumulator()
        val gray = Mat()
        var cal: PlaneCalibration? = null
        var calFrame = 0
        var tracker: BallTracker? = null
        var width = 0; var height = 0

        open().use { src ->
            width = src.width; height = src.height
            var i = 0
            while (true) {
                val t = tracker
                val need = if (t != null) t.wantsFrame(i) else i % cfg.calibSampleEvery == 0
                val f = src.next(decodePixels = need) ?: break
                i++
                progress?.update(1, f.index)
                val data = f.data ?: continue
                if (t != null) { t.feed(f.index, data); continue }
                data.gray(gray); acc.add(gray)
                if (acc.hasAll(cfg.calibEnoughDetections)) {
                    cal = PlaneCalibration.fromMarkers(acc.medianCorners(), width, height, cfg)
                    calFrame = f.index
                    tracker = BallTracker(cal!!, src.captureFps, width, height)
                }
            }
        }
        fun puttsOf(c: PlaneCalibration, tr: List<List<Pair<Double, DoubleArray>>>) =
            tr.mapNotNull { Metrics.compute(it, c) }.filter { it.trackedDistanceMm >= 150 }
        var putts = cal?.let { puttsOf(it, tracker!!.finish()) }.orEmpty()
        // second pass: markers never reached the count, or calibration came after the putt
        if (cal == null || (putts.isEmpty() && calFrame > 0)) {
            if (cal == null) cal = PlaneCalibration.fromMarkers(acc.medianCorners(), width, height, cfg)
            val tr2 = open().use { src ->
                val tr = BallTracker(cal!!, src.captureFps, width, height)
                var i = 0
                while (true) {
                    val f = src.next(decodePixels = tr.wantsFrame(i)) ?: break
                    i++
                    progress?.update(2, f.index)
                    f.data?.let { tr.feed(f.index, it) }
                }
                tr
            }
            putts = puttsOf(cal!!, tr2.finish())
        }
        val c = cal!!
        val msg = if (putts.isEmpty()) "퍼트를 찾지 못했습니다 (볼이 화면에 하나만 보이는지, 마커 4개가 모두 보이는지 확인)" else null
        return AnalysisResult(putts, acc.counts(), c.cameraHeightMm, c.scaleFromTape, msg)
    }
}

/**
 * Online ball state machine. While searching for a resting ball only every 2nd frame is
 * looked at; at rest and while tracking every frame.
 */
class BallTracker(private val cal: PlaneCalibration, private val fps: Double, private val w: Int, private val h: Int, startPx: DoubleArray? = null) {
    private val det = BallDetector(cal)
    private val searchR = if (startPx != null) 200.0 else 300.0
    private val search: DoubleArray = startPx ?: run {
        val xMin = (0..3).minOf { cal.markerXY.getValue(it)[0] }
        cal.planeToPixel(xMin + 100 * cal.scale, 0.0)
    }
    private val restMin = (0.08 * fps).toInt().coerceAtLeast(3)
    private val restLostMax = (2.0 * fps).toInt()
    private val tracks = ArrayList<List<Pair<Double, DoubleArray>>>()
    private var state = 0 // 0 search, 1 rest, 2 track
    private var runAnchor: DoubleArray? = null; private var runStart = 0
    private var rest: DoubleArray? = null; private var lastRestFrame = 0; private var lastRestT = 0.0
    private val recent = ArrayDeque<Triple<Int, Double, DoubleArray>>()
    private var track = ArrayList<Pair<Double, DoubleArray>>()
    private var pos = doubleArrayOf(0.0, 0.0); private var vel = doubleArrayOf(0.0, 0.0); private var misses = 0

    fun wantsFrame(k: Int): Boolean = state != 0 || k % 2 == 0

    private fun startTrack(t0: Double, p0: DoubleArray, pts: List<Pair<Double, DoubleArray>>) {
        track = ArrayList(); track.add(t0 to p0); track.addAll(pts)
        pos = pts.last().second
        val prev = if (pts.size >= 2) pts[pts.size - 2].second else p0
        vel = doubleArrayOf(pos[0] - prev[0], pos[1] - prev[1])
        misses = 0; state = 2
    }

    private fun toSearch() { state = 0; runAnchor = null; recent.clear() }

    fun feed(k: Int, f: FrameData) {
        val t = k / fps
        when (state) {
            0 -> {
                val hit = det.find(f, w, h, search[0], search[1], searchR) ?: return
                val p = doubleArrayOf(hit.u, hit.v)
                // fallback: ball already moving (putter touching it at address)
                recent.addLast(Triple(k, t, p))
                while (recent.isNotEmpty() && k - recent.first().first > 12) recent.removeFirst()
                if (recent.size >= 3) {
                    val a = recent[recent.size - 3]; val b = recent[recent.size - 2]
                    val dab = hypot(b.third[0] - a.third[0], b.third[1] - a.third[1])
                    val dbc = hypot(p[0] - b.third[0], p[1] - b.third[1])
                    val dac = hypot(p[0] - a.third[0], p[1] - a.third[1])
                    val consecutive = (k - a.first) <= 4
                    if (consecutive && dac > 10 && dab > 2 && dbc > 2 && dac > dab && dab < 60 && dbc < 60) {
                        startTrack(a.second, a.third, listOf(b.second to b.third, t to p))
                        recent.clear(); runAnchor = null
                        return
                    }
                }
                val anc = runAnchor
                if (anc != null && hypot(p[0] - anc[0], p[1] - anc[1]) < 2.5) {
                    if (k - runStart >= restMin) { rest = anc; state = 1; lastRestFrame = k; lastRestT = t }
                } else { runAnchor = p; runStart = k }
            }
            1 -> {
                val r = rest!!
                val hit = det.find(f, w, h, r[0], r[1], 60.0)
                if (hit != null) {
                    val dd = hypot(hit.u - r[0], hit.v - r[1])
                    if (dd < 3) { lastRestFrame = k; lastRestT = t }
                    else startTrack(lastRestT, r, listOf(t to doubleArrayOf(hit.u, hit.v)))
                } else if (k - lastRestFrame > restLostMax) toSearch()
            }
            2 -> {
                val pu = pos[0] + vel[0]; val pv = pos[1] + vel[1]
                val sp = hypot(vel[0], vel[1])
                val hit = if (pu < 0 || pv < 0 || pu >= w || pv >= h) null else det.find(f, w, h, pu, pv, 35 + sp)
                if (hit != null) {
                    val np = doubleArrayOf(hit.u, hit.v)
                    vel = doubleArrayOf(np[0] - pos[0], np[1] - pos[1]); pos = np
                    track.add(t to np); misses = 0
                    // ball came to rest (or never really moved): back to the rest state
                    val still = (0.1 * fps).toInt()
                    if (track.size > still) {
                        val recentPts = track.subList(track.size - still, track.size)
                        if (recentPts.all { hypot(it.second[0] - np[0], it.second[1] - np[1]) < 3 }) {
                            val moved = hypot(np[0] - track[0].second[0], np[1] - track[0].second[1])
                            if (moved > 40) tracks.add(ArrayList(track))
                            rest = np; lastRestFrame = k; lastRestT = t; state = 1
                            return
                        }
                    }
                } else misses++
                if (misses >= 15 || pu < -20 || pv < -20 || pu > w + 20 || pv > h + 20) {
                    tracks.add(track); toSearch()
                }
            }
        }
    }

    /** A finished track that already qualifies as a putt (>= 150 mm). */
    fun hasCompletedPutt(c: PlaneCalibration): Boolean = tracks.any { tr ->
        tr.size >= 10 && run {
            val a = c.pixelToPlane(tr.first().second[0], tr.first().second[1])
            val b = c.pixelToPlane(tr.last().second[0], tr.last().second[1])
            hypot(a[0] - b[0], a[1] - b[1]) >= 150
        }
    }

    fun finish(): List<List<Pair<Double, DoubleArray>>> {
        if (state == 2) { tracks.add(track); state = 0 }
        return tracks
    }
}
