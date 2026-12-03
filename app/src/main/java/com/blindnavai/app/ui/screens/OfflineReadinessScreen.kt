package com.blindnavai.app.ui.screens

import android.content.Intent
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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.cardBorderStroke
import com.blindnavai.app.ui.viewmodel.OfflineReadinessViewModel
import com.blindnavai.app.utilities.CapabilityCheckItem
import com.blindnavai.app.utilities.ReadinessState

@Composable
fun OfflineReadinessScreen(
    viewModel: OfflineReadinessViewModel,
    onOpenTtsSettings: () -> Unit = {},
    onOpenVoiceFallback: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isChecking by viewModel.isChecking.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.runChecks(context, speakResult = false)
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Offline Readiness", onBack = onBack) },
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
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = when {
                            report == null -> "Verifying device capabilities..."
                            report?.isNetworkConnected == true -> "Connection: Online (Offline features also active)"
                            else -> "Connection: Offline / Airplane Mode"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics {
                            heading()
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                    Text(
                        text = "Core object detection, text reading, spoken audio, local history, emergency dialer, and compass work without internet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.runChecks(context, speakResult = true) },
                    enabled = !isChecking,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Re-check all offline models and services")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isChecking) "Checking..." else "Re-check")
                }

                OutlinedButton(
                    onClick = { viewModel.speakSummary() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Read offline readiness summary aloud"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Status")
                }
            }

            if (isChecking && report == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Verifying bundled models and installed voices...")
                }
            }

            report?.items?.forEach { item ->
                CapabilityStatusCard(item = item)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val ttsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        if (runCatching { context.startActivity(ttsIntent) }.isFailure) {
                            onOpenTtsSettings()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Open Android Text-to-Speech settings to manage offline voices"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Android TTS Settings")
                }

                OutlinedButton(
                    onClick = onOpenVoiceFallback,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Open voice commands and on-screen button controls"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text("Button Controls")
                }
            }
        }
    }
}

@Composable
private fun CapabilityStatusCard(item: CapabilityCheckItem) {
    val icon = when (item.state) {
        ReadinessState.READY -> Icons.Default.CheckCircle
        ReadinessState.LIMITED -> Icons.Default.Info
        ReadinessState.UNAVAILABLE -> Icons.Default.ErrorOutline
    }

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = icon, contentDescription = item.state.label)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = item.state.label,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = item.detail,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
