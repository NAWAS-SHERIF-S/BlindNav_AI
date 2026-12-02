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
