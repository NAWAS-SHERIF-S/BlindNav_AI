package com.blindnavai.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.blindnavai.app.accessibility.HapticPattern
import com.blindnavai.app.audio.ReadingPlaybackState
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.data.local.db.ObstacleLogEntity
import com.blindnavai.app.data.local.db.ReadingHistoryEntity
import com.blindnavai.app.utilities.AppContainer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val playbackState: StateFlow<ReadingPlaybackState> = container.ttsManager.readingState

    val readingHistory: StateFlow<List<ReadingHistoryEntity>> =
        _searchQuery
            .flatMapLatest { query ->
                container.repository.searchReadingHistory(query)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val obstacleLogs: StateFlow<List<ObstacleLogEntity>> =
        container.repository.observeObstacleLogs()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun speakReading(entry: ReadingHistoryEntity) {
        container.hapticFeedbackManager.vibrate(HapticPattern.CONFIRMATION)
        container.ttsManager.speakDocument(
            entry.recognizedText,
            bypassMute = true
        )
    }

    fun stopReadingReplay() {
        container.ttsManager.stopReading()
    }

    fun announceEmptyHistory() {
        container.ttsManager.speak(
            "Reading history is currently empty.",
            SpeechPriority.SYSTEM,
            forceInterrupt = true,
            bypassMute = true
        )
    }

    fun toggleFavorite(entry: ReadingHistoryEntity) {
        viewModelScope.launch {
            container.repository.toggleReadingFavorite(entry.id, !entry.isFavorite)
        }
    }

    fun deleteReading(id: Long) {
        viewModelScope.launch {
            container.repository.deleteReading(id)
            container.ttsManager.speak("Reading deleted.", SpeechPriority.SYSTEM, forceInterrupt = true)
        }
    }

    fun clearAllReadings() {
        viewModelScope.launch {
            container.repository.clearReadingHistory()
            container.ttsManager.speak("Reading history cleared.", SpeechPriority.SYSTEM, forceInterrupt = true)
        }
    }

    fun clearAllObstacleLogs() {
        viewModelScope.launch {
            container.repository.clearObstacleLogs()
            container.ttsManager.speak("Obstacle log cleared.", SpeechPriority.SYSTEM, forceInterrupt = true)
        }
    }
}
