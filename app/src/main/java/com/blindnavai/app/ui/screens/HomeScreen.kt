package com.blindnavai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.blindnavai.app.accessibility.AccessibilityHelper
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.GlobalAssistantState
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.VoiceCommand
import com.blindnavai.app.audio.WakeWordState
import com.blindnavai.app.navigation.BlindNavRoute
import com.blindnavai.app.ui.components.AssistantWaveformIndicator
import com.blindnavai.app.ui.components.StatusBadgeChip
import com.blindnavai.app.ui.components.cardBorderStroke

private data class HomeCommandSuggestion(
    val spokenPhrase: String,
    val command: VoiceCommand
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    assistantState: GlobalAssistantState,
    wakeWordState: WakeWordState,
    speechCapability: SpeechRecognitionCapability,
    isSpeaking: Boolean,
    onMicrophoneClick: () -> Unit,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit,
    onConfirmPrompt: () -> Unit,
    onDenyPrompt: () -> Unit,
    onRunCommandDirectly: (VoiceCommand) -> Unit,
    onNavigate: (BlindNavRoute) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { AccessibilityHelper.isReducedMotionEnabled(context) }

    val isListening = assistantState is GlobalAssistantState.Listening
    val isProcessing = assistantState is GlobalAssistantState.Processing
    val isSpeakingNow = isSpeaking || assistantState is GlobalAssistantState.Speaking
    val isError = assistantState is GlobalAssistantState.Error ||
        assistantState is GlobalAssistantState.MicrophoneUnavailable

    val availabilityLabel = when {
        speechCapability == SpeechRecognitionCapability.UNAVAILABLE -> "Mic Unavailable"
        wakeWordState == WakeWordState.PermissionMissing -> "Grant Mic"
        assistantState is GlobalAssistantState.Listening -> "Listening"
        assistantState is GlobalAssistantState.Processing -> "Processing"
        isSpeakingNow -> "Speaking"
        wakeWordState == WakeWordState.ListeningForeground -> "Hey BlindNav Ready"
        else -> "Assistant Ready"
    }

    val availabilityIcon = when {
        isError -> Icons.Default.MicOff
        isListening || isProcessing -> Icons.Default.GraphicEq
        isSpeakingNow -> Icons.AutoMirrored.Filled.VolumeUp
        else -> Icons.Default.CheckCircle
    }

    val responseText = when (assistantState) {
        is GlobalAssistantState.Ready ->
            assistantState.promptBanner ?: "Say \"Hey BlindNav\" or tap the microphone to speak."
        is GlobalAssistantState.Listening -> when {
            assistantState.partialTranscript.isNotBlank() ->
                "Hearing: \"${assistantState.partialTranscript}\""
            !assistantState.promptHint.isNullOrBlank() ->
                assistantState.promptHint
            else -> "Listening now... speak naturally."
        }
        is GlobalAssistantState.Processing ->
            "Processing: \"${assistantState.transcript}\""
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

    val suggestions = remember {
        listOf(
            HomeCommandSuggestion("Start navigation", VoiceCommand.StartNavigation),
            HomeCommandSuggestion("Read this", VoiceCommand.ScanText),
            HomeCommandSuggestion("Route to place", VoiceCommand.NavigateToDestination(null)),
            HomeCommandSuggestion("Emergency", VoiceCommand.EmergencyAssistance)
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. BlindNav Branding + Assistant Availability Indicator
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "BlindNav",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "Voice-First Assistant",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                StatusBadgeChip(
                    label = availabilityLabel,
                    icon = availabilityIcon,
                    isAccent = !isError,
                    isError = isError
                )
            }

            // 2. Central Voice Hero: Large Mic Button + Waveform + Live Transcript/Response
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        liveRegion = if (isError) LiveRegionMode.Assertive else LiveRegionMode.Polite
                    },
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.large,
                border = cardBorderStroke(isEmphasized = isListening || isError)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Outer halo container + 84dp primary Microphone button
                    Surface(
                        modifier = Modifier
                            .size(106.dp)
                            .clickable(
                                enabled = !isProcessing,
                                onClick = if (isListening) onStopListening else onMicrophoneClick
                            )
                            .accessibleButtonSemantics(
                                when {
                                    isListening -> "Stop listening"
                                    isError -> "Retry voice assistant microphone"
                                    else -> "Activate BlindNav voice assistant microphone"
                                }
                            )
                            .semantics { role = Role.Button },
                        shape = CircleShape,
                        color = if (isListening) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.background
                        },
                        border = BorderStroke(
                            width = if (isListening) 3.dp else 1.5.dp,
                            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Surface(
                                modifier = Modifier.size(84.dp),
                                shape = CircleShape,
                                color = if (isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                                        contentDescription = null,
                                        tint = if (isError) {
                                            MaterialTheme.colorScheme.onError
                                        } else {
                                            MaterialTheme.colorScheme.onPrimary
                                        },
                                        modifier = Modifier.size(38.dp)
                                    )
                                }
                            }
                        }
                    }

                    AssistantWaveformIndicator(
                        isListening = isListening,
                        isSpeaking = isSpeakingNow,
                        reducedMotion = reducedMotion
                    )

                    Text(
                        text = responseText,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    if (promptBanner != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onConfirmPrompt,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .accessibleButtonSemantics("Confirm yes")
                            ) {
                                Text("Yes / Confirm")
                            }
                            OutlinedButton(
                                onClick = onDenyPrompt,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .accessibleButtonSemantics("Cancel no"),
                                border = cardBorderStroke()
                            ) {
                                Text("No / Cancel")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                    ) {
                        if (isSpeakingNow) {
                            OutlinedButton(
                                onClick = onStopSpeaking,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Stop assistant speaking"),
                                border = cardBorderStroke()
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Quiet")
                            }
                        }
                        if (isError) {
                            OutlinedButton(
                                onClick = onMicrophoneClick,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Try voice command again"),
                                border = cardBorderStroke()
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Try Again")
                            }
                        }
                        OutlinedButton(
                            onClick = { onNavigate(BlindNavRoute.Voice) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .accessibleButtonSemantics("Open full voice assistant console"),
                            border = cardBorderStroke()
                        ) {
                            Icon(Icons.Default.RecordVoiceOver, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Voice Console")
                        }
                    }
                }
            }

            // 3. Spoken Command Suggestions
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Try Saying",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestions.forEach { item ->
                        OutlinedButton(
                            onClick = { onRunCommandDirectly(item.command) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .accessibleButtonSemantics("Say or run command: ${item.spokenPhrase}"),
                            shape = MaterialTheme.shapes.small,
                            border = cardBorderStroke()
                        ) {
                            Text(
                                text = "\"${item.spokenPhrase}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // 4. Four Secondary Shortcuts: Navigate, Read, Directions, Emergency
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quick Shortcuts",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HomeShortcutTile(
                        title = "Navigate",
                        subtitle = "Object alerts",
                        icon = Icons.Default.Visibility,
                        isEmergency = false,
                        onClick = { onNavigate(BlindNavRoute.Navigate) },
                        modifier = Modifier.weight(1f)
                    )
                    HomeShortcutTile(
                        title = "Read",
                        subtitle = "Scan text",
                        icon = Icons.Default.DocumentScanner,
                        isEmergency = false,
                        onClick = { onNavigate(BlindNavRoute.Read) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HomeShortcutTile(
                        title = "Directions",
                        subtitle = "Map & GPS",
                        icon = Icons.Default.Directions,
                        isEmergency = false,
                        onClick = { onNavigate(BlindNavRoute.Places) },
                        modifier = Modifier.weight(1f)
                    )
                    HomeShortcutTile(
                        title = "Emergency",
                        subtitle = "SOS & dialer",
                        icon = Icons.Default.Warning,
                        isEmergency = true,
                        onClick = { onNavigate(BlindNavRoute.Emergency) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 5. Compact Utility Row: History & Offline Check
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.History) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Reading history"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.Default.History, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("History")
                }
                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.OfflineReadiness) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Offline readiness check"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.Default.OfflinePin, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Offline Check")
                }
            }
        }
    }
}

@Composable
private fun HomeShortcutTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isEmergency: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isEmergency) {
        Button(
            onClick = onClick,
            modifier = modifier
                .heightIn(min = 74.dp)
                .accessibleButtonSemantics("Emergency: $title. $subtitle"),
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(22.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier
                .heightIn(min = 74.dp)
                .accessibleButtonSemantics("$title. $subtitle"),
            shape = MaterialTheme.shapes.medium,
            border = cardBorderStroke(),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                contentColor = MaterialTheme.colorScheme.onSurface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
