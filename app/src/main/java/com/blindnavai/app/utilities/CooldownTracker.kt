package com.blindnavai.app.utilities

/**
 * Thread-safe cooldown tracker used to avoid repeating identical obstacle or system
 * announcements too frequently.
 */
class CooldownTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lastTriggeredByKey = mutableMapOf<String, Long>()
    private var lastGlobalTriggerMs: Long = 0L

    @Synchronized
    fun shouldTrigger(
        key: String,
        keyCooldownMs: Long,
        globalCooldownMs: Long = 0L
    ): Boolean {
        val now = clockMs()
        if (globalCooldownMs > 0L && (now - lastGlobalTriggerMs) < globalCooldownMs) {
            return false
        }
        val previous = lastTriggeredByKey[key]
        if (previous != null && (now - previous) < keyCooldownMs) {
            return false
        }
        lastTriggeredByKey[key] = now
        lastGlobalTriggerMs = now
        return true
    }

    @Synchronized
    fun reset() {
        lastTriggeredByKey.clear()
        lastGlobalTriggerMs = 0L
    }
}
