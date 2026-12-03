package com.blindnavai.app.navigation

import android.os.SystemClock
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.AssistiveAudioCategory
import com.blindnavai.app.audio.AudioPriorityManager
import com.blindnavai.app.data.repository.BlindNavRepository
import com.blindnavai.app.location.DestinationResolveResult
import com.blindnavai.app.location.DestinationResolver
import com.blindnavai.app.location.LocationCompassManager
import com.blindnavai.app.location.PlaceResolutionOutcome
import com.blindnavai.app.location.PlaceSearchResult
import com.blindnavai.app.location.RouteAssistant
import com.blindnavai.app.location.RoutePlanningResult
import com.blindnavai.app.location.RoutePreviewController
import com.blindnavai.app.location.RoutePreviewState
import com.blindnavai.app.location.RouteProviderCapabilities
import com.blindnavai.app.location.WaypointGuidance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RouteSessionPhase {
    IDLE,
    RESOLVING_DESTINATION,
    AWAITING_CLARIFICATION,
    AWAITING_CONFIRMATION,
    CALCULATING_ROUTE,
    PREVIEW_ACTIVE,
    OFFLINE_FALLBACK,
    CONFIGURATION_REQUIRED,
    ERROR
}

data class AssistiveSessionState(
    val routePhase: RouteSessionPhase = RouteSessionPhase.IDLE,
    val destinationQuery: String = "",
    val searchCandidates: List<PlaceSearchResult> = emptyList(),
    val pendingConfirmationDestination: PlaceSearchResult? = null,
    val confirmedDestination: PlaceSearchResult? = null,
    val activeRoutePreview: RoutePreviewState? = null,
    val offlineWaypointGuidance: WaypointGuidance? = null,
    val providerCapabilities: RouteProviderCapabilities? = null,
    val routeStatusMessage: String? = null,
    val gpsAccuracyWarning: String? = null,
    val isRouteAudioMuted: Boolean = false,
    val obstacleSnapshot: ObstacleAwarenessSnapshot = ObstacleAwarenessSnapshot()
)

sealed class VoiceDestinationPrepOutcome {
    data class ReadyForConfirmation(
        val destination: PlaceSearchResult,
        val spokenPrompt: String
    ) : VoiceDestinationPrepOutcome()

    data class NeedsClarification(
        val topCandidate: PlaceSearchResult,
        val candidates: List<PlaceSearchResult>,
        val spokenPrompt: String
    ) : VoiceDestinationPrepOutcome()

    data class OfflineSavedPlaceReady(
        val savedPlace: PlaceSearchResult,
        val spokenPrompt: String
    ) : VoiceDestinationPrepOutcome()

    data class ConfigurationBlocked(val message: String) : VoiceDestinationPrepOutcome()
    data class IncorrectDestination(val message: String) : VoiceDestinationPrepOutcome()
    data class Failure(val message: String) : VoiceDestinationPrepOutcome()
}

sealed class VoiceRouteCalculationOutcome {
    data class RouteReady(
        val previewState: RoutePreviewState,
        val spokenSummary: String
    ) : VoiceRouteCalculationOutcome()

    data class ErrorOrBlocked(
        val message: String,
        val isConfigurationBlocker: Boolean = false
    ) : VoiceRouteCalculationOutcome()
}

/**
 * Central coordinator binding Google Maps route planning / preview ([RouteAssistant],
 * [DestinationResolver]), GPS telemetry ([LocationCompassManager]), real-time object awareness
 * ([ObstacleAwarenessEngine]), and strict conflict-free speech arbitration ([AudioPriorityManager]).
 */
