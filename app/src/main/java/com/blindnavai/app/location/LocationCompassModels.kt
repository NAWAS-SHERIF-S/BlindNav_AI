package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity

enum class LocationAvailabilityState {
    PERMISSION_REQUIRED,
    GPS_DISABLED,
    APPROXIMATE_SEARCHING,
    SEARCHING_FOR_FIX,
    APPROXIMATE_READY,
    PRECISE_READY,
    UNAVAILABLE
}

enum class LocationAccuracyQuality(val label: String) {
    GOOD("Good Accuracy"),
    MODERATE("Moderate Accuracy"),
    POOR("Low Accuracy"),
    APPROXIMATE("Approximate Only"),
    UNAVAILABLE("No GPS Fix")
}

data class LocationAccuracyReport(
    val quality: LocationAccuracyQuality = LocationAccuracyQuality.UNAVAILABLE,
    val accuracyMeters: Float? = null,
    val provider: String = "",
    val isStale: Boolean = false,
    val detailMessage: String = "Waiting for GPS location fix."
)

data class CompassReading(
    val azimuthDegrees: Float = 0f,
    val cardinalDirection: String = "North",
    val isAvailable: Boolean = false
)

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val provider: String,
    val timestampMs: Long,
    val isApproximateOnly: Boolean = false
)

data class WaypointGuidance(
    val waypoint: SavedWaypointEntity,
    val distanceMeters: Double,
    val bearingDegrees: Double,
    val relativeClockDirection: Int,
    val spokenInstruction: String
)

object LocationAccuracyMonitor {
    const val GOOD_ACCURACY_THRESHOLD_METERS = 15f
    const val MODERATE_ACCURACY_THRESHOLD_METERS = 45f
    const val STALE_FIX_AGE_MS = 60_000L

    fun evaluate(
        snapshot: LocationSnapshot?,
        nowMs: Long = System.currentTimeMillis()
    ): LocationAccuracyReport {
        if (snapshot == null) {
            return LocationAccuracyReport()
        }
        val ageMs = (nowMs - snapshot.timestampMs).coerceAtLeast(0L)
        val isStale = ageMs > STALE_FIX_AGE_MS
        val acc = snapshot.accuracyMeters.coerceAtLeast(0f)

        val quality = when {
            snapshot.isApproximateOnly -> LocationAccuracyQuality.APPROXIMATE
            acc <= GOOD_ACCURACY_THRESHOLD_METERS -> LocationAccuracyQuality.GOOD
            acc <= MODERATE_ACCURACY_THRESHOLD_METERS -> LocationAccuracyQuality.MODERATE
            else -> LocationAccuracyQuality.POOR
        }

        val stalePrefix = if (isStale) "Last fix is older than 1 minute. " else ""
        val detail = when (quality) {
            LocationAccuracyQuality.GOOD ->
                "${stalePrefix}GPS accuracy ±${acc.toInt()} m (${snapshot.provider}). Suitable for outdoor route origin."
            LocationAccuracyQuality.MODERATE ->
                "${stalePrefix}Moderate accuracy ±${acc.toInt()} m (${snapshot.provider}). Wait briefly outdoors for tighter fix."
            LocationAccuracyQuality.POOR ->
                "${stalePrefix}Low GPS accuracy (±${acc.toInt()} m). Move to open sky before confirming crossings or landmarks."
            LocationAccuracyQuality.APPROXIMATE ->
                "${stalePrefix}Approximate location only (±${acc.toInt()} m). Enable Precise Location permission for exact map placement."
            LocationAccuracyQuality.UNAVAILABLE ->
                "Waiting for GPS location fix."
        }

        return LocationAccuracyReport(
            quality = quality,
            accuracyMeters = acc,
            provider = snapshot.provider,
            isStale = isStale,
            detailMessage = detail
        )
    }
}
