package com.blindnavai.app.ui.viewmodel

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.camera.CameraSessionStatus
import com.blindnavai.app.camera.SharedCameraManager
import com.blindnavai.app.ml.DetectedObstacle
import com.blindnavai.app.ml.DetectorDelegate
import com.blindnavai.app.ml.DetectorStatus
import com.blindnavai.app.ml.FrameQualityAnalyzer
import com.blindnavai.app.ml.FrameRateCalculator
import com.blindnavai.app.navigation.CameraHealthState
import com.blindnavai.app.navigation.HapticTriggerMode
import com.blindnavai.app.navigation.NavigationEngine
import com.blindnavai.app.navigation.NavigationEngineConfig
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.CooldownTracker
import com.blindnavai.app.utilities.SafetyConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class NavigationUiState(
    val isScanningActive: Boolean = true,
    val isMuted: Boolean = false,
    val obstacles: List<DetectedObstacle> = emptyList(),
    val primaryAlertText: String = "Point rear camera ahead. Monocular detection cannot determine exact distance.",
    val lastAnnouncementText: String = "",
    val cameraHealth: CameraHealthState = CameraHealthState.OK,
    val inferenceTimeMs: Long = 0L,
    val processedFps: Float = 0f,
    val lastFrameTimestampMs: Long = 0L,
    val sourceImageWidth: Int = 0,
    val sourceImageHeight: Int = 0,
    val activeDelegate: DetectorDelegate = DetectorDelegate.CPU,
    val confidenceThreshold: Float = SafetyConstants.DEFAULT_OBSTACLE_CONFIDENCE,
    val errorMessage: String? = null
)

