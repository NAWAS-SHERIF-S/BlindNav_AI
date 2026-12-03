package com.blindnavai.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.AssistiveAudioCategory
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.data.local.db.SavedWaypointEntity
import com.blindnavai.app.location.CompassReading
import com.blindnavai.app.location.DestinationResolveResult
import com.blindnavai.app.location.ExternalNavigationHelper
import com.blindnavai.app.location.ExternalNavigationLaunchResult
import com.blindnavai.app.location.LocationAccuracyReport
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.location.LocationSnapshot
import com.blindnavai.app.location.PedestrianRouteSafety
import com.blindnavai.app.location.PlaceResolutionOutcome
import com.blindnavai.app.location.PlaceSearchResult
import com.blindnavai.app.location.RoutePreviewController
import com.blindnavai.app.location.RoutePreviewState
import com.blindnavai.app.location.WaypointGuidance
import com.blindnavai.app.navigation.RouteSessionPhase
import com.blindnavai.app.navigation.VoiceRouteCalculationOutcome
import com.blindnavai.app.utilities.AppContainer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingWalkingDestination(
    val displayLabel: String,
    val navigationQuery: String
)

enum class MapStatusKind {
    IDLE,
    LOADING,
    ROUTE_READY,
    CONFIGURATION_REQUIRED,
    OFFLINE,
    ERROR
}

class PlacesCompassViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val sessionManager = container.navigationSessionManager
    private val destinationResolver = container.destinationResolver
    private val routeAssistant = container.routeAssistant
    private val audioPriorityManager = container.audioPriorityManager

    val compass: StateFlow<CompassReading> = container.locationCompassManager.compass
    val location: StateFlow<LocationSnapshot?> = container.locationCompassManager.location
    val locationStatus: StateFlow<String> = container.locationCompassManager.statusMessage
    val availabilityState: StateFlow<LocationAvailabilityState> =
        container.locationCompassManager.availabilityState
    val accuracyReport: StateFlow<LocationAccuracyReport> =
        container.locationCompassManager.accuracyReport

    val speechCapability: StateFlow<SpeechRecognitionCapability> =
        container.speechRecognitionManager.capability

    val waypoints: StateFlow<List<SavedWaypointEntity>> = container.repository.observeWaypoints()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _selectedGuidance = MutableStateFlow<WaypointGuidance?>(null)
    val selectedGuidance: StateFlow<WaypointGuidance?> = _selectedGuidance.asStateFlow()

    private val _destinationInput = MutableStateFlow("")
    val destinationInput: StateFlow<String> = _destinationInput.asStateFlow()

    private val _pendingConfirmation = MutableStateFlow<PendingWalkingDestination?>(null)
    val pendingConfirmation: StateFlow<PendingWalkingDestination?> = _pendingConfirmation.asStateFlow()

    private val _isDictatingDestination = MutableStateFlow(false)
    val isDictatingDestination: StateFlow<Boolean> = _isDictatingDestination.asStateFlow()

    private val _isSearchingPlaces = MutableStateFlow(false)
    val isSearchingPlaces: StateFlow<Boolean> = _isSearchingPlaces.asStateFlow()

    private val _isResolvingPlace = MutableStateFlow(false)
    val isResolvingPlace: StateFlow<Boolean> = _isResolvingPlace.asStateFlow()

    private val _isLoadingRoute = MutableStateFlow(false)
    val isLoadingRoute: StateFlow<Boolean> = _isLoadingRoute.asStateFlow()

    private val _localStatusMessage = MutableStateFlow<String?>(null)

    val searchResults: StateFlow<List<PlaceSearchResult>> = sessionManager.sessionState
        .map { it.searchCandidates }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val confirmedDestination: StateFlow<PlaceSearchResult?> = sessionManager.sessionState
        .map { it.confirmedDestination }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val pendingInAppConfirmation: StateFlow<PlaceSearchResult?> = sessionManager.sessionState
        .map { it.pendingConfirmationDestination }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val routePreviewState: StateFlow<RoutePreviewState?> = sessionManager.sessionState
        .map { it.activeRoutePreview }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val isRouteAudioMuted: StateFlow<Boolean> = sessionManager.sessionState
        .map { it.isRouteAudioMuted }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val externalNavMessage: StateFlow<String?> = combine(
        sessionManager.sessionState,
        _localStatusMessage
    ) { session, local ->
        local ?: session.routeStatusMessage
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val mapStatusKind: StateFlow<MapStatusKind> = sessionManager.sessionState
        .map { session ->
            when (session.routePhase) {
                RouteSessionPhase.IDLE,
                RouteSessionPhase.AWAITING_CLARIFICATION,
                RouteSessionPhase.AWAITING_CONFIRMATION -> MapStatusKind.IDLE
                RouteSessionPhase.RESOLVING_DESTINATION,
                RouteSessionPhase.CALCULATING_ROUTE -> MapStatusKind.LOADING
                RouteSessionPhase.PREVIEW_ACTIVE -> MapStatusKind.ROUTE_READY
                RouteSessionPhase.OFFLINE_FALLBACK -> MapStatusKind.OFFLINE
                RouteSessionPhase.CONFIGURATION_REQUIRED -> MapStatusKind.CONFIGURATION_REQUIRED
                RouteSessionPhase.ERROR -> MapStatusKind.ERROR
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MapStatusKind.IDLE)

    val isMapsSdkConfigured: Boolean
        get() = container.googleMapsRoutingRepository.isMapsSdkConfigured()

    val isRoutesProxyConfigured: Boolean
        get() = container.googleMapsRoutingRepository.isRoutesProxyConfigured()

    val credentialsSummaryMessage: String?
        get() = routeAssistant.configurationBlocker()

    private var autocompleteJob: Job? = null

    val waypointGuidances: StateFlow<List<WaypointGuidance>> = combine(
        waypoints,
        location,
        compass
    ) { list, _, _ ->
        list.mapNotNull { waypoint ->
            container.locationCompassManager.computeGuidance(waypoint)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun startTracking() {
        container.locationCompassManager.startCompass()
        container.locationCompassManager.startLocationUpdates()
        container.locationCompassManager.refreshAccuracyReport()
    }

    fun stopTracking() {
        container.locationCompassManager.stopCompass()
        container.locationCompassManager.stopLocationUpdates()
    }

    fun updateDestinationInput(value: String) {
        _destinationInput.value = value
        _localStatusMessage.value = null
        autocompleteJob?.cancel()
        val trimmed = value.trim()
        if (trimmed.length < 2) {
            if (trimmed.isEmpty()) {
                sessionManager.setClarificationResults("", RouteSessionPhase.IDLE, emptyList(), null)
            }
            return
        }
        autocompleteJob = viewModelScope.launch {
            delay(350L)
            executePlaceSearch(query = trimmed, announceResult = false)
        }
    }

    fun startDestinationDictation() {
        if (!container.speechRecognitionManager.isRecognitionAvailable()) {
            val msg = "Speech recognition is unavailable on this device. Please type your destination."
            _localStatusMessage.value = msg
            audioPriorityManager.speak(msg, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
            return
        }

        val wasSpeaking = container.ttsManager.isSpeaking.value
        audioPriorityManager.acquireMicrophoneSession()
        container.speechRecognitionManager.markPreparingMic()
        _isDictatingDestination.value = true
        container.hapticFeedbackManager.vibrate(HapticPattern.LISTENING_START)

        viewModelScope.launch {
            if (wasSpeaking) {
                delay(280L)
            }
            container.speechRecognitionManager.startDictation(
                onDictatedText = { transcript ->
                    val cleaned = transcript.trim()
                    _destinationInput.value = cleaned
                    searchDestinationPlaces(cleaned)
                },
                onSessionEnded = {
                    _isDictatingDestination.value = false
                    audioPriorityManager.releaseMicrophoneSession()
                }
            )
        }
    }

    fun searchDestinationPlaces(query: String) {
        val cleaned = query.trim()
        _destinationInput.value = cleaned
        _localStatusMessage.value = null
        autocompleteJob?.cancel()
        if (cleaned.isEmpty()) {
            sessionManager.setClarificationResults("", RouteSessionPhase.IDLE, emptyList(), null)
            return
        }
        viewModelScope.launch {
            executePlaceSearch(query = cleaned, announceResult = true)
        }
    }

    private suspend fun executePlaceSearch(
        query: String,
        announceResult: Boolean
    ): DestinationResolveResult {
        _isSearchingPlaces.value = true
        val outcome = destinationResolver.resolveQuery(
            rawQuery = query,
            savedWaypoints = waypoints.value,
            origin = location.value
        )
        _isSearchingPlaces.value = false

        when (outcome) {
            DestinationResolveResult.EmptyQuery -> {
                sessionManager.setClarificationResults("", RouteSessionPhase.IDLE, emptyList(), null)
            }

            is DestinationResolveResult.SingleCandidate -> {
                val place = outcome.candidate
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.IDLE,
                    results = listOf(place),
                    statusMessage = "Found ${place.name}. Select it below to confirm."
                )
                if (announceResult) {
                    audioPriorityManager.speak(
                        "Found ${place.name}, ${place.displayAddress}. Select it to confirm route preview.",
                        AssistiveAudioCategory.ROUTE_GUIDANCE,
                        forceInterrupt = true
                    )
                }
            }

            is DestinationResolveResult.ClarificationNeeded -> {
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.AWAITING_CLARIFICATION,
                    results = outcome.candidates,
                    statusMessage = "Found ${outcome.candidates.size} suggestions for $query. Select one to confirm."
                )
                if (announceResult) {
                    audioPriorityManager.speak(
                        "Found ${outcome.candidates.size} destination suggestions for $query. Select one to resolve Place ID.",
                        AssistiveAudioCategory.ROUTE_GUIDANCE,
                        forceInterrupt = true
                    )
                }
            }

            is DestinationResolveResult.ConfigurationBlocked -> {
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.CONFIGURATION_REQUIRED,
                    results = outcome.savedMatches,
                    statusMessage = outcome.message
                )
                if (announceResult) {
                    audioPriorityManager.speak(
                        outcome.message,
                        AssistiveAudioCategory.ASSISTANT_RESPONSE,
                        forceInterrupt = true
                    )
                }
            }

            is DestinationResolveResult.OfflineSavedCandidates -> {
                val msg = if (outcome.savedMatches.isEmpty()) {
                    "Offline mode: Google Places autocomplete unavailable and no saved places matched $query."
                } else {
                    "Offline mode: found ${outcome.savedMatches.size} locally saved places matching $query."
                }
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.OFFLINE_FALLBACK,
                    results = outcome.savedMatches,
                    statusMessage = msg
                )
                if (announceResult) {
                    audioPriorityManager.speak(msg, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
                }
            }

            is DestinationResolveResult.IncorrectOrEmptyDestination -> {
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.ERROR,
                    results = emptyList(),
                    statusMessage = outcome.message
                )
                if (announceResult) {
                    audioPriorityManager.speak(outcome.message, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
                }
            }

            is DestinationResolveResult.Failed -> {
                sessionManager.setClarificationResults(
                    query = query,
                    phase = RouteSessionPhase.ERROR,
                    results = outcome.savedMatches,
                    statusMessage = outcome.message
                )
                if (announceResult) {
                    audioPriorityManager.speak(outcome.message, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
                }
            }
        }
        return outcome
    }

    fun selectSearchCandidateForConfirmation(candidate: PlaceSearchResult) {
        _localStatusMessage.value = null
        viewModelScope.launch {
            _isResolvingPlace.value = true
            when (val resolution = destinationResolver.confirmAndResolvePlace(candidate)) {
                is PlaceResolutionOutcome.Resolved -> {
                    val resolved = resolution.place
                    val msg = "Resolved destination: ${resolved.name}, ${resolved.displayAddress}. Confirm to calculate walking route preview."
                    sessionManager.setPendingConfirmationDestination(resolved, msg)
                    container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
                    audioPriorityManager.speak(
                        msg,
                        AssistiveAudioCategory.ROUTE_GUIDANCE,
                        forceInterrupt = true
                    )
                }

                is PlaceResolutionOutcome.ConfigurationRequired -> {
                    sessionManager.setClarificationResults(
                        _destinationInput.value,
                        RouteSessionPhase.CONFIGURATION_REQUIRED,
                        emptyList(),
                        resolution.message
                    )
                    audioPriorityManager.speak(
                        resolution.message,
                        AssistiveAudioCategory.ASSISTANT_RESPONSE,
                        forceInterrupt = true
                    )
                }

                PlaceResolutionOutcome.OfflineUnavailable -> {
                    val msg = "Offline mode: cannot resolve Google Place ID without internet."
                    sessionManager.setClarificationResults(
                        _destinationInput.value,
                        RouteSessionPhase.OFFLINE_FALLBACK,
                        emptyList(),
                        msg
                    )
                    audioPriorityManager.speak(msg, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
                }

                is PlaceResolutionOutcome.Failed -> {
                    sessionManager.setClarificationResults(
                        _destinationInput.value,
                        RouteSessionPhase.ERROR,
                        emptyList(),
                        resolution.message
                    )
                    container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                    audioPriorityManager.speak(
                        resolution.message,
                        AssistiveAudioCategory.ASSISTANT_RESPONSE,
                        forceInterrupt = true
                    )
                }
            }
            _isResolvingPlace.value = false
        }
    }

    fun confirmPendingInAppDestinationAndFetchRoute() {
        val target = pendingInAppConfirmation.value ?: confirmedDestination.value ?: return
        _localStatusMessage.value = null
        viewModelScope.launch {
            _isLoadingRoute.value = true
            when (val outcome = sessionManager.confirmAndCalculateRouteFromSession(target)) {
                is VoiceRouteCalculationOutcome.RouteReady -> {
                    container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
                    audioPriorityManager.speak(
                        outcome.spokenSummary,
                        AssistiveAudioCategory.ROUTE_GUIDANCE,
                        forceInterrupt = true
                    )
                }

                is VoiceRouteCalculationOutcome.ErrorOrBlocked -> {
                    container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                    audioPriorityManager.speak(
                        outcome.message,
                        AssistiveAudioCategory.ASSISTANT_RESPONSE,
                        forceInterrupt = true
                    )
                }
            }
            _isLoadingRoute.value = false
        }
    }

    fun dismissPendingInAppConfirmation() {
        sessionManager.setPendingConfirmationDestination(null, "Destination confirmation cancelled.")
        audioPriorityManager.speak(
            "Destination confirmation cancelled.",
            AssistiveAudioCategory.USER_CONTROL,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun guideToDestinationQuery(query: String) {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return
        _destinationInput.value = cleaned
        viewModelScope.launch {
            sessionManager.resolveSpokenDestinationRequest(cleaned)
        }
    }

    fun speakRouteSummaryAndWarning() {
        val state = routePreviewState.value
        if (state == null) {
            speakHeadingAndLocation()
            return
        }
        audioPriorityManager.speak(
            state.summarySpeech,
            AssistiveAudioCategory.ROUTE_GUIDANCE,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun speakFocusedPreviewStep() {
        val state = routePreviewState.value ?: return
        audioPriorityManager.speak(
            RoutePreviewController.formatFocusedStepSpeech(state),
            AssistiveAudioCategory.ROUTE_GUIDANCE,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun focusNextPreviewStep() {
        sessionManager.updateRoutePreviewState { current ->
            current?.let(RoutePreviewController::focusNextStep)
        }
        routePreviewState.value?.let { updated ->
            audioPriorityManager.speak(
                RoutePreviewController.formatFocusedStepSpeech(updated),
                AssistiveAudioCategory.ROUTE_GUIDANCE,
                forceInterrupt = true
            )
        }
    }

    fun focusPreviousPreviewStep() {
        sessionManager.updateRoutePreviewState { current ->
            current?.let(RoutePreviewController::focusPreviousStep)
        }
        routePreviewState.value?.let { updated ->
            audioPriorityManager.speak(
                RoutePreviewController.formatFocusedStepSpeech(updated),
                AssistiveAudioCategory.ROUTE_GUIDANCE,
                forceInterrupt = true
            )
        }
    }

    fun speakPedestrianWarning() {
        audioPriorityManager.speak(
            PedestrianRouteSafety.PEDESTRIAN_ROUTE_WARNING,
            AssistiveAudioCategory.URGENT_NOTIFICATION,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun toggleRouteAudioMuted() {
        if (isRouteAudioMuted.value) {
            sessionManager.resumeAudio()
        } else {
            val msg = sessionManager.muteNavigation()
            audioPriorityManager.speak(
                msg,
                AssistiveAudioCategory.USER_CONTROL,
                forceInterrupt = true,
                bypassMute = true
            )
        }
    }

    fun stopInAppNavigation() {
        _selectedGuidance.value = null
        _localStatusMessage.value = null
        val msg = sessionManager.stopRouteAssistance()
        container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        audioPriorityManager.stopAllAudio(spokenConfirmation = msg)
    }

    fun saveResolvedPlaceLocally(place: PlaceSearchResult) {
        val lat = place.latitude ?: return
        val lon = place.longitude ?: return
        viewModelScope.launch {
            container.repository.saveWaypoint(
                name = place.name,
                notes = "Saved via Google Places",
                latitude = lat,
                longitude = lon,
                accuracyMeters = 0f,
                addressQuery = place.displayAddress
            )
            container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
            val msg = "Saved ${place.name} to local Saved Destinations."
            _localStatusMessage.value = msg
            audioPriorityManager.speak(msg, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
        }
    }

    fun requestExternalWalkingNavigation(rawDestination: String) {
        val cleaned = rawDestination.trim()
        if (cleaned.isEmpty()) {
            val msg = "Enter or speak a destination first."
            _localStatusMessage.value = msg
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            audioPriorityManager.speak(msg, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
            return
        }

        _pendingConfirmation.value = PendingWalkingDestination(
            displayLabel = cleaned,
            navigationQuery = cleaned
        )
        audioPriorityManager.speak(
            "Confirm opening Google Maps app for live turn-by-turn walking navigation to $cleaned. Camera obstacle detection pauses outside BlindNav AI.",
            AssistiveAudioCategory.ASSISTANT_RESPONSE,
            forceInterrupt = true
        )
    }

    fun requestExternalWalkingToWaypoint(waypoint: SavedWaypointEntity) {
        val query = when {
            waypoint.hasCoordinates -> "${waypoint.latitude},${waypoint.longitude}"
            waypoint.addressQuery.isNotBlank() -> waypoint.addressQuery
            else -> waypoint.name
        }
        _pendingConfirmation.value = PendingWalkingDestination(
            displayLabel = waypoint.name,
            navigationQuery = query
        )
        audioPriorityManager.speak(
            "Confirm opening Google Maps app for walking directions to ${waypoint.name}.",
            AssistiveAudioCategory.ASSISTANT_RESPONSE,
            forceInterrupt = true
        )
    }

    fun cancelWalkingConfirmation() {
        _pendingConfirmation.value = null
        audioPriorityManager.speak(
            "External map launch cancelled.",
            AssistiveAudioCategory.USER_CONTROL,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun confirmAndLaunchWalkingNavigation(context: Context) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null

        val result = ExternalNavigationHelper.launchWalkingDirections(
            context = context,
            destination = pending.navigationQuery,
            origin = location.value
        )

        val spokenAndUiMessage = when (result) {
            is ExternalNavigationLaunchResult.LaunchedInMapsApp -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
                "Opening Google Maps walking directions to ${pending.displayLabel}. Camera detection does not run in the background."
            }

            is ExternalNavigationLaunchResult.LaunchedInBrowserFallback -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
                "Google Maps app not installed. Opening walking directions to ${pending.displayLabel} in your web browser."
            }

            ExternalNavigationLaunchResult.NoInternetOffline -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                "No internet connection. Cannot load online walking routes. Use offline compass guidance for GPS-saved places below."
            }

            ExternalNavigationLaunchResult.NoMapOrBrowserInstalled -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                "No maps app or web browser is installed to open walking directions."
            }

            ExternalNavigationLaunchResult.InvalidDestination -> {
                container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                "Please enter a valid destination."
            }
        }

        _localStatusMessage.value = spokenAndUiMessage
        audioPriorityManager.speak(spokenAndUiMessage, AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
    }

    fun speakHeadingAndLocation() {
        val text = routeAssistant.formatWhereAmISummary()
        audioPriorityManager.speak(
            text,
            AssistiveAudioCategory.ROUTE_GUIDANCE,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun saveCurrentWaypoint(name: String, notes: String) {
        val current = location.value
        if (current == null) {
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            audioPriorityManager.speak(
                "Cannot save GPS coordinates yet. Waiting for location fix.",
                AssistiveAudioCategory.ASSISTANT_RESPONSE,
                forceInterrupt = true
            )
            return
        }
        viewModelScope.launch {
            val cleanName = name.trim().ifEmpty { "Saved Place" }
            container.repository.saveWaypoint(
                name = cleanName,
                notes = notes,
                latitude = current.latitude,
                longitude = current.longitude,
                accuracyMeters = current.accuracyMeters,
                addressQuery = _destinationInput.value.trim()
            )
            container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
            audioPriorityManager.speak(
                "Saved GPS destination $cleanName locally.",
                AssistiveAudioCategory.ASSISTANT_RESPONSE,
                forceInterrupt = true
            )
        }
    }

    fun saveNamedDestination(destinationText: String, notes: String = "") {
        val cleaned = destinationText.trim()
        if (cleaned.isEmpty()) {
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            audioPriorityManager.speak(
                "Enter or speak a destination name before saving.",
                AssistiveAudioCategory.ASSISTANT_RESPONSE,
                forceInterrupt = true
            )
            return
        }
        viewModelScope.launch {
            val current = location.value
            if (current != null && notes.equals("CURRENT_GPS", ignoreCase = true)) {
                container.repository.saveWaypoint(
                    name = cleaned,
                    notes = "",
                    latitude = current.latitude,
                    longitude = current.longitude,
                    accuracyMeters = current.accuracyMeters,
                    addressQuery = cleaned
                )
            } else {
                container.repository.saveNamedDestination(
                    name = cleaned,
                    addressQuery = cleaned,
                    notes = notes
                )
            }
            container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
            audioPriorityManager.speak(
                "Saved destination $cleaned locally.",
                AssistiveAudioCategory.ASSISTANT_RESPONSE,
                forceInterrupt = true
            )
        }
    }

    fun guideToWaypoint(waypoint: SavedWaypointEntity) {
        if (!waypoint.hasCoordinates) {
            searchDestinationPlaces(waypoint.addressQuery.ifBlank { waypoint.name })
            return
        }
        val guidance = container.locationCompassManager.computeGuidance(waypoint)
        if (guidance == null) {
            audioPriorityManager.speak(
                "Current GPS location not ready to calculate offline bearing to ${waypoint.name}.",
                AssistiveAudioCategory.ASSISTANT_RESPONSE,
                forceInterrupt = true
            )
            return
        }
        _selectedGuidance.value = guidance
        sessionManager.setOfflineWaypointGuidance(guidance)
        val savedAsPlace = RoutePreviewController.fromSavedWaypoint(waypoint)
        sessionManager.setPendingConfirmationDestination(savedAsPlace)
        container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        audioPriorityManager.speak(
            guidance.spokenInstruction,
            AssistiveAudioCategory.ROUTE_GUIDANCE,
            forceInterrupt = true
        )
    }

    fun deleteWaypoint(id: Long) {
        viewModelScope.launch {
            container.repository.deleteWaypoint(id)
            audioPriorityManager.speak("Destination deleted.", AssistiveAudioCategory.ASSISTANT_RESPONSE, forceInterrupt = true)
        }
    }
}
