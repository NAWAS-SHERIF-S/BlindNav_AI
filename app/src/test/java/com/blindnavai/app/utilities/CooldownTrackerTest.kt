package com.blindnavai.app.utilities

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CooldownTrackerTest {

    @Test
    fun shouldTrigger_enforcesPerKeyAndGlobalCooldowns() {
        var now = 1000L
        val tracker = CooldownTracker(clockMs = { now })

        assertTrue(tracker.shouldTrigger("person_center", keyCooldownMs = 2500L, globalCooldownMs = 1000L))
        // Immediately blocked by both key and global cooldown
        assertFalse(tracker.shouldTrigger("person_center", keyCooldownMs = 2500L, globalCooldownMs = 1000L))
        assertFalse(tracker.shouldTrigger("chair_left", keyCooldownMs = 2500L, globalCooldownMs = 1000L))

        // After global cooldown expires, a different key can fire
        now = 2100L
        assertTrue(tracker.shouldTrigger("chair_left", keyCooldownMs = 2500L, globalCooldownMs = 1000L))
        // Original key still inside its 2500ms key cooldown
        assertFalse(tracker.shouldTrigger("person_center", keyCooldownMs = 2500L, globalCooldownMs = 1000L))

        // After key cooldown + global cooldown expire, original key can fire again
        now = 3600L
        assertTrue(tracker.shouldTrigger("person_center", keyCooldownMs = 2500L, globalCooldownMs = 1000L))

        tracker.reset()
        assertTrue(tracker.shouldTrigger("person_center", keyCooldownMs = 2500L, globalCooldownMs = 1000L))
    }
}
