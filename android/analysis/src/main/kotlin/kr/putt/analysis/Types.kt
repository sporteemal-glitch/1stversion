package kr.putt.analysis

import org.opencv.core.Mat

/**
 * Pixel access to one decoded frame, valid until the source's next call.
 * Only the parts the analysis needs are converted: the grey (luma) image for markers and
 * small colour crops around the ball.
 */
interface FrameData {
    /** Full-frame 8-bit grey image into [out]. */
    fun gray(out: Mat)
    /** BGR crop (x, y, w, h even) into [out]. */
    fun cropBgr(x: Int, y: Int, w: Int, h: Int, out: Mat)
}

class Frame(val index: Int, val timeSec: Double, val data: FrameData?)

/** Sequential frame reader (Android: MediaCodec, desktop: ffmpeg pipe). */
interface FrameSource : AutoCloseable {
    val width: Int
    val height: Int
    /** Real capture rate (240 for slow motion), used to convert frame index to real time. */
    val captureFps: Double
    /** Number of frames if known without decoding (for progress). */
    val frameCount: Int?
    /** Next frame, or null at the end. When [decodePixels] is false the frame carries no pixels. */
    fun next(decodePixels: Boolean = true): Frame?
}

/** Physical layout entered by the user (tape measure), in mm. Optional. */
data class TapeDistances(
    val d01: Double? = null, val d12: Double? = null, val d23: Double? = null,
    val d30: Double? = null, val d02: Double? = null,
) {
    fun pairs(): List<Triple<Int, Int, Double>> = listOfNotNull(
        d01?.let { Triple(0, 1, it) }, d12?.let { Triple(1, 2, it) }, d23?.let { Triple(2, 3, it) },
        d30?.let { Triple(3, 0, it) }, d02?.let { Triple(0, 2, it) },
    )
}

data class AnalysisConfig(
    val markerSizeMm: Double = 100.0,
    /** Focal length in pixels; null = 0.651 x image width (estimated for the Galaxy 1x lens). */
    val focalPx: Double? = null,
    val tape: TapeDistances = TapeDistances(),
    val calibSampleEvery: Int = 4,
    /** Calibrate as soon as every marker has been seen this many times. */
    val calibEnoughDetections: Int = 30,
)

data class TrackPoint(val tSec: Double, val xMm: Double, val yMm: Double, val dMm: Double, val u: Double, val v: Double)

data class PuttResult(
    val impactTimeSec: Double,
    /** Positive = left of the marker axis (golfer side for a right-handed golfer). */
    val startDirectionDeg: Double,
    val launchSpeedMps: Double,
    /** Average deceleration over 20..500 mm. */
    val launchDecelMps2: Double,
    val skidDistanceMm: Double?,
    val speedAtSkidEndMps: Double?,
    val skidDecelMps2: Double?,
    val rollDecelMps2: Double?,
    /** Distance seen on screen. */
    val trackedDistanceMm: Double,
    val stoppedInView: Boolean,
    /** Total roll distance: measured if stopped in view, else estimated from the roll deceleration. */
    val totalDistanceMm: Double?,
    val fitRmsMm: Double,
    val ballPx: Double,
    val track: List<TrackPoint>,
    /** Speed (m/s) at distance (mm), local quadratic fit over +-60 mm: (d, v) pairs. */
    val speedProfile: List<DoubleArray> = emptyList(),
)

data class AnalysisResult(
    val putts: List<PuttResult>,
    val markersFound: Map<Int, Int>,
    val cameraHeightMm: Double?,
    val scaleFromTape: Double?,
    val message: String?,
)

class AnalysisException(msg: String) : Exception(msg)
