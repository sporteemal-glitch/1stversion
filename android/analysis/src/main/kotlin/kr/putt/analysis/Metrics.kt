package kr.putt.analysis

import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/** Least-squares helpers and putt metrics. */
object Metrics {

    /** Fit y = c0 + c1 x + c2 x^2; returns (c0, c1, c2). */
    fun quadFit(x: DoubleArray, y: DoubleArray): DoubleArray {
        val s = DoubleArray(5); val r = DoubleArray(3)
        for (i in x.indices) {
            var p = 1.0
            for (k in 0..4) { s[k] += p; if (k <= 2) r[k] += p * y[i]; p *= x[i] }
        }
        val a = arrayOf(doubleArrayOf(s[0], s[1], s[2]), doubleArrayOf(s[1], s[2], s[3]), doubleArrayOf(s[2], s[3], s[4]))
        return solve3(a, r)
    }

    /** Fit y = a + b x; returns (a, b, sse). */
    fun lineFit(x: DoubleArray, y: DoubleArray): DoubleArray {
        val n = x.size.toDouble(); val mx = x.average(); val my = y.average()
        var sxx = 0.0; var sxy = 0.0
        for (i in x.indices) { sxx += (x[i] - mx) * (x[i] - mx); sxy += (x[i] - mx) * (y[i] - my) }
        val b = if (sxx > 0) sxy / sxx else 0.0
        val a = my - b * mx
        var sse = 0.0
        for (i in x.indices) { val e = y[i] - a - b * x[i]; sse += e * e }
        return doubleArrayOf(a, b, sse + 0.0 * n)
    }

    private fun solve3(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
        val m = Array(3) { i -> doubleArrayOf(a[i][0], a[i][1], a[i][2], b[i]) }
        for (c in 0..2) {
            var p = c
            for (r in c + 1..2) if (kotlin.math.abs(m[r][c]) > kotlin.math.abs(m[p][c])) p = r
            val tmp = m[c]; m[c] = m[p]; m[p] = tmp
            for (r in 0..2) if (r != c) {
                val f = m[r][c] / m[c][c]
                for (k in c..3) m[r][k] -= f * m[c][k]
            }
        }
        return DoubleArray(3) { m[it][3] / m[it][it] }
    }

