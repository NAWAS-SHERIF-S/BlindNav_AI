package com.blindnavai.app.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalNavigationHelperTest {

    @Test
    fun encodeDestinationParam_encodesSpacesAmpersandsAndCommasCleanly() {
        val encoded = ExternalNavigationHelper.encodeDestinationParam("Central Library & Cafe, 5th Ave")
        assertFalse(encoded.contains(" "))
        assertFalse(encoded.contains("+"))
        assertEquals("Central%20Library%20%26%20Cafe%2C%205th%20Ave", encoded)
    }

    @Test
    fun buildGoogleMapsWalkingUrl_buildsProperWalkingDirectionsUrlWithAndWithoutOrigin() {
        val withoutOrigin = ExternalNavigationHelper.buildGoogleMapsWalkingUrl("City Hall")
        assertEquals(
            "https://www.google.com/maps/dir/?api=1&destination=City%20Hall&travelmode=walking",
            withoutOrigin
        )

        val origin = LocationSnapshot(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 8f,
            provider = "gps",
            timestampMs = 1000L
        )
        val withOrigin = ExternalNavigationHelper.buildGoogleMapsWalkingUrl("City Hall", origin)
        assertTrue(withOrigin.contains("origin=12.9716%2C77.5946"))
        assertTrue(withOrigin.contains("destination=City%20Hall"))
        assertTrue(withOrigin.contains("travelmode=walking"))
    }

    @Test
    fun buildGoogleNavigationAndGeoUris_useWalkingModeAndEncodedQuery() {
        val navUri = ExternalNavigationHelper.buildGoogleNavigationUriString("Union Station")
        assertEquals("google.navigation:q=Union%20Station&mode=w", navUri)

        val geoUri = ExternalNavigationHelper.buildGeoUriString("Union Station")
        assertEquals("geo:0,0?q=Union%20Station", geoUri)
    }
}
