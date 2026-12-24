package kr.putt.analysis

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

class MetricsTest {
    /** Constant roll deceleration a from v0 at 0 mm, profile (mm, m/s) up to 750 mm. */
    private fun putt(v0: Double, a: Double, trackedMm: Double = 750.0): PuttResult {
        val prof = (0..trackedMm.toInt() step 30).map { d -> doubleArrayOf(d.toDouble(), sqrt(v0 * v0 - 2 * a * d / 1000)) }
        val total = v0 * v0 / (2 * a) * 1000
        return PuttResult(0.0, 0.0, v0, a, 0.0, v0, a, a, trackedMm, false, total, 1.0, 50.0, emptyList(), prof)
    }

    @Test fun entrySpeedAndTotal() {
        val p = putt(1.4, 0.35) // stops at 2.8 m
        val vHole = Metrics.speedAt(p, 1800.0)!!
        assertTrue(abs(vHole - sqrt(1.4 * 1.4 - 2 * 0.35 * 1.8)) < 0.005, "entry $vHole")
        assertTrue(abs(Metrics.totalWith(p, 0.35)!! - 2800.0) < 5, "total ${Metrics.totalWith(p, 0.35)}")
        assertTrue(abs(Metrics.speedAt(p, 500.0)!! - sqrt(1.4 * 1.4 - 2 * 0.35 * 0.5)) < 0.005)
        assertTrue(Metrics.speedAt(putt(1.0, 0.35), 1800.0) == 0.0) // stops at 1.43 m
    }
}
