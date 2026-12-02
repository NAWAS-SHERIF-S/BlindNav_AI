package com.blindnavai.app.location

import com.blindnavai.app.data.local.db.SavedWaypointEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DestinationQueryResolverTest {

    private val savedGpsPlace = SavedWaypointEntity(
        id = 1L,
        name = "Home Gate",
        notes = "",
        addressQuery = "12 Oak Street",
        latitude = 12.9716,
        longitude = 77.5946,
        accuracyMeters = 10f,
        hasCoordinates = true,
        createdAtEpochMs = 1000L
    )

    private val savedNamedPlace = SavedWaypointEntity(
        id = 2L,
        name = "Central Library",
        notes = "",
        addressQuery = "Central Library Main Road",
        latitude = 0.0,
        longitude = 0.0,
        accuracyMeters = 0f,
        hasCoordinates = false,
        createdAtEpochMs = 2000L
    )

    @Test
    fun resolve_returnsOfflineWaypointGuidanceWhenCoordinatesAndFixAvailable() {
        val res = DestinationQueryResolver.resolve(
            rawQuery = "home gate",
            savedDestinations = listOf(savedGpsPlace, savedNamedPlace),
            hasLocationFix = true
        )
        assertTrue(res is DestinationResolution.OfflineWaypointGuidance)
        assertEquals("Home Gate", (res as DestinationResolution.OfflineWaypointGuidance).waypoint.name)
    }

    @Test
    fun resolve_fallsBackToExternalTargetForNamedPlaceOrNewQuery() {
        val namedRes = DestinationQueryResolver.resolve(
            rawQuery = "library",
            savedDestinations = listOf(savedGpsPlace, savedNamedPlace),
            hasLocationFix = true
        )
        assertTrue(namedRes is DestinationResolution.ExternalWalkingTarget)
        val target = namedRes as DestinationResolution.ExternalWalkingTarget
        assertEquals("Central Library", target.displayLabel)
        assertEquals("Central Library Main Road", target.navigationQuery)

        val rawRes = DestinationQueryResolver.resolve(
            rawQuery = "City Hospital",
            savedDestinations = listOf(savedGpsPlace),
            hasLocationFix = false
        )
        assertTrue(rawRes is DestinationResolution.ExternalWalkingTarget)
        assertEquals("City Hospital", (rawRes as DestinationResolution.ExternalWalkingTarget).navigationQuery)
    }
}
