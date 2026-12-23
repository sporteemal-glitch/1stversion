package kr.putt.analysis

import kotlin.math.hypot

/**
 * Two passes over one recording:
 *  1. markers on every [AnalysisConfig.calibSampleEvery]-th frame -> plane calibration;
 *  2. online ball state machine (search rest -> at rest -> tracking) on every frame.
 * Every completed track becomes a putt candidate; tracks shorter than 150 mm are dropped.
 */
class Analyzer(private val cfg: AnalysisConfig = AnalysisConfig()) {

    fun interface Progress { fun update(pass: Int, frame: Int) }

    fun analyze(open: () -> FrameSource, progress: Progress? = null): AnalysisResult {
        // ---- pass 1: calibration
        val acc = MarkerAccumulator()
        var width = 0; var height = 0
        open().use { src ->
            width = src.width; height = src.height
            var i = 0
            while (true) {
                val sample = i % cfg.calibSampleEvery == 0
                i++
                val f = src.next(decodePixels = sample) ?: break
                if (sample) acc.add(f.bgr)
                progress?.update(1, f.index)
            }
        }
        val counts = acc.counts()
        val cal = PlaneCalibration.fromMarkers(acc.medianCorners(), width, height, cfg)

        // ---- pass 2: ball tracking
        val det = BallDetector(cal)
        val xMin = (0..3).minOf { cal.markerXY.getValue(it)[0] }
        val search = cal.planeToPixel(xMin + 100 * cal.scale, 0.0)
        val tracks = ArrayList<List<Pair<Double, DoubleArray>>>() // (time, pixel uv)
        var fps = 240.0
        open().use { src ->
            fps = src.captureFps
            val restMin = (0.08 * fps).toInt().coerceAtLeast(3)
            val restLostMax = (2.0 * fps).toInt()
            var state = 0 // 0 search, 1 rest, 2 track
            var runAnchor: DoubleArray? = null; var runStart = 0
            var rest: DoubleArray? = null; var lastRestFrame = 0; var lastRestT = 0.0
            val recent = ArrayDeque<Triple<Int, Double, DoubleArray>>()
            var track = ArrayList<Pair<Double, DoubleArray>>()
            var pos = doubleArrayOf(0.0, 0.0); var vel = doubleArrayOf(0.0, 0.0); var misses = 0; var lastHitFrame = 0

            fun startTrack(k0: Int, t0: Double, p0: DoubleArray, pts: List<Pair<Double, DoubleArray>>) {
                track = ArrayList(); track.add(t0 to p0); track.addAll(pts)
                pos = pts.last().second
                val prev = if (pts.size >= 2) pts[pts.size - 2].second else p0
                vel = doubleArrayOf(pos[0] - prev[0], pos[1] - prev[1])
                misses = 0; state = 2
            }

            while (true) {
                val f = src.next() ?: break
                val k = f.index
                val t = k / fps
                progress?.update(2, k)
                when (state) {
                    0 -> {
                        val h = det.find(f.bgr, search[0], search[1], 300.0) ?: continue
                        val p = doubleArrayOf(h.u, h.v)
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
                                startTrack(a.first, a.second, a.third, listOf(b.second to b.third, t to p))
                                recent.clear(); runAnchor = null
                                continue
                            }
                        }
                        val anc = runAnchor
                        if (anc != null && hypot(p[0] - anc[0], p[1] - anc[1]) < 2.5) {
                            if (k - runStart >= restMin) {
                                rest = anc; state = 1; lastRestFrame = k; lastRestT = t
                            }
                        } else { runAnchor = p; runStart = k }
                    }
                    1 -> {
                        val r = rest!!
                        val h = det.find(f.bgr, r[0], r[1], 60.0)
                        if (h != null) {
                            val dd = hypot(h.u - r[0], h.v - r[1])
                            if (dd < 3) { lastRestFrame = k; lastRestT = t }
                            else startTrack(lastRestFrame, lastRestT, r, listOf(t to doubleArrayOf(h.u, h.v)))
                        } else if (k - lastRestFrame > restLostMax) {
                            state = 0; runAnchor = null; recent.clear()
                        }
                    }
                    2 -> {
                        val pu = pos[0] + vel[0]; val pv = pos[1] + vel[1]
                        val sp = hypot(vel[0], vel[1])
                        val h = if (pu < 0 || pv < 0 || pu >= f.bgr.cols() || pv >= f.bgr.rows()) null
                        else det.find(f.bgr, pu, pv, 35 + sp)
                        if (h != null) {
                            val np = doubleArrayOf(h.u, h.v)
                            vel = doubleArrayOf(np[0] - pos[0], np[1] - pos[1]); pos = np
                            track.add(t to np); misses = 0; lastHitFrame = k
                            // ball came to rest (or never really moved): back to the rest state, drop this track
                            val still = (0.1 * fps).toInt()
                            if (track.size > still) {
                                val recentPts = track.subList(track.size - still, track.size)
                                if (recentPts.all { hypot(it.second[0] - np[0], it.second[1] - np[1]) < 3 }) {
                                    val moved = hypot(np[0] - track[0].second[0], np[1] - track[0].second[1])
                                    if (moved > 40) tracks.add(ArrayList(track))
                                    rest = np; lastRestFrame = k; lastRestT = t; state = 1
                                    continue
                                }
                            }
                        } else misses++
                        if (misses >= 15 || pu < -20 || pv < -20 || pu > f.bgr.cols() + 20 || pv > f.bgr.rows() + 20) {
                            tracks.add(track); state = 0; runAnchor = null; recent.clear()
                        }
                    }
                }
            }
            if (state == 2) tracks.add(track)
        }

        val putts = tracks.mapNotNull { Metrics.compute(it, cal) }
            .filter { it.trackedDistanceMm >= 150 }
        val msg = if (putts.isEmpty()) "퍼트를 찾지 못했습니다 (볼이 화면에 하나만 보이는지, 마커 4개가 모두 보이는지 확인)" else null
        return AnalysisResult(putts, counts, cal.cameraHeightMm, cal.scaleFromTape, msg)
    }
}
