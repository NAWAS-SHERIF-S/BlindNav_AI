package com.blindnavai.app.accessibility

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class HapticPattern {
    IMMEDIATE_HAZARD,
    NEAR_OBSTACLE,
    CONFIRMATION,
    LISTENING_START,
    ERROR
}

enum class HapticIntensity(val scale: Float, val displayName: String) {
    LIGHT(0.45f, "Light"),
    MEDIUM(0.75f, "Medium"),
    STRONG(1.0f, "Strong")
}

class HapticFeedbackManager(context: Context) {

    @Suppress("DEPRECATION")
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile
    var isEnabled: Boolean = true

    @Volatile
    var intensity: HapticIntensity = HapticIntensity.MEDIUM

    fun vibrate(pattern: HapticPattern) {
        if (!isEnabled) return
        val activeVibrator = vibrator ?: return
        if (!activeVibrator.hasVibrator()) return

        val s = intensity.scale
        fun amp(base: Int): Int = if (base <= 0) 0 else (base * s).toInt().coerceIn(25, 255)

        val effect = when (pattern) {
            HapticPattern.IMMEDIATE_HAZARD -> VibrationEffect.createWaveform(
                longArrayOf(0, 120, 70, 140, 70, 180),
                intArrayOf(0, amp(255), 0, amp(255), 0, amp(255)),
                -1
            )

            HapticPattern.NEAR_OBSTACLE -> VibrationEffect.createWaveform(
                longArrayOf(0, 90, 80, 90),
                intArrayOf(0, amp(200), 0, amp(200)),
                -1
            )

            HapticPattern.CONFIRMATION -> VibrationEffect.createOneShot(50L, amp(150))
            HapticPattern.LISTENING_START -> VibrationEffect.createOneShot(70L, amp(180))
            HapticPattern.ERROR -> VibrationEffect.createWaveform(
                longArrayOf(0, 60, 50, 140),
                intArrayOf(0, amp(170), 0, amp(230)),
                -1
            )
        }
        activeVibrator.vibrate(effect)
    }
}
