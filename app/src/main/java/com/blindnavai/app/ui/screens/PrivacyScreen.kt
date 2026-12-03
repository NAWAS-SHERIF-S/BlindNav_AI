package com.blindnavai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.blindnavai.app.audio.SpeechPriority
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.cardBorderStroke
import com.blindnavai.app.utilities.TempStorageCleaner

@Composable
fun PrivacyScreen(
    onSpeakSummary: (String, SpeechPriority) -> Unit,
    onOpenOfflineReadiness: () -> Unit,
    onClearAllLocalData: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var showClearConfirm by remember { mutableStateOf(false) }
    var clearedBanner by remember { mutableStateOf<String?>(null) }
    val tempBytes = remember(clearedBanner) { TempStorageCleaner.getTemporaryCacheBytes(context) }

    val privacySpeech = buildString {
        append("BlindNav AI Privacy Information. ")
        append("No account, login, cloud storage, or analytics tracking is used. ")
        append("Object detection, OCR text reading, wake-word detection, Text to Speech, and offline compass work without internet. ")
        append("Internet access is used only on demand when you open the embedded Google Map or request a destination search or walking route preview. ")
        append("Camera frames from navigation and reading are processed strictly on your device in temporary memory and recycled immediately; zero photos are kept permanently without your consent. ")
        append("Reading history, saved destinations, emergency contacts, and preferences stay locally on your device until you delete them. ")
        append("Location is checked only while you open Map and Directions or Emergency Assistance, and is never tracked in the background or uploaded.")
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear All Locally Stored Data?") },
            text = {
                Text(
                    "This will permanently delete all saved reading history, saved destinations, " +
                        "obstacle logs, trusted emergency contacts, app settings, and temporary image caches from this device."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearConfirm = false
                        onClearAllLocalData()
                        clearedBanner = "All local data and temporary caches deleted."
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete Everything")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Privacy & Data", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = { onSpeakSummary(privacySpeech, SpeechPriority.READING) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .accessibleButtonSemantics("Read privacy information aloud")
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Read Privacy Summary Aloud")
            }

            if (clearedBanner != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = clearedBanner ?: "",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(12.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }

            PrivacySection(
                title = "1. No Background Tracking & On-Demand Map Network Only",
                body = "BlindNav AI uses no login, advertising, or analytics SDKs. Object detection (EfficientDet-Lite0), text reading (ML Kit OCR v2), and the foreground Hey BlindNav wake-word model run locally on your device. Internet access is used only on-demand for Google Maps SDK tiles, Google Places destination resolution, and walking route previews through your configured Routes API proxy under Google Maps Platform Terms and Privacy Policy."
            )

            PrivacySection(
                title = "2. Temporary Camera Frames Only",
                body = "Live navigation frames and Reading Assistant captures are kept only in temporary memory during inference and recycled immediately afterward. BlindNav AI never saves camera images permanently without your explicit consent. Current temporary image cache: $tempBytes bytes."
            )

            PrivacySection(
                title = "3. On-Device Storage You Control",
                body = "Saved reading transcripts, saved destinations, obstacle alert logs, emergency contacts, and preferences are stored strictly inside your app's private local Room database and Jetpack DataStore."
            )

            PrivacySection(
                title = "4. User-Initiated External Actions Only",
                body = "Location is read only while you open GPS Navigation or Emergency Assistance (never in the background). Walking directions open Google Maps or your browser only after your confirmation. Emergency calls open the system phone dialer and SMS/share sheets only after your confirmation—you control pressing Call or Send."
            )

            OutlinedButton(
                onClick = onOpenOfflineReadiness,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .accessibleButtonSemantics("Verify offline models and voice readiness"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(Icons.Default.Lock, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Verify Offline Models & Capabilities")
            }

            OutlinedButton(
                onClick = { showClearConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .accessibleButtonSemantics("Clear all locally stored data"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
            ) {
                Icon(
                    Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "Clear All Locally Stored Data",
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PrivacySection(title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}
