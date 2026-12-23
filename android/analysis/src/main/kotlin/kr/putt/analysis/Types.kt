package kr.putt.analysis

import org.opencv.core.Mat

/** One decoded video frame. [bgr] is owned by the source and valid until the next call. */
class Frame(val index: Int, val timeSec: Double, val bgr: Mat)

/** Sequential frame reader (Android: MediaCodec, desktop: ffmpeg pipe). */
interface FrameSource : AutoCloseable {
    val width: Int
    val height: Int
    /** Real capture rate (240 for slow motion), used to convert frame index to real time. */
    val captureFps: Double
    /** Next frame, or null at the end. When [decodePixels] is false the frame may carry an empty Mat. */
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
    val calibSampleEvery: Int = 8,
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
)

data class AnalysisResult(
    val putts: List<PuttResult>,
    val markersFound: Map<Int, Int>,
    val cameraHeightMm: Double?,
    val scaleFromTape: Double?,
    val message: String?,
)

class AnalysisException(msg: String) : Exception(msg)
