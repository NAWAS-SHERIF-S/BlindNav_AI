package com.blindnavai.app.ml

enum class SpatialZone(val spokenPhrase: String) {
    LEFT("on the left"),
    CENTER("ahead"),
    RIGHT("on the right")
}

/**
 * Uncalibrated visual prominence heuristic derived from 2D bounding-box coverage
 * and object relevance. Monocular 2D object detection CANNOT determine true distance.
 */
enum class HazardUrgency(val priorityScore: Int, val displayLabel: String) {
    IMMEDIATE(3, "High visual prominence"),
    NEAR(2, "Moderate visual prominence"),
    FAR(1, "Low visual prominence")
}

enum class DetectorDelegate(val displayName: String) {
    CPU("CPU"),
    GPU("GPU")
}

sealed class DetectorStatus {
    data object Uninitialized : DetectorStatus()
    data class Ready(
        val delegate: DetectorDelegate,
        val note: String? = null
    ) : DetectorStatus()

    data class Error(val message: String) : DetectorStatus()
}

data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) / 2f
    val areaRatio: Float get() = (width * height).coerceIn(0f, 1f)
}

data class DetectedObstacle(
    val label: String,
    val confidence: Float,
    val box: NormalizedBox,
    val zone: SpatialZone,
    val urgency: HazardUrgency,
    val spokenAlert: String,
    val timestampMs: Long = 0L,
    val stabilityHits: Int = 1
)

data class ObstacleAnalysisResult(
    val obstacles: List<DetectedObstacle>,
    val primaryAlert: DetectedObstacle?,
    val inferenceTimeMs: Long,
    val timestampMs: Long,
    val imageWidth: Int,
    val imageHeight: Int,
    val delegateUsed: DetectorDelegate = DetectorDelegate.CPU
)

data class RecognizedTextResult(
    val fullText: String,
    val blocks: List<String>,
    val inferenceTimeMs: Long,
    val detectedMultiColumn: Boolean = false,
    val supportedScript: String = "Latin script (offline bundled)"
)