class NavigationSessionManager(
    private val repository: BlindNavRepository,
    val destinationResolver: DestinationResolver,
    val routeAssistant: RouteAssistant,
    val locationCompassManager: LocationCompassManager,
    val obstacleAwarenessEngine: ObstacleAwarenessEngine,
    val audioPriorityManager: AudioPriorityManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _sessionState = MutableStateFlow(
        AssistiveSessionState(
            providerCapabilities = routeAssistant.capabilities(),
            isRouteAudioMuted = audioPriorityManager.isNavigationMuted.value,
            obstacleSnapshot = obstacleAwarenessEngine.snapshot.value
        )
    )
    val sessionState: StateFlow<AssistiveSessionState> = _sessionState.asStateFlow()

    init {
        scope.launch {
            obstacleAwarenessEngine.snapshot.collect { snap ->
                _sessionState.update { it.copy(obstacleSnapshot = snap) }
            }
        }
        scope.launch {
            audioPriorityManager.isNavigationMuted.collect { muted ->
                obstacleAwarenessEngine.setMuted(muted)
                _sessionState.update { it.copy(isRouteAudioMuted = muted) }
            }
        }
    }

    suspend fun resolveSpokenDestinationRequest(rawQuery: String): VoiceDestinationPrepOutcome {
        val cleaned = rawQuery.trim()
        _sessionState.update {
            it.copy(
                routePhase = RouteSessionPhase.RESOLVING_DESTINATION,
                destinationQuery = cleaned,
                searchCandidates = emptyList(),
                pendingConfirmationDestination = null,
                routeStatusMessage = "Resolving destination \"$cleaned\"..."
            )
        }

        val origin = routeAssistant.refreshLocationAndAccuracy()
        val saved = repository.observeWaypoints().first()

        return when (val result = destinationResolver.resolveQuery(cleaned, saved, origin)) {
            DestinationResolveResult.EmptyQuery -> {
                _sessionState.update { it.copy(routePhase = RouteSessionPhase.IDLE) }
                VoiceDestinationPrepOutcome.IncorrectDestination("Say the destination name you want to route to.")
            }

            is DestinationResolveResult.SingleCandidate -> {
                val place = result.candidate
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.AWAITING_CONFIRMATION,
                        confirmedDestination = place,
                        pendingConfirmationDestination = place,
                        searchCandidates = listOf(place),
                        routeStatusMessage = "Resolved ${place.name}. Awaiting confirmation."
                    )
                }
                VoiceDestinationPrepOutcome.ReadyForConfirmation(
                    destination = place,
                    spokenPrompt = "Found ${place.name}, ${place.displayAddress}. Should I calculate a walking route preview from your current GPS location? Say yes or no."
                )
            }

            is DestinationResolveResult.ClarificationNeeded -> {
                val top = result.candidates.first()
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.AWAITING_CLARIFICATION,
                        searchCandidates = result.candidates,
                        pendingConfirmationDestination = top,
                        confirmedDestination = top,
                        routeStatusMessage = result.clarificationPrompt
                    )
                }
                VoiceDestinationPrepOutcome.NeedsClarification(
                    topCandidate = top,
                    candidates = result.candidates,
                    spokenPrompt = result.clarificationPrompt
                )
            }

            is DestinationResolveResult.OfflineSavedCandidates -> {
                val firstSaved = result.savedMatches.firstOrNull()
                if (firstSaved != null) {
                    _sessionState.update {
                        it.copy(
                            routePhase = RouteSessionPhase.OFFLINE_FALLBACK,
                            searchCandidates = result.savedMatches,
                            pendingConfirmationDestination = firstSaved,
                            confirmedDestination = firstSaved,
                            routeStatusMessage = "Offline mode: matched saved place ${firstSaved.name}."
                        )
                    }
                    VoiceDestinationPrepOutcome.OfflineSavedPlaceReady(
                        savedPlace = firstSaved,
                        spokenPrompt = "Offline mode: found saved place ${firstSaved.name}. Online Google route calculation is unavailable without internet. Should I check offline compass bearing? Say yes or no."
                    )
                } else {
                    val msg = "Internet connection is unavailable and no saved destination matched \"$cleaned\". Check your connection or use saved GPS places."
                    _sessionState.update {
                        it.copy(
                            routePhase = RouteSessionPhase.OFFLINE_FALLBACK,
                            routeStatusMessage = msg
                        )
                    }
                    VoiceDestinationPrepOutcome.Failure(msg)
                }
            }

            is DestinationResolveResult.ConfigurationBlocked -> {
                val fallbackSaved = result.savedMatches.firstOrNull()
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.CONFIGURATION_REQUIRED,
                        searchCandidates = result.savedMatches,
                        routeStatusMessage = result.message
                    )
                }
                if (fallbackSaved != null) {
                    VoiceDestinationPrepOutcome.ConfigurationBlocked(
                        "${result.message} Matched saved place ${fallbackSaved.name} locally."
                    )
                } else {
                    VoiceDestinationPrepOutcome.ConfigurationBlocked(result.message)
                }
            }

            is DestinationResolveResult.IncorrectOrEmptyDestination -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.ERROR,
                        routeStatusMessage = result.message
                    )
                }
                VoiceDestinationPrepOutcome.IncorrectDestination(result.message)
            }

            is DestinationResolveResult.Failed -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.ERROR,
                        searchCandidates = result.savedMatches,
                        routeStatusMessage = result.message
                    )
                }
                VoiceDestinationPrepOutcome.Failure(result.message)
            }
        }
    }

    suspend fun confirmAndCalculateRouteFromSession(
        explicitDestination: PlaceSearchResult? = null
    ): VoiceRouteCalculationOutcome {
        val candidate = explicitDestination
            ?: _sessionState.value.pendingConfirmationDestination
            ?: _sessionState.value.confirmedDestination
            ?: return VoiceRouteCalculationOutcome.ErrorOrBlocked(
                "No destination is pending confirmation. Say Route me to followed by a place name."
            )

        _sessionState.update {
            it.copy(
                routePhase = RouteSessionPhase.CALCULATING_ROUTE,
                confirmedDestination = candidate,
                pendingConfirmationDestination = null,
                routeStatusMessage = "Obtaining GPS location and calculating walking route to ${candidate.name}..."
            )
        }

        // Resolve Place ID coordinates cleanly if user confirmed from autocomplete list
        val resolvedPlace = if (candidate.hasCoordinates) {
            candidate
        } else {
            when (val placeOutcome = destinationResolver.confirmAndResolvePlace(candidate)) {
                is PlaceResolutionOutcome.Resolved -> placeOutcome.place
                is PlaceResolutionOutcome.ConfigurationRequired -> {
                    _sessionState.update {
                        it.copy(
                            routePhase = RouteSessionPhase.CONFIGURATION_REQUIRED,
                            routeStatusMessage = placeOutcome.message
                        )
                    }
                    return VoiceRouteCalculationOutcome.ErrorOrBlocked(
                        message = placeOutcome.message,
                        isConfigurationBlocker = true
                    )
                }

                PlaceResolutionOutcome.OfflineUnavailable -> {
                    val msg = "Internet connection lost while resolving destination details."
                    _sessionState.update {
                        it.copy(
                            routePhase = RouteSessionPhase.OFFLINE_FALLBACK,
                            routeStatusMessage = msg
                        )
                    }
                    return VoiceRouteCalculationOutcome.ErrorOrBlocked(msg)
                }

                is PlaceResolutionOutcome.Failed -> {
                    _sessionState.update {
                        it.copy(
                            routePhase = RouteSessionPhase.ERROR,
                            routeStatusMessage = placeOutcome.message
                        )
                    }
                    return VoiceRouteCalculationOutcome.ErrorOrBlocked(placeOutcome.message)
                }
            }
        }

        _sessionState.update { it.copy(confirmedDestination = resolvedPlace) }

        return when (val plan = routeAssistant.planWalkingRoute(resolvedPlace)) {
            is RoutePlanningResult.PreviewReady -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.PREVIEW_ACTIVE,
                        activeRoutePreview = plan.previewState,
                        providerCapabilities = plan.capabilities,
                        gpsAccuracyWarning = plan.accuracyWarning,
                        routeStatusMessage = "Walking route preview ready: ${plan.previewState.formattedTotalDistance}, ${plan.previewState.formattedEstimatedDuration}."
                    )
                }
                val accuracyPrefix = plan.accuracyWarning?.let { "$it " } ?: ""
                val fullSpeech = accuracyPrefix + plan.previewState.summarySpeech
                VoiceRouteCalculationOutcome.RouteReady(
                    previewState = plan.previewState,
                    spokenSummary = fullSpeech
                )
            }

            is RoutePlanningResult.GpsUnavailable -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.ERROR,
                        routeStatusMessage = plan.reason
                    )
                }
                VoiceRouteCalculationOutcome.ErrorOrBlocked(plan.reason)
            }

            is RoutePlanningResult.ConfigurationRequired -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.CONFIGURATION_REQUIRED,
                        routeStatusMessage = plan.message
                    )
                }
                VoiceRouteCalculationOutcome.ErrorOrBlocked(
                    message = plan.message,
                    isConfigurationBlocker = true
                )
            }

            is RoutePlanningResult.OfflineFallback -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.OFFLINE_FALLBACK,
                        routeStatusMessage = plan.spokenMessage
                    )
                }
                VoiceRouteCalculationOutcome.ErrorOrBlocked(plan.spokenMessage)
            }

            is RoutePlanningResult.RouteUnavailable -> {
                _sessionState.update {
                    it.copy(
                        routePhase = RouteSessionPhase.ERROR,
                        routeStatusMessage = plan.message
                    )
                }
                VoiceRouteCalculationOutcome.ErrorOrBlocked(plan.message)
            }
        }
    }

    fun updateRoutePreviewState(updater: (RoutePreviewState?) -> RoutePreviewState?) {
        val updated = updater(_sessionState.value.activeRoutePreview)
        _sessionState.update {
            it.copy(
                activeRoutePreview = updated,
                routePhase = if (updated != null) RouteSessionPhase.PREVIEW_ACTIVE else it.routePhase
            )
        }
    }

    fun setClarificationResults(
        query: String,
        phase: RouteSessionPhase,
        results: List<PlaceSearchResult>,
        statusMessage: String?
    ) {
        _sessionState.update {
            it.copy(
                routePhase = phase,
                destinationQuery = query,
                searchCandidates = results,
                routeStatusMessage = statusMessage
            )
        }
    }

    fun setPendingConfirmationDestination(destination: PlaceSearchResult?, statusMessage: String? = null) {
        _sessionState.update {
            it.copy(
                routePhase = if (destination != null) RouteSessionPhase.AWAITING_CONFIRMATION else RouteSessionPhase.IDLE,
                confirmedDestination = destination ?: it.confirmedDestination,
                pendingConfirmationDestination = destination,
                searchCandidates = emptyList(),
                routeStatusMessage = statusMessage ?: it.routeStatusMessage
            )
        }
    }

    fun setOfflineWaypointGuidance(guidance: WaypointGuidance?) {
        _sessionState.update { it.copy(offlineWaypointGuidance = guidance) }
    }

    fun startOrResumeRouteAssistance(): String {
        routeAssistant.refreshLocationAndAccuracy()
        val state = _sessionState.value
        state.activeRoutePreview?.let { preview ->
            return preview.summarySpeech
        }
        state.pendingConfirmationDestination?.let { pending ->
            return "Destination ${pending.name} is ready for confirmation. Confirm on screen or say Yes to plan the walking route."
        }
        return "Route assistance active. Where would you like to go?"
    }

    fun stopRouteAssistance(): String {
        val hadRoute = _sessionState.value.activeRoutePreview != null ||
            _sessionState.value.pendingConfirmationDestination != null ||
            _sessionState.value.confirmedDestination != null ||
            _sessionState.value.offlineWaypointGuidance != null
        _sessionState.update {
            it.copy(
                routePhase = RouteSessionPhase.IDLE,
                searchCandidates = emptyList(),
                pendingConfirmationDestination = null,
                confirmedDestination = null,
                activeRoutePreview = null,
                offlineWaypointGuidance = null,
                routeStatusMessage = if (hadRoute) "Route assistance stopped." else null
            )
        }
        return if (hadRoute) "Route assistance stopped." else "No active route assistance to stop."
    }

    fun answerWhereAmI(): String = routeAssistant.formatWhereAmISummary()

    fun answerDistanceToDestination(): String {
        val s = _sessionState.value
        return routeAssistant.formatDistanceToDestinationSummary(
            confirmedDestination = s.confirmedDestination,
            activePreview = s.activeRoutePreview
        )
    }

    fun repeatDirections(): String {
        return routeAssistant.formatRepeatDirectionsSummary(_sessionState.value.activeRoutePreview)
    }

    fun startObstacleDetection() {
        obstacleAwarenessEngine.start()
    }

    fun stopObstacleDetection() {
        obstacleAwarenessEngine.stop()
    }

    fun describeWhatIsVisible(): String {
        return obstacleAwarenessEngine.describeCurrentScene(SystemClock.uptimeMillis())
    }

    fun muteNavigation(): String {
        audioPriorityManager.setNavigationMuted(true)
        obstacleAwarenessEngine.setMuted(true)
        _sessionState.update { it.copy(isRouteAudioMuted = true) }
        return "Navigation and obstacle announcements muted."
    }

    fun resumeAudio(): String {
        audioPriorityManager.resumeAudio()
        obstacleAwarenessEngine.setMuted(false)
        _sessionState.update { it.copy(isRouteAudioMuted = false) }
        return "Audio resumed."
    }

    fun speakWithPriority(
        text: String,
        category: AssistiveAudioCategory,
        hapticPattern: HapticPattern? = null,
        dedupKey: String? = null,
        cooldownMs: Long = 0L,
        globalCooldownMs: Long = 0L,
        forceInterrupt: Boolean = false,
        bypassMute: Boolean = false
    ): Boolean {
        hapticPattern?.let { audioPriorityManager.audioFeedbackManager.hapticFeedbackManager.vibrate(it) }
        return audioPriorityManager.speak(
            text = text,
            category = category,
            dedupKey = dedupKey,
            cooldownMs = cooldownMs,
            globalCooldownMs = globalCooldownMs,
            forceInterrupt = forceInterrupt,
            bypassMute = bypassMute
        )
    }
}
