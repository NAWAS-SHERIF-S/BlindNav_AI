package com.blindnavai.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.VoiceCommand
import com.blindnavai.app.audio.VoiceListeningState
import com.blindnavai.app.data.local.UserPreferences
import com.blindnavai.app.navigation.BlindNavRoute
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.SafetyConstants
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class GlobalActionEvent {
    data class NavigateTo(val route: BlindNavRoute) : GlobalActionEvent()
    data object StartNavigation : GlobalActionEvent()
    data object StopNavigation : GlobalActionEvent()
    data object TriggerScan : GlobalActionEvent()
    data class NavigateToDestination(val destinationQuery: String?) : GlobalActionEvent()
    data object ToggleTorch : GlobalActionEvent()
    data object SavePlace : GlobalActionEvent()
}

class MainViewModel(
    private val container: AppContainer
) : ViewModel() {

    val preferences: StateFlow<UserPreferences?> = container.repository.userPreferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = null
        )

    val voiceState: StateFlow<VoiceListeningState> = container.speechRecognitionManager.state
    val speechCapability: StateFlow<SpeechRecognitionCapability> =
        container.speechRecognitionManager.capability
    val isSpeaking: StateFlow<Boolean> = container.ttsManager.isSpeaking
    val isRecognitionAvailable: Boolean
        get() = container.speechRecognitionManager.isRecognitionAvailable()

    private val _globalEvents = MutableSharedFlow<GlobalActionEvent>(extraBufferCapacity = 8)
    val globalEvents: SharedFlow<GlobalActionEvent> = _globalEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            container.repository.userPreferences.collect { prefs ->
                container.ttsManager.updateVoiceSettings(
                    rate = prefs.speechRate,
                    pitch = prefs.speechPitch,
                    languageTag = prefs.ttsLanguageTag
                )
                container.hapticFeedbackManager.isEnabled = prefs.hapticFeedbackEnabled
                container.hapticFeedbackManager.intensity = prefs.hapticIntensity
            }
        }

        viewModelScope.launch {
            container.speechRecognitionManager.commands.collect { command ->
                handleVoiceCommand(command)
            }
        }

        viewModelScope.launch {
            container.speechRecognitionManager.state.collect { state ->
                if (state is VoiceListeningState.Error) {
                    container.ttsManager.setSuppressedForMicrophone(false)
                    container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                    container.ttsManager.speak(
                        text = state.message,
                        priority = SpeechPriority.SYSTEM,
                        forceInterrupt = true
                    )
                }
            }
        }
    }

    fun startVoiceListening() {
        val wasSpeaking = container.ttsManager.isSpeaking.value
        container.ttsManager.setSuppressedForMicrophone(true)
        container.speechRecognitionManager.markPreparingMic()
        container.hapticFeedbackManager.vibrate(HapticPattern.LISTENING_START)

        viewModelScope.launch {
            // Allow speaker audio tail to dissipate before opening the microphone
            if (wasSpeaking) {
                delay(280L)
            }
            container.speechRecognitionManager.startPushToTalk(
                onSessionEnded = {
                    container.ttsManager.setSuppressedForMicrophone(false)
                }
            )
        }
    }

    fun stopVoiceListening() {
        container.speechRecognitionManager.stopListening()
        container.ttsManager.setSuppressedForMicrophone(false)
    }

    fun onAppBackgrounded() {
        container.speechRecognitionManager.cancelAndRelease()
        container.locationCompassManager.stopCompass()
        container.locationCompassManager.stopLocationUpdates()
        container.ttsManager.setSuppressedForMicrophone(false)
    }

    fun stopSpeaking() {
        container.ttsManager.stop()
    }

    fun speakScreenAnnouncement(text: String, priority: SpeechPriority = SpeechPriority.SYSTEM) {
        container.ttsManager.speak(text, priority, forceInterrupt = true)
    }

    fun readSafetyDisclaimerAloud() {
        container.ttsManager.speak(
            SafetyConstants.FULL_DISCLAIMER,
            SpeechPriority.SYSTEM,
            forceInterrupt = true
        )
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            container.repository.acceptSafetyDisclaimer()
            container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
            container.ttsManager.speak(
                "Setup complete. Home dashboard ready.",
                SpeechPriority.SYSTEM,
                forceInterrupt = true
            )
        }
    }

    fun executeCommandDirectly(command: VoiceCommand) {
        handleVoiceCommand(command)
    }

    private fun handleVoiceCommand(command: VoiceCommand) {
        when (command) {
            VoiceCommand.StartNavigation -> {
                _globalEvents.tryEmit(GlobalActionEvent.StartNavigation)
                container.ttsManager.speak(
                    "Starting navigation assistant.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.StopNavigation -> {
                _globalEvents.tryEmit(GlobalActionEvent.StopNavigation)
                container.ttsManager.speak(
                    "Stopping navigation assistant.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.OpenReadingAssistant -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Read))
                container.ttsManager.speak(
                    "Opening reading assistant.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.ScanText -> {
                _globalEvents.tryEmit(GlobalActionEvent.TriggerScan)
            }

            VoiceCommand.Repeat -> {
                if (!container.ttsManager.repeatReading()) {
                    container.ttsManager.repeatLast(bypassMute = true)
                }
            }

            VoiceCommand.StopSpeaking -> {
                container.ttsManager.stop()
            }

            VoiceCommand.PauseReading -> {
                val paused = container.ttsManager.pauseReading()
                container.ttsManager.speak(
                    if (paused) "Paused reading." else "No reading playback active to pause.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.ResumeReading -> {
                val resumed = container.ttsManager.resumeReading()
                if (!resumed) {
                    container.ttsManager.speak(
                        "No paused reading session to resume.",
                        SpeechPriority.SYSTEM,
                        forceInterrupt = true
                    )
                }
            }

            VoiceCommand.GoHome -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Home))
                container.ttsManager.speak(
                    "Going home.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.OpenSettings -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Settings))
                container.ttsManager.speak(
                    "Opening settings.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            is VoiceCommand.NavigateToDestination -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateToDestination(command.destinationQuery))
                val query = command.destinationQuery
                container.ttsManager.speak(
                    if (query.isNullOrBlank()) {
                        "Opening GPS navigation."
                    } else {
                        "Checking saved destination $query."
                    },
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.EmergencyAssistance -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Emergency))
                container.ttsManager.speak(
                    "Opening emergency assistance. Explicit confirmation is required before calling or sharing location.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.Help -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Help))
                container.ttsManager.speak(
                    "Opening help and usage instructions.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.OpenVoiceAssistant -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Voice))
                container.ttsManager.speak(
                    "Opening voice command assistant.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.OpenHistory -> {
                _globalEvents.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.History))
                container.ttsManager.speak(
                    "Opening reading history.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.MuteAudio -> {
                container.ttsManager.setMuted(true)
            }

            VoiceCommand.UnmuteAudio -> {
                container.ttsManager.setMuted(false)
                container.ttsManager.speak(
                    "Audio unmuted.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            VoiceCommand.ToggleFlashlight -> {
                _globalEvents.tryEmit(GlobalActionEvent.ToggleTorch)
            }

            VoiceCommand.WhereAmI -> {
                val compass = container.locationCompassManager.compass.value
                val loc = container.locationCompassManager.location.value
                val summary = buildString {
                    if (compass.isAvailable) {
                        append("Facing ${compass.cardinalDirection}, ${compass.azimuthDegrees.toInt()} degrees. ")
                    }
                    if (loc != null) {
                        append(
                            "GPS coordinates ${"%.5f".format(loc.latitude)}, " +
                                "${"%.5f".format(loc.longitude)}, accuracy ${loc.accuracyMeters.toInt()} meters."
                        )
                    } else {
                        append("GPS fix not yet acquired. Open GPS Navigation to start tracking.")
                    }
                }
                container.ttsManager.speak(summary, SpeechPriority.SYSTEM, forceInterrupt = true)
            }

            VoiceCommand.SaveCurrentPlace -> {
                _globalEvents.tryEmit(GlobalActionEvent.SavePlace)
            }

            is VoiceCommand.Unknown -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                container.ttsManager.speak(
                    "Command not recognized: ${command.transcript}. Say Help or use the on-screen buttons.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        container.speechRecognitionManager.destroy()
        container.ttsManager.setSuppressedForMicrophone(false)
    }
}
