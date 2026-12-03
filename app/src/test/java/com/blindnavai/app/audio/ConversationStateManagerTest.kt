package com.blindnavai.app.audio

import com.blindnavai.app.navigation.BlindNavRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationStateManagerTest {

    @Test
    fun activeContext_tracksMultiTurnDestinationAndYesNoExpectation() {
        var fakeTime = 1_000L
        val manager = ConversationStateManager(contextTimeoutMs = 45_000L, clockMs = { fakeTime })

        assertEquals(ConversationContext.Idle, manager.activeContext())
        assertEquals(ConversationExpectation.NONE, manager.activeExpectation())
        assertNull(manager.currentPromptBanner())

        manager.setContext(ConversationContext.AwaitingDestinationQuery)
        assertEquals(ConversationExpectation.DESTINATION_NAME, manager.activeExpectation())
        assertTrue(manager.currentPromptBanner()?.contains("Pollachi") == true)

        manager.recordDestination("Pollachi")
        assertEquals("Pollachi", manager.lastDestination)

        manager.setContext(
            ConversationContext.AwaitingDestinationConfirmation(
                destination = "Pollachi",
                hasSavedCoordinates = false
            )
        )
        assertEquals(ConversationExpectation.YES_NO, manager.activeExpectation())
        assertTrue(manager.currentPromptBanner()?.contains("Navigate to Pollachi") == true)

        manager.clearContext()
        assertEquals(ConversationContext.Idle, manager.activeContext())
        assertEquals(ConversationExpectation.NONE, manager.activeExpectation())
        assertEquals("Pollachi", manager.lastDestination)
    }

    @Test
    fun activeContext_expiresAfterConfiguredTimeout() {
        var fakeTime = 10_000L
        val manager = ConversationStateManager(contextTimeoutMs = 45_000L, clockMs = { fakeTime })

        manager.setContext(
            ConversationContext.AwaitingEmergencyConfirmation(
                action = EmergencyVoiceAction.DIAL_112,
                contactName = "Emergency Services",
                phoneNumber = "112"
            )
        )
        assertEquals(ConversationExpectation.YES_NO, manager.activeExpectation())

        fakeTime += 44_999L
        assertTrue(manager.activeContext() is ConversationContext.AwaitingEmergencyConfirmation)

        fakeTime += 2L
        assertEquals(ConversationContext.Idle, manager.activeContext())
        assertEquals(ConversationExpectation.NONE, manager.activeExpectation())
        assertNull(manager.currentPromptBanner())
    }

    @Test
    fun bannersAndRecordScreen_reflectConfirmationStatesAccurately() {
        val manager = ConversationStateManager()
        manager.recordScreen(BlindNavRoute.Read)
        assertEquals(BlindNavRoute.Read, manager.lastScreen)

        manager.setContext(
            ConversationContext.AwaitingEmergencyConfirmation(
                action = EmergencyVoiceAction.SHARE_LOCATION
            )
        )
        assertTrue(manager.currentPromptBanner()?.contains("sharing your location") == true)

        manager.setContext(
            ConversationContext.AwaitingDestructiveConfirmation(
                action = DestructiveVoiceAction.CLEAR_ALL_LOCAL_DATA
            )
        )
        assertEquals(ConversationExpectation.YES_NO, manager.activeExpectation())
        assertTrue(manager.currentPromptBanner()?.contains("Erase all local data") == true)

        manager.setContext(ConversationContext.AwaitingHistorySearchQuery)
        assertEquals(ConversationExpectation.HISTORY_SEARCH_QUERY, manager.activeExpectation())
    }
}
