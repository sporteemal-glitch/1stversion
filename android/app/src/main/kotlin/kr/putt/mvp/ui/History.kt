package kr.putt.mvp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.putt.mvp.Run
import kr.putt.mvp.Settings
import kr.putt.mvp.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/** Numbers of one practice run. */
class RunStats(run: Run, holeMm: Double) {
    val n = run.sessions.size
    private val rs = run.sessions.map { PuttReading(it.putts.first(), it, holeMm) }
    val onLine = rs.count { abs(it.lateralAtHoleMm) <= Judge.HOLE_RADIUS_MM }
    private val pace = rs.mapNotNull { it.pastHoleMm }
    val paced = pace.size
    val paceGood = pace.count { it >= 0 && it <= Judge.PACE_LONG_MM }
    private val dirs = run.sessions.map { it.putts.first().startDirectionDeg }
    private val speeds = run.sessions.map { it.putts.first().launchSpeedMps }
    val dirMean = dirs.average()
    val dirSd = sd(dirs)
    val speedMean = speeds.average()
    val speedCvPct = if (speeds.size > 1) sd(speeds) / speeds.average() * 100 else 0.0

    private fun sd(v: List<Double>): Double { if (v.size < 2) return 0.0; val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1)) }
}

@Composable
fun HistoryScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val runs = remember { Run.group(Store.list(ctx)) }
    val hole = remember { Settings.holeMm(ctx) }
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    val fmt = remember { SimpleDateFormat("MM/dd HH:mm", Locale.KOREA) }
    val sel = runs.firstOrNull { it.key == open }
    if (sel != null) {
        BackHandler { open = null }
        RunScreen(sel, hole, fmt.format(Date(sel.startMs)), onOpen) { open = null }
        return
    }
    Page("연습 기록", onBack = onBack) {
        if (runs.isEmpty()) { Text("아직 기록이 없습니다", color = Muted); return@Page }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Progress(runs, hole) }
            items(runs) { r ->
                val st = RunStats(r, hole)
                Card(Modifier.fillMaxWidth().clickable { open = r.key }) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(fmt.format(Date(r.startMs)), color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("퍼트 ${st.n}회", color = Muted, fontSize = 15.sp)
                        }
                        Text("홀 안쪽 라인 ${st.onLine}/${st.n} · 세기 적정 ${st.paceGood}/${st.paced}", color = Ink, fontSize = 15.sp)
                        Text("방향 %s %.1f° (흩어짐 ±%.1f°) · 속도 %.2f m/s (흩어짐 ±%.0f%%)".format(
                            if (st.dirMean >= 0) "좌" else "우", abs(st.dirMean), st.dirSd, st.speedMean, st.speedCvPct), color = Muted, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

/**
 * Change over runs (3 putts or more): spread of the start direction and of the start speed.
 * Lower is more consistent.
 */
@Composable
private fun Progress(runs: List<Run>, hole: Double) {
    val pts = runs.filter { it.sessions.size >= 3 }.sortedBy { it.startMs }.map { RunStats(it, hole) }
    if (pts.size < 2) {
        Text("연습을 2회 이상(회당 퍼트 3회 이상) 하면 일관성 변화가 그래프로 표시됩니다.", color = Muted, fontSize = 14.sp)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("일관성 변화 (낮을수록 일정함)", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Trend("출발 방향 흩어짐 (±°)", pts.map { it.dirSd }, "%.1f°", Color(0xFF1F7A4D))
        Trend("출발 속도 흩어짐 (±%)", pts.map { it.speedCvPct }, "%.0f%%", Color(0xFF1565C0))
        Trend("홀 안쪽 라인 비율 (%) · 높을수록 좋음", pts.map { it.onLine * 100.0 / it.n }, "%.0f%%", Color(0xFFEF6C00))
    }
}

@Composable
private fun Trend(label: String, v: List<Double>, f: String, color: Color) {
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = Muted, fontSize = 13.sp)
            Text("처음 ${f.format(v.first())} → 최근 ${f.format(v.last())}", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Canvas(Modifier.fillMaxWidth().height(60.dp).background(Color(0xFFF0F2EF), RoundedCornerShape(6.dp))) {
            val hi = (v.maxOrNull() ?: 1.0).coerceAtLeast(1e-6) * 1.15
            fun o(i: Int) = Offset(12f + i * (size.width - 24f) / (v.size - 1).coerceAtLeast(1), size.height - 6f - (v[i] / hi * (size.height - 12f)).toFloat())
            val path = Path()
            v.indices.forEach { i -> val q = o(i); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
            drawPath(path, color, style = Stroke(width = 4f))
            v.indices.forEach { i -> drawCircle(color, 6f, o(i)) }
        }
    }
}

@Composable
private fun RunScreen(run: Run, hole: Double, title: String, onOpen: (String) -> Unit, onBack: () -> Unit) {
    Page("$title 연습", onBack = onBack) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SessionSummary(run.sessions, hole, dark = false) }
            items(run.sessions) { s ->
                val p = s.putts.first()
                val rd = PuttReading(p, s, hole)
                Card(Modifier.fillMaxWidth().clickable { onOpen(s.id) }) {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("%.2f m/s".format(p.launchSpeedMps), color = Ink, fontSize = 15.sp, modifier = Modifier.width(80.dp))
                        Text(rd.lineText, color = Ink, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(rd.paceText, color = Muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
