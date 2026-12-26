package com.healthindia360.app.ui.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.reminder.MedicineReminders
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import java.util.Locale

enum class DoseSlot(
    val key: String,
    val label: String,
    val defaultTime24h: String
) {
    MORNING("morning", "Morning", "08:00"),
    AFTERNOON("afternoon", "Afternoon", "13:00"),
    EVENING("evening", "Evening", "18:00"),
    NIGHT("night", "Night", "21:30");

    companion object {
        fun fromTime24h(time: String): DoseSlot {
            val mins = MedicineReminders.parseMinuteOfDay(time) ?: return MORNING
            return when (mins / 60) {
                in 4..11 -> MORNING
                in 12..16 -> AFTERNOON
                in 17..19 -> EVENING
                else -> NIGHT
            }
        }
    }
}

private val DOSAGE_PRESETS = listOf("1 tablet", "½ tablet", "2 tablets", "5 ml", "1 capsule")
private val MEAL_NOTE_PRESETS = listOf("After food", "Before food", "With meal", "Empty stomach", "Bedtime")

/**
 * Clean 4-slot Daily Schedule Table displayed on Medications so users can see
 * and configure Morning / Afternoon / Evening / Night doses at a glance.
 */
@Composable
fun DailyScheduleTableCard(
    reminders: List<MedicineReminder>,
    onAddForSlot: (DoseSlot) -> Unit,
    onEditReminder: (MedicineReminder) -> Unit,
    onConfigureClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val grouped = remember(reminders) {
        DoseSlot.entries.associateWith { slot ->
            reminders.filter { DoseSlot.fromTime24h(it.time) == slot }
                .sortedBy { it.time }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
            .padding(HealthSpacing.Lg)
            .testTag("meds_schedule_table"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Daily schedule table",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = "Tap any slot to assign or adjust daily times",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            ActionPill(
                label = "Configure",
                accent = colors.onPrimaryContainer,
                container = colors.primaryContainer,
                iconVector = Icons.Filled.Add,
                onClick = onConfigureClick,
                modifier = Modifier.testTag("meds_configure_table_button")
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceContainerLow)
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceContainerHigh)
                    .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Slot",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(0.32f)
                )
                Text(
                    text = "Medicines",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(0.52f)
                )
                Box(
                    modifier = Modifier.width(HealthSpacing.TouchTarget),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Add",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            DoseSlot.entries.forEach { slot ->
                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                val slotReminders = grouped[slot].orEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .padding(start = HealthSpacing.Md, end = HealthSpacing.Xs, top = HealthSpacing.Xs, bottom = HealthSpacing.Xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(0.32f)) {
                        Text(
                            text = slot.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = MedicineReminders.formatTime12h(slot.defaultTime24h),
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.52f)
                            .padding(end = HealthSpacing.Xs),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (slotReminders.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onAddForSlot(slot) }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "No dose set",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        } else {
                            slotReminders.forEach { rem ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = when {
                                        !rem.enabled -> colors.surfaceContainerHigh
                                        rem.takenToday -> semantics.positiveContainer
                                        else -> colors.primaryContainer.copy(alpha = 0.65f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = HealthSpacing.TouchTarget)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(role = Role.Button) { onEditReminder(rem) }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = rem.medicineName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = when {
                                                !rem.enabled -> colors.onSurfaceVariant
                                                rem.takenToday -> semantics.onPositiveContainer
                                                else -> colors.onPrimaryContainer
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(MedicineReminders.formatTime12h(rem.time))
                                                append(" · ")
                                                append(rem.dosage)
                                                if (!rem.enabled) append(" · Paused")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    IconButton(
                        onClick = { onAddForSlot(slot) },
                        modifier = Modifier.testTag("schedule_table_add_${slot.key}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Add dose for ${slot.label}",
                            tint = colors.primary
                        )
                    }
                }
            }
        }
    }
}

/**
 * Simplified Configuration Table Sheet for creating or editing daily medication reminders.
 * Confines `imePadding()` strictly inside the scrollable sheet container so headers/buttons never clip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ReminderConfigurationSheet(
    isEditing: Boolean,
    initialName: String,
    initialDosage: String,
    initialTime24h: String,
    initialNote: String,
    initialSlot: DoseSlot?,
    onCreateMultiple: (medicineName: String, dosage: String, times24h: List<String>, scheduleNote: String) -> Unit,
    onUpdateSingle: (medicineName: String, dosage: String, time24h: String, scheduleNote: String) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    var medicineName by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var dosage by rememberSaveable(initialDosage) {
        mutableStateOf(initialDosage.ifBlank { "1 tablet" })
    }
    var useCustomDosage by rememberSaveable(initialDosage) {
        mutableStateOf(initialDosage.isNotBlank() && initialDosage !in DOSAGE_PRESETS)
    }
    var scheduleNote by rememberSaveable(initialNote) {
        mutableStateOf(initialNote.ifBlank { "After food" })
    }

    val startingSlot = remember(isEditing, initialTime24h, initialSlot) {
        initialSlot ?: if (isEditing) DoseSlot.fromTime24h(initialTime24h) else DoseSlot.MORNING
    }

    val slotTimes = remember(isEditing, initialTime24h, startingSlot) {
        mutableStateMapOf<DoseSlot, String>().apply {
            DoseSlot.entries.forEach { slot ->
                put(slot, slot.defaultTime24h)
            }
            if (isEditing && MedicineReminders.parseMinuteOfDay(initialTime24h) != null) {
                put(startingSlot, initialTime24h)
            }
        }
    }

    val selectedSlots = remember(isEditing, startingSlot) {
        mutableStateMapOf<DoseSlot, Boolean>().apply {
            DoseSlot.entries.forEach { slot ->
                put(slot, slot == startingSlot)
            }
        }
    }

    var activePickerSlot by remember { mutableStateOf<DoseSlot?>(null) }

    val selectedTimes = DoseSlot.entries
        .filter { selectedSlots[it] == true }
        .map { slotTimes[it] ?: it.defaultTime24h }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg)
                .padding(bottom = HealthSpacing.Xxl)
                .testTag("reminder_editor_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEditing) "Edit dose schedule" else "Configure dose schedule",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = if (isEditing) {
                            "Pick a slot or tap the time to adjust"
                        } else {
                            "Check one or more daily slots in the table below"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete reminder",
                            tint = colors.error
                        )
                    }
                }
            }

            OutlinedTextField(
                value = medicineName,
                onValueChange = { medicineName = it.take(60) },
                label = { Text("Medicine name") },
                placeholder = { Text("e.g. Metformin 500mg") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_name_input")
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                    .padding(HealthSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
            ) {
                Text(
                    text = "Dosage",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Xs),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                ) {
                    DOSAGE_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = !useCustomDosage && dosage == preset,
                            onClick = {
                                useCustomDosage = false
                                dosage = preset
                            },
                            label = { Text(preset) },
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        )
                    }
                    FilterChip(
                        selected = useCustomDosage,
                        onClick = { useCustomDosage = true },
                        label = { Text("Custom") },
                        modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                    )
                }
                if (useCustomDosage) {
                    OutlinedTextField(
                        value = dosage,
                        onValueChange = { dosage = it.take(40) },
                        label = { Text("Custom dosage") },
                        placeholder = { Text("e.g. 10 drops") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                    .testTag("reminder_config_table")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainerHigh)
                        .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Slot",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(0.34f)
                    )
                    Text(
                        text = "Time (tap to adjust)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(0.44f)
                    )
                    Box(
                        modifier = Modifier.width(HealthSpacing.TouchTarget),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isEditing) "Pick" else "Use",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                DoseSlot.entries.forEach { slot ->
                    HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                    val checked = selectedSlots[slot] == true
                    val slotTime24h = slotTimes[slot] ?: slot.defaultTime24h
                    val displayTime = MedicineReminders.formatTime12h(slotTime24h)

                    fun selectSlot(enable: Boolean) {
                        HealthHaptics.toggle(view, hapticsEnabled, enable)
                        if (isEditing) {
                            DoseSlot.entries.forEach { s -> selectedSlots[s] = (s == slot) }
                        } else {
                            selectedSlots[slot] = enable
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .background(
                                if (checked) colors.primaryContainer.copy(alpha = 0.28f)
                                else colors.surfaceContainerLow
                            )
                            .clickable(role = if (isEditing) Role.RadioButton else Role.Checkbox) {
                                selectSlot(!checked)
                            }
                            .padding(start = HealthSpacing.Md, end = HealthSpacing.Xs, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = slot.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(0.34f)
                        )

                        Box(
                            modifier = Modifier
                                .weight(0.44f)
                                .padding(end = HealthSpacing.Xs),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (checked) colors.primaryContainer else colors.surfaceContainerHigh,
                                modifier = Modifier
                                    .heightIn(min = HealthSpacing.TouchTarget)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button) {
                                        activePickerSlot = slot
                                    }
                                    .testTag("slot_time_${slot.key}")
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Text(
                                        text = displayTime,
                                        style = TabularMonoStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (checked) colors.onPrimaryContainer else colors.onSurface
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier.size(HealthSpacing.TouchTarget),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isEditing) {
                                RadioButton(
                                    selected = checked,
                                    onClick = { selectSlot(true) },
                                    modifier = Modifier.testTag("slot_toggle_${slot.key}")
                                )
                            } else {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { selectSlot(it) },
                                    modifier = Modifier.testTag("slot_toggle_${slot.key}")
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                    .padding(HealthSpacing.Md),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
            ) {
                Text(
                    text = "With food / timing",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Xs),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                ) {
                    MEAL_NOTE_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = scheduleNote == preset,
                            onClick = { scheduleNote = preset },
                            label = { Text(preset) },
                            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                        )
                    }
                }
            }

            val saveLabel = when {
                isEditing -> "Save changes"
                selectedTimes.size > 1 -> "Create ${selectedTimes.size} daily reminders"
                else -> "Create daily reminder"
            }

            Button(
                onClick = {
                    HealthHaptics.confirm(view, hapticsEnabled)
                    val effectiveDosage = dosage.ifBlank { "1 tablet" }
                    val effectiveTimes = selectedTimes.ifEmpty { listOf(startingSlot.defaultTime24h) }
                    if (isEditing) {
                        onUpdateSingle(medicineName, effectiveDosage, effectiveTimes.first(), scheduleNote)
                    } else {
                        onCreateMultiple(medicineName, effectiveDosage, effectiveTimes, scheduleNote)
                    }
                },
                enabled = medicineName.isNotBlank() && selectedTimes.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("reminder_save_button")
            ) {
                Text(saveLabel)
            }
            Spacer(modifier = Modifier.height(HealthSpacing.Xs))
        }
    }

    activePickerSlot?.let { slot ->
        val currentMins = MedicineReminders.parseMinuteOfDay(slotTimes[slot] ?: slot.defaultTime24h) ?: (8 * 60)
        val pickerState = rememberTimePickerState(
            initialHour = currentMins / 60,
            initialMinute = currentMins % 60,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { activePickerSlot = null },
            title = { Text("Set ${slot.label.lowercase(Locale.US)} time") },
            text = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val updated24h = String.format(
                            Locale.US,
                            "%02d:%02d",
                            pickerState.hour,
                            pickerState.minute
                        )
                        slotTimes[slot] = updated24h
                        if (isEditing) {
                            DoseSlot.entries.forEach { s -> selectedSlots[s] = (s == slot) }
                        } else {
                            selectedSlots[slot] = true
                        }
                        activePickerSlot = null
                    },
                    modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                ) {
                    Text("Set time")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { activePickerSlot = null },
                    modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
