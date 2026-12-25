package kr.putt.mvp.ui

import android.graphics.SurfaceTexture
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import kr.putt.mvp.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import android.content.res.Configuration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kr.putt.analysis.Analyzer
import kr.putt.analysis.PuttResult
import kr.putt.mvp.HighSpeedModes
import kr.putt.mvp.HighSpeedRecorder
import kr.putt.mvp.PreviewRotation
import kr.putt.mvp.applyPreviewTransform
import kr.putt.mvp.displayRotationDegrees
import kr.putt.mvp.MediaCodecFrameSource
import kr.putt.mvp.Session
import kr.putt.mvp.Settings
import kr.putt.mvp.Store
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF14201A)
private val Muted = Color(0xFF5E6B63)
private val Ground = Color(0xFFF4F6F3)
private val Accent = Color(0xFF1F7A4D)

@Composable
private fun Page(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Ground).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Text("‹ 뒤로", color = Accent, fontSize = 18.sp, modifier = Modifier.clickable { onBack() }.padding(end = 16.dp))
            }
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        }
        Spacer(Modifier.height(16.dp))
        content()
    }
}

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(onCamera: () -> Unit, onManual: () -> Unit, onImport: (Uri) -> Unit, onHistory: () -> Unit, onSettings: () -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { it?.let(onImport) }
    val ctx = LocalContext.current
    val mode = remember { runCatching { HighSpeedModes.best(ctx) }.getOrNull() }
    Page("퍼팅 분석 · 버전 ${kr.putt.mvp.TestLog.version(ctx)}") {
      Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            if (mode != null) "이 폰의 고속 촬영: ${mode.size.width}×${mode.size.height} ${mode.fps}fps"
            else "이 폰은 앱 내 고속 촬영을 지원하지 않습니다. 카메라 앱 슬로우 모션 영상을 불러오세요.",
            color = Muted, fontSize = 15.sp,
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onCamera, enabled = mode != null, modifier = Modifier.height(64.dp).weight(1f)) {
                Text("연습 시작 (자동 촬영·분석)", fontSize = 18.sp)
            }
            OutlinedButton(onClick = { pick.launch("video/*") }, modifier = Modifier.height(64.dp).weight(1f)) {
                Text("슬로우 모션 영상 불러오기", fontSize = 16.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onManual, enabled = mode != null, modifier = Modifier.weight(1f)) { Text("수동 녹화") }
            OutlinedButton(onClick = onHistory, modifier = Modifier.weight(1f)) { Text("기록") }
            OutlinedButton(onClick = onSettings, modifier = Modifier.weight(1f)) { Text("설정 (마커·줄자 거리)") }
        }
        Spacer(Modifier.height(12.dp))
        var logInfo by remember { mutableStateOf(kr.putt.mvp.TestLog.summary(ctx)) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { runCatching { kr.putt.mvp.TestLog.export(ctx) } }, enabled = logInfo.first > 0, modifier = Modifier.weight(1f)) {
                Text("테스트 데이터 보내기 (영상 ${logInfo.second}개 · ${"%.0f".format(logInfo.first / 1e6)} MB)")
            }
            OutlinedButton(onClick = { kr.putt.mvp.TestLog.clear(ctx); logInfo = kr.putt.mvp.TestLog.summary(ctx) }, enabled = logInfo.first > 0) { Text("비우기") }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "설치: 매트 원 4개(설정의 기준점 방식) 또는 마커 4장을 아래 그림처럼 0~3번 순서로 두고, 삼각대는 골퍼 맞은편(라인에서 약 80 cm, 렌즈 높이 약 90 cm)에 폰을 가로로 겁니다. " +
                "연습 시작 → 마커 4장과 볼이 보이면 [준비 완료] → 이후에는 폰을 만지지 않고 퍼트하면 결과가 자동으로 표시됩니다.",
            color = Muted, fontSize = 14.sp,
        )
        Spacer(Modifier.height(8.dp))
        Image(
            painter = painterResource(R.drawable.layout_guide), contentDescription = "마커·삼각대 배치",
            modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp)),
            contentScale = ContentScale.FillWidth,
        )
      }
    }
}

