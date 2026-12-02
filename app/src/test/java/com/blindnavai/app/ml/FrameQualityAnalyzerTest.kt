package com.blindnavai.app.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameQualityAnalyzerTest {

    @Test
    fun analyzeLuminanceSamples_detectsTooDarkUniformAndNormalFrames() {
        val dark = FloatArray(100) { 8f }
        assertEquals(FrameQualityStatus.TOO_DARK, FrameQualityAnalyzer.analyzeLuminanceSamples(dark).status)

        val blockedBright = FloatArray(100) { 140f }
        assertEquals(
            FrameQualityStatus.LOW_CONTRAST_OR_BLOCKED,
            FrameQualityAnalyzer.analyzeLuminanceSamples(blockedBright).status
        )

        val normal = FloatArray(100) { idx -> if (idx % 2 == 0) 40f else 180f }
        assertEquals(FrameQualityStatus.OK, FrameQualityAnalyzer.analyzeLuminanceSamples(normal).status)
    }

    @Test
    fun computeLaplacianVariance_distinguishesSharpEdgesFromBlurrySmoothGrid() {
        val w = 16
        val h = 16

        // Sharp alternating high-contrast text-like edges
        val sharpGrid = FloatArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x + y) % 2 == 0) 240f else 20f
        }
        val sharpVariance = FrameQualityAnalyzer.computeLaplacianVariance(sharpGrid, w, h)

        // Smooth blurry gradient (low high-frequency energy)
        val blurryGrid = FloatArray(w * h) { idx ->
            val x = idx % w
            100f + x * 2f
        }
        val blurryVariance = FrameQualityAnalyzer.computeLaplacianVariance(blurryGrid, w, h)

        assertTrue("Expected sharp variance ($sharpVariance) > 1000", sharpVariance > 1000f)
        assertTrue("Expected blurry variance ($blurryVariance) < 5", blurryVariance < 5f)
    }
}
