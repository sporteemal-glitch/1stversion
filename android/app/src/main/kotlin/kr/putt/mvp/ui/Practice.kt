package kr.putt.mvp.ui

import kr.putt.mvp.TestLog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kr.putt.analysis.Metrics

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.putt.analysis.Analyzer
import kr.putt.mvp.HighSpeedModes
import kr.putt.mvp.PreviewRotation
import kr.putt.mvp.applyPreviewTransform
import kr.putt.mvp.displayRotationDegrees
import kr.putt.mvp.HighSpeedRecorder
import kr.putt.mvp.MediaCodecFrameSource
import kr.putt.analysis.PreviewMapping
import kr.putt.analysis.PreviewMonitor
import kr.putt.analysis.MatPoints
import kr.putt.analysis.MatAuto
import kr.putt.analysis.MatQuad
import org.opencv.imgcodecs.Imgcodecs
import kr.putt.analysis.PlaneCalibration
import kr.putt.analysis.fromPoints
import kr.putt.mvp.Session
import kr.putt.mvp.Settings
import kr.putt.mvp.Store
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Automatic practice: one setup recording calibrates the markers; after that the preview is
 * watched for the ball, each putt is cut out of the continuous recording and analysed, and the
 * result appears on screen while recording continues for the next putt.
 */
