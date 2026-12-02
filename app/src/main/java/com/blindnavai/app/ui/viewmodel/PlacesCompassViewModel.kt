package com.blindnavai.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.data.local.db.SavedWaypointEntity
import com.blindnavai.app.location.CompassReading
import com.blindnavai.app.location.DestinationQueryResolver
import com.blindnavai.app.location.DestinationResolution
import com.blindnavai.app.location.ExternalNavigationHelper
import com.blindnavai.app.location.ExternalNavigationLaunchResult
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.location.LocationSnapshot
import com.blindnavai.app.location.WaypointGuidance
import com.blindnavai.app.utilities.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PendingWalkingDestination(
    val displayLabel: String,
    val navigationQuery: String
)

class PlacesCompassViewModel(
    private val container: AppContainer
) : ViewModel() {

    val compass: StateFlow<CompassReading> = container.locationCompassManager.compass
    val location: StateFlow<LocationSnapshot?> = container.locationCompassManager.location
    val locationStatus: StateFlow<String> = container.locationCompassManager.statusMessage
    val availabilityState: StateFlow<LocationAvailabilityState> =
        container.locationCompassManager.availabilityState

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

    private val _externalNavMessage = MutableStateFlow<String?>(null)
    val externalNavMessage: StateFlow<String?> = _externalNavMessage.asStateFlow()

    private val _isDictatingDestination = MutableStateFlow(false)
    val isDictatingDestination: StateFlow<Boolean> = _isDictatingDestination.asStateFlow()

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
    }

    fun stopTracking() {
        container.locationCompassManager.stopCompass()
        container.locationCompassManager.stopLocationUpdates()
    }

    fun updateDestinationInput(value: String) {
        _destinationInput.value = value
    }

    fun startDestinationDictation() {
        if (!container.speechRecognitionManager.isRecognitionAvailable()) {
            val msg = "Speech recognition is unavailable on this device. Please type your destination."
            _externalNavMessage.value = msg
            container.ttsManager.speak(msg, SpeechPriority.SYSTEM, forceInterrupt = true)
            return
        }

        val wasSpeaking = container.ttsManager.isSpeaking.value
        container.ttsManager.setSuppressedForMicrophone(true)
        container.speechRecognitionManager.markPreparingMic()
        _isDictatingDestination.value = true
        container.hapticFeedbackManager.vibrate(HapticPattern.LISTENING_START)

        viewModelScope.launch {
            if (wasSpeaking) {
                delay(280L)
            }
            container.speechRecognitionManager.startDictation(
                onDictatedText = { transcript ->
                    _destinationInput.value = transcript
                    _externalNavMessage.value = "Destination entered: $transcript"
                    viewModelScope.launch {
                        delay(80L)
                        container.ttsManager.speak(
                            "Destination set to $transcript. Tap Walking Directions to confirm.",
                            SpeechPriority.SYSTEM,
                            forceInterrupt = true
                        )
                    }
                },
                onSessionEnded = {
                    _isDictatingDestination.value = false
                    container.ttsManager.setSuppressedForMicrophone(false)
                }
            )
        }
    }

    fun requestExternalWalkingNavigation(rawDestination: String) {
        val cleaned = rawDestination.trim()
        if (cleaned.isEmpty()) {
            val msg = "Enter or speak a destination first."
            _externalNavMessage.value = msg
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            container.ttsManager.speak(msg, SpeechPriority.SYSTEM, forceInterrupt = true)
            return
        }

        _pendingConfirmation.value = PendingWalkingDestination(
            displayLabel = cleaned,
            navigationQuery = cleaned
        )
        container.ttsManager.speak(
            "Confirm walking directions to $cleaned. Walking route guidance will be provided by the external map app, and camera obstacle detection will pause while you leave BlindNav AI.",
            SpeechPriority.SYSTEM,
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
        container.ttsManager.speak(
            "Confirm walking directions to ${waypoint.name}. Walking route guidance will be provided by the external map app, and camera obstacle detection will pause.",
            SpeechPriority.SYSTEM,
            forceInterrupt = true
        )
    }

    fun cancelWalkingConfirmation() {
        _pendingConfirmation.value = null
        container.ttsManager.speak("Navigation launch cancelled.", SpeechPriority.SYSTEM, forceInterrupt = true)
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

        _externalNavMessage.value = spokenAndUiMessage
        container.ttsManager.speak(spokenAndUiMessage, SpeechPriority.SYSTEM, forceInterrupt = true)
    }

    fun speakHeadingAndLocation() {
        val c = compass.value
        val loc = location.value
        val text = buildString {
            if (c.isAvailable) {
                append("Heading ${c.cardinalDirection}, ${c.azimuthDegrees.toInt()} degrees. ")
            } else {
                append("Compass sensor unavailable. ")
            }
            if (loc != null) {
                val precision = if (loc.isApproximateOnly) "Approximate" else "Precise"
                append(
                    "$precision location: Latitude ${"%.5f".format(loc.latitude)}, Longitude ${"%.5f".format(loc.longitude)}, " +
                        "accuracy ${loc.accuracyMeters.toInt()} meters."
                )
            } else {
                append(locationStatus.value)
            }
        }
        container.ttsManager.speak(text, SpeechPriority.SYSTEM, forceInterrupt = true)
    }

    fun saveCurrentWaypoint(name: String, notes: String) {
        val current = location.value
        if (current == null) {
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            container.ttsManager.speak(
                "Cannot save GPS coordinates yet. Waiting for location fix.",
                SpeechPriority.SYSTEM,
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
            container.ttsManager.speak(
                "Saved GPS destination $cleanName locally.",
                SpeechPriority.SYSTEM,
                forceInterrupt = true
            )
        }
    }

    fun saveNamedDestination(destinationText: String, notes: String = "") {
        val cleaned = destinationText.trim()
        if (cleaned.isEmpty()) {
            container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
            container.ttsManager.speak(
                "Enter or speak a destination name before saving.",
                SpeechPriority.SYSTEM,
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
            container.ttsManager.speak(
                "Saved destination $cleaned locally.",
                SpeechPriority.SYSTEM,
                forceInterrupt = true
            )
        }
    }

    fun guideToWaypoint(waypoint: SavedWaypointEntity) {
        if (!waypoint.hasCoordinates) {
            requestExternalWalkingToWaypoint(waypoint)
            return
        }
        val guidance = container.locationCompassManager.computeGuidance(waypoint)
        if (guidance == null) {
            container.ttsManager.speak(
                "Current GPS location not ready to calculate offline bearing to ${waypoint.name}.",
                SpeechPriority.SYSTEM,
                forceInterrupt = true
            )
            return
        }
        _selectedGuidance.value = guidance
        container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        container.ttsManager.speak(
            guidance.spokenInstruction,
            SpeechPriority.NAVIGATION,
            forceInterrupt = true
        )
    }

    fun guideToDestinationQuery(query: String) {
        val normalized = query.trim()
        if (normalized.isEmpty()) return
        _destinationInput.value = normalized
        when (val resolved = DestinationQueryResolver.resolve(normalized, waypoints.value, location.value != null)) {
            is DestinationResolution.OfflineWaypointGuidance -> guideToWaypoint(resolved.waypoint)
            is DestinationResolution.ExternalWalkingTarget -> {
                _pendingConfirmation.value = PendingWalkingDestination(
                    displayLabel = resolved.displayLabel,
                    navigationQuery = resolved.navigationQuery
                )
                container.ttsManager.speak(
                    "Confirm walking directions to ${resolved.displayLabel}. Walking route guidance will be provided by the external map app, and camera obstacle detection will pause.",
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }

            DestinationResolution.EmptyQuery -> Unit
        }
    }

    fun deleteWaypoint(id: Long) {
        viewModelScope.launch {
            container.repository.deleteWaypoint(id)
            container.ttsManager.speak("Destination deleted.", SpeechPriority.SYSTEM, forceInterrupt = true)
        }
    }
}
