package com.blindnavai.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Five-tier assistive audio priority ranking (higher rank preempts lower rank):
 * 1. [READING_PLAYBACK]
 * 2. [ASSISTANT_RESPONSE]
 * 3. [ROUTE_GUIDANCE]
 * 4. [URGENT_NOTIFICATION] (urgent system & object-awareness notifications)
 * 5. [USER_CONTROL] (user stop/cancel commands - highest)
 */
enum class AssistiveAudioCategory(val rank: Int) {
    READING_PLAYBACK(1),
    ASSISTANT_RESPONSE(2),
    ROUTE_GUIDANCE(3),
    URGENT_NOTIFICATION(4),
    USER_CONTROL(5);

    fun toSpeechPriority(): SpeechPriority = when (this) {
        READING_PLAYBACK -> SpeechPriority.READING
        ASSISTANT_RESPONSE -> SpeechPriority.SYSTEM
        ROUTE_GUIDANCE -> SpeechPriority.NAVIGATION
        URGENT_NOTIFICATION -> SpeechPriority.CRITICAL_SAFETY
        USER_CONTROL -> SpeechPriority.CRITICAL_SAFETY
    }
}

sealed class ArbitrationDecision {
    data class Speak(val interruptCurrent: Boolean) : ArbitrationDecision()
    data class Suppress(val reason: String) : ArbitrationDecision()
}

/**
 * Pure-Kotlin priority & conflict-free arbitration rules so speech priority decisions
 * can be verified deterministically in JVM unit tests without Android audio stubs.
 */
object AudioArbitrationPolicy {

    fun evaluate(
        incomingCategory: AssistiveAudioCategory,
        isCurrentlySpeaking: Boolean,
        activeCategory: AssistiveAudioCategory?,
        isMicrophoneActive: Boolean,
        isNavigationMuted: Boolean,
        isAudioFocusLost: Boolean,
        forceInterrupt: Boolean = false,
        bypassMute: Boolean = false
    ): ArbitrationDecision {
        // User stop/cancel always overrides everything cleanly
        if (incomingCategory == AssistiveAudioCategory.USER_CONTROL) {
            return ArbitrationDecision.Speak(interruptCurrent = true)
        }

        // Prevent TTS from speaking into the open microphone during STT capture
        if (isMicrophoneActive) {
            return ArbitrationDecision.Suppress("Microphone capture is active.")
        }

        // Yield gracefully during external audio focus interruption (call / transient focus loss)
        if (isAudioFocusLost) {
            return ArbitrationDecision.Suppress("Audio focus temporarily held by another app.")
        }

        // Honor navigation mute for route cues and ambient obstacle announcements unless bypassed
        if (isNavigationMuted && !bypassMute &&
            (incomingCategory == AssistiveAudioCategory.ROUTE_GUIDANCE ||
                incomingCategory == AssistiveAudioCategory.URGENT_NOTIFICATION)
        ) {
            return ArbitrationDecision.Suppress("Navigation alerts are muted.")
        }

        if (isCurrentlySpeaking && activeCategory != null && !forceInterrupt) {
            if (incomingCategory.rank < activeCategory.rank) {
                return ArbitrationDecision.Suppress(
                    "Lower-priority $incomingCategory yielded to active $activeCategory."
                )
            }
        }

        return ArbitrationDecision.Speak(
            interruptCurrent = isCurrentlySpeaking ||
                forceInterrupt ||
                incomingCategory.rank >= AssistiveAudioCategory.ROUTE_GUIDANCE.rank
        )
    }
}

/**
 * Coordinates all speech output (user stop/cancel, obstacle awareness, route previews,
 * voice assistant replies, and OCR document playback), microphone audio focus, and external
 * audio focus interruptions so two streams never talk over each other.
 */
