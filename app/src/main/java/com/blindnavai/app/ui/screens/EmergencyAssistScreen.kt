package com.blindnavai.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import com.blindnavai.app.data.local.db.EmergencyContactEntity
import com.blindnavai.app.location.LocationAvailabilityState
import com.blindnavai.app.ui.components.BlindNavTopBar
import com.blindnavai.app.ui.components.EmergencyActionButton
import com.blindnavai.app.ui.components.PermissionNoticeBlock
import com.blindnavai.app.ui.components.StatusBadgeChip
import com.blindnavai.app.ui.components.cardBorderStroke
import com.blindnavai.app.ui.viewmodel.EmergencyAssistViewModel
import com.blindnavai.app.utilities.LocationFreshness
import com.blindnavai.app.utilities.PermissionEvaluator
import com.blindnavai.app.utilities.PermissionHelper
import com.blindnavai.app.utilities.PermissionStatus

@Composable
fun EmergencyAssistScreen(
    viewModel: EmergencyAssistViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val location by viewModel.location.collectAsStateWithLifecycle()
    val locationStatus by viewModel.locationStatus.collectAsStateWithLifecycle()
    val availabilityState by viewModel.availabilityState.collectAsStateWithLifecycle()
    val freshness by viewModel.locationFreshness.collectAsStateWithLifecycle()
    val contacts by viewModel.contacts.collectAsStateWithLifecycle()
    val pendingConfirmation by viewModel.pendingConfirmation.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    var hasLocationPermission by remember {
        mutableStateOf(PermissionHelper.hasLocationPermission(context))
    }
    var hasRequestedLocation by rememberSaveable { mutableStateOf(false) }

    var showContactDialog by remember { mutableStateOf(false) }
    var editingContact by remember { mutableStateOf<EmergencyContactEntity?>(null) }

    val hasTelephony = remember {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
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

    pendingConfirmation?.let { pending ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingAction() },
            title = {
                Text(
                    text = pending.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = pending.description,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingAction(context) },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Confirm ${pending.title}"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Confirm", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { viewModel.cancelPendingAction() },
                    modifier = Modifier
                        .heightIn(min = 52.dp)
                        .accessibleButtonSemantics("Cancel emergency action")
                ) {
                    Text("Cancel", style = MaterialTheme.typography.labelLarge)
                }
            }
        )
    }

    if (showContactDialog) {
        ContactEditorDialog(
            initial = editingContact,
            onDismiss = {
                showContactDialog = false
                editingContact = null
            },
            onSave = { name, phone, relationship, isPrimary ->
                val ok = viewModel.addOrUpdateContact(
                    editingContact = editingContact,
                    name = name,
                    phoneNumber = phone,
                    relationship = relationship,
                    isPrimary = isPrimary
                )
                if (ok) {
                    showContactDialog = false
                    editingContact = null
                }
            }
        )
    }

    Scaffold(
        topBar = { BlindNavTopBar(title = "Emergency Assistance", onBack = onBack) },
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
            // Primary Red Emergency CTA (Red reserved strictly for Emergency actions)
            val primaryContact = contacts.firstOrNull { it.isPrimary } ?: contacts.firstOrNull()
            Button(
                onClick = { viewModel.requestPrimaryEmergencyAssistance(hasTelephony) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 88.dp)
                    .accessibleButtonSemantics(
                        if (primaryContact != null) {
                            "Request emergency assistance with primary contact ${primaryContact.name}. Confirmation dialog will open."
                        } else {
                            "Request emergency assistance and share location. Confirmation dialog will open."
                        }
                    ),
                shape = MaterialTheme.shapes.large,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Emergency Assistance",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (primaryContact != null) {
                                "Contact ${primaryContact.name} (${primaryContact.phoneNumber}) after confirmation"
                            } else {
                                "Share location & status after confirmation"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            feedbackMessage?.let { status ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Assertive },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke(isEmphasized = true)
                ) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Location Freshness Card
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Current GPS & Share Status",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        StatusBadgeChip(
                            label = when (freshness.freshness) {
                                LocationFreshness.CURRENT -> "Fresh GPS"
                                LocationFreshness.OUTDATED -> "Outdated GPS"
                                LocationFreshness.UNAVAILABLE -> "No GPS Fix"
                            },
                            icon = if (freshness.freshness == LocationFreshness.CURRENT) {
                                Icons.Default.CheckCircle
                            } else {
                                Icons.Default.ErrorOutline
                            },
                            isAccent = freshness.freshness == LocationFreshness.CURRENT,
                            isError = freshness.freshness == LocationFreshness.OUTDATED
                        )
                    }

                    Text(
                        text = freshness.statusSummary,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )

                    if (location != null) {
                        val loc = location!!
                        Text(
                            text = "Coordinates: ${"%.6f".format(loc.latitude)}, ${"%.6f".format(loc.longitude)}",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            text = locationStatus,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (freshness.freshness == LocationFreshness.OUTDATED) {
                        Text(
                            text = "Warning: This GPS fix is outdated. Move to an open area for a fresh fix before sharing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (availabilityState == LocationAvailabilityState.GPS_DISABLED) {
                        OutlinedButton(
                            onClick = { PermissionHelper.openLocationSettings(context) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .accessibleButtonSemantics("Open device location settings"),
                            border = cardBorderStroke()
                        ) {
                            Text("Enable GPS in Location Settings")
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.speakCurrentLocationStatus() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .accessibleButtonSemantics("Speak current GPS coordinates and freshness status"),
                        border = cardBorderStroke()
                    ) {
                        Icon(Icons.Default.Explore, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Speak Location Status", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (!hasLocationPermission) {
                if (locationPermStatus == PermissionStatus.PERMANENTLY_DENIED) {
                    PermissionNoticeBlock(
                        message = "Location permission was denied. Enable Location in App Settings to include GPS coordinates.",
                        actionLabel = "Open App Settings",
                        onRequestPermission = { PermissionHelper.openAppSettings(context) }
                    )
                } else {
                    PermissionNoticeBlock(
                        message = "Location permission lets BlindNav attach GPS coordinates and a Maps link when sharing.",
                        actionLabel = "Grant Location Permission",
                        onRequestPermission = { locationLauncher.launch(PermissionHelper.LOCATION_PERMISSIONS) }
                    )
                }
            }

            EmergencyActionButton(
                title = "Speak Distress Alert Aloud",
                subtitle = "Announces distress message & location after confirmation",
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                onClick = { viewModel.requestSpeakDistressAlert() }
            )

            if (hasTelephony) {
                Button(
                    onClick = { viewModel.requestDial112() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 60.dp)
                        .accessibleButtonSemantics("Open phone dialer for emergency number 112 after confirmation"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Icon(Icons.Default.Call, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open Dialer for 112", style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke()
                ) {
                    Text(
                        text = "Phone dialing is unavailable because this device does not support cellular telephony.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            OutlinedButton(
                onClick = { viewModel.requestShareLocation() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .accessibleButtonSemantics("Share location message via Android share sheet after confirmation"),
                border = cardBorderStroke()
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Share Location via System Sheet", style = MaterialTheme.typography.labelLarge)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Trusted Emergency Contacts CRUD
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Trusted Contacts (${contacts.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                Button(
                    onClick = {
                        editingContact = null
                        showContactDialog = true
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .accessibleButtonSemantics("Add trusted emergency contact")
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Contact")
                }
            }

            if (contacts.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    border = cardBorderStroke()
                ) {
                    Text(
                        text = "No trusted emergency contacts saved yet. Tap 'Add Contact' to store contacts locally on this device.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                for (contact in contacts) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        border = cardBorderStroke(isEmphasized = contact.isPrimary)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (contact.isPrimary) {
                                            "${contact.name} (Primary)"
                                        } else {
                                            contact.name
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = buildString {
                                            append(contact.phoneNumber)
                                            if (contact.relationship.isNotBlank()) {
                                                append(" • ${contact.relationship}")
                                            }
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = { viewModel.setPrimaryContact(contact) },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .accessibleButtonSemantics("Set ${contact.name} as primary contact")
                                ) {
                                    Icon(
                                        imageVector = if (contact.isPrimary) Icons.Default.Star else Icons.Default.StarBorder,
                                        contentDescription = "Primary contact",
                                        tint = if (contact.isPrimary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        editingContact = contact
                                        showContactDialog = true
                                    },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .accessibleButtonSemantics("Edit ${contact.name}")
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                                }

                                IconButton(
                                    onClick = { viewModel.deleteContact(contact) },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .accessibleButtonSemantics("Delete ${contact.name}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.requestDialContact(contact) },
                                    enabled = hasTelephony,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .accessibleButtonSemantics("Open dialer for ${contact.name}"),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    )
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Dial")
                                }

                                OutlinedButton(
                                    onClick = { viewModel.requestSmsComposer(contact) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp)
                                        .accessibleButtonSemantics("Compose SMS with location for ${contact.name}"),
                                    border = cardBorderStroke()
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Message, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("SMS Location")
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "BlindNav AI never sends SMS silently, places automatic calls, or uploads your location. You confirm and send every call or message directly in your phone or messaging app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ContactEditorDialog(
    initial: EmergencyContactEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, relationship: String, isPrimary: Boolean) -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var phone by remember(initial) { mutableStateOf(initial?.phoneNumber.orEmpty()) }
    var relationship by remember(initial) { mutableStateOf(initial?.relationship.orEmpty()) }
    var isPrimary by remember(initial) { mutableStateOf(initial?.isPrimary == true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Add Emergency Contact" else "Edit Emergency Contact",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Contact Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = relationship,
                    onValueChange = { relationship = it },
                    label = { Text("Relationship (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = isPrimary,
                            role = Role.Switch,
                            onValueChange = { isPrimary = it }
                        )
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Primary Emergency Contact",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = isPrimary,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, phone, relationship, isPrimary) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
