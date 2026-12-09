package com.healthindia360.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.NearbyPharmacy
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.reminder.SleepReminders
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt
import java.util.Locale

@Composable
fun RemindersSection(vm: MedicineViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var permissionNotice by remember { mutableStateOf<String?>(null) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionNotice = if (granted) {
            "Notification alerts enabled."
        } else {
            "Notification permission skipped — reminders stay active in-app."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            shape = HeroShape,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminders_hero_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_bento_reminder),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Medication Reminders",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    "${state.activeReminderCount} Active",
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "${state.takenTodayCount} of ${state.reminders.size} doses marked taken today",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("add_reminder_button"),
            shape = RoundedCornerShape(24.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("Add Medication Reminder")
        }

        permissionNotice?.let { notice ->
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (state.reminders.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No medication reminders yet. Tap Add Medication Reminder to schedule one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            state.reminders.forEach { reminder ->
                MedicineReminderRow(
                    reminder = reminder,
                    onToggleEnabled = {
                        val turningOn = !reminder.enabled
                        vm.toggleReminder(reminder.id)
                        if (turningOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !SleepReminders.canPost(context)) {
                            runCatching {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    },
                    onToggleTaken = { vm.toggleReminderTaken(reminder.id) },
                    onDelete = { vm.removeReminder(reminder.id) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showAddDialog) {
        AddReminderDialog(
            onDismiss = { showAddDialog = false },
            onSave = { name, dosage, time, note ->
                vm.addReminder(name, dosage, time, note)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun MedicineReminderRow(
    reminder: MedicineReminder,
    onToggleEnabled: () -> Unit,
    onToggleTaken: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = HeroShapeAlt,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reminder_row_${reminder.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        reminder.medicineName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${reminder.time} · ${reminder.dosage} · ${reminder.scheduleNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = reminder.enabled,
                    onCheckedChange = { onToggleEnabled() },
                    modifier = Modifier.testTag("reminder_switch_${reminder.id}")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = reminder.takenToday,
                    onClick = onToggleTaken,
                    leadingIcon = if (reminder.takenToday) {
                        {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    label = { Text(if (reminder.takenToday) "Taken today" else "Mark taken") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete reminder",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddReminderDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("1 tablet") }
    var time by remember { mutableStateOf("08:30") }
    var note by remember { mutableStateOf("After breakfast") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Medication Reminder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                TextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = { Text("Medicine Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = dosage,
                    onValueChange = { dosage = it.take(30) },
                    label = { Text("Dosage") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextField(
                    value = time,
                    onValueChange = { time = TimeUtil.sanitizeTime(it) },
                    label = { Text("Time (HH:MM)") },
                    singleLine = true,
                    isError = time.isNotEmpty() && !TimeUtil.isValidTime(time),
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("08:00", "13:00", "20:00").forEach { preset ->
                        FilterChip(
                            selected = time == preset,
                            onClick = { time = preset },
                            label = { Text(preset) }
                        )
                    }
                }
                TextField(
                    value = note,
                    onValueChange = { note = it.take(50) },
                    label = { Text("Timing Note") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, dosage, time, note) },
                enabled = name.isNotBlank() && TimeUtil.isValidTime(time)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun NearbyPharmaciesSection(vm: MedicineViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var mapsNotice by remember { mutableStateOf<String?>(null) }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.refreshNearbyLocation(permissionGranted = granted)
    }

    val filtered = remember(state.pharmacies, state.pharmacyQuery, state.only24Hours) {
        val q = state.pharmacyQuery.trim()
        state.pharmacies.filter { pharmacy ->
            val matches24 = !state.only24Hours || pharmacy.is24Hours
            val matchesQuery = q.isEmpty() ||
                pharmacy.name.contains(q, ignoreCase = true) ||
                pharmacy.address.contains(q, ignoreCase = true) ||
                pharmacy.services.contains(q, ignoreCase = true)
            matches24 && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            shape = HeroShape,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pharmacies_hero_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_bento_pharmacy),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Nearby Pharmacies",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    state.locationStatus,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }.onFailure {
                            vm.refreshNearbyLocation(permissionGranted = false)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Check Location / Refresh")
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.pharmacyQuery,
                onValueChange = { vm.updatePharmacyQuery(it) },
                label = { Text("Search pharmacy or area") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = state.only24Hours,
                onClick = { vm.toggleOnly24Hours() },
                label = { Text("24x7") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }

        mapsNotice?.let { msg ->
            Text(
                msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (filtered.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "No pharmacies match your current filter.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(20.dp)
                )
            }
        } else {
            filtered.forEach { pharmacy ->
                PharmacyRow(
                    pharmacy = pharmacy,
                    onOpenMap = {
                        val query = Uri.encode("${pharmacy.name}, ${pharmacy.address}")
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$query"))
                        val opened = runCatching { context.startActivity(intent); true }.getOrDefault(false)
                        if (!opened) {
                            mapsNotice = "Maps app unavailable on this device — showing address (${pharmacy.address})."
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun PharmacyRow(
    pharmacy: NearbyPharmacy,
    onOpenMap: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = HeroShapeAlt,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    pharmacy.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (pharmacy.is24Hours) MaterialTheme.colorScheme.tertiaryContainer
                    else MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        if (pharmacy.is24Hours) "24x7 Open" else "Open Now",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                "${String.format(Locale.US, "%.1f", pharmacy.distanceKm)} km · ${pharmacy.address}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                pharmacy.services,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    pharmacy.phone,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                OutlinedButton(
                    onClick = onOpenMap,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Directions")
                }
            }
        }
    }
}
