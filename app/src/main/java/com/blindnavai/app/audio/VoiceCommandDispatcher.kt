package com.blindnavai.app.audio

import android.content.Context
import android.content.pm.PackageManager
import com.blindnavai.app.data.repository.BlindNavRepository
import com.blindnavai.app.location.LocationCompassManager
import com.blindnavai.app.navigation.BlindNavRoute
import com.blindnavai.app.navigation.NavigationSessionManager
import com.blindnavai.app.navigation.VoiceDestinationPrepOutcome
import com.blindnavai.app.navigation.VoiceRouteCalculationOutcome
import com.blindnavai.app.utilities.EmergencyAssistanceHelper
import com.blindnavai.app.utilities.SafetyConstants
import com.blindnavai.app.utilities.TempStorageCleaner
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first

sealed class GlobalActionEvent {
    data class NavigateTo(val route: BlindNavRoute) : GlobalActionEvent()
    data object NavigateBack : GlobalActionEvent()
    data object StartNavigation : GlobalActionEvent()
    data object StopNavigation : GlobalActionEvent()
    data object RepeatLastObstacle : GlobalActionEvent()
    data object TriggerScan : GlobalActionEvent()
    data object OpenGalleryImport : GlobalActionEvent()
    data object SaveReadingToHistory : GlobalActionEvent()
    data object ReadCurrentDocument : GlobalActionEvent()
    data class NavigateToDestination(val destinationQuery: String?) : GlobalActionEvent()
    data class ToggleTorch(val explicitEnabled: Boolean? = null) : GlobalActionEvent()
    data class SavePlace(val label: String? = null) : GlobalActionEvent()
    data class SearchHistory(val query: String) : GlobalActionEvent()
    data object ReplayLatestHistory : GlobalActionEvent()
}

data class DispatchResult(
    val spokenFeedback: String?,
    val priority: SpeechPriority = SpeechPriority.SYSTEM,
    val audioCategory: AssistiveAudioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
    val shouldMuteAudio: Boolean? = null,
    val awaitFollowUpSpeech: Boolean = false,
    val isError: Boolean = false,
    val wakeWordToggleChanged: Boolean? = null
)

/**
 * Executes parsed [VoiceIntent] commands across every BlindNav AI module while
 * coordinating [NavigationSessionManager] and [AudioPriorityManager].
 */