class PracticeController(private val ctx: Context, private val scope: CoroutineScope) {
    private val voice = kr.putt.mvp.Voice(ctx)
    // phone tilt: gravity in device coordinates (m/s^2), for calibration without the mat
    @Volatile private var gravity: FloatArray? = null
    private val sensors = ctx.getSystemService(android.hardware.SensorManager::class.java)
    private val gravityListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) { gravity = e.values.copyOf(3) }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }
    init {
        (sensors?.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sensors?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER))
            ?.let { sensors?.registerListener(gravityListener, it, android.hardware.SensorManager.SENSOR_DELAY_UI) }
    }
    private fun gravityJson() = gravity?.let { g -> org.json.JSONArray(g.map { it.toDouble() }) }
    enum class Phase { PREVIEW, CALIBRATING, TAPPING, ARMED, ERROR }

    val mode = HighSpeedModes.best(ctx)
    var phase by mutableStateOf(Phase.PREVIEW)
    private var messageState by mutableStateOf<String?>(null)
    var message: String?
        get() = messageState
        set(v) { if (v != messageState && v != null) TestLog.event(ctx, "message") { put("text", v) }; messageState = v }
    var monitorState by mutableStateOf(PreviewMonitor.State.WAIT_BALL)
    var analyzing by mutableIntStateOf(0)
    var overlay by mutableStateOf<Triple<DoubleArray?, DoubleArray, Double>?>(null) // ball, search, diameter (preview px)
    val sessions = mutableStateListOf<Session>()
    /** Mat mode: tapped reference points, preview pixels (for drawing). */
    val taps = mutableStateListOf<DoubleArray>()
    private val tapVideo = ArrayList<DoubleArray>()
    private var tapFrame: Triple<Mat, Int, Int>? = null
    private var tapMap: PreviewMapping? = null

    private val recCtx = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val anaCtx = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val monCtx = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private var recorder: HighSpeedRecorder? = null
    private var view: TextureView? = null
    private var calibrated: Analyzer.Calibrated? = null
    private var monitor: PreviewMonitor? = null
    private var loop: Job? = null
    /** Preview bitmap; its shape follows the picture so that the ball stays round in it. */
    private var bmp = Bitmap.createBitmap(PW, PH, Bitmap.Config.ARGB_8888)
    var bmpW by mutableIntStateOf(PW)
    var bmpH by mutableIntStateOf(PH)

    /** Preview <-> video mapping from the grey video frame [g]; swaps the bitmap shape if needed. */
    private suspend fun matchPreview(g: Mat): PreviewMapping? {
        repeat(2) {
            val pv = grabPreview() ?: return null
            val pg = Mat(); Utils.bitmapToMat(pv, pg); Imgproc.cvtColor(pg, pg, Imgproc.COLOR_RGBA2GRAY)
            val map = withContext(anaCtx) { PreviewMapping.find(g, pg) }
            if (!map.uneven || it == 1) return map
            val nw = bmpH; val nh = bmpW
            bmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888); bmpW = nw; bmpH = nh
        }
        return null
    }
    private val rgba = Mat()
    private val previewBgr = Mat()
    @Volatile private var busy = false
    @Volatile private var cutting = false
    private val kept = ArrayDeque<File>()

    init {
        recorder = mode?.let { m ->
            runCatching { HighSpeedRecorder(ctx, m, Store.videoDir(ctx)) { e -> scope.launch { fail(e) } } }
                .onFailure { message = "카메라 준비 실패: ${it.message}"; phase = Phase.ERROR }.getOrNull()
        }
        recorder?.let { r ->
            val rot = displayRotationDegrees(ctx)
            r.orientationHint = (r.sensorOrientation() - rot + 360) % 360
        }
        if (mode == null) { message = "이 폰은 앱 내 고속 촬영을 지원하지 않습니다"; phase = Phase.ERROR }
    }

    fun attach(tv: TextureView, st: SurfaceTexture) {
        view = tv
        val m = mode ?: return
        configureTransform(tv, m.size.width, m.size.height)
        runCatching { recorder?.open(st) }.onFailure { fail("카메라 열기 실패: ${it.message}") }
    }

    private fun configureTransform(tv: TextureView, bw: Int, bh: Int) {
        val so = recorder?.sensorOrientation() ?: 90
        tv.post {
            applyPreviewTransform(tv, bw, bh, so, (displayRotationDegrees(ctx) + PreviewRotation.get(ctx)) % 360)
            viewMatrix = Matrix(tv.getTransform(null))
        }
    }

    /** Rotate the preview 90° more (only the picture on screen; recording and analysis are unchanged). */
    fun rotatePreview() { PreviewRotation.next(ctx); view?.let { reconfigure(it) } }

    fun reconfigure(tv: TextureView) {
        mode?.let { configureTransform(tv, it.size.width, it.size.height) }
        // the screen turned: the preview picture is now oriented differently -> match it to the video again
        if (phase == Phase.ARMED || phase == Phase.TAPPING) { remapJob?.cancel(); remapJob = scope.launch { delay(800); remap() } }
    }

    private var remapJob: Job? = null
    /** Ball-search diagnostics shown while waiting for the ball. */
    var diagText by mutableStateOf("")
    private var noBallSince = 0L
    private var diagSaved = false
    private var lastDiagLog = 0L

    /**
     * The TextureView's transform. getBitmap() returns the picture without it, so points found on
     * the bitmap are drawn (and taps read back) through it.
     */
    var viewMatrix by mutableStateOf(Matrix())

    /** Preview-bitmap pixels -> view pixels of a view of size (w, h). */
    fun bitmapToView(x: Double, y: Double, w: Float, h: Float): Offset {
        val p = floatArrayOf((x * w / bmpW).toFloat(), (y * h / bmpH).toFloat())
        viewMatrix.mapPoints(p)
        return Offset(p[0], p[1])
    }

    fun viewToBitmap(x: Float, y: Float, w: Float, h: Float): DoubleArray {
        val inv = Matrix(); viewMatrix.invert(inv)
        val p = floatArrayOf(x, y); inv.mapPoints(p)
        return doubleArrayOf(p[0].toDouble() * bmpW / w, p[1].toDouble() * bmpH / h)
    }

    private suspend fun remap() {
        val g = calibrated?.sampleGray ?: tapFrame?.first ?: return
        val map = matchPreview(g) ?: return
        if (map.score < 0.4) { message = "화면 회전 후 영상 맞추기 실패 · [다시 보정]을 누르세요"; return }
        if (phase == Phase.TAPPING) {
            tapMap = map
            val v = ArrayList(tapVideo); taps.clear(); tapVideo.clear(); v.forEach { addTap(it) }
        } else calibrated?.let { monitor = PreviewMonitor(it, map); overlay = null }
    }

    fun setAeLock(lock: Boolean) = recorder?.setAeLock(lock)
    val aeLocked get() = recorder?.aeLocked == true

    private fun fail(msg: String) { message = msg; phase = Phase.ERROR }

    private fun grabPreview(): Bitmap? = view?.takeIf { it.isAvailable }?.getBitmap(bmp)

    /**
     * Setup: 1.5 s recording -> preview mapping -> marker calibration (markers) or point taps
     * (mat) -> continuous recording.
     */
    fun setup() {
        val r = recorder ?: return
        loop?.cancel(); monitor = null; overlay = null
        val mat = Settings.matMode(ctx)
        phase = Phase.CALIBRATING; message = if (mat) "화면 저장 중… 폰을 움직이지 마세요" else "마커 인식 중… 폰과 마커를 움직이지 마세요"
        if (!r.aeLocked) r.setAeLock(true)
        scope.launch {
            try {
                if (r.isRecording) withContext(recCtx) { r.stop()?.delete() }
                withContext(recCtx) { r.start() }
                delay(1500)
                val f = withContext(recCtx) { r.stop() } ?: throw IllegalStateException("보정 영상 저장 실패")
                if (mat) {
                    val fr = withContext(anaCtx) { Analyzer(Settings.load(ctx)).sampleFrame({ MediaCodecFrameSource(ctx, Uri.fromFile(f)) }) }
                    f.delete()
                    val map = (matchPreview(fr.first) ?: throw IllegalStateException("미리보기 화면을 읽지 못했습니다"))
                    if (map.score < 0.4) throw IllegalStateException("미리보기와 녹화 영상을 맞추지 못했습니다 (일치도 ${"%.2f".format(map.score)})")
                    tapFrame = fr; tapMap = map
                    tapVideo.clear(); taps.clear(); quads = emptyList(); quadIdx = 0
                    phase = Phase.TAPPING
                    message = "매트 원 찾는 중…"
                    quads = withContext(anaCtx) { MatAuto.quads(fr.first, Settings.matLayout(ctx), Settings.load(ctx), Settings.dirHint(ctx)) }
                    if (quads.isNotEmpty()) { showQuad(0); message = "원 4개를 자동으로 찾았습니다. 노란 사각형과 화살표(목표 방향)가 맞으면 [확인]" }
                    else {
                        val saved = saveDiagnostic(fr.first)
                        message = "원 4개를 자동으로 찾지 못했습니다. 원 가운데를 0→1→2→3 순서로 눌러 주세요" + (saved?.let { " (진단 사진 저장: $it)" } ?: "")
                    }
                    return@launch
                }
                val c = withContext(anaCtx) { Analyzer(Settings.load(ctx)).calibrate { MediaCodecFrameSource(ctx, Uri.fromFile(f)) } }
                f.delete()
                val map = (matchPreview(c.sampleGray) ?: throw IllegalStateException("미리보기 화면을 읽지 못했습니다"))
                if (map.score < 0.4) throw IllegalStateException("미리보기와 녹화 영상을 맞추지 못했습니다 (일치도 ${"%.2f".format(map.score)})")
                arm(c, map)
            } catch (e: Exception) {
                fail(e.message ?: e.toString())
            }
        }
    }

    /** Auto-detected rectangles, best first. */
    var quads by mutableStateOf<List<MatQuad>>(emptyList())
    var quadIdx by mutableIntStateOf(0)
    val auto get() = quads.isNotEmpty() && tapVideo.size == 4 && quadIdx >= 0

    private fun showQuad(i: Int) {
        quadIdx = i; tapVideo.clear(); taps.clear()
        val q = quads[i]
        (0..3).forEach { addTap(q.px.getValue(it)) }
    }

    fun nextQuad() { if (quads.size > 1) showQuad((quadIdx + 1) % quads.size) }

    /** Swap which end of the rectangle is the target side. */
    fun flipDirection() {
        val fr = tapFrame ?: return
        if (tapVideo.size != 4) return
        val px = (0..3).associateWith { tapVideo[it] }
        val rear = mid(px.getValue(0), px.getValue(3)); val front = mid(px.getValue(1), px.getValue(2))
        val hint = doubleArrayOf(rear[0] - front[0], rear[1] - front[1])
        scope.launch {
            try {
                val cal = withContext(anaCtx) { PlaneCalibration.fromPoints(px, Settings.matLayout(ctx), fr.second, fr.third, Settings.load(ctx), check = false) }
                val q = withContext(anaCtx) { MatAuto.orient(MatQuad(px, 0.0, cal), Settings.matLayout(ctx), Settings.load(ctx), fr.second, fr.third, hint) }
                tapVideo.clear(); taps.clear(); (0..3).forEach { addTap(q.px.getValue(it)) }
            } catch (e: Exception) { message = e.message }
        }
    }

    /** Switch to tapping the four circles by hand. */
    fun manual() { quadIdx = -1; tapVideo.clear(); taps.clear(); message = "원 가운데를 0→1→2→3 순서로 누르세요" }

    private fun mid(p: DoubleArray, q: DoubleArray) = doubleArrayOf((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)

    /** Saves the frame used for the mat search to Pictures/PuttMVP so it can be sent for diagnosis. */
    private fun saveDiagnostic(gray: Mat): String? = runCatching {
        val buf = org.opencv.core.MatOfByte()
        Imgcodecs.imencode(".jpg", gray, buf)
        val name = "mat_${System.currentTimeMillis()}.jpg"
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PuttMVP")
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(buf.toArray()) }
        "사진/PuttMVP/$name"
    }.getOrNull()

    /** Saves a preview frame plus the ball-search notes (as a .txt next to it) to Pictures/PuttMVP. */
    private fun saveDiag(b: Bitmap, tag: String, notes: String) {
        val t = System.currentTimeMillis()
        val r = ctx.contentResolver
        val img = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "${tag}_$t.jpg")
            put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PuttMVP")
        }
        r.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, img)?.let { u -> r.openOutputStream(u)?.use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) } }
        if (Build.VERSION.SDK_INT >= 29) {
            val txt = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "${tag}_$t.txt")
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/PuttMVP")
            }
            r.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, txt)?.let { u -> r.openOutputStream(u)?.use { it.write(notes.toByteArray()) } }
        }
    }

    /** Copies a clip whose analysis failed to Movies/PuttMVP so it can be sent for diagnosis. */
    private fun saveClip(f: File): String? = runCatching {
        val name = "putt_${System.currentTimeMillis()}.mp4"
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/PuttMVP")
        }
        val uri = ctx.contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
        "동영상/PuttMVP/$name"
    }.getOrNull()

    private fun addTap(v: DoubleArray) {
        tapVideo.add(v)
        taps.add(tapMap!!.toPreview(v[0], v[1]))
    }

    /** A tap on the preview at preview-bitmap pixels (x, y): snapped to the printed circle nearby. */
    fun tap(x: Double, y: Double) {
        if (phase != Phase.TAPPING || taps.size >= 4 || quads.isNotEmpty() && quadIdx >= 0) return
        val map = tapMap ?: return
        val fr = tapFrame ?: return
        val v = map.toVideo(x, y)
        scope.launch {
            val r = withContext(anaCtx) { MatPoints.refineCircle(fr.first, v[0], v[1]) }
            if (taps.size < 4) {
                addTap(r ?: v)
                message = if (r == null) "원을 찾지 못해 누른 위치를 사용합니다 (가운데를 정확히 누르세요)" else null
            }
        }
    }

    fun undoTap() { if (taps.isNotEmpty()) { taps.removeAt(taps.lastIndex); tapVideo.removeAt(tapVideo.lastIndex) } }

    fun confirmTaps() {
        val fr = tapFrame ?: return
        val map = tapMap ?: return
        if (tapVideo.size != 4) return
        scope.launch {
            try {
                val pts = (0..3).associateWith { tapVideo[it] }
                val cal = withContext(anaCtx) { PlaneCalibration.fromPoints(pts, Settings.matLayout(ctx), fr.second, fr.third, Settings.load(ctx)) }
                val rear = mid(pts.getValue(0), pts.getValue(3)); val front = mid(pts.getValue(1), pts.getValue(2))
                Settings.saveDirHint(ctx, doubleArrayOf(front[0] - rear[0], front[1] - rear[1]))
                arm(Analyzer.Calibrated(cal, emptyMap(), fr.first, fr.second, fr.third), map)
            } catch (e: Exception) {
                val saved = saveDiagnostic(fr.first)
                message = (e.message ?: e.toString()) + (saved?.let { " (진단 사진 저장: $it)" } ?: "")
            }
        }
    }

    private suspend fun arm(c: Analyzer.Calibrated, map: PreviewMapping) {
        val r = recorder ?: return
        calibrated = c
        diagSaved = false; noBallSince = SystemClock.elapsedRealtime()
        kr.putt.mvp.DecelHistory.clear(ctx)
        TestLog.event(ctx, "arm") {
            put("info", TestLog.appInfo(ctx))
            put("cameraHeightMm", c.cal.cameraHeightMm); put("width", c.width); put("height", c.height)
            put("matMode", Settings.matMode(ctx)); put("settings", org.json.JSONObject(Settings.raw(ctx) as Map<*, *>))
            put("markers", org.json.JSONObject().apply { (0..3).forEach { i -> c.cal.markerXY[i]?.let { put("$i", org.json.JSONArray(it.toList())) } } })
            put("mapScore", map.score); put("bitmap", "${bmpW}x$bmpH"); put("ballPreviewPx", PreviewMonitor(c, map).ballDiameter())
            gravityJson()?.let { put("gravity", it) }
            put("displayRotation", displayRotationDegrees(ctx))
            runCatching { put("lens", kr.putt.mvp.lensInfo(ctx, r.mode.cameraId)) }
            put("calib", org.json.JSONObject().apply {
                put("fx", c.cal.fx); put("fy", c.cal.fy); put("cx", c.cal.cx); put("cy", c.cal.cy)
                put("normalCam", org.json.JSONArray(c.cal.normalCam().toList()))
            })
        }
        monitor = PreviewMonitor(c, map)
        withContext(recCtx) { r.start() }
        phase = Phase.ARMED
        message = "보정 완료 · 카메라 높이 ${"%.2f".format(c.cal.cameraHeightMm / 1000)} m"
        startLoop()
    }

    private fun startLoop() {
        loop = scope.launch {
            val listener = object : PreviewMonitor.Listener {
                override fun onState(s: PreviewMonitor.State) {
                    val m = monitor
                    TestLog.event(ctx, "state") {
                        put("state", s.name)
                        m?.ballOverlay()?.let { put("ballPreview", org.json.JSONArray(it.toList())) }
                        m?.restVideo()?.let { put("restVideo", org.json.JSONArray(it.toList())) }
                    }
                    scope.launch {
                        if (s == PreviewMonitor.State.READY && monitorState != PreviewMonitor.State.READY) voice.say("준비")
                        monitorState = s
                    }
                }
                override fun onPutt(startMs: Long, endMs: Long) {
                    val sp = monitor?.puttStartVideo()
                    TestLog.event(ctx, "putt_trigger") { put("startMs", startMs); put("endMs", endMs); sp?.let { put("startVideo", org.json.JSONArray(it.toList())) } }
                    scope.launch { cut(startMs, sp) }
                }
            }
            while (true) {
                delay(45)
                val m = monitor ?: continue
                val r = recorder ?: continue
                // keep files short while waiting: restart the recording every 20 s when no ball is moving
                val now = SystemClock.elapsedRealtime()
                if (!cutting && r.isRecording && now - r.startedAtMs > 20_000 &&
                    (m.state == PreviewMonitor.State.WAIT_BALL || m.state == PreviewMonitor.State.COOLDOWN)
                ) {
                    cutting = true
                    launch(recCtx) { runCatching { r.stop()?.delete(); r.start() }; cutting = false }
                }
                if (busy) continue
                val b = grabPreview() ?: continue
                busy = true
                launch(monCtx) {
                    try {
                        Utils.bitmapToMat(b, rgba)
                        Imgproc.cvtColor(rgba, previewBgr, Imgproc.COLOR_RGBA2BGR)
                        m.process(previewBgr, SystemClock.elapsedRealtime(), listener)
                    } finally { busy = false }
                    val ov = Triple(m.ballOverlay() ?: m.candidate(), m.searchPoint(), m.ballDiameter())
                    val dg = m.diag
                    val noBall = m.state == PreviewMonitor.State.WAIT_BALL && m.candidate() == null
                    scope.launch {
                        overlay = ov; diagText = if (m.state == PreviewMonitor.State.WAIT_BALL) dg else ""
                        val now = SystemClock.elapsedRealtime()
                        if (m.state == PreviewMonitor.State.WAIT_BALL && dg.isNotEmpty() && now - lastDiagLog > 3000) {
                            lastDiagLog = now; TestLog.event(ctx, "diag") { put("text", dg) }
                        }
                        if (!noBall) noBallSince = now
                        else if (now - noBallSince > 5000 && !diagSaved) {
                            diagSaved = true
                            val copy = b.copy(Bitmap.Config.ARGB_8888, false)
                            launch(Dispatchers.IO) {
                                runCatching { saveDiag(copy, "preview_noball", dg) }
                                val img = TestLog.keepImage(ctx, copy, "noball")
                                TestLog.event(ctx, "noball_image") { put("file", img); put("diag", dg) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Ends the current file right after a putt, restarts recording, analyses the putt window. */
    private fun cut(startMs: Long, startPx: DoubleArray? = null, preSec: Double = 0.25, lenSec: Double = 1.6) {
        val r = recorder ?: return
        val c = calibrated ?: return
        scope.launch {
            cutting = true
            val (f, fileStart) = withContext(recCtx) {
                val fs = r.startedAtMs
                val file = r.stop()
                runCatching { r.start() }
                file to fs
            }
            cutting = false
            if (f == null) { message = "녹화 파일 저장 실패"; return@launch }
            analyzing++
            try {
                val t0 = SystemClock.elapsedRealtime()
                val off = (startMs - fileStart) / 1000.0
                var frames = 0
                var dropped = 0
                val res = withContext(anaCtx) {
                    val a = Analyzer(Settings.load(ctx))
                    val uri = Uri.fromFile(f)
                    // single pass over [start - 0.25 s, start + 1.3 s]; seek lands on the sync frame before
                    val from = max(0.0, off - 1.0)
                    val rr = a.analyzeWith(c, { MediaCodecFrameSource(ctx, uri, from).also { dropped = it.droppedFrames } }, startPx = startPx,
                        skipSec = max(0.0, off - preSec - from), maxSec = off - from + lenSec)
                    frames = a.lastFrames
                    rr
                }
                val sec = (SystemClock.elapsedRealtime() - t0) / 1000.0
                // a real putt leaves at > 0.25 m/s and is followed for at least 15 cm
                val ok = res.putts.isNotEmpty() && res.putts.first().launchSpeedMps >= 0.25
                val clip = withContext(Dispatchers.IO) { TestLog.keepClip(ctx, f, if (ok) "ok" else "fail") }
                TestLog.event(ctx, "analysis") {
                    put("ok", ok); put("clip", clip); put("sec", sec); put("frames", frames); put("droppedInFile", dropped); put("offSec", off)
                    gravityJson()?.let { put("gravity", it) }
                    put("preSec", preSec); put("lenSec", lenSec); startPx?.let { put("startVideo", org.json.JSONArray(it.toList())) }
                    res.message?.let { put("msg", it) }
                    put("putts", org.json.JSONArray().apply { res.putts.forEach { p -> put(org.json.JSONObject().apply {
                        put("impactSec", p.impactTimeSec); put("dirDeg", p.startDirectionDeg); put("speed", p.launchSpeedMps)
                        put("decel", p.launchDecelMps2); put("skidMm", p.skidDistanceMm); put("rollDecel", p.rollDecelMps2)
                        put("trackedMm", p.trackedDistanceMm); put("stopped", p.stoppedInView); put("totalMm", p.totalDistanceMm)
                        put("rmsMm", p.fitRmsMm); put("ballPx", p.ballPx); put("points", p.track.size)
                    }) } })
                }
                if (ok) {
                    // distance prediction from the median roll deceleration of the recent putts
                    val p0 = res.putts.first()
                    if (!p0.stoppedInView) p0.rollDecelMps2?.takeIf { it > 0.05 }?.let { kr.putt.mvp.DecelHistory.add(ctx, it) }
                    val med = kr.putt.mvp.DecelHistory.median(ctx)
                    val res2 = if (med == null) res else res.copy(putts = res.putts.mapIndexed { i, q -> if (i == 0) q.copy(totalDistanceMm = Metrics.totalWith(q, med.first) ?: q.totalDistanceMm) else q })
                    sessions.add(0, Store.save(ctx, f.name, res2, sec, med?.first, med?.second ?: 0))
                    message = "저장됨 · 분석 ${"%.1f".format(sec)}초 (${frames}프레임)"
                    val sv = sessions.first()
                    voice.say(PuttReading(sv.putts.first(), sv, Settings.holeMm(ctx)).speech(sv.putts.first()), interrupt = true)
                } else {
                    val saved = withContext(anaCtx) { saveClip(f) }
                    message = "퍼트가 아닌 동작으로 보고 무시했습니다 (${"%.1f".format(sec)}초)" + (saved?.let { " · 영상 저장: $it" } ?: "")
                    // all failures in the tests were not putts (balls raked back): no voice
                }
            } catch (e: Exception) {
                TestLog.event(ctx, "analysis_error") { put("error", e.toString()) }
                message = "분석 실패: ${e.message}"
            } finally {
                analyzing--
                kept.addLast(f)
                while (kept.size > 3) kept.removeFirst().delete()
            }
        }
    }

    /** Fallback when the ball is not picked up automatically: putt within 4 s after pressing. */
    fun manualPutt() {
        if (phase != Phase.ARMED) return
        val t = SystemClock.elapsedRealtime()
        val sp = monitor?.restVideo()
        TestLog.event(ctx, "manual_putt")
        message = "4초 안에 퍼트하세요"
        scope.launch { delay(4000); cut(t, sp, preSec = 0.0, lenSec = 4.2) }
    }

    fun close() {
        voice.close()
        sensors?.unregisterListener(gravityListener)
        loop?.cancel()
        recorder?.close(); recorder = null
        recCtx.close(); anaCtx.close(); monCtx.close()
    }

    companion object { const val PW = 960; const val PH = 540 }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeScreen(onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pc = remember { PracticeController(ctx, scope) }
    // keep the orientation the phone is in while practising: the preview-to-video match depends on it
    val activity = ctx as? Activity
    DisposableEffect(Unit) {
        onDispose { pc.close() }
    }
    var aeLock by remember { mutableStateOf(false) }
    val portrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val aspect = pc.mode?.let { if (portrait) it.size.height.toFloat() / it.size.width else it.size.width.toFloat() / it.size.height } ?: (16f / 9)

    AdaptiveRowColumn(portrait, Modifier.fillMaxSize().background(Color.Black), panel = { m ->
        ResultPanel(pc.sessions, onOpen, m)
    }) { previewModifier ->
        Box(previewModifier) {
          Box(Modifier.align(Alignment.Center).aspectRatio(aspect, matchHeightConstraintsFirst = !portrait)) {
            if (pc.mode != null) {
                AndroidView(
                    factory = { c ->
                        TextureView(c).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) = pc.attach(this@apply, st)
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = pc.reconfigure(this@apply)
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // ball / search area overlay (preview bitmap pixels scaled to the view)
                Canvas(Modifier.fillMaxSize()) {
                    val ov = pc.overlay ?: return@Canvas
                    val (ball, search, d) = ov
                    // ball size on screen: length of a bitmap segment of length d after the view transform
                    fun r(p: DoubleArray, k: Double): Float = (pc.bitmapToView(p[0] + k * d, p[1], size.width, size.height) - pc.bitmapToView(p[0], p[1], size.width, size.height)).getDistance()
                    drawCircle(Color.White.copy(alpha = 0.35f), r(search, 6.0), pc.bitmapToView(search[0], search[1], size.width, size.height), style = Stroke(2f))
                    ball?.let { drawCircle(Color(0xFF00E676), r(it, 0.6).coerceAtLeast(8f), pc.bitmapToView(it[0], it[1], size.width, size.height), style = Stroke(4f)) }
                }
                if (pc.phase == PracticeController.Phase.TAPPING) {
                    val paint = remember { android.graphics.Paint().apply { color = android.graphics.Color.WHITE; textSize = 44f; isFakeBoldText = true; setShadowLayer(6f, 0f, 0f, android.graphics.Color.BLACK) } }
                    Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { o -> val b = pc.viewToBitmap(o.x, o.y, size.width.toFloat(), size.height.toFloat()); pc.tap(b[0], b[1]) }
                    }) {
                        pc.taps.forEachIndexed { i, p ->
                            val c = pc.bitmapToView(p[0], p[1], size.width, size.height)
                            drawCircle(Color(0xFFFF3D00), 22f, c, style = Stroke(4f))
                            drawLine(Color(0xFFFF3D00), c - Offset(30f, 0f), c + Offset(30f, 0f), 2f)
                            drawLine(Color(0xFFFF3D00), c - Offset(0f, 30f), c + Offset(0f, 30f), 2f)
                            drawContext.canvas.nativeCanvas.drawText("$i", c.x + 26f, c.y - 26f, paint)
                        }
                        if (pc.taps.size == 4) {
                            val o = listOf(0, 1, 2, 3, 0).map { pc.taps[it] }.map { pc.bitmapToView(it[0], it[1], size.width, size.height) }
                            for (k in 0 until 4) drawLine(Color(0xFFFFC107), o[k], o[k + 1], 3f)
                            // target direction arrow: rear-edge midpoint -> front-edge midpoint
                            val r = (o[0] + o[3]) / 2f; val f = (o[1] + o[2]) / 2f
                            val d = f - r; val len = d.getDistance().coerceAtLeast(1f); val u = d / len
                            val tip = f + u * 40f; val nrm = Offset(-u.y, u.x)
                            drawLine(Color(0xFF00E676), r, tip, 6f)
                            drawLine(Color(0xFF00E676), tip, tip - u * 30f + nrm * 18f, 6f)
                            drawLine(Color(0xFF00E676), tip, tip - u * 30f - nrm * 18f, 6f)
                        }
                    }
                }
            }
          }
            Column(Modifier.align(Alignment.TopStart).padding(14.dp)) {
                Text("‹ 홈", color = Color.White, fontSize = 18.sp, modifier = Modifier.clickable { onBack() })
                Text(pc.mode?.toString() ?: "", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                val status = when (pc.phase) {
                    PracticeController.Phase.PREVIEW -> if (Settings.matMode(ctx)) "매트 기준 원 4개가 화면에 모두 보이게 놓고 [준비 완료]를 누르세요" else "마커 4장과 볼이 화면에 모두 보이게 놓고 [준비 완료]를 누르세요"
                    PracticeController.Phase.TAPPING -> if (pc.taps.size < 4) "${pc.taps.size}번 원 가운데를 누르세요 · " + TAP_HINT[pc.taps.size] else "사각형과 목표 방향(초록 화살표) 확인 후 [확인]"
                    PracticeController.Phase.CALIBRATING -> "마커 인식 중…"
                    PracticeController.Phase.ERROR -> "오류"
                    PracticeController.Phase.ARMED -> when (pc.monitorState) {
                        PreviewMonitor.State.WAIT_BALL -> "볼을 매트 위에 놓고 잠시 기다리세요 (인식 안 되면 [수동 퍼트])"
                        PreviewMonitor.State.READY -> "준비됨 · 퍼트하세요"
                        PreviewMonitor.State.MOVING -> "볼 이동 중"
                        PreviewMonitor.State.COOLDOWN -> "퍼트 인식 · 분석 중"
                    }
                }
                Text(status, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp)).padding(8.dp))
                pc.message?.let { Text(it, color = if (pc.phase == PracticeController.Phase.ERROR) Color(0xFFFFC107) else Color.White, fontSize = 14.sp) }
                if (pc.diagText.isNotEmpty()) Text(pc.diagText, color = Color(0xFFFFEB3B), fontSize = 11.sp, lineHeight = 13.sp,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.6f)).padding(4.dp))
                if (pc.analyzing > 0) Text("분석 중…", color = Color(0xFF00E676), fontSize = 16.sp)
            }
            if (pc.phase == PracticeController.Phase.TAPPING) FlowRow(Modifier.align(Alignment.BottomStart).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pc.confirmTaps() }, enabled = pc.taps.size == 4) { Text("확인", fontSize = 16.sp) }
                OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.flipDirection() }, enabled = pc.taps.size == 4) { Text("방향 바꾸기", color = Color.White) }
                if (pc.quads.size > 1 && pc.quadIdx >= 0) OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.nextQuad() }) { Text("다른 위치 (${pc.quadIdx + 1}/${pc.quads.size})", color = Color.White) }
                if (pc.quads.isNotEmpty() && pc.quadIdx >= 0) OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.manual() }) { Text("직접 지정", color = Color.White) }
                else OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.undoTap() }, enabled = pc.taps.isNotEmpty()) { Text("되돌리기", color = Color.White) }
                OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.setup() }) { Text("다시 촬영", color = Color.White) }
            } else FlowRow(Modifier.align(Alignment.BottomStart).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pc.setup() }, enabled = pc.phase != PracticeController.Phase.CALIBRATING && pc.mode != null) {
                    Text(if (pc.phase == PracticeController.Phase.ARMED) "다시 보정" else "준비 완료", fontSize = 16.sp)
                }
                OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.rotatePreview() }, enabled = pc.phase != PracticeController.Phase.ARMED && pc.phase != PracticeController.Phase.CALIBRATING) {
                    Text("화면 회전", color = Color.White)
                }
                if (pc.phase == PracticeController.Phase.ARMED) OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { pc.manualPutt() }) { Text("수동 퍼트", color = Color.White) }
                OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { aeLock = !pc.aeLocked; pc.setAeLock(aeLock) }) {
                    Text(if (pc.aeLocked) "노출 고정됨" else "노출 고정", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun darkButton() = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(containerColor = Color.Black.copy(alpha = 0.65f), contentColor = Color.White)

private val TAP_HINT = listOf("골퍼 쪽 뒤", "골퍼 쪽 앞(목표 쪽)", "맞은편 앞(목표 쪽)", "맞은편 뒤")

/** Landscape: preview left, results right. Portrait: preview top, results below. */
@Composable
private fun AdaptiveRowColumn(
    portrait: Boolean, modifier: Modifier,
    panel: @Composable (Modifier) -> Unit,
    preview: @Composable (Modifier) -> Unit,
) {
    if (portrait) Column(modifier) {
        preview(Modifier.fillMaxWidth().weight(1f))
        panel(Modifier.fillMaxWidth().height(260.dp))
    } else Row(modifier) {
        preview(Modifier.weight(1f).fillMaxHeight())
        panel(Modifier.width(270.dp).fillMaxHeight())
    }
}

@Composable
private fun ResultPanel(sessions: List<Session>, onOpen: (String) -> Unit, modifier: Modifier) {
    Column(modifier.background(Color(0xFF14201A)).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val s = sessions.firstOrNull()
        if (s == null) {
            Text("퍼트하면 결과가 여기에 바로 표시됩니다", color = Color.White, fontSize = 15.sp)
            return@Column
        }
        Text("${sessions.size}번째 퍼트", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        val p = s.putts.first()
        @Composable fun big(label: String, value: String, unit: String, m: Modifier) {
            Column(m) {
                Text(label, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Text(" $unit", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
                }
            }
        }
        val ctx = LocalContext.current
        val hole = Settings.holeMm(ctx)
        val rd = PuttReading(p, s, hole)
        val entry = rd.entryMps
        ReadingLines(rd, dark = true)
        PuttPicture(p, rd, dark = true, modifier = Modifier.fillMaxWidth().height(100.dp))
        Row {
            big("임팩트 볼 스피드", "%.2f".format(p.launchSpeedMps), "m/s", Modifier.weight(1f))
            big("출발 방향", (if (p.startDirectionDeg >= 0) "좌 " else "우 ") + "%.1f".format(abs(p.startDirectionDeg)), "°", Modifier.weight(1f))
        }
        Row {
            big("트루 롤 시작", p.skidDistanceMm?.let { "%.0f".format(it / 10) } ?: "-", "cm", Modifier.weight(1f))
            big("엔트리 (홀 ${"%.1f".format(hole / 1000)} m)", entry?.let { if (it <= 0.0) "홀 전" else "%.2f".format(it) } ?: "-", if (entry != null && entry > 0) "m/s" else "", Modifier.weight(1f))
        }
        big(if (p.stoppedInView) "총 거리" else "예상 총 거리", p.totalDistanceMm?.let { "%.2f".format(it / 1000) } ?: "-", "m", Modifier)
        if (s.rollDecelRef != null) Text("거리 예측: 최근 ${s.rollDecelRefN}회 구름 감속 중앙값 ${"%.3f".format(s.rollDecelRef)} m/s²", color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp)
        ActualDistance(s.id, p, dark = true)
        OutlinedButton(colors = darkButton(), border = BorderStroke(1.dp, Color.White.copy(alpha = 0.8f)), onClick = { onOpen(s.id) }, modifier = Modifier.fillMaxWidth()) { Text("자세히", color = Color.White) }
        Spacer(Modifier.height(4.dp))
        SessionSummary(sessions, hole, dark = true)
    }
}
