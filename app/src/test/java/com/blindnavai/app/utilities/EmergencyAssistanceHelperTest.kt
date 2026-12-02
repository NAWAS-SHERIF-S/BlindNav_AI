package com.blindnavai.app.utilities

import com.blindnavai.app.location.LocationSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmergencyAssistanceHelperTest {

    @Test
    fun validateContact_rejectsBlankNameOrInvalidPhoneAndAcceptsValid() {
        assertTrue(EmergencyAssistanceHelper.validateContact("  ", "5551234") is ContactValidationResult.Invalid)
        assertTrue(EmergencyAssistanceHelper.validateContact("Alice", "12") is ContactValidationResult.Invalid)

        val valid = EmergencyAssistanceHelper.validateContact("  Alice  ", " +1 (555) 123-4567 ")
        assertTrue(valid is ContactValidationResult.Valid)
        val cast = valid as ContactValidationResult.Valid
        assertEquals("Alice", cast.cleanName)
        assertEquals("+1 (555) 123-4567", cast.cleanPhone)
    }

    @Test
    fun evaluateLocationFreshness_andMessageFormatter_handleCurrentOutdatedAndUnavailable() {
        val now = 1_700_000_000_000L

        val currentLoc = LocationSnapshot(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 10f,
            provider = "gps",
            timestampMs = now - 15_000L
        )
        val currentFreshness = EmergencyAssistanceHelper.evaluateLocationFreshness(currentLoc, now)
        assertEquals(LocationFreshness.CURRENT, currentFreshness.freshness)

        val currentMsg = EmergencyAssistanceHelper.formatLocationSharingMessage(currentLoc, "", now)
        assertTrue(currentMsg.contains("12.971600, 77.594600"))
        assertTrue(currentMsg.contains("Timestamp:"))
        assertTrue(currentMsg.contains("https://maps.google.com/?q=12.971600,77.594600"))
        assertFalse(currentMsg.contains("WARNING: Last known location is outdated"))

        val outdatedLoc = currentLoc.copy(timestampMs = now - 300_000L) // 5 min old
        val outdatedFreshness = EmergencyAssistanceHelper.evaluateLocationFreshness(outdatedLoc, now)
        assertEquals(LocationFreshness.OUTDATED, outdatedFreshness.freshness)
        val outdatedMsg = EmergencyAssistanceHelper.formatLocationSharingMessage(outdatedLoc, "", now)
        assertTrue(outdatedMsg.contains("WARNING: Last known location is outdated"))

        val unavailableMsg = EmergencyAssistanceHelper.formatLocationSharingMessage(
            location = null,
            unavailableReason = "GPS disabled",
            nowEpochMs = now
        )
        assertTrue(unavailableMsg.contains("Location status: Unavailable (GPS disabled)"))
        assertFalse(unavailableMsg.contains("maps.google.com"))
    }

    @Test
    fun dialAndSmsUris_sanitizeAndFormatCorrectly() {
        assertEquals("tel:+15551234567", EmergencyAssistanceHelper.buildDialUriString("+1 (555) 123-4567"))
        assertEquals("smsto:+15551234567", EmergencyAssistanceHelper.buildSmsUriString("+1 (555) 123-4567"))
    }

    @Test
    fun emergencyRequestGuard_preventsAccidentalRapidRepeats() {
        var now = 10_000L
        val guard = EmergencyRequestGuard(cooldownMs = 4000L, clockMs = { now })

        assertTrue(guard.tryAcquire())
        assertFalse(guard.tryAcquire())
        now = 12_500L
        assertFalse(guard.tryAcquire())
        now = 14_500L
        assertTrue(guard.tryAcquire())
    }
}