// ---------------------------------------------------------------- camera

@Composable
fun CameraScreen(onRecorded: (File) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val mode = remember { HighSpeedModes.best(ctx) }
    var error by remember { mutableStateOf<String?>(null) }
    var recording by remember { mutableStateOf(false) }
    var aeLock by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    val recorder = remember {
        mode?.let { m -> runCatching { HighSpeedRecorder(ctx, m, Store.videoDir(ctx)) { error = it } }.onFailure { error = it.message }.getOrNull() }
    }
    DisposableEffect(Unit) { onDispose { recorder?.close() } }
    val so = remember { recorder?.sensorOrientation() ?: 90 }
    var tvRef by remember { mutableStateOf<TextureView?>(null) }
    fun fix(tv: TextureView) { tvRef = tv; mode?.let { m -> tv.post { applyPreviewTransform(tv, m.size.width, m.size.height, so, (displayRotationDegrees(ctx) + PreviewRotation.get(ctx)) % 360) } } }
    LaunchedEffect(recording) {
        seconds = 0
        while (recording) { delay(1000); seconds++ }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (recorder != null) {
            AndroidView(
                factory = { c ->
                    TextureView(c).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                fix(this@apply)
                                runCatching { recorder.open(st) }.onFailure { error = it.message }
                            }
                            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fix(this@apply)
                            override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxSize().aspectRatio(
                    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT) mode!!.size.height.toFloat() / mode.size.width
                    else mode!!.size.width.toFloat() / mode.size.height,
                    matchHeightConstraintsFirst = LocalConfiguration.current.orientation != Configuration.ORIENTATION_PORTRAIT,
                ).align(Alignment.Center),
            )
        }
        Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
            Text("‹ 뒤로", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable(enabled = !recording) { onBack() })
            Text(mode?.toString() ?: "고속 촬영 미지원", color = Color.White, fontSize = 13.sp)
            if (recording) Text("● 녹화 중 ${seconds}초", color = Color(0xFFFF5252), fontSize = 18.sp, fontWeight = FontWeight.Bold)
            error?.let { Text(it, color = Color(0xFFFFC107), fontSize = 14.sp) }
        }
        Column(Modifier.align(Alignment.CenterEnd).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            OutlinedButton(onClick = { PreviewRotation.next(ctx); tvRef?.let { fix(it) } }, enabled = !recording) {
                Text("화면 회전", color = Color.White)
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = { aeLock = !aeLock; recorder?.setAeLock(aeLock) }) {
                Text(if (aeLock) "노출 고정됨" else "노출 고정", color = Color.White)
            }
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.size(84.dp).background(if (recording) Color(0xFFFF5252) else Color.White, CircleShape)
                    .clickable(enabled = recorder != null) {
                        if (!recording) {
                            runCatching { recorder!!.start(); recording = true }.onFailure { error = "녹화 시작 실패: ${it.message}" }
                        } else {
                            recording = false
                            val f = recorder!!.stop()
                            if (f != null) onRecorded(f) else error = "녹화 파일 저장 실패"
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Text(if (recording) "정지" else "녹화", color = if (recording) Color.White else Ink, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(12.dp))
            Text("퍼트 1회마다\n녹화→정지", color = Color.White, fontSize = 12.sp)
        }
    }
}

// ---------------------------------------------------------------- analyzing

