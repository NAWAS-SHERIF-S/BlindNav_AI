package com.blindnavai.app

import android.Manifest
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.blindnavai.app.ui.viewmodel.GlobalAssistantViewModel
import com.blindnavai.app.utilities.PermissionHelper

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as BlindNavApplication
        val factory = BlindNavViewModelFactory(app.container)

        setContent {
            val assistantViewModel: GlobalAssistantViewModel = viewModel(factory = factory)
            val prefs by assistantViewModel.preferences.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> assistantViewModel.onAppForegrounded()
                        Lifecycle.Event.ON_STOP -> assistantViewModel.onAppBackgrounded()
                        else -> Unit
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
                assistantViewModel.onPermissionResult(granted)
            }

            val highContrast = prefs?.highContrastMode == true
            val isDarkAppearance = highContrast || isSystemInDarkTheme()
            LaunchedEffect(isDarkAppearance) {
                if (isDarkAppearance) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.BLACK),
                        navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
                        navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
                    )
                }
            }

            BlindNavTheme(
                darkCharcoalMode = highContrast,
                textScaleFactor = prefs?.textSizePreference?.scaleFactor ?: 1.0f
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding(),
                    color = androidx.compose.material3.MaterialTheme.colorScheme.background
                ) {
                    BlindNavNavHost(
                        assistantViewModel = assistantViewModel,
                        viewModelFactory = factory,
                        preferences = prefs,
                        onRequestVoicePermissionAndListen = {
                            if (PermissionHelper.hasAudioPermission(this@MainActivity)) {
                                assistantViewModel.onMicrophoneButtonClicked()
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
