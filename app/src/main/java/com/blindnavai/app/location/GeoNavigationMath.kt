package com.blindnavai.app.location

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object GeoNavigationMath {
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    fun haversineDistanceMeters(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaPhi = Math.toRadians(lat2 - lat1)
        val deltaLambda = Math.toRadians(lon2 - lon1)

        val a = sin(deltaPhi / 2.0) * sin(deltaPhi / 2.0) +
            cos(phi1) * cos(phi2) * sin(deltaLambda / 2.0) * sin(deltaLambda / 2.0)
        val c = 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
        return EARTH_RADIUS_METERS * c
    }

    fun initialBearingDegrees(
        lat1: Double,
        lon1: Double,
        lat2: Double,
        lon2: Double
    ): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val deltaLambda = Math.toRadians(lon2 - lon1)

        val y = sin(deltaLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(deltaLambda)
        val raw = Math.toDegrees(atan2(y, x))
        return (raw + 360.0) % 360.0
    }

    fun cardinalDirection(azimuthDegrees: Float): String {
        val normalized = ((azimuthDegrees % 360f) + 360f) % 360f
        val directions = listOf(
            "North",
            "Northeast",
            "East",
            "Southeast",
            "South",
            "Southwest",
            "West",
            "Northwest"
        )
        val index = ((normalized + 22.5f) / 45f).toInt() % directions.size
        return directions[index]
    }

    fun relativeClockDirection(
        currentAzimuthDegrees: Float,
        targetBearingDegrees: Double
    ): Int {
        val relative = ((targetBearingDegrees - currentAzimuthDegrees) % 360.0 + 360.0) % 360.0
        val hour = (relative / 30.0).roundToInt() % 12
        return if (hour == 0) 12 else hour
    }

    fun formatDistance(distanceMeters: Double): String {
        return if (distanceMeters < 1000.0) {
            "${distanceMeters.roundToInt()} meters"
        } else {
            val km = distanceMeters / 1000.0
            String.format(Locale.US, "%.1f kilometers", km)
        }
    }
}
