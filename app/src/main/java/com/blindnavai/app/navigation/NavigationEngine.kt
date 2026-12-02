package com.blindnavai.app.navigation

import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.ml.DetectedObstacle
import com.blindnavai.app.ml.FrameQualityStatus
import com.blindnavai.app.ml.HazardUrgency
import com.blindnavai.app.ml.NormalizedBox
import com.blindnavai.app.ml.SpatialHazardAssessor
import com.blindnavai.app.ml.SpatialZone
import com.blindnavai.app.utilities.SafetyConstants

enum class CameraHealthState {
    OK,
    UNAVAILABLE,
    STALE,
    TOO_DARK,
    LOW_CONTRAST_OR_BLOCKED,
    BLURRY
}

enum class HapticTriggerMode {
    OFF,
    PROMINENT_ONLY,
    ALL_DETECTIONS
}

data class NavigationEngineConfig(
    val minConfidenceThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
    val minStableHits: Int = 2,
    val trackExpiryMs: Long = 1200L,
    val smoothingAlpha: Float = 0.55f,
    val perObjectCooldownMs: Long = SafetyConstants.DEFAULT_ANNOUNCE_COOLDOWN_MS,
    val globalCooldownMs: Long = 1100L,
    val identicalRepeatCooldownMs: Long = 6000L,
    val cameraHealthCooldownMs: Long = 6000L,
    val autoAnnounce: Boolean = true,
    val hapticTriggerMode: HapticTriggerMode = HapticTriggerMode.ALL_DETECTIONS
)

data class NavigationAnnouncement(
    val text: String,
    val priority: SpeechPriority,
    val hapticPattern: HapticPattern?,
    val obstacle: DetectedObstacle? = null
)

data class NavigationDecision(
    val isActive: Boolean,
    val isMuted: Boolean,
    val stableObstacles: List<DetectedObstacle>,
    val primaryObstacle: DetectedObstacle?,
    val statusText: String,
    val cameraHealth: CameraHealthState,
    val announcementToSpeak: NavigationAnnouncement?,
    val hapticPattern: HapticPattern?
)

/**
 * Intelligent obstacle awareness engine that transforms genuine ML object detections into
 * temporally smoothed, prioritized, non-repetitive spatial audio and haptic cues.
 *
 * Safety boundaries:
 * - Never claims a path is safe or clear when no object is detected.
 * - Never issues instructions to cross roads, step forward, or turn.
 * - Uses 2D bounding-box size strictly as an uncalibrated visual prominence heuristic, never
 *   as metric distance.
 */
class NavigationEngine {

    private data class TrackState(
        val key: String,
        val label: String,
        val smoothedConfidence: Float,
        val smoothedBox: NormalizedBox,
        val zone: SpatialZone,
        val hitCount: Int,
        val lastSeenMs: Long
    )

    private val tracks = mutableMapOf<String, TrackState>()
    private val lastObjectAnnouncementMs = mutableMapOf<String, Long>()
    private var lastGlobalAnnouncementMs: Long = 0L
    private var lastAnnouncementText: String = ""
    private var lastCameraHealthAlertMs: Long = 0L

    private var isRunning: Boolean = true
    private var isMuted: Boolean = false

    @Synchronized
    fun start() {
        isRunning = true
    }

    @Synchronized
    fun stop() {
        isRunning = false
        tracks.clear()
    }

    @Synchronized
    fun setMuted(muted: Boolean) {
        isMuted = muted
    }

    @Synchronized
    fun isRunning(): Boolean = isRunning

    @Synchronized
    fun isMuted(): Boolean = isMuted

    @Synchronized
    fun getLastAnnouncementText(): String = lastAnnouncementText

    @Synchronized
    fun reset() {
        tracks.clear()
        lastObjectAnnouncementMs.clear()
        lastGlobalAnnouncementMs = 0L
        lastCameraHealthAlertMs = 0L
        lastAnnouncementText = ""
    }