@Composable
fun AnalyzingScreen(uri: Uri, label: String, onDone: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var pass by remember { mutableIntStateOf(1) }
    var frame by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(1) }
    var error by remember { mutableStateOf<String?>(null) }
    var elapsed by remember { mutableStateOf(0.0) }
    LaunchedEffect(uri) {
        val res = withContext(Dispatchers.Default) {
            runCatching {
                val t0 = System.currentTimeMillis()
                val r = Analyzer(Settings.load(ctx)).analyze({ MediaCodecFrameSource(ctx, uri).also { total = it.frameCount.coerceAtLeast(1) } }) { p, f -> pass = p; frame = f }
                elapsed = (System.currentTimeMillis() - t0) / 1000.0
                r
            }
        }
        res.onSuccess { r ->
            if (r.putts.isEmpty()) error = r.message ?: "퍼트를 찾지 못했습니다"
            else onDone(Store.save(ctx, uri.toString(), r, elapsed).id)
        }.onFailure { error = it.message ?: it.toString() }
    }
    Page("분석 중", onBack = onBack) {
        Text(label, color = Muted)
        Spacer(Modifier.height(16.dp))
        if (error == null) {
            Text(if (pass == 1) "마커 인식·볼 추적" else "볼 추적 (2차)", fontSize = 18.sp, color = Ink)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { frame.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text("$frame / $total 프레임", color = Muted, fontSize = 13.sp)
        } else {
            Text(error!!, color = Color(0xFFC62828), fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onBack) { Text("처음으로") }
        }
    }
}

// ---------------------------------------------------------------- result

private fun f1(v: Double?) = v?.let { "%.1f".format(it) } ?: "-"
private fun f2(v: Double?) = v?.let { "%.2f".format(it) } ?: "-"

@Composable
private fun Metric(label: String, value: String, unit: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(label, color = Muted, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(" $unit", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
            }
        }
    }
}

@Composable
fun ResultScreen(sessionId: String, onAgain: () -> Unit, onHome: () -> Unit) {
    val ctx = LocalContext.current
    val s = remember(sessionId) { Store.load(ctx, sessionId) }
    var idx by remember { mutableIntStateOf(0) }
    Page("퍼트 결과", onBack = onHome) {
        if (s == null || s.putts.isEmpty()) { Text("결과 없음"); return@Page }
        val p = s.putts[idx.coerceIn(0, s.putts.size - 1)]
        if (s.putts.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            s.putts.indices.forEach { i -> OutlinedButton(onClick = { idx = i }) { Text("${i + 1}번") } }
        }
        val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
        if (portrait) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val rd = PuttReading(p, s, Settings.holeMm(LocalContext.current))
                ReadingLines(rd, dark = false)
                PuttPicture(p, rd, dark = false, modifier = Modifier.fillMaxWidth().height(150.dp))
                MetricsBlock(p, s)
                Text("거리별 속도 (점: 측정, 선: 스키드·구름 모델)", color = Muted, fontSize = 13.sp)
                SpeedView(p, Modifier.fillMaxWidth().height(180.dp))
            }
        } else {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val rd = PuttReading(p, s, Settings.holeMm(LocalContext.current))
                    ReadingLines(rd, dark = false)
                    MetricsBlock(p, s)
                }
                Column(Modifier.weight(1f)) {
                    PuttPicture(p, PuttReading(p, s, Settings.holeMm(LocalContext.current)), dark = false, modifier = Modifier.fillMaxWidth().weight(1f))
                    Text("거리별 속도 (점: 측정, 선: 스키드·구름 모델)", color = Muted, fontSize = 13.sp)
                    SpeedView(p, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = onAgain) { Text("다시 촬영") }
            OutlinedButton(onClick = onHome) { Text("홈") }
        }
    }
}

