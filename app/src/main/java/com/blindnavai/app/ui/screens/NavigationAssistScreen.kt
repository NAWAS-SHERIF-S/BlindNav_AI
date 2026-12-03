package com.blindnavai.app.ui.screens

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
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.PauseCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.camera.CameraMode
import com.blindnavai.app.camera.CameraSessionStatus
import com.blindnavai.app.ml.DetectorStatus
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.CameraPreviewContainer
import com.blindnavai.app.ui.components.DetectionOverlayCanvas
import com.blindnavai.app.ui.components.SafetyDisclaimerBanner
import com.blindnavai.app.ui.components.StatusBadgeChip
import com.blindnavai.app.ui.components.cardBorderStroke
import com.blindnavai.app.ui.viewmodel.NavigationAssistViewModel
import com.blindnavai.app.utilities.SafetyConstants

@Composable
fun NavigationAssistScreen(
    viewModel: NavigationAssistViewModel,
    startNavSignal: Int,
    stopNavSignal: Int,
    repeatObstacleSignal: Int = 0,
    torchSignal: Int,
    torchExplicitEnabled: Boolean? = null,
    onConsumeStartNavSignal: () -> Unit = {},
    onConsumeStopNavSignal: () -> Unit = {},
    onConsumeRepeatObstacleSignal: () -> Unit = {},
    onConsumeTorchSignal: () -> Unit = {},
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cameraStatus by viewModel.cameraStatus.collectAsStateWithLifecycle()
    val detectorStatus by viewModel.detectorStatus.collectAsStateWithLifecycle()
    val activeRoutePreview by viewModel.activeRoutePreview.collectAsStateWithLifecycle()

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

    LaunchedEffect(repeatObstacleSignal) {
        if (repeatObstacleSignal > 0) {
            viewModel.repeatLastAnnouncement()
            onConsumeRepeatObstacleSignal()
        }
    }

    LaunchedEffect(torchSignal) {
        if (torchSignal > 0) {
            viewModel.toggleTorch(torchExplicitEnabled)
            onConsumeTorchSignal()
        }
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Live Object Detection", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SafetyDisclaimerBanner()

            activeRoutePreview?.let { preview ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke()
                ) {
                    Text(
                        text = "Route preview ready: ${preview.route.destinationName} (${preview.formattedTotalDistance}, ${preview.formattedEstimatedDuration}). Camera object awareness remains logically independent.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                border = cardBorderStroke(isEmphasized = uiState.isScanningActive)
            ) {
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
                        .heightIn(min = 230.dp, max = 310.dp)
                ) {
                    DetectionOverlayCanvas(
                        obstacles = uiState.obstacles,
                        sourceWidth = uiState.sourceImageWidth,
                        sourceHeight = uiState.sourceImageHeight,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Live Detection Summary Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Assertive },
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                border = cardBorderStroke(isEmphasized = uiState.errorMessage != null)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusBadgeChip(
                            label = if (uiState.isScanningActive) "Detection Active" else "Detection Paused",
                            icon = if (uiState.isScanningActive) Icons.Default.CheckCircle else Icons.Default.PauseCircleOutline,
                            isAccent = uiState.isScanningActive
                        )
                        if (uiState.isMuted) {
                            StatusBadgeChip(
                                label = "Audio Muted",
                                icon = Icons.AutoMirrored.Filled.VolumeOff
                            )
                        }
                    }

                    Text(
                        text = uiState.errorMessage ?: uiState.primaryAlertText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (uiState.isPredictionStale) {
                        Text(
                            text = "Stale ML predictions: camera frame stream paused or delayed.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Text(
                        text = "${uiState.obstacles.size} stable objects • ${uiState.inferenceTimeMs} ms • ${"%.1f".format(uiState.processedFps)} FPS",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Monocular detection estimates visual prominence only and cannot determine exact distance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Primary Controls: Start/Stop & Mute/Unmute
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { viewModel.toggleScanning() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .accessibleButtonSemantics(
                            if (uiState.isScanningActive) "Stop obstacle detection" else "Start obstacle detection"
                        ),
                    colors = if (uiState.isScanningActive) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    }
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
                        .heightIn(min = 56.dp)
                        .accessibleButtonSemantics(
                            if (uiState.isMuted) "Unmute announcements" else "Mute announcements"
                        ),
                    border = cardBorderStroke()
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

            // Secondary Controls: Repeat Last Alert & Torch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.repeatLastAnnouncement() },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Repeat last announcement"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.Default.Replay, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Repeat Last")
                }

                OutlinedButton(
                    onClick = { viewModel.toggleTorch() },
                    enabled = hasFlashUnit,
                    modifier = Modifier
                        .weight(0.8f)
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics(
                            when {
                                !hasFlashUnit -> "Flashlight unavailable on this device"
                                isTorchEnabled -> "Turn off flashlight"
                                else -> "Turn on flashlight"
                            }
                        ),
                    border = cardBorderStroke()
                ) {
                    Icon(
                        imageVector = if (isTorchEnabled) Icons.Default.FlashlightOff else Icons.Default.FlashlightOn,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isTorchEnabled) "Light Off" else "Light On")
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
                border = cardBorderStroke()
            ) {
                Icon(
                    imageVector = if (showDiagnostics) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showDiagnostics) "Hide ML Diagnostics" else "ML & Engine Diagnostics",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (showDiagnostics) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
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
        }
    }
}