    @Synchronized
    fun processDetections(
        detections: List<DetectedObstacle>,
        frameQuality: FrameQualityStatus,
        timestampMs: Long,
        config: NavigationEngineConfig = NavigationEngineConfig()
    ): NavigationDecision {
        if (!isRunning) {
            return NavigationDecision(
                isActive = false,
                isMuted = isMuted,
                stableObstacles = emptyList(),
                primaryObstacle = null,
                statusText = "Navigation assistant stopped.",
                cameraHealth = CameraHealthState.OK,
                announcementToSpeak = null,
                hapticPattern = null
            )
        }

        expireStaleTracks(timestampMs, config.trackExpiryMs)

        // 1. Confidence filtering
        val filtered = detections.filter { it.confidence >= config.minConfidenceThreshold }

        // 2. Temporal smoothing across consecutive/recent frames
        val seenKeysThisFrame = mutableSetOf<String>()
        for (det in filtered) {
            val zone = SpatialHazardAssessor.classifyZone(det.box.centerX)
            val key = "${det.label.lowercase()}_${zone.name}"
            seenKeysThisFrame.add(key)

            val previous = tracks[key]
            val alpha = config.smoothingAlpha.coerceIn(0.1f, 1f)
            if (previous == null) {
                tracks[key] = TrackState(
                    key = key,
                    label = det.label,
                    smoothedConfidence = det.confidence,
                    smoothedBox = det.box,
                    zone = zone,
                    hitCount = 1,
                    lastSeenMs = timestampMs
                )
            } else {
                val blendedBox = NormalizedBox(
                    left = blend(previous.smoothedBox.left, det.box.left, alpha),
                    top = blend(previous.smoothedBox.top, det.box.top, alpha),
                    right = blend(previous.smoothedBox.right, det.box.right, alpha),
                    bottom = blend(previous.smoothedBox.bottom, det.box.bottom, alpha)
                )
                val updatedZone = SpatialHazardAssessor.classifyZone(blendedBox.centerX)
                tracks[key] = TrackState(
                    key = key,
                    label = det.label,
                    smoothedConfidence = blend(previous.smoothedConfidence, det.confidence, alpha),
                    smoothedBox = blendedBox,
                    zone = updatedZone,
                    hitCount = previous.hitCount + 1,
                    lastSeenMs = timestampMs
                )
            }
        }

        // Tracks not observed in this frame decay if they had only 1 hit (prevents stale flicker)
        val iterator = tracks.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in seenKeysThisFrame && entry.value.hitCount < config.minStableHits) {
                iterator.remove()
            }
        }

        // 3. Promote temporally stable detections & prioritize center + relevant + prominent
        val requiredHits = config.minStableHits.coerceAtLeast(1)
        val stableObstacles = tracks.values
            .filter { it.hitCount >= requiredHits && (timestampMs - it.lastSeenMs) <= config.trackExpiryMs }
            .map { track ->
                val prominence = SpatialHazardAssessor.classifyVisualProminence(track.smoothedBox, track.label)
                val spoken = SpatialHazardAssessor.buildSpokenAlert(track.label, track.zone)
                DetectedObstacle(
                    label = track.label,
                    confidence = track.smoothedConfidence,
                    box = track.smoothedBox,
                    zone = track.zone,
                    urgency = prominence,
                    spokenAlert = spoken,
                    timestampMs = timestampMs,
                    stabilityHits = track.hitCount
                )
            }
            .sortedWith(
                compareByDescending<DetectedObstacle> { it.zone == SpatialZone.CENTER }
                    .thenByDescending { it.urgency.priorityScore }
                    .thenByDescending { SpatialHazardAssessor.isRelevantObstacleClass(it.label) }
                    .thenByDescending { it.stabilityHits }
                    .thenByDescending { it.box.areaRatio }
                    .thenByDescending { it.confidence }
            )

        val primary = stableObstacles.firstOrNull()
        val cameraHealth = when (frameQuality) {
            FrameQualityStatus.OK -> CameraHealthState.OK
            FrameQualityStatus.TOO_DARK -> CameraHealthState.TOO_DARK
            FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED -> CameraHealthState.LOW_CONTRAST_OR_BLOCKED
            FrameQualityStatus.BLURRY -> CameraHealthState.BLURRY
        }

        if (primary == null) {
            val healthPrompt = when (frameQuality) {
                FrameQualityStatus.TOO_DARK ->
                    "Camera view is too dark or covered. Turn on the flashlight or uncover the lens."
                FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED ->
                    "Camera view lacks detail or may be obstructed."
                FrameQualityStatus.BLURRY ->
                    "Camera view appears blurry. Hold the camera steady."
                FrameQualityStatus.OK -> null
            }

            val announcement = if (healthPrompt != null && !isMuted && config.autoAnnounce) {
                if (canEmitCameraHealthAlert(timestampMs, config.cameraHealthCooldownMs)) {
                    lastCameraHealthAlertMs = timestampMs
                    lastAnnouncementText = healthPrompt
                    NavigationAnnouncement(
                        text = healthPrompt,
                        priority = SpeechPriority.SYSTEM,
                        hapticPattern = null
                    )
                } else {
                    null
                }
            } else {
                null
            }

            val status = healthPrompt
                ?: "No recognized objects detected. Monocular camera cannot measure distance; continue using your white cane or guide dog."

            return NavigationDecision(
                isActive = true,
                isMuted = isMuted,
                stableObstacles = emptyList(),
                primaryObstacle = null,
                statusText = status,
                cameraHealth = cameraHealth,
                announcementToSpeak = announcement,
                hapticPattern = null
            )
        }

        // 4. Per-object cooldown + global anti-spam + identical repeat suppression:
        //    Select the highest-priority stable obstacle that is eligible to announce so a
        //    cooled-down object in one region does not silence a new object in another region.
        val announceCandidate = stableObstacles.firstOrNull { candidate ->
            val key = "${candidate.label.lowercase()}_${candidate.zone.name}"
            canAnnounceObject(
                objectKey = key,
                candidateText = candidate.spokenAlert,
                timestampMs = timestampMs,
                config = config
            )
        }

        val hapticPattern = if (announceCandidate != null) {
            determineHapticPattern(announceCandidate, config.hapticTriggerMode)
        } else {
            null
        }

        val announcement = if (announceCandidate != null) {
            val objectKey = "${announceCandidate.label.lowercase()}_${announceCandidate.zone.name}"
            lastObjectAnnouncementMs[objectKey] = timestampMs
            lastGlobalAnnouncementMs = timestampMs
            lastAnnouncementText = announceCandidate.spokenAlert
            if (!isMuted && config.autoAnnounce) {
                NavigationAnnouncement(
                    text = announceCandidate.spokenAlert,
                    priority = if (announceCandidate.zone == SpatialZone.CENTER &&
                        announceCandidate.urgency == HazardUrgency.IMMEDIATE
                    ) {
                        SpeechPriority.CRITICAL_SAFETY
                    } else {
                        SpeechPriority.NAVIGATION
                    },
                    hapticPattern = hapticPattern,
                    obstacle = announceCandidate
                )
            } else {
                null
            }
        } else {
            null
        }

        return NavigationDecision(
            isActive = true,
            isMuted = isMuted,
            stableObstacles = stableObstacles,
            primaryObstacle = primary,
            statusText = announceCandidate?.spokenAlert ?: primary.spokenAlert,
            cameraHealth = cameraHealth,
            announcementToSpeak = announcement,
            hapticPattern = hapticPattern
        )
    }

    @Synchronized
    fun onCameraUnavailable(
        timestampMs: Long,
        cooldownMs: Long = 6000L
    ): NavigationAnnouncement? {
        if (isMuted || !canEmitCameraHealthAlert(timestampMs, cooldownMs)) {
            return null
        }
        lastCameraHealthAlertMs = timestampMs
        val text = "Camera view unavailable."
        lastAnnouncementText = text
        return NavigationAnnouncement(
            text = text,
            priority = SpeechPriority.SYSTEM,
            hapticPattern = HapticPattern.ERROR
        )
    }

    @Synchronized
    fun onCameraStale(
        timestampMs: Long,
        cooldownMs: Long = 6000L
    ): NavigationAnnouncement? {
        if (!isRunning || isMuted || !canEmitCameraHealthAlert(timestampMs, cooldownMs)) {
            return null
        }
        lastCameraHealthAlertMs = timestampMs
        val text = "Camera input appears stalled. Check that the camera is active."
        lastAnnouncementText = text
        return NavigationAnnouncement(
            text = text,
            priority = SpeechPriority.SYSTEM,
            hapticPattern = HapticPattern.ERROR
        )
    }

    private fun expireStaleTracks(nowMs: Long, expiryMs: Long) {
        val iterator = tracks.entries.iterator()
        while (iterator.hasNext()) {
            if ((nowMs - iterator.next().value.lastSeenMs) > expiryMs) {
                iterator.remove()
            }
        }
    }

    private fun canAnnounceObject(
        objectKey: String,
        candidateText: String,
        timestampMs: Long,
        config: NavigationEngineConfig
    ): Boolean {
        if (lastGlobalAnnouncementMs > 0L &&
            (timestampMs - lastGlobalAnnouncementMs) < config.globalCooldownMs
        ) {
            return false
        }

        val lastForObject = lastObjectAnnouncementMs[objectKey]
        if (lastForObject != null &&
            (timestampMs - lastForObject) < config.perObjectCooldownMs
        ) {
            return false
        }

        if (candidateText == lastAnnouncementText &&
            lastGlobalAnnouncementMs > 0L &&
            (timestampMs - lastGlobalAnnouncementMs) < config.identicalRepeatCooldownMs
        ) {
            return false
        }

        return true
    }

    private fun canEmitCameraHealthAlert(nowMs: Long, cooldownMs: Long): Boolean {
        return lastCameraHealthAlertMs == 0L || (nowMs - lastCameraHealthAlertMs) >= cooldownMs
    }

    private fun determineHapticPattern(
        obstacle: DetectedObstacle,
        mode: HapticTriggerMode
    ): HapticPattern? {
        return when (mode) {
            HapticTriggerMode.OFF -> null
            HapticTriggerMode.PROMINENT_ONLY -> {
                if (obstacle.urgency == HazardUrgency.IMMEDIATE &&
                    obstacle.zone == SpatialZone.CENTER
                ) {
                    HapticPattern.IMMEDIATE_HAZARD
                } else {
                    null
                }
            }

            HapticTriggerMode.ALL_DETECTIONS -> {
                when {
                    obstacle.urgency == HazardUrgency.IMMEDIATE &&
                        obstacle.zone == SpatialZone.CENTER -> HapticPattern.IMMEDIATE_HAZARD
                    obstacle.urgency != HazardUrgency.FAR ||
                        obstacle.zone == SpatialZone.CENTER -> HapticPattern.NEAR_OBSTACLE
                    else -> HapticPattern.CONFIRMATION
                }
            }
        }
    }

    private fun blend(old: Float, new: Float, alpha: Float): Float =
        old * (1f - alpha) + new * alpha
}
