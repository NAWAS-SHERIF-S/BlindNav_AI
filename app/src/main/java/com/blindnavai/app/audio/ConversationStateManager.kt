package com.blindnavai.app.audio

import com.blindnavai.app.navigation.BlindNavRoute

enum class EmergencyVoiceAction {
    DIAL_112,
    CALL_PRIMARY_CONTACT,
    SHARE_LOCATION,
    SPEAK_DISTRESS
}

enum class DestructiveVoiceAction {
    CLEAR_HISTORY,
    CLEAR_ALL_LOCAL_DATA
}

sealed class ConversationContext {
    data object Idle : ConversationContext()

    data object AwaitingDestinationQuery : ConversationContext()

    data class AwaitingDestinationConfirmation(
        val destination: String,
        val hasSavedCoordinates: Boolean
    ) : ConversationContext()

    data class AwaitingEmergencyConfirmation(
        val action: EmergencyVoiceAction,
        val contactName: String? = null,
        val phoneNumber: String? = null
    ) : ConversationContext()

    data class AwaitingDestructiveConfirmation(
        val action: DestructiveVoiceAction
    ) : ConversationContext()

    data object AwaitingHistorySearchQuery : ConversationContext()
}

/**
 * Maintains multi-turn conversation context, confirmation gates, follow-up questions,
 * and recent entity memory across voice turns.
 */
class ConversationStateManager(
    private val contextTimeoutMs: Long = 45_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private var currentContext: ConversationContext = ConversationContext.Idle
    private var contextUpdatedMs: Long = 0L

    @Volatile
    var lastDestination: String? = null
        private set

    @Volatile
    var lastScreen: BlindNavRoute = BlindNavRoute.Home
        private set

    @Synchronized
    fun activeContext(): ConversationContext {
        if (currentContext != ConversationContext.Idle &&
            contextUpdatedMs > 0L &&
            (clockMs() - contextUpdatedMs) > contextTimeoutMs
        ) {
            currentContext = ConversationContext.Idle
        }
        return currentContext
    }

    @Synchronized
    fun activeExpectation(): ConversationExpectation {
        return when (activeContext()) {
            ConversationContext.Idle -> ConversationExpectation.NONE
            ConversationContext.AwaitingDestinationQuery -> ConversationExpectation.DESTINATION_NAME
            is ConversationContext.AwaitingDestinationConfirmation,
            is ConversationContext.AwaitingEmergencyConfirmation,
            is ConversationContext.AwaitingDestructiveConfirmation -> ConversationExpectation.YES_NO
            ConversationContext.AwaitingHistorySearchQuery -> ConversationExpectation.HISTORY_SEARCH_QUERY
        }
    }

    @Synchronized
    fun currentPromptBanner(): String? {
        return when (val ctx = activeContext()) {
            ConversationContext.Idle -> null
            ConversationContext.AwaitingDestinationQuery ->
                "Say a destination name (e.g., Pollachi), or tap Cancel."
            is ConversationContext.AwaitingDestinationConfirmation ->
                "Navigate to ${ctx.destination}? Say Yes or No."
            is ConversationContext.AwaitingEmergencyConfirmation -> when (ctx.action) {
                EmergencyVoiceAction.DIAL_112 ->
                    "Confirm opening dialer for 112? Say Yes or No."
                EmergencyVoiceAction.CALL_PRIMARY_CONTACT ->
                    "Confirm opening dialer for ${ctx.contactName ?: "emergency contact"}? Say Yes or No."
                EmergencyVoiceAction.SHARE_LOCATION ->
                    "Confirm sharing your location? Say Yes or No."
                EmergencyVoiceAction.SPEAK_DISTRESS ->
                    "Confirm speaking distress alert aloud? Say Yes or No."
            }
            is ConversationContext.AwaitingDestructiveConfirmation -> when (ctx.action) {
                DestructiveVoiceAction.CLEAR_HISTORY ->
                    "Delete all saved reading history? Say Yes or No."
                DestructiveVoiceAction.CLEAR_ALL_LOCAL_DATA ->
                    "Erase all local data and settings? Say Yes or No."
            }
            ConversationContext.AwaitingHistorySearchQuery ->
                "Say a word to search in Reading History, or Cancel."
        }
    }

    @Synchronized
    fun setContext(context: ConversationContext) {
        currentContext = context
        contextUpdatedMs = clockMs()
    }

    @Synchronized
    fun recordDestination(destination: String) {
        lastDestination = destination.trim().ifBlank { lastDestination }
    }

    @Synchronized
    fun recordScreen(route: BlindNavRoute) {
        lastScreen = route
    }

    @Synchronized
    fun clearContext() {
        currentContext = ConversationContext.Idle
        contextUpdatedMs = 0L
    }
}
