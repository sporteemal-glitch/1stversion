package kr.putt.mvp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.putt.analysis.Metrics
import kr.putt.analysis.PuttResult
import kr.putt.mvp.Session
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Plain-language reading of a putt. Thresholds are defaults until 홍영학 sets the lesson criteria.
 */
object Judge {
    const val HOLE_RADIUS_MM = 54.0
    /** Distance past the hole judged right: 0 .. PACE_LONG_MM. */
    const val PACE_LONG_MM = 500.0
}

class PuttReading(p: PuttResult, s: Session, val holeMm: Double) {
    val angleDeg = p.startDirectionDeg
    /** + = left of the target line (golfer side for a right-handed golfer). */
    val lateralAtHoleMm = holeMm * tan(Math.toRadians(angleDeg))
    val totalMm: Double? = p.totalDistanceMm
    val pastHoleMm: Double? = totalMm?.let { it - holeMm }
    val entryMps: Double? = Metrics.speedAt(p, holeMm, s.rollDecelRef ?: p.rollDecelMps2)
    val estimated = !p.stoppedInView

    val lineText: String
        get() {
            val cm = abs(lateralAtHoleMm) / 10
            val side = if (lateralAtHoleMm >= 0) "왼쪽" else "오른쪽"
            return if (abs(lateralAtHoleMm) <= Judge.HOLE_RADIUS_MM) "홀 안쪽 라인 (${side} %.0f cm)".format(cm)
            else "홀에서 $side %.0f cm".format(cm)
        }

    val paceText: String
        get() {
            val past = pastHoleMm ?: return "-"
            return when {
                past < 0 -> "짧음 · 홀 %.0f cm 전 정지".format(-past / 10)
                past <= Judge.PACE_LONG_MM -> "적정 · 홀 지나 %.0f cm".format(past / 10)
                else -> "강함 · 홀 지나 %.0f cm".format(past / 10)
            }
        }
}

/** What is spoken after a putt: speed, start direction, line at the hole, pace. */
fun PuttReading.speech(p: PuttResult): String {
    val parts = ArrayList<String>()
    parts.add("속도 %.1f".format(p.launchSpeedMps))
    val a = kotlin.math.abs(angleDeg)
    parts.add(if (a < 0.15) "방향 정면" else (if (angleDeg >= 0) "왼쪽 " else "오른쪽 ") + "%.1f도".format(a))
    val cm = kotlin.math.abs(lateralAtHoleMm) / 10
    parts.add(if (kotlin.math.abs(lateralAtHoleMm) <= Judge.HOLE_RADIUS_MM) "홀 안쪽" else (if (lateralAtHoleMm >= 0) "홀 왼쪽 " else "홀 오른쪽 ") + "%.0f센티".format(cm))
    pastHoleMm?.let { past ->
        parts.add(when {
            past < 0 -> "짧음, %.0f센티 전".format(-past / 10)
            past <= Judge.PACE_LONG_MM -> "적정, %.0f센티 지나".format(past / 10)
            else -> "강함, %.0f센티 지나".format(past / 10)
        })
    }
    return parts.joinToString(". ")
}

