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
import kr.putt.analysis.FrameData
import kr.putt.analysis.FrameSource
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Decodes a video file frame by frame (hardware MediaCodec) into BGR Mats.
 * Real capture rate: the slow-motion tag (com.android.capture.fps) when present, else the
 * average rate of the sample timestamps (a file recorded by this app at 240 fps).
 */
/** [startSec]: skip everything before this file time (decoding starts at the previous key frame). */
class MediaCodecFrameSource(ctx: Context, uri: Uri, private val startSec: Double = 0.0) : FrameSource {
    private val extractor = MediaExtractor()
    private val codec: MediaCodec
    override val width: Int
    override val height: Int
    override val captureFps: Double
    override val frameCount: Int
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var tsFpsVal = 30.0
    /** Frames missing from the file (recorder drops), from the timestamp gaps. */
    var droppedFrames = 0
        private set
    private var firstPtsUs = 0L
    private var heldIndex = -1
    private var heldImage: Image? = null
    private val yuv = Mat()
    private var rowBuf = ByteArray(0)
    private var i420 = ByteArray(0)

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
        // nominal frame interval = median timestamp step; the whole-file average is wrong when the
        // recorder drops frames (a 4-frame drop every ~0.4 s made speeds 3.9 % too high)
        val ts = ArrayList<Long>(8192)
        while (true) {
            val t = extractor.sampleTime
            if (t < 0) break
            ts.add(t)
            extractor.advance()
        }
        extractor.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        ts.sort()
        val n = ts.size
        val first = ts.firstOrNull() ?: 0L
        frameCount = n
        val steps = (1 until n).map { ts[it] - ts[it - 1] }.filter { it > 0 }.sorted()
        val dtUs = steps.getOrNull(steps.size / 2)?.toDouble()
        val tsFps = if (dtUs != null && dtUs > 0) 1e6 / dtUs else 30.0
        tsFpsVal = tsFps
        droppedFrames = if (dtUs != null && n > 1) maxOf(0, Math.round((ts.last() - first) / dtUs).toInt() + 1 - n) else 0
        firstPtsUs = maxOf(first, 0L)
        if (startSec > 0) extractor.seekTo(firstPtsUs + (startSec * 1e6).toLong(), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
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
    }

    private val data = object : FrameData {
        override fun gray(out: Mat) {
            val p = heldImage!!.planes[0]
            out.create(height, width, CvType.CV_8UC1)
            if (rowBuf.size < width * height) rowBuf = ByteArray(width * height)
            val b = p.buffer
            for (r in 0 until height) { b.position(r * p.rowStride); b.get(rowBuf, r * width, width) }
            out.put(0, 0, rowBuf)
        }

        /** Crop of the YUV_420_888 image (any strides) -> I420 -> BGR. */
        override fun cropBgr(x: Int, y: Int, w: Int, h: Int, out: Mat) {
            val planes = heldImage!!.planes
            val need = w * h * 3 / 2
            if (i420.size < need) i420 = ByteArray(need)
            var pos = 0
            val yp = planes[0]; val yb = yp.buffer
            for (r in y until y + h) { yb.position(r * yp.rowStride + x); yb.get(i420, pos, w); pos += w }
            for (pi in 1..2) {
                val pl = planes[pi]; val b = pl.buffer
                val ps = pl.pixelStride; val rs = pl.rowStride
                val cw = w / 2
                val span = (cw - 1) * ps + 1
                if (rowBuf.size < span) rowBuf = ByteArray(maxOf(span, width * height))
                for (r in y / 2 until (y + h) / 2) {
                    val start = r * rs + (x / 2) * ps
                    b.position(start)
                    if (ps == 1) { b.get(i420, pos, cw); pos += cw }
                    else {
                        b.get(rowBuf, 0, minOf(span, b.limit() - start))
                        for (c in 0 until cw) i420[pos++] = rowBuf[c * ps]
                    }
                }
            }
            yuv.create(h * 3 / 2, w, CvType.CV_8UC1)
            yuv.put(0, 0, i420, 0, need)
            Imgproc.cvtColor(yuv, out, Imgproc.COLOR_YUV2BGR_I420)
        }
    }

    private fun releaseHeld() {
        heldImage?.close(); heldImage = null
        if (heldIndex >= 0) { codec.releaseOutputBuffer(heldIndex, false); heldIndex = -1 }
    }

    override fun next(decodePixels: Boolean): Frame? {
        releaseHeld()
        while (!outputDone) {
            // feed every free input buffer without waiting
            while (!inputDone) {
                val ii = codec.dequeueInputBuffer(0)
                if (ii < 0) break
                run {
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
            val oi = codec.dequeueOutputBuffer(info, 2000)
            if (oi >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                // frames before the requested start: decoded (needed for the reference chain) but skipped
                if (info.size > 0 && startSec > 0 && info.presentationTimeUs - firstPtsUs < (startSec * 1e6).toLong()) {
                    codec.releaseOutputBuffer(oi, false)
                    continue
                }
                if (info.size > 0) {
                    var d: FrameData? = null
                    if (decodePixels) {
                        heldImage = codec.getOutputImage(oi)
                        heldIndex = oi
                        if (heldImage != null) d = data
                    } else codec.releaseOutputBuffer(oi, false)
                    if (d == null && heldIndex >= 0) releaseHeld()
                    // index from the timestamp, so a late start keeps the file's own frame numbers
                    val index = Math.round((info.presentationTimeUs - firstPtsUs) * tsFpsVal / 1e6).toInt()
                    return Frame(index, index / captureFps, d)
                }
                codec.releaseOutputBuffer(oi, false)
            }
        }
        return null
    }

    override fun close() {
        releaseHeld()
        runCatching { codec.stop() }
        codec.release()
        extractor.release()
    }
}
