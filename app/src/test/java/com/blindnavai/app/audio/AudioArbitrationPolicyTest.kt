package com.blindnavai.app.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioArbitrationPolicyTest {

    @Test
    fun priorityHierarchy_higherTierPreemptsLowerTierAndPreventsOverlap() {
        // Lower-priority reading yields while route guidance is speaking
        val readingYields = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.READING_PLAYBACK,
            isCurrentlySpeaking = true,
            activeCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
            isMicrophoneActive = false,
            isNavigationMuted = false,
            isAudioFocusLost = false
        )
        assertTrue(readingYields is ArbitrationDecision.Suppress)

        // Assistant response yields while urgent object awareness notification is speaking
        val assistantYields = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
            isCurrentlySpeaking = true,
            activeCategory = AssistiveAudioCategory.URGENT_NOTIFICATION,
            isMicrophoneActive = false,
            isNavigationMuted = false,
            isAudioFocusLost = false
        )
        assertTrue(assistantYields is ArbitrationDecision.Suppress)

        // Urgent object notification interrupts active route guidance cleanly
        val urgentInterruptsRoute = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.URGENT_NOTIFICATION,
            isCurrentlySpeaking = true,
            activeCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
            isMicrophoneActive = false,
            isNavigationMuted = false,
            isAudioFocusLost = false
        )
        assertEquals(ArbitrationDecision.Speak(interruptCurrent = true), urgentInterruptsRoute)

        // User stop/cancel overrides everything even during focus loss or mic active
        val userCancel = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.USER_CONTROL,
            isCurrentlySpeaking = true,
            activeCategory = AssistiveAudioCategory.URGENT_NOTIFICATION,
            isMicrophoneActive = true,
            isNavigationMuted = true,
            isAudioFocusLost = true
        )
        assertEquals(ArbitrationDecision.Speak(interruptCurrent = true), userCancel)
    }

    @Test
    fun conflictAndFocusHandling_suppressesSpeechDuringMicCaptureFocusLossOrMute() {
        val micSuppressed = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.ASSISTANT_RESPONSE,
            isCurrentlySpeaking = false,
            activeCategory = null,
            isMicrophoneActive = true,
            isNavigationMuted = false,
            isAudioFocusLost = false
        )
        assertTrue(micSuppressed is ArbitrationDecision.Suppress)

        val focusSuppressed = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
            isCurrentlySpeaking = false,
            activeCategory = null,
            isMicrophoneActive = false,
            isNavigationMuted = false,
            isAudioFocusLost = true
        )
        assertTrue(focusSuppressed is ArbitrationDecision.Suppress)

        val mutedSuppressed = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.ROUTE_GUIDANCE,
            isCurrentlySpeaking = false,
            activeCategory = null,
            isMicrophoneActive = false,
            isNavigationMuted = true,
            isAudioFocusLost = false
        )
        assertTrue(mutedSuppressed is ArbitrationDecision.Suppress)
    }
}
