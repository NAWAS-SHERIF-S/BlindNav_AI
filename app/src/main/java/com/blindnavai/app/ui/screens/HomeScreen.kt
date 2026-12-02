package com.blindnavai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.VoiceListeningState
import com.blindnavai.app.navigation.BlindNavRoute
import com.blindnavai.app.ui.components.AccessiblePrimaryAction
import com.blindnavai.app.ui.components.AccessibleSecondaryAction
import com.blindnavai.app.ui.components.EmergencyActionButton
import com.blindnavai.app.ui.components.SafetyDisclaimerBanner
import com.blindnavai.app.ui.components.VoiceControlBar

@Composable
fun HomeScreen(
    voiceState: VoiceListeningState,
    isSpeaking: Boolean,
    onNavigate: (BlindNavRoute) -> Unit,
    onStartVoiceCommand: () -> Unit,
    onStopSpeaking: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "BlindNav AI",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "Choose an assistant mode or speak a voice command.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SafetyDisclaimerBanner()

            Text(
                text = "Primary Assistants",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            AccessiblePrimaryAction(
                title = "Navigation Assistant",
                subtitle = "Live camera obstacle detection with spoken directional alerts",
                icon = Icons.Default.Visibility,
                onClick = { onNavigate(BlindNavRoute.Navigate) }
            )

            AccessiblePrimaryAction(
                title = "Reading Assistant",
                subtitle = "Scan signs, labels, or documents and hear them read aloud",
                icon = Icons.Default.DocumentScanner,
                onClick = { onNavigate(BlindNavRoute.Read) }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Text(
                text = "Secondary Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            AccessibleSecondaryAction(
                title = "GPS Navigation",
                subtitle = "Offline compass heading, coordinates, and saved waypoints",
                icon = Icons.Default.Explore,
                onClick = { onNavigate(BlindNavRoute.Places) }
            )

            AccessibleSecondaryAction(
                title = "Voice Commands",
                subtitle = "Hands-free spoken control and quick command list",
                icon = Icons.Default.Mic,
                onClick = { onNavigate(BlindNavRoute.Voice) }
            )

            EmergencyActionButton(
                title = "Emergency Assistance",
                subtitle = "Location readout, distress audio, and emergency call shortcut",
                icon = Icons.Default.Warning,
                onClick = { onNavigate(BlindNavRoute.Emergency) }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

            Text(
                text = "More",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.History) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Reading history"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.History, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("History", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.Settings) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Settings"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Settings", style = MaterialTheme.typography.labelLarge)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.OfflineReadiness) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Offline readiness check"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Offline Status", style = MaterialTheme.typography.labelLarge)
                }

                OutlinedButton(
                    onClick = { onNavigate(BlindNavRoute.Privacy) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Privacy and local data policy"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Privacy Info", style = MaterialTheme.typography.labelLarge)
                }
            }

            OutlinedButton(
                onClick = { onNavigate(BlindNavRoute.Help) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .accessibleButtonSemantics("Help and usage instructions"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Help & Usage Instructions", style = MaterialTheme.typography.labelLarge)
            }

            VoiceControlBar(
                listeningState = voiceState,
                isSpeaking = isSpeaking,
                onStartVoiceCommand = onStartVoiceCommand,
                onStopSpeaking = onStopSpeaking
            )

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
