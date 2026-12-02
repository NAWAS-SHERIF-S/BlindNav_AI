package com.blindnavai.app.utilities

import android.content.Context
import com.blindnavai.app.accessibility.HapticFeedbackManager
import com.blindnavai.app.audio.SpeechRecognitionManager
import com.blindnavai.app.audio.TextToSpeechManager
import com.blindnavai.app.camera.SharedCameraManager
import com.blindnavai.app.data.local.UserPreferencesRepository
import com.blindnavai.app.data.local.db.BlindNavDatabase
import com.blindnavai.app.data.repository.BlindNavRepository
import com.blindnavai.app.location.LocationCompassManager
import com.blindnavai.app.ml.EfficientDetObstacleDetector
import com.blindnavai.app.ml.MlKitTextRecognizer

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext

    val database: BlindNavDatabase by lazy {
        BlindNavDatabase.getInstance(appContext)
    }

    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(appContext)
    }

    val repository: BlindNavRepository by lazy {
        BlindNavRepository(
            database = database,
            preferencesRepository = preferencesRepository
        )
    }

    val ttsManager: TextToSpeechManager by lazy {
        TextToSpeechManager(appContext)
    }

    val speechRecognitionManager: SpeechRecognitionManager by lazy {
        SpeechRecognitionManager(appContext)
    }

    val hapticFeedbackManager: HapticFeedbackManager by lazy {
        HapticFeedbackManager(appContext)
    }

    val locationCompassManager: LocationCompassManager by lazy {
        LocationCompassManager(appContext)
    }

    val sharedCameraManager: SharedCameraManager by lazy {
        SharedCameraManager(appContext)
    }

    val obstacleDetector: EfficientDetObstacleDetector by lazy {
        EfficientDetObstacleDetector(appContext)
    }

    val textRecognizer: MlKitTextRecognizer by lazy {
        MlKitTextRecognizer()
    }
}
