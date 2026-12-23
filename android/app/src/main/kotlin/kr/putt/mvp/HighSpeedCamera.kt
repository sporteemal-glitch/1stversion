package kr.putt.mvp

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.MediaCodec
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.util.Size
import android.view.Surface
import java.io.File
import java.util.concurrent.Executor

/** A back camera mode that supports constrained high-speed (slow motion) recording. */
data class HighSpeedMode(val cameraId: String, val size: Size, val fps: Int) {
    override fun toString() = "${size.width}x${size.height} @ ${fps}fps (camera $cameraId)"
}

object HighSpeedModes {
    /** Every fixed-rate high-speed mode of every back camera. */
    fun all(ctx: Context): List<HighSpeedMode> {
        val cm = ctx.getSystemService(CameraManager::class.java)
        val out = ArrayList<HighSpeedMode>()
        for (id in cm.cameraIdList) {
            val ch = cm.getCameraCharacteristics(id)
            if (ch.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue
            val caps = ch.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: continue
            if (CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO !in caps) continue
            val map = ch.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: continue
            for (size in map.highSpeedVideoSizes) for (r in map.getHighSpeedVideoFpsRangesFor(size)) {
                if (r.lower == r.upper) out.add(HighSpeedMode(id, size, r.upper))
            }
        }
        return out.distinct()
    }

    /** Preference: 1080p240 > 720p240 > 1080p120 > highest fps. */
    fun best(ctx: Context): HighSpeedMode? {
        val all = all(ctx)
        fun find(w: Int, fps: Int) = all.firstOrNull { it.size.width == w && it.fps == fps }
        return find(1920, 240) ?: find(1280, 240) ?: find(1920, 120)
            ?: all.maxWithOrNull(compareBy<HighSpeedMode> { it.fps }.thenBy { it.size.width })
    }
}

/**
 * Preview + recording in one constrained high-speed session. The recorder writes into a
 * persistent input surface, so the session stays open between recordings.
 */
class HighSpeedRecorder(
    private val ctx: Context,
    val mode: HighSpeedMode,
    private val outDir: File,
    private val onError: (String) -> Unit,
) {
    private val thread = HandlerThread("camera").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }
    private val recorderSurface: Surface = MediaCodec.createPersistentInputSurface()
    private var device: CameraDevice? = null
    private var session: CameraConstrainedHighSpeedCaptureSession? = null
    private var preview: Surface? = null
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    var aeLocked = false
        private set
    var isRecording = false
        private set
    /** elapsedRealtime when the current file started. */
    var startedAtMs = 0L
        private set
    /** Rotation stored in the file's metadata (playback only; analysis uses raw frames). */
    var orientationHint = 0

    init {
        // the persistent surface needs one prepared recorder before the camera may use it
        val tmp = File(outDir, "init.mp4")
        newRecorder(tmp).apply { prepare(); release() }
        tmp.delete()
    }

    private fun newRecorder(out: File): MediaRecorder {
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
        r.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setOutputFile(out.absolutePath)
        r.setVideoEncodingBitRate(if (mode.size.width >= 1920) 50_000_000 else 30_000_000)
        r.setVideoFrameRate(mode.fps)
        r.setCaptureRate(mode.fps.toDouble())
        r.setVideoSize(mode.size.width, mode.size.height)
        r.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        r.setInputSurface(recorderSurface)
        r.setOrientationHint(orientationHint)
        return r
    }

    @SuppressLint("MissingPermission")
    fun open(texture: SurfaceTexture) {
        texture.setDefaultBufferSize(mode.size.width, mode.size.height)
        preview = Surface(texture)
        val cm = ctx.getSystemService(CameraManager::class.java)
        cm.openCamera(mode.cameraId, executor, object : CameraDevice.StateCallback() {
            override fun onOpened(d: CameraDevice) { device = d; createSession() }
            override fun onDisconnected(d: CameraDevice) { d.close(); device = null }
            override fun onError(d: CameraDevice, error: Int) { d.close(); device = null; onError("카메라 오류 $error") }
        })
    }

    private fun createSession() {
        val d = device ?: return
        val outs = listOf(OutputConfiguration(preview!!), OutputConfiguration(recorderSurface))
        val cfg = SessionConfiguration(SessionConfiguration.SESSION_HIGH_SPEED, outs, executor,
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(s: CameraCaptureSession) {
                    session = s as CameraConstrainedHighSpeedCaptureSession
                    repeat()
                }
                override fun onConfigureFailed(s: CameraCaptureSession) { onError("고속 촬영 세션을 만들지 못했습니다 ($mode)") }
            })
        d.createCaptureSession(cfg)
    }

    private fun repeat() {
        val d = device ?: return
        val s = session ?: return
        val b = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
        b.addTarget(preview!!)
        b.addTarget(recorderSurface)
        b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(mode.fps, mode.fps))
        b.set(CaptureRequest.CONTROL_AE_LOCK, aeLocked)
        s.setRepeatingBurst(s.createHighSpeedRequestList(b.build()), null, handler)
    }

    /** Locks or unlocks auto exposure (lock it before the golfer steps in). */
    fun setAeLock(lock: Boolean) { aeLocked = lock; handler.post { runCatching { repeat() } } }

    fun start() {
        val f = File(outDir, "putt_${System.currentTimeMillis()}.mp4")
        val r = newRecorder(f)
        r.prepare()
        r.start()
        startedAtMs = android.os.SystemClock.elapsedRealtime()
        recorder = r; file = f; isRecording = true
    }

    /** Sensor orientation of this camera (degrees). */
    fun sensorOrientation(): Int = ctx.getSystemService(CameraManager::class.java)
        .getCameraCharacteristics(mode.cameraId).get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

    /** Stops recording and returns the file. */
    fun stop(): File? {
        val r = recorder ?: return null
        isRecording = false
        val ok = runCatching { r.stop() }.isSuccess
        r.release(); recorder = null
        return if (ok) file else null
    }

    fun close() {
        runCatching { recorder?.stop() }; recorder?.release(); recorder = null
        runCatching { session?.close() }; session = null
        device?.close(); device = null
        preview?.release(); preview = null
        recorderSurface.release()
        thread.quitSafely()
    }
}