@Composable
private fun MetricsBlock(p: PuttResult, s: Session) {
    val ctx = LocalContext.current
    val hole = remember { Settings.holeMm(ctx) }
    val aRef = s.rollDecelRef ?: p.rollDecelMps2
    val entry = remember(p) { kr.putt.analysis.Metrics.speedAt(p, hole, aRef) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Metric("임팩트 볼 스피드", f2(p.launchSpeedMps), "m/s · ${"%.2f".format(p.launchSpeedMps * 2.23694)} mph", Modifier.weight(1f))
        Metric("출발 방향", (if (p.startDirectionDeg >= 0) "좌 " else "우 ") + "%.1f".format(kotlin.math.abs(p.startDirectionDeg)), "°", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Metric("트루 롤 시작 (스키드)", p.skidDistanceMm?.let { "%.0f".format(it / 10) } ?: "-", p.skidDistanceMm?.let { "cm · ${"%.1f".format(it / 25.4)} in" } ?: "cm", Modifier.weight(1f))
        Metric("스키드 종료 속도", f2(p.speedAtSkidEndMps), "m/s", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Metric("엔트리 스피드 (홀 ${"%.1f".format(hole / 1000)} m)", entry?.let { if (it <= 0.0) "홀 전 정지" else f2(it) } ?: "-", if (entry != null && entry > 0) "m/s" else "", Modifier.weight(1f))
        Metric("홀 지나 거리", p.totalDistanceMm?.let { "%.0f".format((it - hole) / 10) } ?: "-", "cm", Modifier.weight(1f))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Metric(if (p.stoppedInView) "총 이동 거리" else "예상 총 거리", p.totalDistanceMm?.let { "%.2f".format(it / 1000) } ?: "-", "m", Modifier.weight(1f))
        val stimp = aRef?.takeIf { it > 0.05 }?.let { 1.83 * 1.83 / (2 * it) * 3.281 }
        Metric("그린 스피드(추정)", f1(stimp), "ft", Modifier.weight(1f))
    }
    ActualDistance(s.id, p)
    Text(
        "구름 감속 ${f2(p.rollDecelMps2)} m/s²" + (s.rollDecelRef?.let { " (거리 예측: 최근 ${s.rollDecelRefN}회 중앙값 ${"%.3f".format(it)})" } ?: "") + " · 화면 추적 ${"%.2f".format(p.trackedDistanceMm / 1000)} m · 볼 ${"%.0f".format(p.ballPx)} px · 맞춤 오차 ${"%.1f".format(p.fitRmsMm)} mm" +
            (s.scaleFromTape?.let { " · 줄자 보정 ×${"%.3f".format(it)}" } ?: " · 줄자 보정 없음") +
            (s.analysisSec?.let { " · 분석 ${"%.1f".format(it)}초" } ?: ""),
        color = Muted, fontSize = 12.sp,
    )
}

/** Entry of the measured stopping distance (tape) for comparison with the app's distance. */
@Composable
fun ActualDistance(id: String, p: PuttResult, dark: Boolean = false) {
    val ctx = LocalContext.current
    var text by remember(id) { mutableStateOf(Settings.actualMm(ctx, id)?.let { "%.0f".format(it / 10) } ?: "") }
    var saved by remember(id) { mutableStateOf(Settings.actualMm(ctx, id) != null) }
    val fg = if (dark) Color.White else Ink
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text, onValueChange = { text = it; saved = false }, singleLine = true,
            label = { Text("실제 멈춘 거리 (cm)", color = fg.copy(alpha = 0.7f)) },
            textStyle = androidx.compose.ui.text.TextStyle(color = fg, fontSize = 16.sp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = {
            val mm = text.toDoubleOrNull()?.times(10)
            Settings.setActualMm(ctx, id, mm); saved = mm != null
            kr.putt.mvp.TestLog.event(ctx, "actual_distance") { put("session", id); put("actualMm", mm ?: org.json.JSONObject.NULL); put("appTotalMm", p.totalDistanceMm ?: org.json.JSONObject.NULL); put("trackedMm", p.trackedDistanceMm) }
        }) { Text(if (saved) "저장됨" else "저장", color = fg) }
    }
    val a = Settings.actualMm(ctx, id)
    if (saved && a != null && p.totalDistanceMm != null)
        Text("앱 거리 오차 ${"%+.0f".format((p.totalDistanceMm - a) / 10)} cm (${"%+.1f".format((p.totalDistanceMm - a) / a * 100)}%)", color = fg.copy(alpha = 0.75f), fontSize = 13.sp)
}

/** Ball path seen from above: same scale on both axes, start at the left, target line = marker axis. */
@Composable
private fun TrackView(p: PuttResult, modifier: Modifier) {
    Canvas(modifier.background(Color(0xFF2E7D4F), RoundedCornerShape(8.dp))) {
        val pts = p.track
        if (pts.size < 2) return@Canvas
        val x0 = pts.first().xMm; val y0 = pts.first().yMm
        val len = maxOf(pts.maxOf { it.xMm - x0 }, 500.0)
        val maxY = maxOf(pts.maxOf { kotlin.math.abs(it.yMm - y0) }, 50.0)
        val sc = minOf(size.width * 0.9f / len.toFloat(), size.height * 0.45f / maxY.toFloat())
        val mid = size.height / 2
        fun o(x: Double, y: Double) = Offset(size.width * 0.05f + ((x - x0) * sc).toFloat(), mid - ((y - y0) * sc).toFloat())
        clipRect {
            drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2f)
            // 50 cm ticks
            var m = 500.0
            while (m < len) { val q = o(x0 + m, y0); drawLine(Color.White.copy(alpha = 0.5f), Offset(q.x, mid - 8), Offset(q.x, mid + 8), 2f); m += 500.0 }
            val path = Path()
            pts.forEachIndexed { i, t -> val q = o(t.xMm, t.yMm); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }
            drawPath(path, Color.White, style = Stroke(width = 5f))
            p.skidDistanceMm?.let { sd -> pts.firstOrNull { it.dMm >= sd }?.let { drawCircle(Color(0xFFFFB300), 10f, o(it.xMm, it.yMm)) } }
            drawCircle(Color.White, 10f, o(x0, y0))
        }
    }
}

