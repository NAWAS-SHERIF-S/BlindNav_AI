package com.blindnavai.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.blindnavai.app.utilities.AppContainer

class BlindNavViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) ->
                MainViewModel(container) as T

            modelClass.isAssignableFrom(GlobalAssistantViewModel::class.java) ->
                GlobalAssistantViewModel(container) as T

            modelClass.isAssignableFrom(NavigationAssistViewModel::class.java) ->
                NavigationAssistViewModel(container) as T

            modelClass.isAssignableFrom(ReadingAssistViewModel::class.java) ->
                ReadingAssistViewModel(container) as T

            modelClass.isAssignableFrom(PlacesCompassViewModel::class.java) ->
                PlacesCompassViewModel(container) as T

            modelClass.isAssignableFrom(EmergencyAssistViewModel::class.java) ->
                EmergencyAssistViewModel(container) as T

            modelClass.isAssignableFrom(HistoryViewModel::class.java) ->
                HistoryViewModel(container) as T

            modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                SettingsViewModel(container) as T

            modelClass.isAssignableFrom(OfflineReadinessViewModel::class.java) ->
                OfflineReadinessViewModel(container) as T

            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