class NavigationAssistViewModel(
    private val container: AppContainer
) : ViewModel() {

    companion object {
        const val CAMERA_OWNER_ID = "navigation_assistant"
        private const val STALE_FRAME_THRESHOLD_MS = 3500L
    }

    val sharedCameraManager: SharedCameraManager = container.sharedCameraManager
    val cameraStatus: StateFlow<CameraSessionStatus> = sharedCameraManager.sessionStatus
    val detectorStatus: StateFlow<DetectorStatus> = container.obstacleDetector.status

    private val navigationEngine = NavigationEngine()
    private val frameRateCalculator = FrameRateCalculator()
    private val logCooldownTracker = CooldownTracker()

    private val _uiState = MutableStateFlow(
        NavigationUiState(isMuted = container.ttsManager.isMuted.value)
    )
    val uiState: StateFlow<NavigationUiState> = _uiState.asStateFlow()

    @Volatile
    private var engineConfig = NavigationEngineConfig()

    @Volatile
    private var preferHardwareAcceleration = false

    @Volatile
    private var lastFrameReceivedUptimeMs: Long = 0L

    init {
        navigationEngine.setMuted(container.ttsManager.isMuted.value)

        viewModelScope.launch {
            container.repository.userPreferences.collect { prefs ->
                preferHardwareAcceleration = prefs.useHardwareAcceleration
                engineConfig = NavigationEngineConfig(
                    minConfidenceThreshold = prefs.obstacleConfidenceThreshold,
                    perObjectCooldownMs = prefs.announceCooldownMs,
                    autoAnnounce = prefs.autoAnnounceObstacles,
                    hapticTriggerMode = if (prefs.hapticFeedbackEnabled) {
                        prefs.hapticTriggerMode
                    } else {
                        HapticTriggerMode.OFF
                    }
                )
                _uiState.update { it.copy(confidenceThreshold = prefs.obstacleConfidenceThreshold) }
            }
        }

        viewModelScope.launch {
            container.ttsManager.isMuted.collect { muted ->
                navigationEngine.setMuted(muted)
                _uiState.update { it.copy(isMuted = muted) }
            }
        }

        viewModelScope.launch {
            cameraStatus.collect { status ->
                when (status) {
                    is CameraSessionStatus.Active -> {
                        lastFrameReceivedUptimeMs = SystemClock.uptimeMillis()
                        _uiState.update {
                            it.copy(
                                cameraHealth = CameraHealthState.OK,
                                errorMessage = null
                            )
                        }
                    }

                    is CameraSessionStatus.Unavailable,
                    is CameraSessionStatus.Error -> {
                        val announcement = navigationEngine.onCameraUnavailable(
                            timestampMs = SystemClock.uptimeMillis()
                        )
                        val detail = when (status) {
                            is CameraSessionStatus.Unavailable -> status.reason
                            is CameraSessionStatus.Error -> status.message
                            else -> "Camera view unavailable."
                        }
                        _uiState.update {
                            it.copy(
                                cameraHealth = CameraHealthState.UNAVAILABLE,
                                obstacles = emptyList(),
                                primaryAlertText = "Camera view unavailable.",
                                errorMessage = detail
                            )
                        }
                        if (announcement != null) {
                            container.ttsManager.speak(
                                text = announcement.text,
                                priority = announcement.priority,
                                forceInterrupt = true
                            )
                            announcement.hapticPattern?.let { container.hapticFeedbackManager.vibrate(it) }
                        }
                    }

                    else -> Unit
                }
            }
        }

        // Watchdog detecting stale/stalled camera input while Active
        viewModelScope.launch {
            while (isActive) {
                delay(1500L)
                if (_uiState.value.isScanningActive &&
                    cameraStatus.value is CameraSessionStatus.Active &&
                    lastFrameReceivedUptimeMs > 0L
                ) {
                    val elapsed = SystemClock.uptimeMillis() - lastFrameReceivedUptimeMs
                    if (elapsed > STALE_FRAME_THRESHOLD_MS) {
                        val staleAlert = navigationEngine.onCameraStale(SystemClock.uptimeMillis())
                        _uiState.update {
                            it.copy(
                                cameraHealth = CameraHealthState.STALE,
                                primaryAlertText = "Camera input appears stalled. Check camera view."
                            )
                        }
                        if (staleAlert != null) {
                            container.ttsManager.speak(
                                text = staleAlert.text,
                                priority = staleAlert.priority,
                                forceInterrupt = true
                            )
                            staleAlert.hapticPattern?.let { container.hapticFeedbackManager.vibrate(it) }
                        }
                    }
                }
            }
        }
    }

    fun startNavigation() {
        if (_uiState.value.isScanningActive) return
        navigationEngine.start()
        lastFrameReceivedUptimeMs = SystemClock.uptimeMillis()
        _uiState.update {
            it.copy(
                isScanningActive = true,
                primaryAlertText = "Navigation assistant started.",
                errorMessage = null
            )
        }
        container.ttsManager.speak(
            text = "Navigation assistant started.",
            priority = SpeechPriority.SYSTEM,
            forceInterrupt = true
        )
    }

    fun stopNavigation() {
        if (!_uiState.value.isScanningActive) return
        navigationEngine.stop()
        frameRateCalculator.reset()
        _uiState.update {
            it.copy(
                isScanningActive = false,
                obstacles = emptyList(),
                processedFps = 0f,
                primaryAlertText = "Navigation assistant stopped."
            )
        }
        container.ttsManager.speak(
            text = "Navigation assistant stopped.",
            priority = SpeechPriority.SYSTEM,
            forceInterrupt = true
        )
    }

    fun toggleScanning() {
        if (_uiState.value.isScanningActive) {
            stopNavigation()
        } else {
            startNavigation()
        }
    }

    fun toggleMute() {
        val nextMuted = !_uiState.value.isMuted
        container.ttsManager.setMuted(nextMuted)
        navigationEngine.setMuted(nextMuted)
        _uiState.update { it.copy(isMuted = nextMuted) }
        if (!nextMuted) {
            container.ttsManager.speak(
                text = "Navigation voice unmuted.",
                priority = SpeechPriority.SYSTEM,
                forceInterrupt = true
            )
        }
    }

    fun repeatLastAnnouncement() {
        val last = navigationEngine.getLastAnnouncementText()
            .ifBlank { container.ttsManager.lastSpokenText.value }
        if (last.isBlank()) {
            container.ttsManager.speak(
                text = "No previous announcement to repeat.",
                priority = SpeechPriority.SYSTEM,
                forceInterrupt = true,
                bypassMute = true
            )
            return
        }
        container.ttsManager.speak(
            text = last,
            priority = SpeechPriority.NAVIGATION,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun toggleTorch() {
        val currentTorch = (cameraStatus.value as? CameraSessionStatus.Active)?.isTorchEnabled == true
        sharedCameraManager.setTorchEnabled(CAMERA_OWNER_ID, !currentTorch)
            .onSuccess { enabled ->
                container.ttsManager.speak(
                    text = if (enabled) "Flashlight turned on." else "Flashlight turned off.",
                    priority = SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }
            .onFailure { error ->
                container.ttsManager.speak(
                    text = error.message ?: "Flashlight unavailable.",
                    priority = SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }
    }

    fun canProcessNextFrame(): Boolean {
        return _uiState.value.isScanningActive && !container.obstacleDetector.isBusy()
    }

    fun onFrameAvailable(bitmap: Bitmap) {
        if (!_uiState.value.isScanningActive) {
            bitmap.recycle()
            return
        }

        val frameTs = SystemClock.uptimeMillis()
        lastFrameReceivedUptimeMs = frameTs
        val frameQuality = FrameQualityAnalyzer.analyzeBitmap(bitmap)

        container.obstacleDetector.detectLiveStreamAsync(
            bitmap = bitmap,
            frameTimestampMs = frameTs,
            scoreThreshold = engineConfig.minConfidenceThreshold,
            preferHardwareAcceleration = preferHardwareAcceleration
        ) { result ->
            if (!_uiState.value.isScanningActive) {
                return@detectLiveStreamAsync
            }
            result.onSuccess { analysis ->
                val completionMs = SystemClock.uptimeMillis()
                val fps = frameRateCalculator.recordFrameAndGetFps(completionMs)
                val decision = navigationEngine.processDetections(
                    detections = analysis.obstacles,
                    frameQuality = frameQuality.status,
                    timestampMs = completionMs,
                    config = engineConfig
                )

                _uiState.update {
                    it.copy(
                        obstacles = decision.stableObstacles,
                        primaryAlertText = decision.statusText,
                        lastAnnouncementText = navigationEngine.getLastAnnouncementText(),
                        cameraHealth = decision.cameraHealth,
                        inferenceTimeMs = analysis.inferenceTimeMs,
                        processedFps = fps,
                        lastFrameTimestampMs = analysis.timestampMs,
                        sourceImageWidth = analysis.imageWidth,
                        sourceImageHeight = analysis.imageHeight,
                        activeDelegate = analysis.delegateUsed,
                        errorMessage = null
                    )
                }

                decision.hapticPattern?.let { pattern ->
                    container.hapticFeedbackManager.vibrate(pattern)
                }

                decision.announcementToSpeak?.let { announcement ->
                    container.ttsManager.speak(
                        text = announcement.text,
                        priority = announcement.priority,
                        forceInterrupt = announcement.priority == SpeechPriority.CRITICAL_SAFETY
                    )
                }

                decision.primaryObstacle?.let { primary ->
                    val logKey = "${primary.label.lowercase()}_${primary.zone.name}"
                    if (logCooldownTracker.shouldTrigger(logKey, keyCooldownMs = 5000L)) {
                        viewModelScope.launch(Dispatchers.IO) {
                            container.repository.logObstacle(
                                label = primary.label,
                                zone = primary.zone.name,
                                urgency = primary.urgency.name,
                                confidence = primary.confidence
                            )
                        }
                    }
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        errorMessage = error.message ?: "Obstacle detector failed.",
                        obstacles = emptyList()
                    )
                }
            }
        }
    }

    fun speakMessage(message: String) {
        _uiState.update { it.copy(errorMessage = message) }
        container.ttsManager.speak(message, SpeechPriority.SYSTEM, forceInterrupt = true)
    }

    override fun onCleared() {
        super.onCleared()
        sharedCameraManager.release(CAMERA_OWNER_ID)
        container.obstacleDetector.close()
        navigationEngine.reset()
        frameRateCalculator.reset()
        container.ttsManager.resetCooldowns()
    }
}
