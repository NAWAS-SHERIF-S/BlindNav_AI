package com.blindnavai.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechCapabilityEvaluatorTest {

    @Test
    fun evaluate_prefersOnDeviceOverOnlineFallbackAndHandlesUnavailable() {
        assertEquals(
            SpeechRecognitionCapability.ON_DEVICE,
            SpeechCapabilityEvaluator.evaluate(
                isOnDeviceAvailable = true,
                isSystemRecognitionAvailable = true
            )
        )

        val fallback = SpeechCapabilityEvaluator.evaluate(
            isOnDeviceAvailable = false,
            isSystemRecognitionAvailable = true
        )
        assertEquals(SpeechRecognitionCapability.ONLINE_FALLBACK, fallback)
        assertTrue(fallback.disclosureLabel.contains("online", ignoreCase = true))

        assertEquals(
            SpeechRecognitionCapability.UNAVAILABLE,
            SpeechCapabilityEvaluator.evaluate(
                isOnDeviceAvailable = false,
                isSystemRecognitionAvailable = false
            )
        )
    }
}
