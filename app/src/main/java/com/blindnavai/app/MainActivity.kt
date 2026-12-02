package com.blindnavai.app

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.navigation.BlindNavNavHost
import com.blindnavai.app.ui.theme.BlindNavTheme
import com.blindnavai.app.ui.viewmodel.BlindNavViewModelFactory
import com.blindnavai.app.ui.viewmodel.MainViewModel
import com.blindnavai.app.utilities.PermissionHelper

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as BlindNavApplication
        val factory = BlindNavViewModelFactory(app.container)

        setContent {
            val mainViewModel: MainViewModel = viewModel(factory = factory)
            val prefs by mainViewModel.preferences.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        mainViewModel.onAppBackgrounded()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            val audioPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) {
                    mainViewModel.startVoiceListening()
                } else {
                    mainViewModel.speakScreenAnnouncement(
                        "Microphone permission denied. Voice commands unavailable; use the on-screen buttons instead.",
                        SpeechPriority.SYSTEM
                    )
                }
            }

            BlindNavTheme(
                darkCharcoalMode = prefs?.highContrastMode == true,
                textScaleFactor = prefs?.textSizePreference?.scaleFactor ?: 1.0f
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    BlindNavNavHost(
                        mainViewModel = mainViewModel,
                        viewModelFactory = factory,
                        preferences = prefs,
                        onRequestVoicePermissionAndListen = {
                            if (PermissionHelper.hasAudioPermission(this@MainActivity)) {
                                mainViewModel.startVoiceListening()
                            } else {
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }
                    )
                }
            }
        }
    }
}
