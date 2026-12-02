package com.blindnavai.app.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoNavigationMathTest {

    @Test
    fun cardinalDirection_mapsEightCompassSectors() {
        assertEquals("North", GeoNavigationMath.cardinalDirection(0f))
        assertEquals("North", GeoNavigationMath.cardinalDirection(350f))
        assertEquals("East", GeoNavigationMath.cardinalDirection(90f))
        assertEquals("South", GeoNavigationMath.cardinalDirection(180f))
        assertEquals("West", GeoNavigationMath.cardinalDirection(270f))
        assertEquals("Northeast", GeoNavigationMath.cardinalDirection(45f))
    }

    @Test
    fun relativeClockDirection_computesClockHoursAccurately() {
        assertEquals(12, GeoNavigationMath.relativeClockDirection(0f, 0.0))
        assertEquals(3, GeoNavigationMath.relativeClockDirection(0f, 90.0))
        assertEquals(6, GeoNavigationMath.relativeClockDirection(0f, 180.0))
        assertEquals(9, GeoNavigationMath.relativeClockDirection(0f, 270.0))
        assertEquals(12, GeoNavigationMath.relativeClockDirection(90f, 90.0))
    }

    @Test
    fun haversineAndBearing_computeExpectedApproximateValues() {
        // ~111.19 km per degree of latitude at the equator
        val distance = GeoNavigationMath.haversineDistanceMeters(0.0, 0.0, 1.0, 0.0)
        assertTrue(distance in 110_000.0..112_000.0)

        val bearingNorth = GeoNavigationMath.initialBearingDegrees(0.0, 0.0, 1.0, 0.0)
        assertEquals(0.0, bearingNorth, 0.1)

        val bearingEast = GeoNavigationMath.initialBearingDegrees(0.0, 0.0, 0.0, 1.0)
        assertEquals(90.0, bearingEast, 0.1)
    }
}
