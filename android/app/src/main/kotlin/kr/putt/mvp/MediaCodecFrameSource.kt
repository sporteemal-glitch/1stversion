package kr.putt.mvp

import android.content.Context
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kr.putt.analysis.Frame
import kr.putt.analysis.FrameSource
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Decodes a video file frame by frame (hardware MediaCodec) into BGR Mats.
 * Real capture rate: the slow-motion tag (com.android.capture.fps) when present, else the
 * average rate of the sample timestamps (a file recorded by this app at 240 fps).
 */
class MediaCodecFrameSource(ctx: Context, uri: Uri) : FrameSource {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    override val width: Int
    override val height: Int
    override val captureFps: Double
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var index = 0
    private val yuv: Mat
    private val bgr: Mat
    private val yuvBytes: ByteArray

    init {
        extractor.setDataSource(ctx, uri, null)
        var track = -1
        for (i in 0 until extractor.trackCount) {
            val m = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("video/")) { track = i; break }
        }
        require(track >= 0) { "영상 트랙이 없습니다" }
        // average timestamp rate (no decoding)
        extractor.selectTrack(track)
        var n = 0; var first = -1L; var last = -1L
        while (true) {
            val ts = extractor.sampleTime
            if (ts < 0) break
            if (first < 0) first = ts
            last = ts; n++
            extractor.advance()
        }
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val tsFps = if (n > 1 && last > first) (n - 1) * 1e6 / (last - first) else 30.0
        val tagFps = runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(ctx, uri)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull()
            } finally { r.release() }
        }.getOrNull()
        captureFps = if (tagFps != null && tagFps > tsFps + 1) tagFps else tsFps

        val format = extractor.getTrackFormat(track)
        width = format.getInteger(MediaFormat.KEY_WIDTH)
        height = format.getInteger(MediaFormat.KEY_HEIGHT)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(format, null, null, 0)
        codec.start()
        yuvBytes = ByteArray(width * height * 3 / 2)
        yuv = Mat(height * 3 / 2, width, CvType.CV_8UC1)
        bgr = Mat(height, width, CvType.CV_8UC3)
    }

    override fun next(decodePixels: Boolean): Frame? {
        while (!outputDone) {
            if (!inputDone) {
                val ii = codec.dequeueInputBuffer(5000)
                if (ii >= 0) {
                    val buf = codec.getInputBuffer(ii)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(ii, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val oi = codec.dequeueOutputBuffer(info, 5000)
            if (oi >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                if (info.size > 0) {
                    if (decodePixels) codec.getOutputImage(oi)?.let { toBgr(it); it.close() }
                    codec.releaseOutputBuffer(oi, false)
                    val f = Frame(index, index / captureFps, bgr)
                    index++
                    return f
                }
                codec.releaseOutputBuffer(oi, false)
            }
        }
        return null
    }

    /** YUV_420_888 (any strides) -> I420 bytes -> BGR. */
    private fun toBgr(img: Image) {
        val w = width; val h = height
        val planes = img.planes
        var pos = 0
        val y = planes[0]
        val yb = y.buffer
        for (r in 0 until h) {
            yb.position(r * y.rowStride)
            yb.get(yuvBytes, pos, w)
            pos += w
        }
        for (p in 1..2) {
            val pl = planes[p]
            val b = pl.buffer
            val ps = pl.pixelStride
            val rs = pl.rowStride
            for (r in 0 until h / 2) {
                val base = r * rs
                if (ps == 1) {
                    b.position(base); b.get(yuvBytes, pos, w / 2); pos += w / 2
                } else {
                    for (c in 0 until w / 2) { yuvBytes[pos++] = b.get(base + c * ps) }
                }
            }
        }
        yuv.put(0, 0, yuvBytes)
        Imgproc.cvtColor(yuv, bgr, Imgproc.COLOR_YUV2BGR_I420)
    }

    override fun close() {
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
    }
}