    fun compute(trackPx: List<Pair<Double, DoubleArray>>, cal: PlaneCalibration): PuttResult? {
        if (trackPx.size < 10) return null
        val t = DoubleArray(trackPx.size) { trackPx[it].first }
        val xy = trackPx.map { cal.pixelToPlane(it.second[0], it.second[1]) }
        val x0 = xy[0]
        val d = DoubleArray(xy.size) { hypot(xy[it][0] - x0[0], xy[it][1] - x0[1]) }
        val i0 = d.indexOfFirst { it > 4 }
        if (i0 < 0) return null
        val tImp = t[maxOf(i0 - 1, 0)]
        val seg = d.indices.filter { d[it] > 20 && d[it] < 500 }
        if (seg.size < 8) return null
        // direction: principal axis of the 20..500 mm points
        val mx = seg.map { xy[it][0] }.average(); val my = seg.map { xy[it][1] }.average()
        var sxx = 0.0; var sxy = 0.0; var syy = 0.0
        for (i in seg) { val dx = xy[i][0] - mx; val dy = xy[i][1] - my; sxx += dx * dx; sxy += dx * dy; syy += dy * dy }
        val theta = 0.5 * atan2(2 * sxy, sxx - syy)
        var dirX = kotlin.math.cos(theta); var dirY = kotlin.math.sin(theta)
        if (dirX < 0) { dirX = -dirX; dirY = -dirY }
        val angle = Math.toDegrees(atan2(dirY, dirX))
        // speed and deceleration from d(t)
        val ts = DoubleArray(seg.size) { t[seg[it]] - tImp }
        val ds = DoubleArray(seg.size) { d[seg[it]] }
        val q = quadFit(ts, ds)
        var sse = 0.0
        for (i in ts.indices) { val e = ds[i] - (q[0] + q[1] * ts[i] + q[2] * ts[i] * ts[i]); sse += e * e }
        val rms = sqrt(sse / ts.size)
        // local speed profile v(d) with +-60 mm quadratic windows
        val prof = ArrayList<DoubleArray>() // (d, v)
        for (i in d.indices) {
            if (d[i] < 40 || d[i] > d.last() - 40) continue
            val w = d.indices.filter { kotlin.math.abs(d[it] - d[i]) < 60 }
            if (w.size < 6) continue
            val qq = quadFit(DoubleArray(w.size) { t[w[it]] - t[i] }, DoubleArray(w.size) { d[w[it]] })
            prof.add(doubleArrayOf(d[i], qq[1]))
        }
        // skid -> roll: two straight lines in (d, v^2); breakpoint with the least squared error
        var skid: Double? = null; var vSkid: Double? = null; var aSkid: Double? = null; var aRoll: Double? = null
        if (prof.size >= 12) {
            val pd = DoubleArray(prof.size) { prof[it][0] }
            val pv2 = DoubleArray(prof.size) { prof[it][1] * prof[it][1] }
            var bestSse = Double.MAX_VALUE
            var b = 100.0
            while (b <= minOf(700.0, pd.last() - 100)) {
                val l = pd.indices.filter { pd[it] < b }; val r = pd.indices.filter { pd[it] >= b }
                if (l.size >= 5 && r.size >= 5) {
                    val f1 = lineFit(DoubleArray(l.size) { pd[l[it]] }, DoubleArray(l.size) { pv2[l[it]] })
                    val f2 = lineFit(DoubleArray(r.size) { pd[r[it]] }, DoubleArray(r.size) { pv2[r[it]] })
                    val a1 = -f1[1] / 2; val a2 = -f2[1] / 2
                    if (f1[2] + f2[2] < bestSse && a1 > a2 && a2 > 0) {
                        bestSse = f1[2] + f2[2]; skid = b; aSkid = a1 / 1000; aRoll = a2 / 1000
                        val v2b = f2[0] + f2[1] * b
                        vSkid = if (v2b > 0) sqrt(v2b) / 1000 else null
                    }
                }
                b += 10.0
            }
        }
        val dLast = d.last()
        val vEnd = prof.lastOrNull()?.get(1) ?: 0.0
        val stopped = vEnd < 50.0
        val total = when {
            stopped -> dLast
            aRoll != null && aRoll!! > 0.05 -> dLast + (vEnd * vEnd) / (2 * aRoll!! * 1000)
            else -> null
        }
        val pts = trackPx.indices.map { TrackPoint(t[it] - tImp, xy[it][0], xy[it][1], d[it], trackPx[it].second[0], trackPx[it].second[1]) }
        return PuttResult(
            impactTimeSec = tImp,
            startDirectionDeg = angle,
            launchSpeedMps = q[1] / 1000,
            launchDecelMps2 = -2 * q[2] / 1000,
            skidDistanceMm = skid, speedAtSkidEndMps = vSkid, skidDecelMps2 = aSkid, rollDecelMps2 = aRoll,
            trackedDistanceMm = dLast, stoppedInView = stopped, totalDistanceMm = total,
            fitRmsMm = rms,
            ballPx = cal.ballPxDiameter(x0[0], x0[1]),
            track = pts,
            speedProfile = prof.filterIndexed { k, _ -> k % 3 == 0 }.map { doubleArrayOf(it[0], it[1] / 1000) },
        )
    }

    /**
     * Ball speed (m/s) at distance [dMm] from the start: from the measured speed profile inside the
     * tracked part, beyond it from the roll deceleration (v^2 = v_end^2 - 2 a (d - d_end)).
     * 0 if the ball stops before [dMm]; null if there is not enough data.
     */
    /** Total distance (mm) with roll deceleration [a] (m/s^2) beyond the tracked part. speedProfile is (mm, m/s). */
    fun totalWith(p: PuttResult, a: Double?): Double? {
        if (p.stoppedInView) return p.trackedDistanceMm
        val last = p.speedProfile.lastOrNull() ?: return null
        if (a == null || a <= 0.05) return null
        return last[0] + last[1] * last[1] / (2 * a) * 1000
    }

    /**
     * Ball speed (m/s) at distance [dMm] from the start: from the measured speed profile inside the
     * tracked part, beyond it from the roll deceleration (v^2 = v_end^2 - 2 a (d - d_end)).
     * 0 if the ball stops before [dMm]; null if there is not enough data.
     */
    fun speedAt(p: PuttResult, dMm: Double, aRoll: Double? = p.rollDecelMps2): Double? {
        val prof = p.speedProfile
        if (prof.isEmpty()) return null
        if (dMm <= prof.last()[0]) {
            val i = prof.indexOfFirst { it[0] >= dMm }
            if (i <= 0) return prof.first()[1]
            val a = prof[i - 1]; val b = prof[i]
            return a[1] + (b[1] - a[1]) * (dMm - a[0]) / (b[0] - a[0])
        }
        if (p.stoppedInView) return 0.0
        val a = aRoll?.takeIf { it > 0.05 } ?: return null
        val vEnd = prof.last()[1]
        val v2 = vEnd * vEnd - 2 * a * (dMm - prof.last()[0]) / 1000
        return if (v2 > 0) kotlin.math.sqrt(v2) else 0.0
    }
}