/** Two lines: direction and pace, in words. */
@Composable
fun ReadingLines(r: PuttReading, dark: Boolean) {
    val fg = if (dark) Color.White else Color(0xFF14201A)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row {
            Text("방향  ", color = fg.copy(alpha = 0.6f), fontSize = 14.sp)
            Text(r.lineText, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Row {
            Text(if (r.estimated) "세기(추정)  " else "세기  ", color = fg.copy(alpha = 0.6f), fontSize = 14.sp)
            Text(r.paceText, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private const val LATERAL_ZOOM = 4f

/**
 * Top view: target line, hole to scale, measured path (solid), predicted roll (dashed) and stop.
 * Left-right is drawn 4x so a 1-degree miss is visible.
 */
@Composable
fun PuttPicture(p: PuttResult, r: PuttReading, dark: Boolean, modifier: Modifier = Modifier.fillMaxWidth().height(120.dp)) {
    val fg = if (dark) Color.White else Color(0xFF14201A)
    Column {
        Canvas(modifier.background(Color(0xFF2E7D4F), RoundedCornerShape(8.dp))) {
            val pts = p.track
            if (pts.size < 2) return@Canvas
            val flip = if (pts.last().xMm < pts.first().xMm) -1.0 else 1.0
            val x0 = pts.first().xMm; val y0 = pts.first().yMm
            fun along(x: Double) = (x - x0) * flip
            fun lat(y: Double) = (y - y0) * flip
            val total = r.totalMm ?: pts.last().dMm
            val far = maxOf(total, r.holeMm) + 250.0
            val sc = size.width * 0.92f / (far + 150.0).toFloat()
            val mid = size.height / 2
            fun o(a: Double, l: Double) = Offset(size.width * 0.04f + ((a + 100.0) * sc).toFloat(), mid - (l * sc * LATERAL_ZOOM).toFloat())
            clipRect {
                drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, mid), Offset(size.width, mid), 2f)
                var m = 500.0
                while (m < far) { val q = o(m, 0.0); drawLine(Color.White.copy(alpha = 0.45f), Offset(q.x, mid - 6), Offset(q.x, mid + 6), 2f); m += 500.0 }
                // hole (108 mm), lateral drawn with the same zoom
                val h = o(r.holeMm, 0.0)
                drawOval(Color.Black.copy(alpha = 0.75f), topLeft = Offset(h.x - 54f * sc, h.y - 54f * sc * LATERAL_ZOOM), size = androidx.compose.ui.geometry.Size(108f * sc, 108f * sc * LATERAL_ZOOM))
                val path = Path()
                pts.forEachIndexed { i, t -> val q = o(along(t.xMm), lat(t.yMm)); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
                drawPath(path, Color.White, style = Stroke(width = 5f))
                // predicted roll beyond the screen, along the start direction
                val last = pts.last()
                val a = Math.toRadians(r.angleDeg)
                val aL = along(last.xMm); val lL = lat(last.yMm)
                if (total > last.dMm + 10) {
                    val e = o(aL + (total - last.dMm) * kotlin.math.cos(a), lL + (total - last.dMm) * kotlin.math.sin(a))
                    drawLine(Color.White.copy(alpha = 0.85f), o(aL, lL), e, 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                    drawCircle(Color(0xFFFFD54F), 9f, e)
                } else drawCircle(Color(0xFFFFD54F), 9f, o(aL, lL))
                p.skidDistanceMm?.let { sd -> pts.firstOrNull { it.dMm >= sd }?.let { drawCircle(Color(0xFFFF8F00), 7f, o(along(it.xMm), lat(it.yMm))) } }
                drawCircle(Color.White, 9f, o(0.0, 0.0))
            }
        }
        Text("실선: 측정 · 점선: 예상 · 노란 점: 멈춘 위치 · 주황 점: 트루 롤 시작 · 좌우 4배 확대", color = fg.copy(alpha = 0.55f), fontSize = 11.sp)
    }
}

private fun sd(v: List<Double>): Double { if (v.size < 2) return 0.0; val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1)) }

/** Practice summary: where the putts stopped around the hole and how consistent they were. */
@Composable
fun SessionSummary(sessions: List<Session>, holeMm: Double, dark: Boolean) {
    val fg = if (dark) Color.White else Color(0xFF14201A)
    val ps = sessions.map { it to it.putts.first() }
    if (ps.size < 2) return
    val rs = ps.map { (s, p) -> PuttReading(p, s, holeMm) }
    val dirs = ps.map { it.second.startDirectionDeg }
    val speeds = ps.map { it.second.launchSpeedMps }
    val inLine = rs.count { abs(it.lateralAtHoleMm) <= Judge.HOLE_RADIUS_MM }
    val pace = rs.mapNotNull { it.pastHoleMm }
    val good = pace.count { it >= 0 && it <= Judge.PACE_LONG_MM }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("이번 연습 ${ps.size}회 요약", color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text("홀 안쪽 라인 $inLine/${ps.size}회 · 세기 적정 $good/${pace.size}회", color = fg, fontSize = 14.sp)
        Text("출발 방향 평균 %s %.1f° (흩어짐 ±%.1f°)".format(if (dirs.average() >= 0) "좌" else "우", abs(dirs.average()), sd(dirs)), color = fg.copy(alpha = 0.85f), fontSize = 13.sp)
        Text("출발 속도 평균 %.2f m/s (흩어짐 ±%.0f%%)".format(speeds.average(), sd(speeds) / speeds.average() * 100), color = fg.copy(alpha = 0.85f), fontSize = 13.sp)
        // stops around the hole: right = past the hole, up = left of the line (4x)
        Canvas(Modifier.fillMaxWidth().height(110.dp).background(Color(0xFF2E7D4F), RoundedCornerShape(8.dp))) {
            val span = maxOf(1000.0, pace.maxOfOrNull { abs(it) }?.plus(200.0) ?: 1000.0)
            val sc = size.width / 2f / span.toFloat()
            val c = Offset(size.width / 2, size.height / 2)
            clipRect {
                drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, c.y), Offset(size.width, c.y), 2f)
                drawOval(Color.Black.copy(alpha = 0.75f), topLeft = Offset(c.x - 54f * sc, c.y - 54f * sc * LATERAL_ZOOM), size = androidx.compose.ui.geometry.Size(108f * sc, 108f * sc * LATERAL_ZOOM))
                val g = Judge.PACE_LONG_MM.toFloat() * sc
                drawRect(Color.White.copy(alpha = 0.12f), topLeft = Offset(c.x, 0f), size = androidx.compose.ui.geometry.Size(g, size.height))
                rs.forEachIndexed { i, r ->
                    val past = r.pastHoleMm ?: return@forEachIndexed
                    val total = r.totalMm ?: return@forEachIndexed
                    val lateral = total * tan(Math.toRadians(r.angleDeg))
                    val q = Offset(c.x + (past * sc).toFloat(), c.y - (lateral * sc * LATERAL_ZOOM).toFloat())
                    drawCircle(if (i == 0) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.8f), if (i == 0) 8f else 6f, q)
                }
            }
        }
        Text("가운데: 홀 · 밝은 띠: 적정 세기(홀 지나 0~${(Judge.PACE_LONG_MM / 10).toInt()} cm) · 노란 점: 최근 퍼트 · 좌우 4배", color = fg.copy(alpha = 0.55f), fontSize = 11.sp)
    }
}
