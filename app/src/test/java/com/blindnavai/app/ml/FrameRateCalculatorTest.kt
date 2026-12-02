package com.blindnavai.app.ml

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRateCalculatorTest {

    @Test
    fun recordFrameAndGetFps_computesAccurateSlidingWindowFps() {
        val calc = FrameRateCalculator(windowMs = 2000L)

        // Single frame has no interval yet
        assertEquals(0f, calc.recordFrameAndGetFps(1000L), 0.01f)

        // 10 frames over 1000ms -> 10 FPS (11 samples from t=1000 to t=2000)
        for (i in 1..10) {
            calc.recordFrameAndGetFps(1000L + i * 100L)
        }
        val fps = calc.recordFrameAndGetFps(2000L)
        // 10 intervals in 1000ms => 10 FPS (note duplicate t=2000 adds 11th interval in 1000ms => 11.0)
        assertEquals(11.0f, fps, 0.5f)

        calc.reset()
        assertEquals(0f, calc.recordFrameAndGetFps(3000L), 0.01f)
    }
}
