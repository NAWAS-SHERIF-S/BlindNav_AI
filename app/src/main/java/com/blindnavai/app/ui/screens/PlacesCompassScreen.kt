package com.blindnavai.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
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
import com.blindnavai.app.location.ExternalNavigationHelper
import com.blindnavai.app.location.LocationAccuracyQuality
import com.blindnavai.app.location.LocationAccuracyReport
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.location.LocationSnapshot
import com.blindnavai.app.location.PedestrianRouteSafety
import com.blindnavai.app.location.PlaceSearchResult
import com.blindnavai.app.location.PlaceSource
import com.blindnavai.app.location.RoutePreviewState
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.PermissionNoticeBlock
import com.blindnavai.app.ui.components.StatusBadgeChip
import com.blindnavai.app.ui.components.cardBorderStroke
import com.blindnavai.app.ui.viewmodel.MapStatusKind
import com.blindnavai.app.ui.viewmodel.PlacesCompassViewModel
import com.blindnavai.app.utilities.PermissionEvaluator
import com.blindnavai.app.utilities.PermissionHelper
import com.blindnavai.app.utilities.PermissionStatus
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch

@Composable
fun PlacesCompassScreen(
    viewModel: PlacesCompassViewModel,
    savePlaceSignal: Int,
    savePlaceLabel: String? = null,
    destinationQuery: String?,
    destinationSignal: Int,
    stopNavSignal: Int = 0,
    onConsumeSavePlaceSignal: () -> Unit = {},
    onConsumeDestinationSignal: () -> Unit = {},
    onConsumeStopNavSignal: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val compass by viewModel.compass.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val locationStatus by viewModel.locationStatus.collectAsStateWithLifecycle()
    val availabilityState by viewModel.availabilityState.collectAsStateWithLifecycle()
    val accuracyReport by viewModel.accuracyReport.collectAsStateWithLifecycle()
    val guidances by viewModel.waypointGuidances.collectAsStateWithLifecycle()
    val waypoints by viewModel.waypoints.collectAsStateWithLifecycle()
    val selectedGuidance by viewModel.selectedGuidance.collectAsStateWithLifecycle()
    val destinationInput by viewModel.destinationInput.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val externalNavMessage by viewModel.externalNavMessage.collectAsStateWithLifecycle()
    val mapStatusKind by viewModel.mapStatusKind.collectAsStateWithLifecycle()
    val isDictating by viewModel.isDictatingDestination.collectAsStateWithLifecycle()
    val speechCapability by viewModel.speechCapability.collectAsStateWithLifecycle()

    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearchingPlaces by viewModel.isSearchingPlaces.collectAsStateWithLifecycle()
    val isResolvingPlace by viewModel.isResolvingPlace.collectAsStateWithLifecycle()
    val confirmedDestination by viewModel.confirmedDestination.collectAsStateWithLifecycle()
    val pendingInAppConfirmation by viewModel.pendingInAppConfirmation.collectAsStateWithLifecycle()
    val routePreviewState by viewModel.routePreviewState.collectAsStateWithLifecycle()
    val isLoadingRoute by viewModel.isLoadingRoute.collectAsStateWithLifecycle()
    val isRouteAudioMuted by viewModel.isRouteAudioMuted.collectAsStateWithLifecycle()

    var placeName by remember { mutableStateOf("") }
    var placeNotes by remember { mutableStateOf("") }
    var hasLocationPermission by remember {
        mutableStateOf(PermissionHelper.hasLocationPermission(context))
    }
    var hasRequestedLocation by rememberSaveable { mutableStateOf(false) }

    val isOnline = remember(externalNavMessage, destinationInput, routePreviewState, mapStatusKind) {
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
                val label = savePlaceLabel?.takeIf { it.isNotBlank() } ?: placeName
                viewModel.saveCurrentWaypoint(label, placeNotes)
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

    LaunchedEffect(stopNavSignal) {
        if (stopNavSignal > 0) {
            viewModel.stopInAppNavigation()
            onConsumeStopNavSignal()
        }
    }

    // Optional external Google Maps launch confirmation dialog
    pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelWalkingConfirmation() },
            title = {
                Text(
                    text = "Open External Google Maps",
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
                        text = "Live turn-by-turn walking guidance will open in the Google Maps app (or browser).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Note: BlindNav AI obstacle detection pauses while another map app is in the foreground.",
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
                        .accessibleButtonSemantics("Confirm and open external maps for ${pending.displayLabel}")
                ) {
                    Text("Open Google Maps", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.cancelWalkingConfirmation() },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Cancel external maps launch")
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            }
        )
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Map & Walking Preview", onBack = onBack) },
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
            // 1. Native Google Map Viewport OR Explicit Configuration Blocker
            if (viewModel.isMapsSdkConfigured) {
                EmbeddedGoogleMapViewport(
                    location = location,
                    confirmedDestination = confirmedDestination,
                    routePreviewState = routePreviewState,
                    isOnline = isOnline,
                    onSpeakLocation = { viewModel.speakHeadingAndLocation() }
                )
            } else {
                MissingCredentialsMapBlockerCard(
                    blockerMessage = viewModel.credentialsSummaryMessage
                        ?: "Google Maps SDK key is missing in local.properties (see MAPS_API_SETUP.md)."
                )
            }

            // 2. Destination Confirmation Card (Place ID Resolved -> Confirm before calling Routes API)
            pendingInAppConfirmation?.let { candidate ->
                DestinationConfirmationCard(
                    destination = candidate,
                    isLoadingRoute = isLoadingRoute,
                    isRoutesProxyConfigured = viewModel.isRoutesProxyConfigured,
                    onConfirmRoutePreview = { viewModel.confirmPendingInAppDestinationAndFetchRoute() },
                    onSavePlace = { viewModel.saveResolvedPlaceLocally(candidate) },
                    onCancel = { viewModel.dismissPendingInAppConfirmation() }
                )
            }

            // 3. Accessible Walking Route Preview Card (when Routes API preview loaded)
            routePreviewState?.let { preview ->
                AccessibleRoutePreviewCard(
                    previewState = preview,
                    isAudioMuted = isRouteAudioMuted,
                    onSpeakSummary = { viewModel.speakRouteSummaryAndWarning() },
                    onSpeakStep = { viewModel.speakFocusedPreviewStep() },
                    onPrevStep = { viewModel.focusPreviousPreviewStep() },
                    onNextStep = { viewModel.focusNextPreviewStep() },
                    onSpeakWarning = { viewModel.speakPedestrianWarning() },
                    onToggleMute = { viewModel.toggleRouteAudioMuted() },
                    onCancelRoute = { viewModel.stopInAppNavigation() }
                )
            }

            // 4. Mandatory Pedestrian Route Warning Banner (always accessible when planning/viewing routes)
            if (routePreviewState != null || confirmedDestination != null || pendingInAppConfirmation != null) {
                PedestrianWarningBanner(
                    onSpeakWarning = { viewModel.speakPedestrianWarning() }
                )
            }

            // Offline saved-place straight-line compass card
            selectedGuidance?.let { guidance ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke(isEmphasized = true)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Offline Compass Bearing",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = guidance.spokenInstruction,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (routePreviewState == null) {
                            OutlinedButton(
                                onClick = { viewModel.stopInAppNavigation() },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .accessibleButtonSemantics("Cancel offline compass guidance"),
                                border = cardBorderStroke()
                            ) {
                                Icon(Icons.Default.Cancel, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cancel Guidance")
                            }
                        }
                    }
                }
            }

            // 5. Fused Location Accuracy Monitor & Compass Card
            LocationAndAccuracyCard(
                location = location,
                locationStatus = locationStatus,
                availabilityState = availabilityState,
                accuracyReport = accuracyReport,
                compassDirection = if (compass.isAvailable) {
                    "${compass.cardinalDirection} ${compass.azimuthDegrees.toInt()}°"
                } else {
                    "No Compass"
                },
                compassAvailable = compass.isAvailable,
                onSpeakLocation = { viewModel.speakHeadingAndLocation() },
                onOpenLocationSettings = { PermissionHelper.openLocationSettings(context) }
            )

            if (!hasLocationPermission) {
                if (locationPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                    PermissionNoticeBlock(
                        message = "Location permission was denied. Enable Location in App Settings for FusedLocation tracking and route planning.",
                        actionLabel = "Open App Settings",
                        onRequestPermission = { PermissionHelper.openAppSettings(context) }
                    )
                } else {
                    PermissionNoticeBlock(
                        message = "Location permission allows BlindNav to display your live marker and calculate walking route previews from your current position.",
                        actionLabel = "Grant Location Permission",
                        onRequestPermission = { locationLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS) }
                    )
                }
            }

            // 6. Voice & Text Destination Search + Google Places Autocomplete
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = cardBorderStroke()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Destination & Route Search",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        StatusBadgeChip(
                            label = when {
                                !isOnline -> "Offline"
                                mapStatusKind == MapStatusKind.CONFIGURATION_REQUIRED -> "Setup Needed"
                                mapStatusKind == MapStatusKind.LOADING -> "Loading"
                                mapStatusKind == MapStatusKind.ROUTE_READY -> "Preview Ready"
                                else -> "Places SDK"
                            },
                            icon = when {
                                !isOnline -> Icons.Default.WifiOff
                                mapStatusKind == MapStatusKind.CONFIGURATION_REQUIRED -> Icons.Default.KeyOff
                                else -> Icons.Default.Search
                            },
                            isAccent = isOnline && mapStatusKind != MapStatusKind.CONFIGURATION_REQUIRED
                        )
                    }

                    OutlinedTextField(
                        value = destinationInput,
                        onValueChange = { viewModel.updateDestinationInput(it) },
                        label = { Text("Search place, landmark, or address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.searchDestinationPlaces(destinationInput) },
                            enabled = destinationInput.isNotBlank() && !isSearchingPlaces && !isResolvingPlace,
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 52.dp)
                                .accessibleButtonSemantics("Search destination suggestions via Google Places")
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isSearchingPlaces) "Searching..." else "Find Place")
                        }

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
                                .weight(0.9f)
                                .heightIn(min = 52.dp)
                                .accessibleButtonSemantics("Speak destination name"),
                            border = cardBorderStroke()
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isDictating) "Listening..." else "Dictate")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.saveNamedDestination(destinationInput) },
                            enabled = destinationInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .accessibleButtonSemantics("Save typed destination locally"),
                            border = cardBorderStroke()
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Save Place")
                        }

                        OutlinedButton(
                            onClick = { viewModel.requestExternalWalkingNavigation(destinationInput) },
                            enabled = destinationInput.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .accessibleButtonSemantics("Open Google Maps app for turn-by-turn directions"),
                            border = cardBorderStroke()
                        ) {
                            Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("External Maps")
                        }
                    }

                    if (isSearchingPlaces || isResolvingPlace || isLoadingRoute) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }

                    if (searchResults.isNotEmpty()) {
                        Text(
                            text = "Select Destination (Place ID Lookup):",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        searchResults.forEach { result ->
                            OutlinedButton(
                                onClick = { viewModel.selectSearchCandidateForConfirmation(result) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp)
                                    .accessibleButtonSemantics(
                                        "Select destination ${result.name}: ${result.displayAddress}"
                                    ),
                                border = cardBorderStroke()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp)
                                ) {
                                    Text(
                                        text = result.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val distanceInfo = result.distanceMeters?.let { " • ${it} m" } ?: ""
                                    val sourceLabel = when (result.source) {
                                        PlaceSource.SAVED_LOCAL -> "Saved locally"
                                        PlaceSource.GOOGLE_PLACES -> "Google Places$distanceInfo"
                                    }
                                    Text(
                                        text = "${result.displayAddress} ($sourceLabel)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (searchResults.any { it.source == PlaceSource.GOOGLE_PLACES }) {
                            Text(
                                text = "Powered by Google",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    externalNavMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (mapStatusKind == MapStatusKind.ERROR || mapStatusKind == MapStatusKind.CONFIGURATION_REQUIRED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }

            // 7. Save Current GPS Location Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = cardBorderStroke()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Mark Current GPS Location",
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
                        label = { Text("Notes (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.saveCurrentWaypoint(placeName, placeNotes) },
                        enabled = location != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .accessibleButtonSemantics("Save current GPS coordinates locally")
                    ) {
                        Icon(Icons.Default.AddLocationAlt, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Current GPS Coordinates", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // 8. Saved Destinations List
            Text(
                text = "Saved Destinations (${waypoints.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )

            if (waypoints.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = "No saved destinations yet. Confirm a Google Place above or mark your current GPS location.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                waypoints.forEach { waypoint ->
                    val liveGuidance = guidances.firstOrNull { it.waypoint.id == waypoint.id }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = cardBorderStroke()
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
                                        liveGuidance != null -> liveGuidance.spokenInstruction
                                        waypoint.hasCoordinates -> "GPS pinned (${"%.4f".format(waypoint.latitude)}, ${"%.4f".format(waypoint.longitude)})"
                                        else -> "Query: ${waypoint.addressQuery.ifBlank { waypoint.name }}"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { viewModel.guideToWaypoint(waypoint) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .accessibleButtonSemantics("Confirm or guide to ${waypoint.name}")
                            ) {
                                Icon(Icons.Default.Navigation, contentDescription = "Guide")
                            }
                            IconButton(
                                onClick = { viewModel.requestExternalWalkingToWaypoint(waypoint) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .accessibleButtonSemantics("Open external Google Maps to ${waypoint.name}")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = "External route")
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
        }
    }
}

@Composable
private fun EmbeddedGoogleMapViewport(
    location: LocationSnapshot?,
    confirmedDestination: PlaceSearchResult?,
    routePreviewState: RoutePreviewState?,
    isOnline: Boolean,
    onSpeakLocation: () -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val cameraPositionState = rememberCameraPositionState {
        val initial = location?.let { LatLng(it.latitude, it.longitude) } ?: LatLng(0.0, 0.0)
        position = CameraPosition.fromLatLngZoom(initial, if (location != null) 16f else 2f)
    }

    LaunchedEffect(location?.latitude, location?.longitude, routePreviewState, confirmedDestination?.latitude, confirmedDestination?.longitude) {
        val route = routePreviewState?.route
        if (route != null && (route.polyline.isNotEmpty() || location != null)) {
            val builder = LatLngBounds.builder()
            builder.include(LatLng(route.originLat, route.originLon))
            builder.include(LatLng(route.destinationLat, route.destinationLon))
            route.polyline.forEach { pt -> builder.include(LatLng(pt.latitude, pt.longitude)) }
            runCatching {
                cameraPositionState.animate(CameraUpdateFactory.newLatLngBounds(builder.build(), 96))
            }
        } else if (confirmedDestination?.latitude != null && confirmedDestination.longitude != null) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(confirmedDestination.latitude, confirmedDestination.longitude),
                    15.5f
                )
            )
        } else if (location != null) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(
                    LatLng(location.latitude, location.longitude),
                    16f
                )
            )
        }
    }

    val summaryDescription = buildString {
        append("Native Google Map viewport. ")
        if (location != null) {
            append("Current GPS location marker plotted. ")
        } else {
            append("Searching for GPS location fix. ")
        }
        routePreviewState?.let {
            append("Walking route polyline to ${it.route.destinationName}, ${it.formattedTotalDistance}, ${it.formattedEstimatedDuration}. ")
        } ?: confirmedDestination?.let {
            append("Confirmed destination ${it.name} pinned. ")
        }
        if (!isOnline) {
            append("Offline mode: map tiles and online route preview require network.")
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = summaryDescription },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
        border = cardBorderStroke(isEmphasized = routePreviewState != null)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(270.dp)
        ) {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(
                    mapType = MapType.NORMAL,
                    isMyLocationEnabled = false
                ),
                uiSettings = MapUiSettings(
                    zoomControlsEnabled = true,
                    compassEnabled = true,
                    myLocationButtonEnabled = false,
                    mapToolbarEnabled = false
                ),
                contentPadding = PaddingValues(top = 48.dp, bottom = 8.dp, start = 8.dp, end = 8.dp)
            ) {
                location?.let { snap ->
                    val userLatLng = LatLng(snap.latitude, snap.longitude)
                    if (snap.accuracyMeters > 0f) {
                        Circle(
                            center = userLatLng,
                            radius = snap.accuracyMeters.toDouble().coerceAtLeast(8.0),
                            fillColor = Color(0x281F55BD),
                            strokeColor = Color(0xFF1F55BD),
                            strokeWidth = 3f
                        )
                    }
                    val userMarkerState = remember { MarkerState(position = userLatLng) }
                    userMarkerState.position = userLatLng
                    Marker(
                        state = userMarkerState,
                        title = if (routePreviewState != null) "Origin (Current Location)" else "Current Location",
                        snippet = "±${snap.accuracyMeters.toInt()} m",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
                    )
                }

                val destLatLng = routePreviewState?.route?.let {
                    LatLng(it.destinationLat, it.destinationLon)
                } ?: confirmedDestination?.takeIf { it.hasCoordinates }?.let {
                    LatLng(it.latitude!!, it.longitude!!)
                }

                if (destLatLng != null) {
                    val destMarkerState = remember { MarkerState(position = destLatLng) }
                    destMarkerState.position = destLatLng
                    Marker(
                        state = destMarkerState,
                        title = routePreviewState?.route?.destinationName ?: confirmedDestination?.name ?: "Destination",
                        snippet = routePreviewState?.route?.destinationAddress ?: confirmedDestination?.displayAddress
                    )
                }

                routePreviewState?.route?.let { route ->
                    if (route.polyline.isNotEmpty()) {
                        Polyline(
                            points = route.polyline.map { LatLng(it.latitude, it.longitude) },
                            color = Color(0xFF1F55BD),
                            width = 14f
                        )
                    }
                }
            }

            // Status pill top-start (keeps bottom Google logo 100% unobscured)
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadgeChip(
                    label = when {
                        !isOnline -> "Offline"
                        location == null -> "Searching GPS"
                        else -> "Google Map Live"
                    },
                    icon = if (location == null) Icons.Default.LocationOff else Icons.Default.MyLocation,
                    isAccent = location != null && isOnline
                )
            }

            // Accessible Recenter & Speak Location button at top-end (leaves bottom zoom/Google watermark clear)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorderStroke()
            ) {
                IconButton(
                    onClick = {
                        location?.let { snap ->
                            coroutineScope.launch {
                                cameraPositionState.animate(
                                    CameraUpdateFactory.newLatLngZoom(LatLng(snap.latitude, snap.longitude), 16f)
                                )
                            }
                        }
                        onSpeakLocation()
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .accessibleButtonSemantics("Center map on current location and speak coordinates")
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Center map")
                }
            }
        }
    }
}

@Composable
private fun MissingCredentialsMapBlockerCard(blockerMessage: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.large,
        border = cardBorderStroke(isEmphasized = true)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.KeyOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "Google Maps API Setup Required",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.semantics { heading() }
                )
            }
            Text(
                text = blockerMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = "BlindNav AI never uses synthetic maps or fake routes when credentials are missing. Live Fused GPS tracking and saved local destinations below remain active.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun DestinationConfirmationCard(
    destination: PlaceSearchResult,
    isLoadingRoute: Boolean,
    isRoutesProxyConfigured: Boolean,
    onConfirmRoutePreview: () -> Unit,
    onSavePlace: () -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
        border = cardBorderStroke(isEmphasized = true)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Confirm Destination",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = destination.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = destination.displayAddress,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            destination.placeId?.let { pid ->
                Text(
                    text = "Verified Place ID: $pid",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!isRoutesProxyConfigured) {
                Text(
                    text = "Routes proxy not configured (ROUTES_PROXY_URL). Set up routes-proxy/server.mjs to fetch walking routes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfirmRoutePreview,
                    enabled = !isLoadingRoute,
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Confirm destination and calculate walking route preview")
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isLoadingRoute) "Calculating..." else "Preview Route")
                }

                if (destination.hasCoordinates && destination.source == PlaceSource.GOOGLE_PLACES) {
                    OutlinedButton(
                        onClick = onSavePlace,
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 50.dp)
                            .accessibleButtonSemantics("Save resolved place to Saved Destinations"),
                        border = cardBorderStroke()
                    ) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }

                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Cancel destination confirmation"),
                    border = cardBorderStroke()
                ) {
                    Text("Cancel")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccessibleRoutePreviewCard(
    previewState: RoutePreviewState,
    isAudioMuted: Boolean,
    onSpeakSummary: () -> Unit,
    onSpeakStep: () -> Unit,
    onPrevStep: () -> Unit,
    onNextStep: () -> Unit,
    onSpeakWarning: () -> Unit,
    onToggleMute: () -> Unit,
    onCancelRoute: () -> Unit
) {
    val route = previewState.route
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = MaterialTheme.shapes.large,
        border = cardBorderStroke(isEmphasized = true)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Walking Preview: ${route.destinationName}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.semantics { heading() }
            )
            StatusBadgeChip(
                label = "${previewState.formattedTotalDistance} • ${previewState.formattedEstimatedDuration}",
                icon = Icons.AutoMirrored.Filled.DirectionsWalk,
                isAccent = true
            )

            if (route.apiWarnings.isNotEmpty()) {
                Text(
                    text = "Route notice: ${route.apiWarnings.joinToString("; ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            val totalSteps = route.steps.size
            val focusedStep = previewState.focusedStep
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.medium,
                border = cardBorderStroke()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (totalSteps > 0) {
                            "Planned Step ${previewState.focusedStepIndex + 1} of $totalSteps"
                        } else {
                            "Planned Walking Route Summary"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = focusedStep?.instructionText ?: previewState.summarySpeech,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSpeakSummary,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Speak walking route preview summary and safety warning")
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Summary")
                }

                OutlinedButton(
                    onClick = onSpeakStep,
                    enabled = focusedStep != null,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .accessibleButtonSemantics("Speak focused route preview step"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Step")
                }
            }

            if (totalSteps > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onPrevStep,
                        enabled = previewState.focusedStepIndex > 0,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .accessibleButtonSemantics("Preview previous walking step"),
                        border = cardBorderStroke()
                    ) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Prev Step")
                    }

                    OutlinedButton(
                        onClick = onNextStep,
                        enabled = previewState.focusedStepIndex < totalSteps - 1,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .accessibleButtonSemantics("Preview next walking step"),
                        border = cardBorderStroke()
                    ) {
                        Icon(Icons.Default.SkipNext, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Next Step")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleMute,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .accessibleButtonSemantics(
                            if (isAudioMuted) "Unmute route preview speech" else "Mute route preview speech"
                        ),
                    border = cardBorderStroke()
                ) {
                    Icon(
                        imageVector = if (isAudioMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isAudioMuted) "Unmute Cues" else "Mute Cues")
                }

                Button(
                    onClick = onCancelRoute,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .accessibleButtonSemantics("Cancel and clear walking route preview"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    )
                ) {
                    Icon(Icons.Default.Cancel, contentDescription = null)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Cancel Route")
                }
            }

            if (route.placeAttributions.isNotEmpty()) {
                HorizontalDivider()
                Text(
                    text = "Attributions: ${route.placeAttributions.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Text(
                text = PedestrianRouteSafety.PREVIEW_SCOPE_NOTICE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
private fun PedestrianWarningBanner(
    onSpeakWarning: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        border = cardBorderStroke(isEmphasized = true)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "Pedestrian Safety Notice",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Text(
                text = PedestrianRouteSafety.PEDESTRIAN_ROUTE_WARNING,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            OutlinedButton(
                onClick = onSpeakWarning,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .accessibleButtonSemantics("Speak pedestrian safety warning aloud"),
                border = cardBorderStroke()
            ) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Speak Pedestrian Warning")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocationAndAccuracyCard(
    location: LocationSnapshot?,
    locationStatus: String,
    availabilityState: LocationAvailabilityState,
    accuracyReport: LocationAccuracyReport,
    compassDirection: String,
    compassAvailable: Boolean,
    onSpeakLocation: () -> Unit,
    onOpenLocationSettings: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.medium,
        border = cardBorderStroke()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Fused GPS & Accuracy",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusBadgeChip(
                    label = accuracyReport.quality.label,
                    icon = Icons.Default.GpsFixed,
                    isAccent = accuracyReport.quality == LocationAccuracyQuality.GOOD
                )
                StatusBadgeChip(
                    label = compassDirection,
                    icon = Icons.Default.Explore,
                    isAccent = compassAvailable
                )
            }

            if (location != null) {
                Text(
                    text = "Coordinates: ${"%.5f".format(location.latitude)}, ${"%.5f".format(location.longitude)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = accuracyReport.detailMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (accuracyReport.quality == LocationAccuracyQuality.POOR ||
                        accuracyReport.quality == LocationAccuracyQuality.APPROXIMATE
                    ) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            } else {
                Text(
                    text = locationStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onSpeakLocation,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .accessibleButtonSemantics("Speak current compass heading, coordinates, and GPS accuracy"),
                    border = cardBorderStroke()
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Speak Location")
                }

                if (availabilityState == LocationAvailabilityState.GPS_DISABLED) {
                    OutlinedButton(
                        onClick = onOpenLocationSettings,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .accessibleButtonSemantics("Open Android Location Settings"),
                        border = cardBorderStroke()
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Enable GPS")
                    }
                }
            }
        }
    }
}
