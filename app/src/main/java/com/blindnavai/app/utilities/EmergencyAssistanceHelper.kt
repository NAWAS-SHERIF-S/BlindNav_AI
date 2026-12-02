package com.blindnavai.app.utilities

import android.content.Intent
import android.net.Uri
import com.blindnavai.app.location.LocationSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LocationFreshness {
    CURRENT,
    OUTDATED,
    UNAVAILABLE
}

data class LocationFreshnessReport(
    val freshness: LocationFreshness,
    val ageMinutes: Long,
    val statusSummary: String
)

sealed class ContactValidationResult {
    data class Valid(val cleanName: String, val cleanPhone: String) : ContactValidationResult()
    data class Invalid(val errorMessage: String) : ContactValidationResult()
}

/**
 * Prevents accidental double-taps and repeated emergency requests within [cooldownMs].
 */
class EmergencyRequestGuard(
    private val cooldownMs: Long = 4000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var lastTriggerMs: Long = 0L

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        if (lastTriggerMs > 0L && (now - lastTriggerMs) < cooldownMs) {
            return false
        }
        lastTriggerMs = now
        return true
    }

    @Synchronized
    fun reset() {
        lastTriggerMs = 0L
    }
}

object EmergencyAssistanceHelper {

    const val DEFAULT_MAX_LOCATION_AGE_MS = 120_000L

    fun validateContact(name: String, phoneNumber: String): ContactValidationResult {
        val cleanName = name.trim()
        val cleanPhone = phoneNumber.trim()
        if (cleanName.isEmpty()) {
            return ContactValidationResult.Invalid("Contact name cannot be empty.")
        }
        val digitsOnly = cleanPhone.filter { it.isDigit() }
        if (digitsOnly.length < 3) {
            return ContactValidationResult.Invalid("Enter a valid phone number with at least 3 digits.")
        }
        return ContactValidationResult.Valid(cleanName, cleanPhone)
    }

    fun evaluateLocationFreshness(
        location: LocationSnapshot?,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxLocationAgeMs: Long = DEFAULT_MAX_LOCATION_AGE_MS
    ): LocationFreshnessReport {
        if (location == null) {
            return LocationFreshnessReport(
                freshness = LocationFreshness.UNAVAILABLE,
                ageMinutes = -1L,
                statusSummary = "GPS location unavailable."
            )
        }
        val ageMs = (nowEpochMs - location.timestampMs).coerceAtLeast(0L)
        val ageMinutes = ageMs / 60_000L
        return if (ageMs > maxLocationAgeMs) {
            LocationFreshnessReport(
                freshness = LocationFreshness.OUTDATED,
                ageMinutes = ageMinutes,
                statusSummary = "Location fix is outdated (${ageMinutes.coerceAtLeast(1L)} min old)."
            )
        } else {
            val precision = if (location.isApproximateOnly) "Approximate" else "Precise"
            LocationFreshnessReport(
                freshness = LocationFreshness.CURRENT,
                ageMinutes = ageMinutes,
                statusSummary = "$precision GPS fix is current (±${location.accuracyMeters.toInt()} m)."
            )
        }
    }

    fun buildMapsLocationLink(latitude: Double, longitude: Double): String {
        val latStr = String.format(Locale.US, "%.6f", latitude)
        val lonStr = String.format(Locale.US, "%.6f", longitude)
        return "https://maps.google.com/?q=$latStr,$lonStr"
    }

    fun formatTimestamp(epochMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        return formatter.format(Date(epochMs))
    }

    fun formatLocationSharingMessage(
        location: LocationSnapshot?,
        unavailableReason: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        maxLocationAgeMs: Long = DEFAULT_MAX_LOCATION_AGE_MS
    ): String {
        val freshness = evaluateLocationFreshness(location, nowEpochMs, maxLocationAgeMs)
        val generatedAt = formatTimestamp(nowEpochMs)

        if (location == null) {
            return buildString {
                appendLine("Emergency Assistance Request (BlindNav AI)")
                appendLine("I am visually impaired and need assistance.")
                appendLine("Location status: Unavailable ($unavailableReason)")
                append("Timestamp: $generatedAt")
            }
        }

        val latStr = String.format(Locale.US, "%.6f", location.latitude)
        val lonStr = String.format(Locale.US, "%.6f", location.longitude)
        val fixTime = formatTimestamp(location.timestampMs)
        val mapUrl = buildMapsLocationLink(location.latitude, location.longitude)
        val precision = if (location.isApproximateOnly) "Approximate" else "Precise"

        return buildString {
            appendLine("Emergency Assistance Request (BlindNav AI)")
            appendLine("I am visually impaired and need assistance.")
            if (freshness.freshness == LocationFreshness.OUTDATED) {
                appendLine("WARNING: Last known location is outdated (${freshness.ageMinutes.coerceAtLeast(1L)} min old).")
            }
            appendLine("Coordinates ($precision, ±${location.accuracyMeters.toInt()} m): $latStr, $lonStr")
            appendLine("Location Timestamp: $fixTime")
            appendLine("Message Timestamp: $generatedAt")
            append("Map Link: $mapUrl")
        }
    }

    fun sanitizeDialableNumber(phoneNumber: String): String {
        return phoneNumber.trim().filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    }

    fun buildDialUriString(phoneNumber: String): String =
        "tel:${sanitizeDialableNumber(phoneNumber)}"

    fun buildSmsUriString(phoneNumber: String): String =
        "smsto:${sanitizeDialableNumber(phoneNumber)}"

    fun createDialIntent(phoneNumber: String): Intent {
        return Intent(Intent.ACTION_DIAL, Uri.parse(buildDialUriString(phoneNumber))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createSmsComposerIntent(phoneNumber: String, messageBody: String): Intent {
        return Intent(Intent.ACTION_SENDTO, Uri.parse(buildSmsUriString(phoneNumber))).apply {
            putExtra("sms_body", messageBody)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createShareSheetIntent(messageBody: String): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "BlindNav AI Emergency Location")
            putExtra(Intent.EXTRA_TEXT, messageBody)
        }
        return Intent.createChooser(sendIntent, "Share Emergency Location").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
