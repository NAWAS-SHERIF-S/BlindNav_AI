package com.blindnavai.app.ml

/**
 * Computes real processed frame rate (FPS) over a sliding time window.
 */
class FrameRateCalculator(
    private val windowMs: Long = 2000L
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun recordFrameAndGetFps(timestampMs: Long): Float {
        timestamps.addLast(timestampMs)
        val cutoff = timestampMs - windowMs
        while (timestamps.isNotEmpty() && timestamps.first() < cutoff) {
            timestamps.removeFirst()
        }
        if (timestamps.size < 2) {
            return 0f
        }
        val spanMs = (timestamps.last() - timestamps.first()).coerceAtLeast(1L)
        return ((timestamps.size - 1) * 1000f) / spanMs.toFloat()
    }

    @Synchronized
    fun reset() {
        timestamps.clear()
    }
}