class VoiceCommandDispatcher(
    private val appContext: Context,
    private val repository: BlindNavRepository,
    private val ttsManager: TextToSpeechManager,
    private val audioFeedbackManager: AudioFeedbackManager,
    private val audioPriorityManager: AudioPriorityManager,
    private val locationCompassManager: LocationCompassManager,
    private val conversationStateManager: ConversationStateManager,
    private val navigationSessionManager: NavigationSessionManager
) {
    private val _events = MutableSharedFlow<GlobalActionEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<GlobalActionEvent> = _events.asSharedFlow()

    suspend fun dispatch(intent: VoiceIntent): DispatchResult {
        val activeCtx = conversationStateManager.activeContext()

        if (intent is VoiceIntent.Affirmative && activeCtx != ConversationContext.Idle) {
            return handleAffirmative(activeCtx)
        }
        if (intent is VoiceIntent.Negative && activeCtx != ConversationContext.Idle) {
            conversationStateManager.clearContext()
            return DispatchResult(spokenFeedback = "Cancelled.")
        }

        // Any explicit non-confirmation command supersedes prior pending conversation state
        if (intent !is VoiceIntent.Unknown &&
            intent !is VoiceIntent.Affirmative &&
            intent !is VoiceIntent.Negative
        ) {
            conversationStateManager.clearContext()
        }

        return when (intent) {
            VoiceIntent.GoBack -> {
                _events.tryEmit(GlobalActionEvent.NavigateBack)
                DispatchResult(spokenFeedback = "Going back.")
            }

            is VoiceIntent.OpenScreen -> {
                conversationStateManager.recordScreen(intent.route)
                _events.tryEmit(GlobalActionEvent.NavigateTo(intent.route))
                DispatchResult(spokenFeedback = "Opening ${intent.route.spokenLabel}.")
            }

            VoiceIntent.Help -> {
                conversationStateManager.recordScreen(BlindNavRoute.Help)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Help))
                DispatchResult(
                    spokenFeedback = "Opening help. You can say Hey BlindNav, Start navigation, Scan text, Route me to a place, Emergency, History, Settings, or Speak faster."
                )
            }

            VoiceIntent.StartObstacleDetection -> {
                conversationStateManager.recordScreen(BlindNavRoute.Navigate)
                navigationSessionManager.startObstacleDetection()
                _events.tryEmit(GlobalActionEvent.StartNavigation)
                DispatchResult(
                    spokenFeedback = "Starting live obstacle detection.",
                    audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE
                )
            }

            VoiceIntent.StopObstacleDetection -> {
                navigationSessionManager.stopObstacleDetection()
                _events.tryEmit(GlobalActionEvent.StopNavigation)
                DispatchResult(
                    spokenFeedback = "Stopping obstacle detection.",
                    audioCategory = AssistiveAudioCategory.USER_CONTROL
                )
            }

            VoiceIntent.WhatCanYouSee -> {
                val snap = navigationSessionManager.obstacleAwarenessEngine.snapshot.value
                val needsCameraStart = !snap.isActive || snap.lastPredictionTimestampMs == 0L
                if (needsCameraStart) {
                    conversationStateManager.recordScreen(BlindNavRoute.Navigate)
                    navigationSessionManager.startObstacleDetection()
                    _events.tryEmit(GlobalActionEvent.StartNavigation)
                }
                DispatchResult(
                    spokenFeedback = navigationSessionManager.describeWhatIsVisible(),
                    audioCategory = AssistiveAudioCategory.URGENT_NOTIFICATION
                )
            }

            VoiceIntent.MuteAlerts -> {
                navigationSessionManager.muteNavigation()
                DispatchResult(spokenFeedback = null, shouldMuteAudio = true)
            }

            VoiceIntent.UnmuteAlerts,
            VoiceIntent.ResumeAudio -> {
                navigationSessionManager.resumeAudio()
                DispatchResult(
                    spokenFeedback = "Audio resumed.",
                    audioCategory = AssistiveAudioCategory.USER_CONTROL,
                    shouldMuteAudio = false
                )
            }

            VoiceIntent.RepeatLastAnnouncement -> {
                _events.tryEmit(GlobalActionEvent.RepeatLastObstacle)
                if (!ttsManager.repeatReading()) {
                    ttsManager.repeatLast(bypassMute = true)
                }
                DispatchResult(spokenFeedback = null)
            }

            VoiceIntent.OpenReadingAssistant -> {
                conversationStateManager.recordScreen(BlindNavRoute.Read)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Read))
                DispatchResult(spokenFeedback = "Opening reading assistant.")
            }

            VoiceIntent.ScanAndReadText -> {
                conversationStateManager.recordScreen(BlindNavRoute.Read)
                _events.tryEmit(GlobalActionEvent.TriggerScan)
                DispatchResult(spokenFeedback = "Scanning text.")
            }

            VoiceIntent.OpenGalleryImport -> {
                conversationStateManager.recordScreen(BlindNavRoute.Read)
                _events.tryEmit(GlobalActionEvent.OpenGalleryImport)
                DispatchResult(spokenFeedback = "Opening gallery picker in reading assistant.")
            }

            VoiceIntent.ReadAloud -> {
                _events.tryEmit(GlobalActionEvent.ReadCurrentDocument)
                DispatchResult(spokenFeedback = null)
            }

            VoiceIntent.PauseReading -> {
                val paused = ttsManager.pauseReading()
                DispatchResult(
                    spokenFeedback = if (paused) {
                        "Reading paused."
                    } else {
                        "No active document reading to pause."
                    }
                )
            }

            VoiceIntent.ResumeReading -> {
                val resumed = ttsManager.resumeReading()
                DispatchResult(
                    spokenFeedback = if (resumed) null else "No paused reading to resume."
                )
            }

            VoiceIntent.StopSpeaking -> {
                audioPriorityManager.stopAllAudio()
                DispatchResult(spokenFeedback = null)
            }

            VoiceIntent.SaveReadingToHistory -> {
                _events.tryEmit(GlobalActionEvent.SaveReadingToHistory)
                DispatchResult(spokenFeedback = "Saving current scan to reading history.")
            }

            is VoiceIntent.NavigateToDestination -> {
                val dest = intent.destination?.trim()
                if (dest.isNullOrEmpty()) {
                    conversationStateManager.setContext(ConversationContext.AwaitingDestinationQuery)
                    DispatchResult(
                        spokenFeedback = "Where would you like to go? Say the destination name.",
                        awaitFollowUpSpeech = true
                    )
                } else {
                    conversationStateManager.recordDestination(dest)
                    when (val prep = navigationSessionManager.resolveSpokenDestinationRequest(dest)) {
                        is VoiceDestinationPrepOutcome.ReadyForConfirmation -> {
                            conversationStateManager.setContext(
                                ConversationContext.AwaitingDestinationConfirmation(
                                    destination = prep.destination.name,
                                    hasSavedCoordinates = prep.destination.hasCoordinates
                                )
                            )
                            DispatchResult(
                                spokenFeedback = prep.spokenPrompt,
                                audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
                                awaitFollowUpSpeech = true
                            )
                        }

                        is VoiceDestinationPrepOutcome.NeedsClarification -> {
                            conversationStateManager.setContext(
                                ConversationContext.AwaitingDestinationConfirmation(
                                    destination = prep.topCandidate.name,
                                    hasSavedCoordinates = prep.topCandidate.hasCoordinates
                                )
                            )
                            conversationStateManager.recordScreen(BlindNavRoute.Places)
                            _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Places))
                            DispatchResult(
                                spokenFeedback = prep.spokenPrompt,
                                audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
                                awaitFollowUpSpeech = true
                            )
                        }

                        is VoiceDestinationPrepOutcome.OfflineSavedPlaceReady -> {
                            conversationStateManager.setContext(
                                ConversationContext.AwaitingDestinationConfirmation(
                                    destination = prep.savedPlace.name,
                                    hasSavedCoordinates = true
                                )
                            )
                            DispatchResult(
                                spokenFeedback = prep.spokenPrompt,
                                audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
                                awaitFollowUpSpeech = true
                            )
                        }

                        is VoiceDestinationPrepOutcome.ConfigurationBlocked -> {
                            conversationStateManager.recordScreen(BlindNavRoute.Places)
                            _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Places))
                            DispatchResult(
                                spokenFeedback = prep.message,
                                audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
                                isError = true
                            )
                        }

                        is VoiceDestinationPrepOutcome.IncorrectDestination -> {
                            conversationStateManager.setContext(ConversationContext.AwaitingDestinationQuery)
                            DispatchResult(
                                spokenFeedback = prep.message,
                                audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
                                awaitFollowUpSpeech = true,
                                isError = true
                            )
                        }

                        is VoiceDestinationPrepOutcome.Failure -> {
                            DispatchResult(
                                spokenFeedback = prep.message,
                                audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
                                isError = true
                            )
                        }
                    }
                }
            }

            VoiceIntent.StartRouteAssistance -> {
                conversationStateManager.recordScreen(BlindNavRoute.Places)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Places))
                val state = navigationSessionManager.sessionState.value
                if (state.activeRoutePreview == null && state.pendingConfirmationDestination == null) {
                    conversationStateManager.setContext(ConversationContext.AwaitingDestinationQuery)
                    DispatchResult(
                        spokenFeedback = navigationSessionManager.startOrResumeRouteAssistance(),
                        audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
                        awaitFollowUpSpeech = true
                    )
                } else {
                    DispatchResult(
                        spokenFeedback = navigationSessionManager.startOrResumeRouteAssistance(),
                        audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE
                    )
                }
            }

            VoiceIntent.StopRouteAssistance -> {
                val msg = navigationSessionManager.stopRouteAssistance()
                DispatchResult(
                    spokenFeedback = msg,
                    audioCategory = AssistiveAudioCategory.USER_CONTROL
                )
            }

            VoiceIntent.ChangeDestination -> {
                navigationSessionManager.stopRouteAssistance()
                conversationStateManager.setContext(ConversationContext.AwaitingDestinationQuery)
                DispatchResult(
                    spokenFeedback = "Cleared current route. Where would you like to go next?",
                    audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
                    awaitFollowUpSpeech = true
                )
            }

            VoiceIntent.RepeatDirections -> {
                DispatchResult(
                    spokenFeedback = navigationSessionManager.repeatDirections(),
                    audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE
                )
            }

            VoiceIntent.DistanceToDestination -> {
                DispatchResult(
                    spokenFeedback = navigationSessionManager.answerDistanceToDestination(),
                    audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE
                )
            }

            VoiceIntent.WhereAmI -> {
                DispatchResult(
                    spokenFeedback = navigationSessionManager.answerWhereAmI(),
                    audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE
                )
            }

            is VoiceIntent.SaveCurrentPlace -> {
                conversationStateManager.recordScreen(BlindNavRoute.Places)
                _events.tryEmit(GlobalActionEvent.SavePlace(intent.label))
                DispatchResult(
                    spokenFeedback = if (intent.label.isNullOrBlank()) {
                        "Saving current GPS location in places."
                    } else {
                        "Saving current GPS location as ${intent.label}."
                    }
                )
            }

            VoiceIntent.OpenEmergency -> {
                conversationStateManager.recordScreen(BlindNavRoute.Emergency)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Emergency))
                DispatchResult(
                    spokenFeedback = "Opening emergency assistance. Say dial 112, call emergency contact, or share location."
                )
            }

            VoiceIntent.CallPrimaryContact -> {
                val contacts = repository.observeEmergencyContacts().first()
                val primary = contacts.firstOrNull { it.isPrimary } ?: contacts.firstOrNull()
                if (primary == null) {
                    conversationStateManager.recordScreen(BlindNavRoute.Emergency)
                    _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Emergency))
                    DispatchResult(
                        spokenFeedback = "No trusted emergency contacts saved yet. Opening emergency assistance so you can add one.",
                        isError = true
                    )
                } else {
                    conversationStateManager.setContext(
                        ConversationContext.AwaitingEmergencyConfirmation(
                            action = EmergencyVoiceAction.CALL_PRIMARY_CONTACT,
                            contactName = primary.name,
                            phoneNumber = primary.phoneNumber
                        )
                    )
                    DispatchResult(
                        spokenFeedback = "Confirm opening phone dialer for ${primary.name}? BlindNav AI never dials automatically. Say yes or no.",
                        priority = SpeechPriority.CRITICAL_SAFETY,
                        awaitFollowUpSpeech = true
                    )
                }
            }

            VoiceIntent.CallEmergency112 -> {
                conversationStateManager.setContext(
                    ConversationContext.AwaitingEmergencyConfirmation(
                        action = EmergencyVoiceAction.DIAL_112,
                        contactName = "Emergency Services",
                        phoneNumber = "112"
                    )
                )
                DispatchResult(
                    spokenFeedback = "Confirm opening phone dialer for emergency number 112? Say yes or no.",
                    priority = SpeechPriority.CRITICAL_SAFETY,
                    awaitFollowUpSpeech = true
                )
            }

            VoiceIntent.ShareEmergencyLocation -> {
                conversationStateManager.setContext(
                    ConversationContext.AwaitingEmergencyConfirmation(
                        action = EmergencyVoiceAction.SHARE_LOCATION
                    )
                )
                DispatchResult(
                    spokenFeedback = "Confirm opening Android share sheet with your current location message? You control sending. Say yes or no.",
                    priority = SpeechPriority.CRITICAL_SAFETY,
                    awaitFollowUpSpeech = true
                )
            }

            VoiceIntent.SpeakDistressAlert -> {
                conversationStateManager.setContext(
                    ConversationContext.AwaitingEmergencyConfirmation(
                        action = EmergencyVoiceAction.SPEAK_DISTRESS
                    )
                )
                DispatchResult(
                    spokenFeedback = "Confirm speaking emergency distress alert aloud? Say yes or no.",
                    priority = SpeechPriority.CRITICAL_SAFETY,
                    awaitFollowUpSpeech = true
                )
            }

            VoiceIntent.OpenHistory -> {
                conversationStateManager.recordScreen(BlindNavRoute.History)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.History))
                DispatchResult(spokenFeedback = "Opening reading history.")
            }

            is VoiceIntent.SearchHistory -> {
                val query = intent.query.trim()
                if (query.isEmpty()) {
                    conversationStateManager.setContext(ConversationContext.AwaitingHistorySearchQuery)
                    DispatchResult(
                        spokenFeedback = "What word would you like to search in reading history?",
                        awaitFollowUpSpeech = true
                    )
                } else {
                    conversationStateManager.recordScreen(BlindNavRoute.History)
                    _events.tryEmit(GlobalActionEvent.SearchHistory(query))
                    DispatchResult(spokenFeedback = "Searching reading history for $query.")
                }
            }

            VoiceIntent.ReplayLatestHistory -> {
                val latest = repository.observeReadingHistory().first().firstOrNull()
                if (latest == null) {
                    DispatchResult(spokenFeedback = "Your reading history is empty.")
                } else {
                    conversationStateManager.recordScreen(BlindNavRoute.History)
                    _events.tryEmit(GlobalActionEvent.ReplayLatestHistory)
                    DispatchResult(spokenFeedback = "Reading latest saved text aloud: ${latest.recognizedText.take(180)}")
                }
            }

            VoiceIntent.ClearHistory -> {
                conversationStateManager.setContext(
                    ConversationContext.AwaitingDestructiveConfirmation(DestructiveVoiceAction.CLEAR_HISTORY)
                )
                DispatchResult(
                    spokenFeedback = "Delete all saved reading history? Say yes or no.",
                    awaitFollowUpSpeech = true
                )
            }

            VoiceIntent.TriggerClearAllData -> {
                conversationStateManager.setContext(
                    ConversationContext.AwaitingDestructiveConfirmation(DestructiveVoiceAction.CLEAR_ALL_LOCAL_DATA)
                )
                DispatchResult(
                    spokenFeedback = "Permanently delete all local history, saved places, contacts, and settings? Say yes or no.",
                    priority = SpeechPriority.CRITICAL_SAFETY,
                    awaitFollowUpSpeech = true
                )
            }

            is VoiceIntent.SetFlashlight -> {
                _events.tryEmit(GlobalActionEvent.ToggleTorch(intent.enabled))
                DispatchResult(spokenFeedback = null)
            }

            is VoiceIntent.AdjustVolume -> {
                val msg = audioFeedbackManager.adjustVolume(intent.direction)
                DispatchResult(spokenFeedback = msg)
            }

            is VoiceIntent.AdjustSpeechSpeed -> {
                val currentPrefs = repository.userPreferences.first()
                val nextRate = when (intent.direction) {
                    SpeedDirection.FASTER ->
                        (currentPrefs.speechRate + 0.15f).coerceAtMost(SafetyConstants.MAX_SPEECH_RATE)
                    SpeedDirection.SLOWER ->
                        (currentPrefs.speechRate - 0.15f).coerceAtLeast(SafetyConstants.MIN_SPEECH_RATE)
                    SpeedDirection.NORMAL -> SafetyConstants.DEFAULT_SPEECH_RATE
                }
                repository.updateSpeechRate(nextRate)
                DispatchResult(spokenFeedback = "Speech speed set to ${"%.2f".format(nextRate)} times.")
            }

            is VoiceIntent.SetHighContrast -> {
                repository.updateHighContrastMode(intent.enabled)
                DispatchResult(
                    spokenFeedback = if (intent.enabled) {
                        "High-contrast charcoal dark mode enabled."
                    } else {
                        "Warm white light mode enabled."
                    }
                )
            }

            is VoiceIntent.SetWakeWordEnabled -> {
                repository.updateWakeWordEnabled(intent.enabled)
                DispatchResult(
                    spokenFeedback = if (intent.enabled) {
                        "Hey BlindNav wake word enabled in foreground."
                    } else {
                        "Wake word disabled. Use the microphone button anytime."
                    },
                    wakeWordToggleChanged = intent.enabled
                )
            }

            VoiceIntent.Affirmative ->
                DispatchResult(spokenFeedback = "Nothing is waiting for confirmation right now.")

            VoiceIntent.Negative -> {
                conversationStateManager.clearContext()
                DispatchResult(spokenFeedback = "Nothing to cancel.")
            }

            is VoiceIntent.Unknown -> {
                DispatchResult(
                    spokenFeedback = "I didn't catch that command: ${intent.transcript}. Say Help for supported commands.",
                    isError = true
                )
            }
        }
    }

    private suspend fun handleAffirmative(context: ConversationContext): DispatchResult {
        conversationStateManager.clearContext()
        return when (context) {
            is ConversationContext.AwaitingDestinationConfirmation -> {
                conversationStateManager.recordScreen(BlindNavRoute.Places)
                _events.tryEmit(GlobalActionEvent.NavigateTo(BlindNavRoute.Places))
                when (val routeOutcome = navigationSessionManager.confirmAndCalculateRouteFromSession()) {
                    is VoiceRouteCalculationOutcome.RouteReady -> DispatchResult(
                        spokenFeedback = routeOutcome.spokenSummary,
                        priority = SpeechPriority.NAVIGATION,
                        audioCategory = AssistiveAudioCategory.ROUTE_GUIDANCE
                    )

                    is VoiceRouteCalculationOutcome.ErrorOrBlocked -> DispatchResult(
                        spokenFeedback = routeOutcome.message,
                        audioCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
                        isError = true
                    )
                }
            }

            is ConversationContext.AwaitingEmergencyConfirmation -> executeConfirmedEmergency(context)

            is ConversationContext.AwaitingDestructiveConfirmation -> when (context.action) {
                DestructiveVoiceAction.CLEAR_HISTORY -> {
                    repository.clearReadingHistory()
                    DispatchResult(spokenFeedback = "Reading history cleared.")
                }

                DestructiveVoiceAction.CLEAR_ALL_LOCAL_DATA -> {
                    repository.clearAllLocalData()
                    TempStorageCleaner.clearTemporaryCaches(appContext)
                    DispatchResult(spokenFeedback = "All locally stored data and settings deleted.")
                }
            }

            else -> DispatchResult(spokenFeedback = "Confirmed.")
        }
    }

    private fun executeConfirmedEmergency(
        confirmation: ConversationContext.AwaitingEmergencyConfirmation
    ): DispatchResult {
        val loc = locationCompassManager.location.value
        val locStatus = locationCompassManager.statusMessage.value
        val msg = EmergencyAssistanceHelper.formatLocationSharingMessage(loc, locStatus)

        return when (confirmation.action) {
            EmergencyVoiceAction.SPEAK_DISTRESS -> {
                DispatchResult(
                    spokenFeedback = "Attention! I am visually impaired and need assistance. $msg",
                    priority = SpeechPriority.CRITICAL_SAFETY
                )
            }

            EmergencyVoiceAction.DIAL_112,
            EmergencyVoiceAction.CALL_PRIMARY_CONTACT -> {
                val hasTelephony = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
                if (!hasTelephony) {
                    return DispatchResult(
                        spokenFeedback = "Phone dialer unavailable on this device because cellular telephony is not supported.",
                        isError = true
                    )
                }
                val phone = confirmation.phoneNumber ?: "112"
                val dialIntent = EmergencyAssistanceHelper.createDialIntent(phone)
                if (dialIntent.resolveActivity(appContext.packageManager) != null &&
                    runCatching { appContext.startActivity(dialIntent) }.isSuccess
                ) {
                    DispatchResult(
                        spokenFeedback = "Opened phone dialer for ${confirmation.contactName ?: phone}. Tap Call in your phone app."
                    )
                } else {
                    DispatchResult(
                        spokenFeedback = "No phone dialer app is available on this device.",
                        isError = true
                    )
                }
            }

            EmergencyVoiceAction.SHARE_LOCATION -> {
                val shareIntent = EmergencyAssistanceHelper.createShareSheetIntent(msg)
                if (runCatching { appContext.startActivity(shareIntent) }.isSuccess) {
                    DispatchResult(
                        spokenFeedback = "Opened Android share sheet with your location. Choose an app and press Send."
                    )
                } else {
                    DispatchResult(
                        spokenFeedback = "Unable to open the share sheet on this device.",
                        isError = true
                    )
                }
            }
        }
    }

    fun emitDirectEvent(event: GlobalActionEvent) {
        _events.tryEmit(event)
    }
}
