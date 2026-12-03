package com.blindnavai.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blindnavai.app.accessibility.AccessibilityHelper
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.GlobalAssistantState
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.TriggerSource
import com.blindnavai.app.audio.VoiceCommand
import com.blindnavai.app.audio.WakeWordState
import com.blindnavai.app.ui.components.AssistantWaveformIndicator
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.PermissionNoticeBlock
import com.blindnavai.app.ui.components.StatusBadgeChip
import com.blindnavai.app.ui.components.cardBorderStroke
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
    assistantState: GlobalAssistantState,
    wakeWordState: WakeWordState,
    speechCapability: SpeechRecognitionCapability,
    isSpeaking: Boolean,
    onStartVoiceCommand: () -> Unit,
    onStopVoiceListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onConfirmPrompt: () -> Unit = {},
    onDenyPrompt: () -> Unit = {},
    onRunCommandDirectly: (VoiceCommand) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { AccessibilityHelper.isReducedMotionEnabled(context) }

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
            QuickVoiceOption("Start navigation", "Open Live Object Detection", VoiceCommand.StartNavigation),
            QuickVoiceOption("Stop navigation", "Stop active detection or route", VoiceCommand.StopNavigation),
            QuickVoiceOption("Read this", "Capture and read printed text aloud", VoiceCommand.ScanText),
            QuickVoiceOption("Pause reading", "Pause document playback at current sentence", VoiceCommand.PauseReading),
            QuickVoiceOption("Resume reading", "Resume paused reading", VoiceCommand.ResumeReading),
            QuickVoiceOption("Navigate to destination", "Open in-app map & spoken route guidance", VoiceCommand.NavigateToDestination(null)),
            QuickVoiceOption("Emergency assistance", "Open Emergency SOS & dialer shortcuts", VoiceCommand.EmergencyAssistance),
            QuickVoiceOption("Open settings", "Customize voice speed, contrast & wake word", VoiceCommand.OpenSettings),
            QuickVoiceOption("Go home", "Return to Home dashboard", VoiceCommand.GoHome),
            QuickVoiceOption("Help", "Open accessible usage guide", VoiceCommand.Help)
        )
    }

    val isListening = assistantState is GlobalAssistantState.Listening
    val isProcessing = assistantState is GlobalAssistantState.Processing
    val isError = assistantState is GlobalAssistantState.Error ||
        assistantState is GlobalAssistantState.MicrophoneUnavailable

    Scaffold(
        topBar = { BlindNavTopBar(title = "Voice Assistant", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Wake Word & Recognizer Disclosure Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                border = cardBorderStroke()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Recognizer & Wake Word",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = when (wakeWordState) {
                            WakeWordState.ListeningForeground -> "Hey BlindNav wake word active (on-device foreground)."
                            WakeWordState.LoadingModel -> "Loading offline wake-word model..."
                            WakeWordState.ReadyIdle -> "Wake-word model ready."
                            WakeWordState.PausedForSpeech -> "Wake-word paused while speaking or capturing to avoid echo."
                            WakeWordState.PausedBackground -> "Wake-word paused in background."
                            WakeWordState.DisabledByUser -> "Wake word disabled in Settings. Push-to-talk always works."
                            WakeWordState.PermissionMissing -> "Grant Microphone permission to enable Hey BlindNav."
                            is WakeWordState.Unavailable -> "Wake word unavailable (${wakeWordState.reason})."
                            WakeWordState.Uninitialized -> "Wake-word detector standing by."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Speech engine: ${speechCapability.disclosureLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (speechCapability != SpeechRecognitionCapability.UNAVAILABLE && !hasAudioPermission) {
                PermissionNoticeBlock(
                    message = if (audioPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                        "Microphone permission was denied. Enable Microphone in App Settings for voice input, or use any quick action below."
                    } else {
                        "Microphone access allows hands-free spoken commands and real-time transcription."
                    },
                    actionLabel = if (audioPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                        "Open App Settings"
                    } else {
                        "Allow Microphone"
                    },
                    onRequestPermission = {
                        if (audioPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                            PermissionHelper.openAppSettings(context)
                        } else {
                            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
            }

            // Real-Time Transcription, State & Conversational Response Card
            val stateTitle = when (assistantState) {
                is GlobalAssistantState.Ready -> "Ready"
                is GlobalAssistantState.Listening -> "Listening"
                is GlobalAssistantState.Processing -> "Processing"
                is GlobalAssistantState.Speaking -> "Speaking"
                is GlobalAssistantState.Error -> "Could Not Complete"
                is GlobalAssistantState.MicrophoneUnavailable -> "Microphone Unavailable"
            }

            val stateIcon = when (assistantState) {
                is GlobalAssistantState.Ready -> Icons.Default.CheckCircle
                is GlobalAssistantState.Listening,
                is GlobalAssistantState.Processing -> Icons.Default.GraphicEq
                is GlobalAssistantState.Speaking -> Icons.AutoMirrored.Filled.VolumeUp
                is GlobalAssistantState.Error -> Icons.Default.ErrorOutline
                is GlobalAssistantState.MicrophoneUnavailable -> Icons.Default.MicOff
            }

            val transcriptOrResponse = when (assistantState) {
                is GlobalAssistantState.Ready ->
                    assistantState.promptBanner ?: assistantState.statusDetail
                is GlobalAssistantState.Listening -> when {
                    assistantState.partialTranscript.isNotBlank() ->
                        "Live transcript: \"${assistantState.partialTranscript}\""
                    assistantState.source == TriggerSource.WAKE_WORD ->
                        "Hey BlindNav heard! Speak your command now..."
                    assistantState.source == TriggerSource.FOLLOW_UP_PROMPT ->
                        assistantState.promptHint ?: "Listening for your follow-up answer..."
                    else -> "Listening... speak clearly."
                }
                is GlobalAssistantState.Processing ->
                    "Heard: \"${assistantState.transcript}\""
                is GlobalAssistantState.Speaking ->
                    assistantState.message
                is GlobalAssistantState.Error ->
                    assistantState.message
                is GlobalAssistantState.MicrophoneUnavailable ->
                    assistantState.reason
            }

            val promptBanner = when (assistantState) {
                is GlobalAssistantState.Ready -> assistantState.promptBanner
                is GlobalAssistantState.Listening -> assistantState.promptHint
                is GlobalAssistantState.Speaking -> assistantState.promptBanner
                is GlobalAssistantState.Error -> assistantState.promptBanner
                else -> null
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
                border = cardBorderStroke(isEmphasized = isListening || isError)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadgeChip(
                            label = stateTitle,
                            icon = stateIcon,
                            isAccent = !isError,
                            isError = isError
                        )
                        AssistantWaveformIndicator(
                            isListening = isListening,
                            isSpeaking = isSpeaking || assistantState is GlobalAssistantState.Speaking,
                            reducedMotion = reducedMotion
                        )
                    }

                    Text(
                        text = transcriptOrResponse,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (promptBanner != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onConfirmPrompt,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Confirm yes")
                            ) {
                                Text("Yes / Confirm")
                            }
                            OutlinedButton(
                                onClick = onDenyPrompt,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Cancel no"),
                                border = cardBorderStroke()
                            ) {
                                Text("No / Cancel")
                            }
                        }
                    }

                    if (isError) {
                        OutlinedButton(
                            onClick = {
                                if (!hasAudioPermission) {
                                    audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    onStartVoiceCommand()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .accessibleButtonSemantics("Retry voice command"),
                            border = cardBorderStroke()
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Retry Voice Input")
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (!hasAudioPermission) {
                            audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else if (isListening) {
                            onStopVoiceListening()
                        } else {
                            onStartVoiceCommand()
                        }
                    },
                    enabled = speechCapability != SpeechRecognitionCapability.UNAVAILABLE && !isProcessing,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .accessibleButtonSemantics(
                            if (isListening) "Stop listening" else "Talk to BlindNav assistant"
                        )
                ) {
                    Icon(if (isListening) Icons.Default.Stop else Icons.Default.Mic, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isProcessing -> "Processing..."
                            isListening -> "Stop Listening"
                            else -> "Speak Command"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                OutlinedButton(
                    onClick = onStopSpeaking,
                    enabled = isSpeaking || assistantState is GlobalAssistantState.Speaking,
                    modifier = Modifier
                        .heightIn(min = 56.dp)
                        .accessibleButtonSemantics("Stop speech playback"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Quiet", style = MaterialTheme.typography.labelLarge)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = "Tap or Say a Command",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            Text(
                text = "Natural navigation works too: \"Route me to Pollachi\", \"Take me to Railway Station\", \"Speak faster\", \"Turn on flashlight\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            for (item in quickCommands) {
                OutlinedButton(
                    onClick = { onRunCommandDirectly(item.command) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 58.dp)
                        .accessibleButtonSemantics("Command ${item.phrase}: ${item.description}"),
                    border = cardBorderStroke()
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
