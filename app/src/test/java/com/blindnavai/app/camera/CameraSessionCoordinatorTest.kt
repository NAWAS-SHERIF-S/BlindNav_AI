package com.blindnavai.app.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraSessionCoordinatorTest {

    @Test
    fun rapidScreenSwitching_rejectsStaleCallbacksAndPreventsOwnerSteal() {
        val coordinator = CameraSessionCoordinator()

        // 1. Navigation Assistant acquires camera
        val navToken1 = coordinator.acquire("navigation_assistant", CameraMode.NAVIGATION_ANALYSIS)
        assertTrue(coordinator.shouldAccept("navigation_assistant", navToken1))
        assertEquals(CameraMode.NAVIGATION_ANALYSIS, coordinator.currentMode())

        // 2. User switches quickly to Reading Assistant before Navigation's dispose runs
        val readToken = coordinator.acquire("reading_assistant", CameraMode.READING_CAPTURE)
        assertFalse(coordinator.shouldAccept("navigation_assistant", navToken1))
        assertTrue(coordinator.shouldAccept("reading_assistant", readToken))
        assertEquals(CameraMode.READING_CAPTURE, coordinator.currentMode())

        // 3. Outgoing Navigation screen disposes and attempts release -> must NOT unbind Reading
        assertFalse(coordinator.releaseIfOwner("navigation_assistant"))
        assertTrue(coordinator.isActiveOwner("reading_assistant"))
        assertTrue(coordinator.shouldAccept("reading_assistant", readToken))

        // 4. Reading screen releases cleanly when user leaves
        assertTrue(coordinator.releaseIfOwner("reading_assistant"))
        assertNull(coordinator.currentOwner())
        assertNull(coordinator.currentMode())
        assertFalse(coordinator.shouldAccept("reading_assistant", readToken))
    }

    @Test
    fun repeatedLifecycleAcquireAndRelease_remainsConsistent() {
        val coordinator = CameraSessionCoordinator()

        repeat(20) { index ->
            val owner = if (index % 2 == 0) "navigation_assistant" else "reading_assistant"
            val mode = if (index % 2 == 0) CameraMode.NAVIGATION_ANALYSIS else CameraMode.READING_CAPTURE
            val token = coordinator.acquire(owner, mode)
            assertTrue(coordinator.shouldAccept(owner, token))
            assertTrue(coordinator.releaseIfOwner(owner))
            assertFalse(coordinator.shouldAccept(owner, token))
        }
        assertNull(coordinator.currentOwner())
    }
}
