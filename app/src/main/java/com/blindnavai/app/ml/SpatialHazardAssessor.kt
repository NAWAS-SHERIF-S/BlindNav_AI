package com.blindnavai.app.ml

/**
 * Pure Kotlin spatial analyzer converting normalized bounding boxes into left/center/right
 * regions, uncalibrated visual prominence levels, and conservative obstacle announcements.
 *
 * Monocular 2D object detection cannot reliably determine metric distance; bounding-box
 * size is used strictly as an uncalibrated visual prominence heuristic.
 */
object SpatialHazardAssessor {

    private val relevantMobilityClasses = setOf(
        "person",
        "bicycle",
        "car",
        "motorcycle",
        "bus",
        "train",
        "truck",
        "dog",
        "cat",
        "chair",
        "couch",
        "bed",
        "dining table",
        "bench",
        "potted plant",
        "tv",
        "laptop",
        "refrigerator",
        "oven",
        "microwave",
        "sink",
        "backpack",
        "suitcase",
        "stop sign",
        "traffic light",
        "fire hydrant"
    )

    fun isRelevantObstacleClass(label: String): Boolean =
        label.lowercase() in relevantMobilityClasses

    fun normalizeBox(
        leftPx: Float,
        topPx: Float,
        rightPx: Float,
        bottomPx: Float,
        imageWidth: Int,
        imageHeight: Int
    ): NormalizedBox {
        if (imageWidth <= 0 || imageHeight <= 0) {
            return NormalizedBox(0f, 0f, 0f, 0f)
        }
        val l = (leftPx / imageWidth).coerceIn(0f, 1f)
        val t = (topPx / imageHeight).coerceIn(0f, 1f)
        val r = (rightPx / imageWidth).coerceIn(0f, 1f)
        val b = (bottomPx / imageHeight).coerceIn(0f, 1f)
        return NormalizedBox(
            left = minOf(l, r),
            top = minOf(t, b),
            right = maxOf(l, r),
            bottom = maxOf(t, b)
        )
    }

    fun classifyZone(centerXNormalized: Float): SpatialZone {
        return when {
            centerXNormalized < 0.35f -> SpatialZone.LEFT
            centerXNormalized > 0.65f -> SpatialZone.RIGHT
            else -> SpatialZone.CENTER
        }
    }

    /**
     * Evaluates uncalibrated 2D visual prominence from frame coverage and object class.
     * Does NOT estimate physical distance.
     */
    fun classifyVisualProminence(box: NormalizedBox, label: String): HazardUrgency {
        val area = box.areaRatio
        val height = box.height
        val lowerEdge = box.bottom
        val isRelevant = isRelevantObstacleClass(label)

        return when {
            area >= 0.22f || height >= 0.62f || (lowerEdge >= 0.90f && area >= 0.12f) ->
                HazardUrgency.IMMEDIATE

            area >= 0.06f || height >= 0.30f || (isRelevant && area >= 0.035f) ->
                HazardUrgency.NEAR

            else -> HazardUrgency.FAR
        }
    }

    fun buildSpokenAlert(
        label: String,
        zone: SpatialZone
    ): String {
        val cleanLabel = label.trim().replaceFirstChar { it.uppercase() }
        return "$cleanLabel detected ${zone.spokenPhrase}."
    }

    fun assess(
        rawDetections: List<RawObjectDetection>,
        imageWidth: Int,
        imageHeight: Int,
        timestampMs: Long = 0L
    ): List<DetectedObstacle> {
        return rawDetections
            .map { raw ->
                val box = normalizeBox(
                    leftPx = raw.left,
                    topPx = raw.top,
                    rightPx = raw.right,
                    bottomPx = raw.bottom,
                    imageWidth = imageWidth,
                    imageHeight = imageHeight
                )
                val zone = classifyZone(box.centerX)
                val urgency = classifyVisualProminence(box, raw.label)
                val spoken = buildSpokenAlert(raw.label, zone)
                DetectedObstacle(
                    label = raw.label,
                    confidence = raw.confidence,
                    box = box,
                    zone = zone,
                    urgency = urgency,
                    spokenAlert = spoken,
                    timestampMs = timestampMs
                )
            }
            .sortedWith(
                compareByDescending<DetectedObstacle> { it.zone == SpatialZone.CENTER }
                    .thenByDescending { it.urgency.priorityScore }
                    .thenByDescending { isRelevantObstacleClass(it.label) }
                    .thenByDescending { it.box.areaRatio }
                    .thenByDescending { it.confidence }
            )
    }
}

data class RawObjectDetection(
    val label: String,
    val confidence: Float,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)
