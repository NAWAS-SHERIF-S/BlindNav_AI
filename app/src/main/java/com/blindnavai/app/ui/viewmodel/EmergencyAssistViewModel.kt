package com.blindnavai.app.ui.viewmodel

import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.data.local.db.EmergencyContactEntity
import com.blindnavai.app.location.CompassReading
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.location.LocationSnapshot
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.ContactValidationResult
import com.blindnavai.app.utilities.EmergencyAssistanceHelper
import com.blindnavai.app.utilities.EmergencyRequestGuard
import com.blindnavai.app.utilities.LocationFreshnessReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class PendingEmergencyAction {
    data class SpeakDistressAlert(val spokenText: String) : PendingEmergencyAction()
    data class DialContact(val contactName: String, val phoneNumber: String) : PendingEmergencyAction()
    data class ComposeSms(val contactName: String, val phoneNumber: String, val message: String) :
        PendingEmergencyAction()

    data class ShareLocation(val message: String) : PendingEmergencyAction()
    data object DialEmergency112 : PendingEmergencyAction()
}

data class EmergencyConfirmationDialogState(
    val title: String,
    val description: String,
    val action: PendingEmergencyAction
)

class EmergencyAssistViewModel(
    private val container: AppContainer
) : ViewModel() {

    val compass: StateFlow<CompassReading> = container.locationCompassManager.compass
    val location: StateFlow<LocationSnapshot?> = container.locationCompassManager.location
    val locationStatus: StateFlow<String> = container.locationCompassManager.statusMessage
    val availabilityState: StateFlow<LocationAvailabilityState> =
        container.locationCompassManager.availabilityState

    val contacts: StateFlow<List<EmergencyContactEntity>> =
        container.repository.observeEmergencyContacts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val locationFreshness: StateFlow<LocationFreshnessReport> = combine(
        location,
        availabilityState
    ) { loc, _ ->
        EmergencyAssistanceHelper.evaluateLocationFreshness(loc)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        EmergencyAssistanceHelper.evaluateLocationFreshness(null)
    )

    private val _pendingConfirmation = MutableStateFlow<EmergencyConfirmationDialogState?>(null)
    val pendingConfirmation: StateFlow<EmergencyConfirmationDialogState?> =
        _pendingConfirmation.asStateFlow()

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val requestGuard = EmergencyRequestGuard(cooldownMs = 4000L)

    init {
        // Migrate legacy single contact from Settings DataStore into Room once if Room table is empty
        viewModelScope.launch {
            val prefs = container.repository.userPreferences.first()
            val existing = container.repository.observeEmergencyContacts().first()
            if (existing.isEmpty() && prefs.emergencyContactNumber.isNotBlank()) {
                container.repository.addEmergencyContact(
                    name = prefs.emergencyContactName.ifBlank { "Trusted Contact" },
                    phoneNumber = prefs.emergencyContactNumber,
                    relationship = "Trusted",
                    isPrimary = true
                )
            }
        }
    }

    fun startTracking() {
        container.locationCompassManager.startCompass()
        container.locationCompassManager.startLocationUpdates()
    }

    fun stopTracking() {
        container.locationCompassManager.stopCompass()
        container.locationCompassManager.stopLocationUpdates()
    }

    fun speakCurrentLocationStatus() {
        val loc = location.value
        val freshness = EmergencyAssistanceHelper.evaluateLocationFreshness(loc)
        val msg = if (loc != null) {
            val compassText = if (compass.value.isAvailable) {
                " Facing ${compass.value.cardinalDirection}."
            } else {
                ""
            }
            "${freshness.statusSummary} Latitude ${"%.5f".format(loc.latitude)}, Longitude ${"%.5f".format(loc.longitude)}.$compassText"
        } else {
            locationStatus.value
        }
        _feedbackMessage.value = msg
        container.ttsManager.speak(msg, SpeechPriority.CRITICAL_SAFETY, forceInterrupt = true)
    }

    fun addOrUpdateContact(
        editingContact: EmergencyContactEntity?,
        name: String,
        phoneNumber: String,
        relationship: String,
        isPrimary: Boolean
    ): Boolean {
        when (val validation = EmergencyAssistanceHelper.validateContact(name, phoneNumber)) {
            is ContactValidationResult.Invalid -> {
                _feedbackMessage.value = validation.errorMessage
                container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
                container.ttsManager.speak(
                    validation.errorMessage,
                    SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
                return false
            }

            is ContactValidationResult.Valid -> {
                viewModelScope.launch {
                    if (editingContact == null) {
                        val shouldBePrimary = isPrimary || contacts.value.isEmpty()
                        container.repository.addEmergencyContact(
                            name = validation.cleanName,
                            phoneNumber = validation.cleanPhone,
                            relationship = relationship,
                            isPrimary = shouldBePrimary
                        )
                        announceStatus("Added emergency contact ${validation.cleanName}.")
                    } else {
                        container.repository.updateEmergencyContact(
                            editingContact.copy(
                                name = validation.cleanName,
                                phoneNumber = validation.cleanPhone,
                                relationship = relationship.trim(),
                                isPrimary = isPrimary
                            )
                        )
                        announceStatus("Updated emergency contact ${validation.cleanName}.")
                    }
                }
                return true
            }
        }
    }

    fun deleteContact(contact: EmergencyContactEntity) {
        viewModelScope.launch {
            container.repository.deleteEmergencyContact(contact.id)
            announceStatus("Deleted emergency contact ${contact.name}.")
        }
    }

    fun setPrimaryContact(contact: EmergencyContactEntity) {
        viewModelScope.launch {
            container.repository.setPrimaryEmergencyContact(contact.id)
            announceStatus("${contact.name} set as primary emergency contact.")
        }
    }

    fun requestPrimaryEmergencyAssistance(hasTelephony: Boolean) {
        val primary = contacts.value.firstOrNull { it.isPrimary } ?: contacts.value.firstOrNull()
        if (primary != null && hasTelephony) {
            requestDialContact(primary)
        } else if (primary != null) {
            requestSmsComposer(primary)
        } else {
            requestShareLocation()
        }
    }

    fun requestSpeakDistressAlert() {
        val shareText = buildCurrentLocationMessage()
        val spoken = "Attention! I am visually impaired and need assistance. $shareText"
        queueConfirmation(
            title = "Confirm Spoken Distress Alert",
            description = "Speak an emergency distress alert and your current location status aloud?",
            action = PendingEmergencyAction.SpeakDistressAlert(spoken)
        )
    }

    fun requestDialContact(contact: EmergencyContactEntity) {
        queueConfirmation(
            title = "Confirm Call ${contact.name}",
            description = "Open the phone dialer with ${contact.name} (${contact.phoneNumber}) ready to call? BlindNav AI never places calls automatically.",
            action = PendingEmergencyAction.DialContact(contact.name, contact.phoneNumber)
        )
    }

    fun requestDial112() {
        queueConfirmation(
            title = "Confirm Dial 112",
            description = "Open the system phone dialer with emergency number 112?",
            action = PendingEmergencyAction.DialEmergency112
        )
    }

    fun requestSmsComposer(contact: EmergencyContactEntity) {
        val msg = buildCurrentLocationMessage()
        val freshness = EmergencyAssistanceHelper.evaluateLocationFreshness(location.value)
        val ageWarning = if (freshness.freshness != com.blindnavai.app.utilities.LocationFreshness.CURRENT) {
            " Note: ${freshness.statusSummary}"
        } else {
            ""
        }
        queueConfirmation(
            title = "Confirm SMS Composer for ${contact.name}",
            description = "Open your SMS app addressed to ${contact.name} (${contact.phoneNumber}) with your location message pre-filled?$ageWarning You control pressing Send.",
            action = PendingEmergencyAction.ComposeSms(contact.name, contact.phoneNumber, msg)
        )
    }

    fun requestShareLocation() {
        val msg = buildCurrentLocationMessage()
        val freshness = EmergencyAssistanceHelper.evaluateLocationFreshness(location.value)
        val ageWarning = if (freshness.freshness != com.blindnavai.app.utilities.LocationFreshness.CURRENT) {
            " Note: ${freshness.statusSummary}"
        } else {
            ""
        }
        queueConfirmation(
            title = "Confirm Location Share",
            description = "Open Android's system share sheet with your emergency location message?$ageWarning You control which app sends it.",
            action = PendingEmergencyAction.ShareLocation(msg)
        )
    }

    private fun queueConfirmation(
        title: String,
        description: String,
        action: PendingEmergencyAction
    ) {
        if (_pendingConfirmation.value != null) {
            return
        }
        if (!requestGuard.tryAcquire()) {
            val waitMsg = "Please wait a moment before initiating another emergency request."
            _feedbackMessage.value = waitMsg
            container.ttsManager.speak(waitMsg, SpeechPriority.SYSTEM, forceInterrupt = true)
            return
        }
        container.hapticFeedbackManager.vibrate(HapticPattern.IMMEDIATE_HAZARD)
        container.ttsManager.speak(
            "Confirmation required. $title. $description",
            SpeechPriority.CRITICAL_SAFETY,
            forceInterrupt = true
        )
        _pendingConfirmation.value = EmergencyConfirmationDialogState(
            title = title,
            description = description,
            action = action
        )
    }

    fun cancelPendingAction() {
        _pendingConfirmation.value = null
        announceStatus("Emergency action cancelled.")
    }

    fun confirmPendingAction(context: Context) {
        val pending = _pendingConfirmation.value ?: return
        _pendingConfirmation.value = null

        val hasTelephony = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

        when (val action = pending.action) {
            is PendingEmergencyAction.SpeakDistressAlert -> {
                _feedbackMessage.value = "Speaking distress alert aloud."
                container.hapticFeedbackManager.vibrate(HapticPattern.IMMEDIATE_HAZARD)
                container.ttsManager.speak(
                    action.spokenText,
                    SpeechPriority.CRITICAL_SAFETY,
                    forceInterrupt = true
                )
            }

            is PendingEmergencyAction.DialContact -> {
                if (!hasTelephony) {
                    reportError("Phone dialer unavailable on this device (no cellular telephony).")
                    return
                }
                val intent = EmergencyAssistanceHelper.createDialIntent(action.phoneNumber)
                if (intent.resolveActivity(context.packageManager) != null &&
                    runCatching { context.startActivity(intent) }.isSuccess
                ) {
                    announceStatus("Opened phone dialer for ${action.contactName}. Tap Call in the dialer to place the call.")
                } else {
                    reportError("No phone dialer app is available on this device.")
                }
            }

            PendingEmergencyAction.DialEmergency112 -> {
                if (!hasTelephony) {
                    reportError("Phone dialer unavailable on this device (no cellular telephony).")
                    return
                }
                val intent = EmergencyAssistanceHelper.createDialIntent("112")
                if (intent.resolveActivity(context.packageManager) != null &&
                    runCatching { context.startActivity(intent) }.isSuccess
                ) {
                    announceStatus("Opened phone dialer for 112. Tap Call in the dialer to place the call.")
                } else {
                    reportError("No phone dialer app is available on this device.")
                }
            }

            is PendingEmergencyAction.ComposeSms -> {
                val intent = EmergencyAssistanceHelper.createSmsComposerIntent(
                    phoneNumber = action.phoneNumber,
                    messageBody = action.message
                )
                if (intent.resolveActivity(context.packageManager) != null &&
                    runCatching { context.startActivity(intent) }.isSuccess
                ) {
                    announceStatus("Opened SMS composer for ${action.contactName}. Review and press Send in your messaging app.")
                } else {
                    reportError("No SMS messaging app is available on this device. Try Share Location instead.")
                }
            }

            is PendingEmergencyAction.ShareLocation -> {
                val intent = EmergencyAssistanceHelper.createShareSheetIntent(action.message)
                if (runCatching { context.startActivity(intent) }.isSuccess) {
                    announceStatus("Opened system share menu. Select an app and confirm sending.")
                } else {
                    reportError("Unable to open Android system share sheet on this device.")
                }
            }
        }
    }

    fun buildCurrentLocationMessage(): String {
        return EmergencyAssistanceHelper.formatLocationSharingMessage(
            location = location.value,
            unavailableReason = locationStatus.value
        )
    }

    private fun announceStatus(message: String) {
        _feedbackMessage.value = message
        container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        container.ttsManager.speak(message, SpeechPriority.SYSTEM, forceInterrupt = true)
    }

    private fun reportError(message: String) {
        _feedbackMessage.value = message
        container.hapticFeedbackManager.vibrate(HapticPattern.ERROR)
        container.ttsManager.speak(message, SpeechPriority.SYSTEM, forceInterrupt = true)
    }
}