/**
 * Speed against distance: points = local fit over +-6 cm windows (measurement),
 * line = skid/roll model (constant deceleration in each phase). Orange line = end of skid.
 */
@Composable
private fun SpeedView(p: PuttResult, modifier: Modifier) {
    Canvas(modifier.background(Color.White, RoundedCornerShape(8.dp))) {
        val prof = p.speedProfile
        if (prof.size < 3) return@Canvas
        val maxD = maxOf(prof.last()[0], p.trackedDistanceMm)
        val maxV = maxOf(p.launchSpeedMps * 1.15, 0.5)
        fun o(d: Double, v: Double) = Offset((d / maxD * size.width).toFloat(), (size.height - v / maxV * size.height).toFloat())
        clipRect {
            // 0.5 m/s grid
            var g = 0.5
            while (g < maxV) { val y = o(0.0, g).y; drawLine(Color(0xFFE0E0E0), Offset(0f, y), Offset(size.width, y), 1f); g += 0.5 }
            prof.forEach { drawCircle(Accent.copy(alpha = 0.55f), 4f, o(it[0], it[1])) }
            val sd = p.skidDistanceMm; val a1 = p.skidDecelMps2; val a2 = p.rollDecelMps2; val vs = p.speedAtSkidEndMps
            if (sd != null && a1 != null && a2 != null && vs != null) {
                val path = Path()
                var d = 0.0
                var first = true
                while (d <= maxD) {
                    val v2 = if (d < sd) vs * vs + 2 * a1 * (sd - d) / 1000 else vs * vs - 2 * a2 * (d - sd) / 1000
                    if (v2 <= 0) break
                    val q = o(d, kotlin.math.sqrt(v2))
                    if (first) { path.moveTo(q.x, q.y); first = false } else path.lineTo(q.x, q.y)
                    d += 10.0
                }
                drawPath(path, Ink, style = Stroke(width = 3f))
                val x = o(sd, 0.0).x
                drawLine(Color(0xFFFFB300), Offset(x, 0f), Offset(x, size.height), 2f)
            }
        }
    }
}

