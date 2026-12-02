package com.blindnavai.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.VoiceCommand
import com.blindnavai.app.audio.VoiceListeningState
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.utilities.PermissionEvaluator
import com.blindnavai.app.utilities.PermissionHelper
import com.blindnavai.app.utilities.PermissionStatus

private data class QuickVoiceOption(
    val phrase: String,
    val description: String,
    val command: VoiceCommand
)

@Composable
fun VoiceCommandScreen(
    voiceState: VoiceListeningState,
    speechCapability: SpeechRecognitionCapability,
    isSpeaking: Boolean,
    onStartVoiceCommand: () -> Unit,
    onStopVoiceListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRunCommandDirectly: (VoiceCommand) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var hasAudioPermission by remember {
        mutableStateOf(PermissionHelper.hasAudioPermission(context))
    }
    var hasRequestedAudio by rememberSaveable { mutableStateOf(false) }

    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasRequestedAudio = true
        hasAudioPermission = granted
        if (granted) {
            onStartVoiceCommand()
        }
    }

    val audioPermStatus = PermissionEvaluator.evaluate(
        isGranted = hasAudioPermission,
        hasRequestedBefore = hasRequestedAudio,
        shouldShowRationale = PermissionHelper.shouldShowRationale(
            context,
            Manifest.permission.RECORD_AUDIO
        )
    )

    val quickCommands = remember {
        listOf(
            QuickVoiceOption("Start navigation", "Open Navigation Assistant and start detection", VoiceCommand.StartNavigation),
            QuickVoiceOption("Stop navigation", "Stop obstacle navigation", VoiceCommand.StopNavigation),
            QuickVoiceOption("Open reading assistant", "Open Reading Assistant screen", VoiceCommand.OpenReadingAssistant),
            QuickVoiceOption("Read this / Scan text", "Capture and read text aloud", VoiceCommand.ScanText),
            QuickVoiceOption("Pause reading", "Pause active reading at current position", VoiceCommand.PauseReading),
            QuickVoiceOption("Resume reading", "Resume reading from paused chunk", VoiceCommand.ResumeReading),
            QuickVoiceOption("Repeat", "Repeat last spoken message or reading", VoiceCommand.Repeat),
            QuickVoiceOption("Stop speaking", "Stop Text-to-Speech output immediately", VoiceCommand.StopSpeaking),
            QuickVoiceOption("Go home", "Return to Home dashboard", VoiceCommand.GoHome),
            QuickVoiceOption("Open settings", "Open speech, detection, and vibration settings", VoiceCommand.OpenSettings),
            QuickVoiceOption("Navigate to destination", "Open GPS navigation and saved waypoints", VoiceCommand.NavigateToDestination(null)),
            QuickVoiceOption("Emergency assistance", "Open Emergency Assistance (confirmation required)", VoiceCommand.EmergencyAssistance),
            QuickVoiceOption("Help", "Open Help & Usage Instructions", VoiceCommand.Help)
        )
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Voice Command Assistant", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Explicit recognizer mode / online fallback disclosure
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Push-to-Talk Mode (No Background Listening)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = speechCapability.disclosureLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (speechCapability != SpeechRecognitionCapability.UNAVAILABLE && !hasAudioPermission) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (audioPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                                "Microphone permission was denied. Enable Microphone in App Settings to use push-to-talk, or use any command button below."
                            } else {
                                "Microphone permission is requested only when you tap Push to Talk."
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (audioPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                            OutlinedButton(
                                onClick = { PermissionHelper.openAppSettings(context) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Open App Settings for microphone permission"),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text("Open App Settings")
                            }
                        }
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Recognizer Status",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    val stateMessage = when (voiceState) {
                        VoiceListeningState.Idle -> "Ready. Tap Push to Talk and speak a command."
                        VoiceListeningState.PreparingMic -> "Stopping speech output and preparing microphone..."
                        VoiceListeningState.Listening -> "Listening now..."
                        is VoiceListeningState.Result ->
                            "Heard: \"${voiceState.transcript}\" (${voiceState.capabilityUsed.name})"
                        is VoiceListeningState.Error -> voiceState.message
                    }
                    Text(
                        text = stateMessage,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isMicBusy = voiceState is VoiceListeningState.Listening ||
                    voiceState is VoiceListeningState.PreparingMic

                Button(
                    onClick = {
                        if (!hasAudioPermission) {
                            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (isMicBusy) {
                            onStopVoiceListening()
                        } else {
                            onStartVoiceCommand()
                        }
                    },
                    enabled = speechCapability != SpeechRecognitionCapability.UNAVAILABLE,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 60.dp)
                        .accessibleButtonSemantics(
                            if (isMicBusy) "Stop listening" else "Push to talk voice command"
                        )
                ) {
                    Icon(Icons.Default.Mic, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when (voiceState) {
                            VoiceListeningState.PreparingMic -> "Preparing..."
                            VoiceListeningState.Listening -> "Stop Listening"
                            else -> "Push to Talk"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                OutlinedButton(
                    onClick = onStopSpeaking,
                    enabled = isSpeaking,
                    modifier = Modifier
                        .heightIn(min = 60.dp)
                        .accessibleButtonSemantics("Stop speech playback"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Quiet", style = MaterialTheme.typography.labelLarge)
                }
            }

            HorizontalDivider()

            Text(
                text = "Accessible Command Buttons (Tap or Say)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            for (item in quickCommands) {
                OutlinedButton(
                    onClick = { onRunCommandDirectly(item.command) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .accessibleButtonSemantics("Command ${item.phrase}: ${item.description}"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = "\"${item.phrase}\"",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
