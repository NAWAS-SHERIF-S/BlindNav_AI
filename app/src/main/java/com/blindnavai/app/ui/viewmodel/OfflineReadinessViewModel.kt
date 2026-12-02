package com.blindnavai.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.utilities.AppContainer
import com.blindnavai.app.utilities.OfflineReadinessChecker
import com.blindnavai.app.utilities.OfflineReadinessReport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class OfflineReadinessViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _isChecking = MutableStateFlow(false)
    val isChecking: StateFlow<Boolean> = _isChecking.asStateFlow()

    private val _report = MutableStateFlow<OfflineReadinessReport?>(null)
    val report: StateFlow<OfflineReadinessReport?> = _report.asStateFlow()

    fun runChecks(context: Context, speakResult: Boolean = false) {
        if (_isChecking.value) return
        _isChecking.value = true
        viewModelScope.launch {
            val checked = OfflineReadinessChecker.runFullCheck(container, context.applicationContext)
            _report.value = checked
            _isChecking.value = false
            if (speakResult) {
                container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
                container.ttsManager.speak(
                    text = checked.summaryForSpeech,
                    priority = SpeechPriority.SYSTEM,
                    forceInterrupt = true
                )
            }
        }
    }

    fun speakSummary() {
        val summary = _report.value?.summaryForSpeech
            ?: "Running offline capability verification."
        container.ttsManager.speak(
            text = summary,
            priority = SpeechPriority.SYSTEM,
            forceInterrupt = true
        )
    }
}
