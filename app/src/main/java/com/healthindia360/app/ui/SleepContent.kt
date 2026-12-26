package com.healthindia360.app.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.data.SleepDefaults
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.reminder.SleepReminders
import com.healthindia360.app.ui.components.HeroSleepCard
import com.healthindia360.app.ui.components.SleepEmptyState
import com.healthindia360.app.ui.components.SleepPresets
import com.healthindia360.app.ui.components.SleepQualitySelector
import com.healthindia360.app.ui.components.SleepRow
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.LocalHapticsEnabled

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepContent(
    vm: SleepViewModel,
    bottomContentPadding: Dp = 0.dp
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    var showLogDialog by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        com.healthindia360.app.supercore.SuperCoreNotifyClient.syncPermissionSnapshot(context)
        vm.setRemindersEnabled(granted)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroSleepCard(summary = state.summary)

        SleepPresets(
            onPreset = { hours ->
                HealthHaptics.confirm(view, hapticsEnabled)
                vm.logPreset(hours)
            },
            onCustom = { showLogDialog = true }
        )
        Text(
            "Presets end at your usual wake-up (${state.typicalWake ?: SleepDefaults.DEFAULT_WAKE}). " +
                "Use Log Bedtime & Wake-Up for exact times.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        state.lastDeleted?.let { deleted ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = RoundedCornerShape(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Deleted ${deleted.bedtime} to ${deleted.wakeTime}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.undoRemove() }) { Text("Undo") }
                    TextButton(onClick = { vm.dismissUndo() }) { Text("Dismiss") }
                }
            }
        }

        // ---- Settings: goal + reminders ----
        Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                var goalDraft by remember(state.goalHours) { mutableStateOf(state.goalHours.toFloat()) }
                Text(
                    "Sleep goal: ${SleepMath.formatHours(goalDraft.toDouble())} hr",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = goalDraft,
                    onValueChange = { goalDraft = it },
                    onValueChangeFinished = { vm.setGoalHours(goalDraft.toDouble()) },
                    valueRange = SleepDefaults.MIN_GOAL_HOURS.toFloat()..SleepDefaults.MAX_GOAL_HOURS.toFloat(),
                    steps = 15
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Sleep reminders", style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Wind-down 30 min before bedtime and a morning check-in.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.remindersEnabled,
                        onCheckedChange = { on ->
                            HealthHaptics.toggle(view, hapticsEnabled, on)
                            when {
                                !on -> vm.setRemindersEnabled(false)
                                SleepReminders.canPost(context) -> vm.setRemindersEnabled(true)
                                else -> notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    )
                }
            }
        }

        // ---- Recent log ----
        Text("Recent Sleep", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (state.entries.isEmpty()) {
            SleepEmptyState()
        } else {
            state.entries.forEach { entry ->
                SleepRow(entry = entry, today = state.today, onDelete = { vm.removeEntry(entry.id) })
            }
        }
        Spacer(Modifier.height(maxOf(24.dp, bottomContentPadding + 16.dp)))
    }

    if (showLogDialog) {
        SleepLogDialog(
            defaultBedtime = state.typicalBedtime ?: SleepDefaults.DEFAULT_BEDTIME,
            defaultWake = state.typicalWake ?: SleepDefaults.DEFAULT_WAKE,
            onDismiss = { showLogDialog = false },
            onSave = { bed, wake, quality, type, note ->
                vm.logEntry(bed, wake, quality, type, note)
                showLogDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepLogDialog(
    defaultBedtime: String,
    defaultWake: String,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, SleepEntry.EntryType, String) -> Unit
) {
    val bedMin = SleepMath.minutesOfDay(defaultBedtime) ?: (23 * 60)
    val wakeMin = SleepMath.minutesOfDay(defaultWake) ?: (7 * 60)
    val bedState = rememberTimePickerState(initialHour = bedMin / 60, initialMinute = bedMin % 60, is24Hour = true)
    val wakeState = rememberTimePickerState(initialHour = wakeMin / 60, initialMinute = wakeMin % 60, is24Hour = true)
    var quality by remember { mutableStateOf(SleepDefaults.DEFAULT_QUALITY) }
    var type by remember { mutableStateOf(SleepEntry.EntryType.ONE_OFF) }
    var note by remember { mutableStateOf("") }

    val bedtime = String.format(Locale.US, "%02d:%02d", bedState.hour, bedState.minute)
    val wake = String.format(Locale.US, "%02d:%02d", wakeState.hour, wakeState.minute)
    val minutes = SleepMath.durationMinutes(bedtime, wake)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Sleep") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Bedtime", style = MaterialTheme.typography.labelLarge)
                TimeInput(state = bedState)
                Text("Wake-up", style = MaterialTheme.typography.labelLarge)
                TimeInput(state = wakeState)

                Text(
                    if (minutes > 0)
                        "${SleepMath.formatDuration(minutes)}  (${SleepMath.formatHours(SleepMath.roundToHalfHour(minutes))} hr)"
                    else "Bedtime and wake-up must differ",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (minutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )

                Text("Quality", style = MaterialTheme.typography.labelLarge)
                SleepQualitySelector(rating = quality, onRatingChange = { quality = it })

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(
                        selected = type == SleepEntry.EntryType.ONE_OFF,
                        onClick = { type = SleepEntry.EntryType.ONE_OFF },
                        label = { Text("One-off") },
                        modifier = Modifier.height(48.dp)
                    )
                    FilterChip(
                        selected = type == SleepEntry.EntryType.ROUTINE,
                        onClick = { type = SleepEntry.EntryType.ROUTINE },
                        label = { Text("Routine") },
                        modifier = Modifier.height(48.dp)
                    )
                }

                TextField(
                    value = note,
                    onValueChange = { note = it.take(SleepDefaults.MAX_NOTE_LENGTH) },
                    label = { Text("Note (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(bedtime, wake, quality, type, note) },
                enabled = minutes > 0
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