@Composable
fun HistoryScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val list = remember { Store.list(ctx) }
    val fmt = remember { SimpleDateFormat("MM/dd HH:mm", Locale.KOREA) }
    Page("기록", onBack = onBack) {
        if (list.isEmpty()) Text("아직 기록이 없습니다", color = Muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list) { s: Session ->
                val p = s.putts.first()
                Card(Modifier.fillMaxWidth().clickable { onOpen(s.id) }) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Text(fmt.format(Date(s.timeMs)), color = Muted, modifier = Modifier.width(100.dp))
                        Text("속도 ${f2(p.launchSpeedMps)} m/s")
                        Text("방향 ${"%.1f".format(p.startDirectionDeg)}°")
                        Text("스키드 ${p.skidDistanceMm?.let { "%.0f".format(it / 10) } ?: "-"} cm")
                        if (s.putts.size > 1) Text("외 ${s.putts.size - 1}개", color = Muted)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- settings

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val values = remember { mutableStateMapOf<String, String>().apply { putAll(Settings.raw(ctx)) } }
    val labels = listOf(
        "marker" to "마커 검은 사각형 한 변 (mm, 기본 100)",
        "d01" to "0번↔1번 중심 거리 (cm)", "d12" to "1번↔2번 (cm)", "d23" to "2번↔3번 (cm)",
        "d30" to "3번↔0번 (cm)", "d02" to "0번↔2번 대각선 (cm)",
    )
    Page("설정", onBack = { Settings.save(ctx, values); onBack() }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("음성 안내", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("on" to "켜기 (퍼트 후 결과를 읽어 줌)", "off" to "끄기").forEach { (k, l) ->
                    if (values["voice"] == k) Button(onClick = {}) { Text(l) } else OutlinedButton(onClick = { values["voice"] = k }) { Text(l) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("홀 거리", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = values["hole"] ?: "", onValueChange = { values["hole"] = it }, label = { Text("볼 출발 위치에서 홀까지 (m) · 엔트리 스피드 계산용") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(0.6f),
            )
            Spacer(Modifier.height(8.dp))
            Text("기준점 방식", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("mat" to "매트 원 4개 (화면에서 지정)", "marker" to "인쇄 마커 0~3번").forEach { (k, l) ->
                    if (values["calMode"] == k) Button(onClick = {}) { Text(l) } else OutlinedButton(onClick = { values["calMode"] = k }) { Text(l) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("매트 원 중심 간 거리 (cm). 0: 골퍼 쪽 뒤, 1: 골퍼 쪽 앞, 2: 맞은편 앞, 3: 맞은편 뒤", color = Muted, fontSize = 14.sp)
            listOf("ma" to "a: 0↔3 (매트 가로지름)", "mb" to "b: 1↔2 (매트 가로지름)", "mc" to "c: 0↔1 (길이 방향)", "md" to "d: 3↔2 (길이 방향)", "me" to "e: 0↔2 대각선 (비우면 직사각형으로 계산)").forEach { (k, l) ->
                OutlinedTextField(
                    value = values[k] ?: "", onValueChange = { values[k] = it }, label = { Text(l) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(0.6f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("인쇄 마커 방식: 줄자로 잰 마커 중심 간 거리를 넣으면 거리·속도 배율을 보정합니다. 비워 두면 마커 크기만으로 계산합니다.", color = Muted, fontSize = 14.sp)
            labels.forEach { (k, l) ->
                OutlinedTextField(
                    value = values[k] ?: "", onValueChange = { values[k] = it }, label = { Text(l) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(0.6f),
                )
            }
            Button(onClick = { Settings.save(ctx, values); onBack() }) { Text("저장") }
        }
    }
}
