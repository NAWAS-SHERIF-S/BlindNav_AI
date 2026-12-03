package com.blindnavai.app.utilities

import android.content.Context
import com.blindnavai.app.accessibility.HapticFeedbackManager
import com.blindnavai.app.audio.AudioFeedbackManager
import com.blindnavai.app.audio.AudioPriorityManager
import com.blindnavai.app.audio.ConversationStateManager
import com.blindnavai.app.audio.GlobalVoiceAssistant
import com.blindnavai.app.audio.SpeechRecognitionManager
import com.blindnavai.app.audio.TextToSpeechManager
import com.blindnavai.app.audio.WakeWordDetector
import com.blindnavai.app.camera.SharedCameraManager
import com.blindnavai.app.data.local.UserPreferencesRepository
import com.blindnavai.app.data.local.db.BlindNavDatabase
import com.blindnavai.app.data.repository.BlindNavRepository
import com.blindnavai.app.location.DestinationResolver
import com.blindnavai.app.location.GoogleMapsRoutingRepository
import com.blindnavai.app.location.GoogleRoutePreviewProvider
import com.blindnavai.app.location.LocationCompassManager
import com.blindnavai.app.location.RouteAssistant
import com.blindnavai.app.location.RouteProvider
import com.blindnavai.app.ml.EfficientDetObstacleDetector
import com.blindnavai.app.ml.MlKitTextRecognizer
import com.blindnavai.app.navigation.NavigationSessionManager
import com.blindnavai.app.navigation.ObstacleAwarenessEngine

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

    val googleMapsRoutingRepository: GoogleMapsRoutingRepository by lazy {
        GoogleMapsRoutingRepository(appContext)
    }

    val routeProvider: RouteProvider by lazy {
        GoogleRoutePreviewProvider(googleMapsRoutingRepository)
    }

    val destinationResolver: DestinationResolver by lazy {
        DestinationResolver(routeProvider)
    }

    val routeAssistant: RouteAssistant by lazy {
        RouteAssistant(
            appContext = appContext,
            routeProvider = routeProvider,
            locationCompassManager = locationCompassManager
        )
    }

    val obstacleAwarenessEngine: ObstacleAwarenessEngine by lazy {
        ObstacleAwarenessEngine()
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

    val wakeWordDetector: WakeWordDetector by lazy {
        WakeWordDetector(appContext)
    }

    val conversationStateManager: ConversationStateManager by lazy {
        ConversationStateManager()
    }

    val audioFeedbackManager: AudioFeedbackManager by lazy {
        AudioFeedbackManager(
            context = appContext,
            ttsManager = ttsManager,
            hapticFeedbackManager = hapticFeedbackManager
        )
    }

    val audioPriorityManager: AudioPriorityManager by lazy {
        AudioPriorityManager(
            context = appContext,
            audioFeedbackManager = audioFeedbackManager
        )
    }

    val navigationSessionManager: NavigationSessionManager by lazy {
        NavigationSessionManager(
            repository = repository,
            destinationResolver = destinationResolver,
            routeAssistant = routeAssistant,
            locationCompassManager = locationCompassManager,
            obstacleAwarenessEngine = obstacleAwarenessEngine,
            audioPriorityManager = audioPriorityManager
        )
    }

    val globalVoiceAssistant: GlobalVoiceAssistant by lazy {
        GlobalVoiceAssistant(
            context = appContext,
            repository = repository,
            wakeWordDetector = wakeWordDetector,
            speechRecognitionManager = speechRecognitionManager,
            audioFeedbackManager = audioFeedbackManager,
            audioPriorityManager = audioPriorityManager,
            conversationStateManager = conversationStateManager,
            locationCompassManager = locationCompassManager,
            navigationSessionManager = navigationSessionManager
        )
    }
}
