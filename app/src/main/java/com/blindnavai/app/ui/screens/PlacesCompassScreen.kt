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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.blindnavai.app.accessibility.accessibleButtonSemantics
import com.blindnavai.app.audio.SpeechRecognitionCapability
import com.blindnavai.app.audio.VoiceListeningState
import com.blindnavai.app.location.ExternalNavigationHelper
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.PermissionNoticeBlock
import com.blindnavai.app.ui.components.VoiceControlBar
import com.blindnavai.app.ui.viewmodel.PlacesCompassViewModel
import com.blindnavai.app.utilities.PermissionEvaluator
import com.blindnavai.app.utilities.PermissionHelper
import com.blindnavai.app.utilities.PermissionStatus

@Composable
fun PlacesCompassScreen(
    viewModel: PlacesCompassViewModel,
    voiceState: VoiceListeningState,
    isSpeaking: Boolean,
    savePlaceSignal: Int,
    destinationQuery: String?,
    destinationSignal: Int,
    onConsumeSavePlaceSignal: () -> Unit = {},
    onConsumeDestinationSignal: () -> Unit = {},
    onStartVoiceCommand: () -> Unit,
    onStopSpeaking: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val compass by viewModel.compass.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val locationStatus by viewModel.locationStatus.collectAsStateWithLifecycle()
    val availabilityState by viewModel.availabilityState.collectAsStateWithLifecycle()
    val guidances by viewModel.waypointGuidances.collectAsStateWithLifecycle()
    val waypoints by viewModel.waypoints.collectAsStateWithLifecycle()
    val selectedGuidance by viewModel.selectedGuidance.collectAsStateWithLifecycle()
    val destinationInput by viewModel.destinationInput.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val externalNavMessage by viewModel.externalNavMessage.collectAsStateWithLifecycle()
    val isDictating by viewModel.isDictatingDestination.collectAsStateWithLifecycle()
    val speechCapability by viewModel.speechCapability.collectAsStateWithLifecycle()

    var placeName by remember { mutableStateOf("") }
    var placeNotes by remember { mutableStateOf("") }
    var hasLocationPermission by remember {
        mutableStateOf(PermissionHelper.hasLocationPermission(context))
    }
    var hasRequestedLocation by rememberSaveable { mutableStateOf(false) }

    val isOnline = remember(externalNavMessage, destinationInput) {
        ExternalNavigationHelper.isInternetConnected(context)
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasRequestedLocation = true
        hasLocationPermission = results.values.any { it }
        if (hasLocationPermission) {
            viewModel.startTracking()
        }
    }

    val audioForDictationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startDestinationDictation()
        }
    }

    val locationPermStatus = PermissionEvaluator.evaluate(
        isGranted = hasLocationPermission,
        hasRequestedBefore = hasRequestedLocation,
        shouldShowRationale = PermissionHelper.shouldShowRationale(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        )
    )

    LaunchedEffect(Unit) {
        if (!hasLocationPermission && !hasRequestedLocation) {
            locationLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS)
        } else if (hasLocationPermission) {
            viewModel.startTracking()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val refreshed = PermissionHelper.hasLocationPermission(context)
                    hasLocationPermission = refreshed
                    if (refreshed) {
                        viewModel.startTracking()
                    }
                }

                Lifecycle.Event.ON_STOP -> {
                    viewModel.stopTracking()
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopTracking()
        }
    }

    LaunchedEffect(savePlaceSignal) {
        if (savePlaceSignal > 0) {
            if (hasLocationPermission) {
                viewModel.saveCurrentWaypoint(placeName, placeNotes)
            }
            onConsumeSavePlaceSignal()
        }
    }

    LaunchedEffect(destinationSignal) {
        if (destinationSignal > 0) {
            if (!destinationQuery.isNullOrBlank()) {
                viewModel.guideToDestinationQuery(destinationQuery)
            }
            onConsumeDestinationSignal()
        }
    }

    // Explicit Destination Confirmation Dialog before launching external map app
    pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelWalkingConfirmation() },
            title = {
                Text(
                    text = "Confirm Walking Navigation",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Destination: ${pending.displayLabel}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Walking route guidance will be provided by the external map application (or web browser if Google Maps is not installed).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Note: BlindNav AI camera obstacle detection does NOT continue in the background after opening an external navigation app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmAndLaunchWalkingNavigation(context) },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Confirm and open walking directions to ${pending.displayLabel}")
                ) {
                    Text("Open Maps", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.cancelWalkingConfirmation() },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Cancel walking navigation")
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            }
        )
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "GPS Navigation & Places", onBack = onBack) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Honest disclosure about external walking directions & camera pause
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text(
                    text = "Walking route guidance is provided by an external map app (Google Maps or browser fallback). Camera obstacle detection pauses when leaving BlindNav AI.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }

            if (!hasLocationPermission) {
                if (locationPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                    PermissionNoticeBlock(
                        message = "Location permission was denied. Enable foreground Location in App Settings for GPS fixes and straight-line distance.",
                        actionLabel = "Open App Settings",
                        onRequestPermission = { PermissionHelper.openAppSettings(context) }
                    )
                } else {
                    PermissionNoticeBlock(
                        message = "Foreground location permission is needed to read your current GPS coordinates and origin for walking directions.",
                        actionLabel = "Grant Location Permission",
                        onRequestPermission = { locationLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS) }
                    )
                }
            }

            // GPS, Precision & Compass Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (compass.isAvailable) {
                            "Heading: ${compass.cardinalDirection} (${compass.azimuthDegrees.toInt()}°)"
                        } else {
                            "Compass sensor unavailable on this device"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = location?.let {
                            val precision = if (it.isApproximateOnly) "Approximate" else "Precise"
                            "$precision fix: ${"%.5f".format(it.latitude)}, ${"%.5f".format(it.longitude)} (±${it.accuracyMeters.toInt()} m)"
                        } ?: locationStatus,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (availabilityState == LocationAvailabilityState.GPS_DISABLED) {
                        OutlinedButton(
                            onClick = { PermissionHelper.openLocationSettings(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .accessibleButtonSemantics("Open device Location settings to enable GPS"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Enable GPS in Settings")
                        }
                    }

                    Button(
                        onClick = { viewModel.speakHeadingAndLocation() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .accessibleButtonSemantics("Speak current heading and GPS location")
                    ) {
                        Icon(Icons.Default.Explore, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Speak Location & Heading", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Accessible Destination Search & Walking Navigation
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Destination Walking Navigation",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )

                    if (!isOnline) {
                        Text(
                            text = "Offline: No internet connection detected. Online route guidance is unavailable; saved GPS compass guidance below remains active.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    OutlinedTextField(
                        value = destinationInput,
                        onValueChange = { viewModel.updateDestinationInput(it) },
                        label = { Text("Enter destination name or address") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .accessibleButtonSemantics("Destination search input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (PermissionHelper.hasAudioPermission(context)) {
                                    viewModel.startDestinationDictation()
                                } else {
                                    audioForDictationLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            enabled = speechCapability != SpeechRecognitionCapability.UNAVAILABLE,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .accessibleButtonSemantics("Speak destination name"),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isDictating) "Listening..." else "Speak")
                        }

                        Button(
                            onClick = { viewModel.requestExternalWalkingNavigation(destinationInput) },
                            enabled = destinationInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1.4f)
                                .heightIn(min = 52.dp)
                                .accessibleButtonSemantics("Confirm walking directions for typed destination")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Walking Route")
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.saveNamedDestination(destinationInput) },
                        enabled = destinationInput.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .accessibleButtonSemantics("Save destination locally"),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Destination Locally")
                    }

                    externalNavMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }

            selectedGuidance?.let { guidance ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Text(
                        text = guidance.spokenInstruction,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Save Current GPS Coordinates Form
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Save Current GPS Position",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    OutlinedTextField(
                        value = placeName,
                        onValueChange = { placeName = it },
                        label = { Text("Place label (e.g., Home Gate)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = placeNotes,
                        onValueChange = { placeNotes = it },
                        label = { Text("Optional notes") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            viewModel.saveCurrentWaypoint(placeName, placeNotes)
                            placeName = ""
                            placeNotes = ""
                        },
                        enabled = location != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .accessibleButtonSemantics("Save current GPS coordinates locally")
                    ) {
                        Icon(Icons.Default.AddLocationAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (location != null) "Save Current GPS Place" else "Waiting for GPS Fix...",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Saved Destinations List
            Text(
                text = "Saved Destinations (${waypoints.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            if (waypoints.isEmpty()) {
                Text(
                    text = "No saved destinations yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val guidanceById = guidances.associateBy { it.waypoint.id }
                for (waypoint in waypoints) {
                    val guidance = guidanceById[waypoint.id]
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = waypoint.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        guidance != null -> guidance.spokenInstruction
                                        waypoint.hasCoordinates ->
                                            "GPS: ${"%.5f".format(waypoint.latitude)}, ${"%.5f".format(waypoint.longitude)}"
                                        waypoint.addressQuery.isNotBlank() ->
                                            "Address: ${waypoint.addressQuery}"
                                        else -> "Saved destination"
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            if (waypoint.hasCoordinates) {
                                IconButton(
                                    onClick = { viewModel.guideToWaypoint(waypoint) },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .accessibleButtonSemantics("Speak offline compass bearing to ${waypoint.name}")
                                ) {
                                    Icon(Icons.Default.Navigation, contentDescription = "Offline bearing")
                                }
                            }
                            IconButton(
                                onClick = { viewModel.requestExternalWalkingToWaypoint(waypoint) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .accessibleButtonSemantics("Open external walking directions to ${waypoint.name}")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = "Walking directions")
                            }
                            IconButton(
                                onClick = { viewModel.deleteWaypoint(waypoint.id) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .accessibleButtonSemantics("Delete ${waypoint.name}")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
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
