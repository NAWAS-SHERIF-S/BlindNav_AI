package com.blindnavai.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import com.blindnavai.app.accessibility.HapticFeedbackManager
import com.blindnavai.app.accessibility.HapticPattern
import kotlin.math.roundToInt

/**
 * Coordinates AudioManager audio focus, earcon tone cues, haptic vibration feedback,
 * volume adjustments, and TTS playback coordination so speech output and microphone
 * capture never collide or create echo loops.
 */
class AudioFeedbackManager(
    context: Context,
    val ttsManager: TextToSpeechManager,
    val hapticFeedbackManager: HapticFeedbackManager
) {
    private val appContext = context.applicationContext
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeFocusRequest: AudioFocusRequest? = null

    fun playWakeCue() {
        hapticFeedbackManager.vibrate(HapticPattern.LISTENING_START)
        playToneSafe(ToneGenerator.TONE_PROP_BEEP2, 140)
    }

    fun playListeningCue() {
        hapticFeedbackManager.vibrate(HapticPattern.LISTENING_START)
        playToneSafe(ToneGenerator.TONE_PROP_BEEP, 110)
    }

    fun playProcessingCue() {
        playToneSafe(ToneGenerator.TONE_PROP_ACK, 80)
    }

    fun playConfirmationCue() {
        hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        playToneSafe(ToneGenerator.TONE_PROP_PROMPT, 100)
    }

    fun playErrorCue() {
        hapticFeedbackManager.vibrate(HapticPattern.ERROR)
        playToneSafe(ToneGenerator.TONE_PROP_NACK, 160)
    }

    fun requestSpeechAudioFocus() {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .build()
        abandonAudioFocus()
        activeFocusRequest = req
        runCatching { manager.requestAudioFocus(req) }
    }

    fun requestExclusiveMicAudioFocus() {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .build()
        abandonAudioFocus()
        activeFocusRequest = req
        runCatching { manager.requestAudioFocus(req) }
    }

    fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val current = activeFocusRequest ?: return
        activeFocusRequest = null
        runCatching { manager.abandonAudioFocusRequest(current) }
    }

    fun speak(
        text: String,
        priority: SpeechPriority = SpeechPriority.SYSTEM,
        forceInterrupt: Boolean = true,
        bypassMute: Boolean = true
    ): Boolean {
        requestSpeechAudioFocus()
        return ttsManager.speak(
            text = text,
            priority = priority,
            forceInterrupt = forceInterrupt,
            bypassMute = bypassMute
        )
    }

    fun stopSpeaking() {
        ttsManager.stop()
        abandonAudioFocus()
    }

    fun adjustVolume(direction: VolumeDirection): String {
        val manager = audioManager ?: return "Volume control is unavailable on this device."
        val stream = AudioManager.STREAM_MUSIC
        val maxVol = manager.getStreamMaxVolume(stream).coerceAtLeast(1)
        val current = manager.getStreamVolume(stream)

        when (direction) {
            VolumeDirection.UP -> {
                if (current >= maxVol) {
                    return "Volume is already at maximum."
                }
                val step = (maxVol / 8).coerceAtLeast(1)
                val next = (current + step).coerceAtMost(maxVol)
                manager.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                val pct = ((next.toFloat() / maxVol) * 100f).roundToInt()
                return "Volume increased to $pct percent."
            }

            VolumeDirection.DOWN -> {
                if (current <= 0) {
                    return "Volume is already at minimum."
                }
                val step = (maxVol / 8).coerceAtLeast(1)
                val next = (current - step).coerceAtLeast(0)
                manager.setStreamVolume(stream, next, AudioManager.FLAG_SHOW_UI)
                val pct = ((next.toFloat() / maxVol) * 100f).roundToInt()
                return "Volume lowered to $pct percent."
            }

            VolumeDirection.MAX -> {
                manager.setStreamVolume(stream, maxVol, AudioManager.FLAG_SHOW_UI)
                return "Volume set to 100 percent."
            }
        }
    }

    private fun playToneSafe(toneType: Int, durationMs: Int) {
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            generator.startTone(toneType, durationMs)
            mainHandler.postDelayed(
                { runCatching { generator.release() } },
                (durationMs + 80).toLong()
            )
        }
    }
}
