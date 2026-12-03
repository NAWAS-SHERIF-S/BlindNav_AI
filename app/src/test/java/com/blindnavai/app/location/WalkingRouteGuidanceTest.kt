package com.blindnavai.app.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalkingRouteGuidanceTest {

    @Test
    fun googleRoutesParser_decodesEncodedPolylineAndComputeRoutesJson() {
        val sampleJson = """
            {
              "routes": [
                {
                  "distanceMeters": 1420,
                  "duration": "1080s",
                  "polyline": {
                    "encodedPolyline": "_p~iF~ps|U_ulLnnqC_mqNvxq`@"
                  },
                  "warnings": [
                    "Pedestrian route data may be incomplete."
                  ],
                  "legs": [
                    {
                      "distanceMeters": 1420,
                      "duration": "1080s",
                      "steps": [
                        {
                          "distanceMeters": 320,
                          "staticDuration": "240s",
                          "navigationInstruction": {
                            "instructions": "Head <b>north</b> on Market Road"
                          },
                          "startLocation": {
                            "latLng": { "latitude": 10.6588, "longitude": 77.0082 }
                          },
                          "endLocation": {
                            "latLng": { "latitude": 10.6610, "longitude": 77.0082 }
                          }
                        },
                        {
                          "distanceMeters": 1100,
                          "staticDuration": "840s",
                          "navigationInstruction": {
                            "instructions": "Turn right toward Bus Stand"
                          },
                          "startLocation": {
                            "latLng": { "latitude": 10.6610, "longitude": 77.0082 }
                          },
                          "endLocation": {
                            "latLng": { "latitude": 10.6615, "longitude": 77.0150 }
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val destination = PlaceSearchResult(
            id = "ChIJtestPlaceId",
            placeId = "ChIJtestPlaceId",
            name = "Central Bus Stand",
            displayAddress = "Main Road",
            latitude = 10.6615,
            longitude = 77.0150,
            source = PlaceSource.GOOGLE_PLACES,
            attributions = listOf("Google Maps")
        )

        val preview = GoogleRoutesParser.parseComputeRoutesResponse(
            json = sampleJson,
            originLat = 10.6588,
            originLon = 77.0082,
            destination = destination
        )

        assertNotNull(preview)
        preview!!
        assertEquals(1420.0, preview.totalDistanceMeters, 0.1)
        assertEquals(1080.0, preview.totalDurationSeconds, 0.1)
        assertEquals(3, preview.polyline.size)
        assertEquals(38.5, preview.polyline[0].latitude, 0.01)
        assertEquals(-120.2, preview.polyline[0].longitude, 0.01)
        assertEquals(2, preview.steps.size)
        assertEquals("Head north on Market Road", preview.steps[0].instructionText)
        assertEquals("Pedestrian route data may be incomplete.", preview.apiWarnings.first())

        val state = RoutePreviewController.createState(preview)
        assertEquals("1.4 kilometers", state.formattedTotalDistance)
        assertEquals("18 min walk", state.formattedEstimatedDuration)
        assertTrue(state.summarySpeech.contains(PedestrianRouteSafety.PEDESTRIAN_ROUTE_WARNING))

        val next = RoutePreviewController.focusNextStep(state)
        assertEquals(1, next.focusedStepIndex)
        assertTrue(RoutePreviewController.formatFocusedStepSpeech(next).contains("Step 2 of 2"))

        val prev = RoutePreviewController.focusPreviousStep(next)
        assertEquals(0, prev.focusedStepIndex)
    }

    @Test
    fun locationAccuracyMonitor_classifiesGoodModeratePoorApproximateAndStale() {
        val now = 1_000_000L

        val good = LocationAccuracyMonitor.evaluate(
            LocationSnapshot(10.65, 77.00, 8f, "fused", now - 2_000L, isApproximateOnly = false),
            nowMs = now
        )
        assertEquals(LocationAccuracyQuality.GOOD, good.quality)
        assertFalse(good.isStale)

        val moderate = LocationAccuracyMonitor.evaluate(
            LocationSnapshot(10.65, 77.00, 28f, "fused", now - 3_000L, isApproximateOnly = false),
            nowMs = now
        )
        assertEquals(LocationAccuracyQuality.MODERATE, moderate.quality)

        val poor = LocationAccuracyMonitor.evaluate(
            LocationSnapshot(10.65, 77.00, 95f, "network", now - 120_000L, isApproximateOnly = false),
            nowMs = now
        )
        assertEquals(LocationAccuracyQuality.POOR, poor.quality)
        assertTrue(poor.isStale)

        val approx = LocationAccuracyMonitor.evaluate(
            LocationSnapshot(10.65, 77.00, 12f, "fused", now - 1_000L, isApproximateOnly = true),
            nowMs = now
        )
        assertEquals(LocationAccuracyQuality.APPROXIMATE, approx.quality)
    }
}
