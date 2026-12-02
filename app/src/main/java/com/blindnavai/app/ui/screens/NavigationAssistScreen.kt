package com.blindnavai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.VoiceListeningState
import com.blindnavai.app.camera.CameraMode
import com.blindnavai.app.camera.CameraSessionStatus
import com.blindnavai.app.ml.DetectorStatus
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.CameraPreviewContainer
import com.blindnavai.app.ui.components.DetectionOverlayCanvas
import com.blindnavai.app.ui.components.SafetyDisclaimerBanner
import com.blindnavai.app.ui.components.VoiceControlBar
import com.blindnavai.app.ui.viewmodel.NavigationAssistViewModel
import com.blindnavai.app.utilities.SafetyConstants

@Composable
fun NavigationAssistScreen(
    viewModel: NavigationAssistViewModel,
    voiceState: VoiceListeningState,
    isSpeaking: Boolean,
    startNavSignal: Int,
    stopNavSignal: Int,
    torchSignal: Int,
    onConsumeStartNavSignal: () -> Unit = {},
    onConsumeStopNavSignal: () -> Unit = {},
    onConsumeTorchSignal: () -> Unit = {},
    onStartVoiceCommand: () -> Unit,
    onStopSpeaking: () -> Unit,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cameraStatus by viewModel.cameraStatus.collectAsStateWithLifecycle()
    val detectorStatus by viewModel.detectorStatus.collectAsStateWithLifecycle()

    val activeStatus = cameraStatus as? CameraSessionStatus.Active
    val isTorchEnabled = activeStatus?.isTorchEnabled == true
    val hasFlashUnit = activeStatus?.hasFlashUnit == true

    var showDiagnostics by remember { mutableStateOf(false) }

    LaunchedEffect(startNavSignal) {
        if (startNavSignal > 0) {
            viewModel.startNavigation()
            onConsumeStartNavSignal()
        }
    }

    LaunchedEffect(stopNavSignal) {
        if (stopNavSignal > 0) {
            viewModel.stopNavigation()
            onConsumeStopNavSignal()
        }
    }

    LaunchedEffect(torchSignal) {
        if (torchSignal > 0) {
            viewModel.toggleTorch()
            onConsumeTorchSignal()
        }
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Navigation Assistant", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SafetyDisclaimerBanner()

            CameraPreviewContainer(
                ownerId = NavigationAssistViewModel.CAMERA_OWNER_ID,
                mode = CameraMode.NAVIGATION_ANALYSIS,
                sharedCameraManager = viewModel.sharedCameraManager,
                cameraEnabled = uiState.isScanningActive,
                permissionExplanation = "BlindNav AI needs camera access to detect objects ahead in real time.",
                canProcessAnalysisFrame = viewModel::canProcessNextFrame,
                onAnalysisFrame = { bitmap ->
                    viewModel.onFrameAvailable(bitmap)
                },
                onPermissionDeniedAnnouncement = { message ->
                    viewModel.speakMessage(message)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 330.dp)
            ) {
                DetectionOverlayCanvas(
                    obstacles = uiState.obstacles,
                    sourceWidth = uiState.sourceImageWidth,
                    sourceHeight = uiState.sourceImageHeight,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Assertive },
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = uiState.errorMessage ?: uiState.primaryAlertText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Monocular detection uses visual prominence only and cannot determine exact distance.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Stable objects: ${uiState.obstacles.size} • " +
                            "${uiState.inferenceTimeMs} ms • ${"%.1f".format(uiState.processedFps)} FPS",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary Controls: Start/Stop, Mute/Unmute
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { viewModel.toggleScanning() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .accessibleButtonSemantics(
                            if (uiState.isScanningActive) "Stop obstacle navigation" else "Start obstacle navigation"
                        )
                ) {
                    Icon(
                        imageVector = if (uiState.isScanningActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isScanningActive) "Stop" else "Start")
                }

                OutlinedButton(
                    onClick = { viewModel.toggleMute() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 54.dp)
                        .accessibleButtonSemantics(
                            if (uiState.isMuted) "Unmute announcements" else "Mute announcements"
                        ),
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        imageVector = if (uiState.isMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (uiState.isMuted) "Unmute" else "Mute")
                }
            }

            // Secondary Controls: Repeat Last Announcement, Flashlight
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.repeatLastAnnouncement() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Repeat last announcement"),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Repeat Last")
                }

                OutlinedButton(
                    onClick = { viewModel.toggleTorch() },
                    enabled = hasFlashUnit,
                    modifier = Modifier
                        .sizeIn(minWidth = 64.dp, minHeight = 52.dp)
                        .accessibleButtonSemantics(
                            when {
                                !hasFlashUnit -> "Flashlight unavailable on this device"
                                isTorchEnabled -> "Turn off flashlight"
                                else -> "Turn on flashlight"
                            }
                        ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(
                        imageVector = if (isTorchEnabled) Icons.Default.FlashlightOff else Icons.Default.FlashlightOn,
                        contentDescription = null
                    )
                }
            }

            OutlinedButton(
                onClick = { showDiagnostics = !showDiagnostics },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .accessibleButtonSemantics(
                        if (showDiagnostics) "Hide developer diagnostics" else "Show developer diagnostics"
                    ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Icon(
                    imageVector = if (showDiagnostics) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showDiagnostics) "Hide Developer Diagnostics" else "Developer Diagnostics",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (showDiagnostics) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "ML & Engine Diagnostics",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        val detectorNote = when (val status = detectorStatus) {
                            DetectorStatus.Uninitialized -> "Uninitialized"
                            is DetectorStatus.Ready ->
                                "Ready (${status.delegate.displayName})" +
                                    (status.note?.let { " — $it" } ?: "")
                            is DetectorStatus.Error -> "Error: ${status.message}"
                        }
                        Text("Model: ${SafetyConstants.EFFICIENTDET_MODEL_ASSET}", style = MaterialTheme.typography.bodyMedium)
                        Text("Detector: $detectorNote", style = MaterialTheme.typography.bodyMedium)
                        Text("Camera Health: ${uiState.cameraHealth.name}", style = MaterialTheme.typography.bodyMedium)
                        Text("Delegate: ${uiState.activeDelegate.displayName} (Offline)", style = MaterialTheme.typography.bodyMedium)
                        Text("Threshold: ${"%.2f".format(uiState.confidenceThreshold)}", style = MaterialTheme.typography.bodyMedium)
                        Text("Inference Latency: ${uiState.inferenceTimeMs} ms", style = MaterialTheme.typography.bodyMedium)
                        Text("Processed Frame Rate: ${"%.1f".format(uiState.processedFps)} FPS", style = MaterialTheme.typography.bodyMedium)
                        Text("Frame Resolution: ${uiState.sourceImageWidth}x${uiState.sourceImageHeight}", style = MaterialTheme.typography.bodyMedium)
                        Text("Frame Timestamp: ${uiState.lastFrameTimestampMs} ms", style = MaterialTheme.typography.bodyMedium)
                        Text("Last Announcement: ${uiState.lastAnnouncementText.ifBlank { "None" }}", style = MaterialTheme.typography.bodyMedium)

                        if (uiState.obstacles.isNotEmpty()) {
                            Text(
                                text = "Stable Detections:",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            for (obstacle in uiState.obstacles) {
                                Text(
                                    text = "• ${obstacle.label} (${(obstacle.confidence * 100).toInt()}%, hits=${obstacle.stabilityHits}) " +
                                        "[${obstacle.zone.name}, ${obstacle.urgency.displayLabel}]",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }

            VoiceControlBar(
                listeningState = voiceState,
                isSpeaking = isSpeaking,
                onStartVoiceCommand = onStartVoiceCommand,
                onStopSpeaking = onStopSpeaking
            )
        }
    }
}