class AudioPriorityManager(
    context: Context,
    val audioFeedbackManager: AudioFeedbackManager
) {
    private val appContext = context.applicationContext
    private val audioManager =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val ttsManager = audioFeedbackManager.ttsManager

    private val _activeCategory = MutableStateFlow<AssistiveAudioCategory?>(null)
    val activeCategory: StateFlow<AssistiveAudioCategory?> = _activeCategory.asStateFlow()

    private val _isMicrophoneActive = MutableStateFlow(false)
    val isMicrophoneActive: StateFlow<Boolean> = _isMicrophoneActive.asStateFlow()

    private val _isNavigationMuted = MutableStateFlow(ttsManager.isMuted.value)
    val isNavigationMuted: StateFlow<Boolean> = _isNavigationMuted.asStateFlow()

    private val _audioFocusInterrupted = MutableStateFlow(false)
    val audioFocusInterrupted: StateFlow<Boolean> = _audioFocusInterrupted.asStateFlow()

    private val _lastInterruptionNotice = MutableStateFlow<String?>(null)
    val lastInterruptionNotice: StateFlow<String?> = _lastInterruptionNotice.asStateFlow()

    private var managedFocusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                _audioFocusInterrupted.value = true
                _lastInterruptionNotice.value =
                    "Audio interrupted by system or another app. Say Resume audio to continue."
                ttsManager.stop()
                _activeCategory.value = null
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                _audioFocusInterrupted.value = false
                _lastInterruptionNotice.value = null
            }
        }
    }

    @Synchronized
    fun acquireMicrophoneSession() {
        _isMicrophoneActive.value = true
        _activeCategory.value = null
        ttsManager.setSuppressedForMicrophone(true)
        audioFeedbackManager.requestExclusiveMicAudioFocus()
    }

    @Synchronized
    fun releaseMicrophoneSession() {
        _isMicrophoneActive.value = false
        ttsManager.setSuppressedForMicrophone(false)
        audioFeedbackManager.abandonAudioFocus()
    }

    @Synchronized
    fun setNavigationMuted(muted: Boolean) {
        _isNavigationMuted.value = muted
        ttsManager.setMuted(muted)
        if (muted) {
            _activeCategory.value = null
        }
    }

    @Synchronized
    fun resumeAudio(): Boolean {
        _audioFocusInterrupted.value = false
        _lastInterruptionNotice.value = null
        setNavigationMuted(false)
        return speak(
            text = "Audio resumed.",
            category = AssistiveAudioCategory.USER_CONTROL,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    @Synchronized
    fun stopAllAudio(spokenConfirmation: String? = null) {
        ttsManager.stop()
        abandonSpeechFocus()
        _activeCategory.value = null
        if (!spokenConfirmation.isNullOrBlank() && !_isMicrophoneActive.value) {
            requestSpeechFocusWithListener()
            _activeCategory.value = AssistiveAudioCategory.USER_CONTROL
            ttsManager.speak(
                text = spokenConfirmation,
                priority = SpeechPriority.CRITICAL_SAFETY,
                forceInterrupt = true,
                bypassMute = true
            )
        }
    }

    @Synchronized
    fun speak(
        text: String,
        category: AssistiveAudioCategory,
        dedupKey: String? = null,
        cooldownMs: Long = 0L,
        globalCooldownMs: Long = 0L,
        forceInterrupt: Boolean = false,
        bypassMute: Boolean = false
    ): Boolean {
        val currentSpeaking = ttsManager.isSpeaking.value
        if (!currentSpeaking) {
            _activeCategory.value = null
        }

        val decision = AudioArbitrationPolicy.evaluate(
            incomingCategory = category,
            isCurrentlySpeaking = currentSpeaking,
            activeCategory = _activeCategory.value,
            isMicrophoneActive = _isMicrophoneActive.value,
            isNavigationMuted = _isNavigationMuted.value,
            isAudioFocusLost = _audioFocusInterrupted.value,
            forceInterrupt = forceInterrupt,
            bypassMute = bypassMute
        )

        if (decision is ArbitrationDecision.Suppress) {
            return false
        }

        requestSpeechFocusWithListener()
        val spoken = ttsManager.speak(
            text = text,
            priority = category.toSpeechPriority(),
            dedupKey = dedupKey,
            cooldownMs = cooldownMs,
            globalCooldownMs = globalCooldownMs,
            forceInterrupt = (decision as ArbitrationDecision.Speak).interruptCurrent,
            bypassMute = bypassMute
        )
        if (spoken) {
            _activeCategory.value = category
        }
        return spoken
    }

    @Synchronized
    fun speakDocument(fullText: String, bypassMute: Boolean = false): Boolean {
        val decision = AudioArbitrationPolicy.evaluate(
            incomingCategory = AssistiveAudioCategory.READING_PLAYBACK,
            isCurrentlySpeaking = ttsManager.isSpeaking.value,
            activeCategory = _activeCategory.value,
            isMicrophoneActive = _isMicrophoneActive.value,
            isNavigationMuted = _isNavigationMuted.value,
            isAudioFocusLost = _audioFocusInterrupted.value,
            forceInterrupt = false,
            bypassMute = bypassMute
        )
        if (decision is ArbitrationDecision.Suppress) {
            return false
        }
        requestSpeechFocusWithListener()
        val started = ttsManager.speakDocument(fullText, bypassMute = bypassMute)
        if (started) {
            _activeCategory.value = AssistiveAudioCategory.READING_PLAYBACK
        }
        return started
    }

    private fun requestSpeechFocusWithListener() {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        abandonSpeechFocus()
        managedFocusRequest = req
        runCatching { manager.requestAudioFocus(req) }
    }

    private fun abandonSpeechFocus() {
        val manager = audioManager ?: return
        val req = managedFocusRequest ?: return
        managedFocusRequest = null
        runCatching { manager.abandonAudioFocusRequest(req) }
        audioFeedbackManager.abandonAudioFocus()
    }
}
