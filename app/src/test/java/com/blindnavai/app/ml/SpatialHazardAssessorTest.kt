package com.blindnavai.app.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class SpatialHazardAssessorTest {

    @Test
    fun classifyZone_mapsLeftCenterRightAccurately() {
        assertEquals(SpatialZone.LEFT, SpatialHazardAssessor.classifyZone(0.20f))
        assertEquals(SpatialZone.CENTER, SpatialHazardAssessor.classifyZone(0.50f))
        assertEquals(SpatialZone.RIGHT, SpatialHazardAssessor.classifyZone(0.80f))
    }

    @Test
    fun assess_prioritizesCenterVisualProminenceAndPreservesTimestamp() {
        val raw = listOf(
            RawObjectDetection(
                label = "bicycle",
                confidence = 0.85f,
                left = 750f,
                top = 200f,
                right = 950f,
                bottom = 500f
            ),
            RawObjectDetection(
                label = "person",
                confidence = 0.72f,
                left = 250f,
                top = 200f,
                right = 750f,
                bottom = 950f
            )
        )

        val assessed = SpatialHazardAssessor.assess(
            rawDetections = raw,
            imageWidth = 1000,
            imageHeight = 1000,
            timestampMs = 4242L
        )
        assertEquals(2, assessed.size)
        assertEquals("person", assessed.first().label)
        assertEquals(SpatialZone.CENTER, assessed.first().zone)
        assertEquals(HazardUrgency.IMMEDIATE, assessed.first().urgency)
        assertEquals("Person detected ahead.", assessed.first().spokenAlert)
        assertEquals(4242L, assessed.first().timestampMs)

        assertEquals("bicycle", assessed[1].label)
        assertEquals(SpatialZone.RIGHT, assessed[1].zone)
        assertEquals("Bicycle detected on the right.", assessed[1].spokenAlert)
    }

    @Test
    fun normalizeBox_handlesZeroDimensionsSafely() {
        val box = SpatialHazardAssessor.normalizeBox(10f, 10f, 50f, 50f, 0, 0)
        assertEquals(0f, box.areaRatio, 0.0001f)
    }
}
