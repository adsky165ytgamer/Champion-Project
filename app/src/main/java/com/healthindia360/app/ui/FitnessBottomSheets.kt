@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.healthindia360.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.data.HydrationType
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.sensor.StepSensorController
import com.healthindia360.app.ui.theme.LocalBentoColors
import java.util.Locale

private data class VesselPreset(val label: String, val amountMl: Int)
private data class WorkoutPreset(
    val label: String,
    val type: ExerciseType,
    val minutes: Int,
    val distanceM: Double?,
    val intensity: Intensity,
    val focus: Focus,
    val customName: String
)

// ===========================================================================
// 1. Water Detail Sheet
// ===========================================================================

@Composable
fun WaterDetailSheet(
    state: UiState,
    onDismiss: () -> Unit,
    onAddOneOff: (time: String, amountMl: Int) -> Unit,
    onAddHourlySchedule: (start: String, end: String, intervalHours: Int, amountMl: Int) -> Unit,
    onToggleDrunk: (String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onSetGoal: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var customTime by remember(state.nowTime) { mutableStateOf(state.nowTime) }
    var customAmount by remember { mutableStateOf("250") }
    var goalInput by remember(state.goalMl) { mutableStateOf(state.goalMl.toString()) }
    var showScheduleCard by remember { mutableStateOf(false) }
    var schStart by remember { mutableStateOf("08:00") }
    var schEnd by remember { mutableStateOf("20:00") }
    var schInterval by remember { mutableStateOf("2") }
    var schAmount by remember { mutableIntStateOf(250) }

    val vesselPresets = remember {
        listOf(
            VesselPreset("Steel Glass (250 ml)", 250),
            VesselPreset("Nimbu Pani (300 ml)", 300),
            VesselPreset("Copper Bottle (750 ml)", 750),
            VesselPreset("1L Bottle (1000 ml)", 1000)
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_nav_water,
                title = "Hydration Tracker",
                subtitle = "Indian vessel presets, custom logs, and hourly targets",
                accent = bento.fitnessAccent,
                container = bento.fitnessContainer,
                onContainer = bento.onFitnessContainer
            )

            // Hero Summary Card
            Card(
                colors = CardDefaults.cardColors(containerColor = bento.fitnessContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "${state.summary.totalMl} / ${state.goalMl} ml",
                                style = MaterialTheme.typography.displaySmall,
                                color = bento.onFitnessContainer
                            )
                            Text(
                                String.format(
                                    Locale.US,
                                    "%.1f glasses · %d%% of daily target",
                                    state.summary.glasses,
                                    state.summary.progressPercent.toInt()
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = bento.onFitnessContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (state.summary.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = bento.fitnessAccent,
                        trackColor = bento.onFitnessContainer.copy(alpha = 0.16f)
                    )
                }
            }

            // 1-Tap Indian Vessel Presets
            Text("Quick Log Vessel", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                vesselPresets.forEach { preset ->
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAddOneOff(TimeUtil.nowTime(), preset.amountMl)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("water_preset_${preset.amountMl}")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(preset.label, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Custom Log Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Custom Hydration Log", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = customTime,
                            onValueChange = { customTime = TimeUtil.sanitizeTime(it) },
                            label = { Text("Time (HH:MM)") },
                            singleLine = true,
                            isError = customTime.isNotEmpty() && !TimeUtil.isValidTime(customTime),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customAmount,
                            onValueChange = { customAmount = it.filter { c -> c.isDigit() }.take(4) },
                            label = { Text("Amount (ml)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val amt = customAmount.toIntOrNull() ?: 0
                    Button(
                        onClick = {
                            if (TimeUtil.isValidTime(customTime) && amt in 1..5000) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onAddOneOff(customTime, amt)
                            }
                        },
                        enabled = TimeUtil.isValidTime(customTime) && amt in 1..5000,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("water_custom_save_button")
                    ) {
                        Text("Log Custom Water", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Daily Goal & Hourly Schedule
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Daily Target & Schedule", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { showScheduleCard = !showScheduleCard }) {
                            Text(if (showScheduleCard) "Hide Schedule" else "Hourly Schedule")
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = goalInput,
                            onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Daily Goal (ml)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                goalInput.toIntOrNull()?.let { g ->
                                    if (g in 250..10000) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onSetGoal(g)
                                    }
                                }
                            },
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("Update")
                        }
                    }

                    if (showScheduleCard) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = schStart,
                                onValueChange = { schStart = TimeUtil.sanitizeTime(it) },
                                label = { Text("Start") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = schEnd,
                                onValueChange = { schEnd = TimeUtil.sanitizeTime(it) },
                                label = { Text("End") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = schInterval,
                                onValueChange = { schInterval = it.filter { c -> c.isDigit() }.take(2) },
                                label = { Text("Hrs") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.7f)
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(200, 250, 300, 500).forEach { ml ->
                                FilterChip(
                                    selected = schAmount == ml,
                                    onClick = { schAmount = ml },
                                    label = { Text("$ml ml") },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                        val intHrs = schInterval.toIntOrNull() ?: 0
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onAddHourlySchedule(schStart, schEnd, intHrs, schAmount)
                                showScheduleCard = false
                            },
                            enabled = TimeUtil.isValidTime(schStart) &&
                                TimeUtil.isValidTime(schEnd) &&
                                schEnd >= schStart &&
                                intHrs in 1..12,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Create Hourly Slots")
                        }
                    }
                }
            }

            // Today's Log
            Text("Today's Water Log (${state.entries.size})", style = MaterialTheme.typography.titleMedium)
            if (state.entries.isEmpty()) {
                Text(
                    "No water entries logged today yet. Tap Steel Glass or Copper Bottle above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.entries.forEach { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${entry.amountMl} ml", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${entry.time} · ${if (entry.isDrunk) "Completed" else "Scheduled"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onToggleDrunk(entry.id)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                if (entry.isDrunk) {
                                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(if (entry.isDrunk) "Drunk" else "Mark")
                            }
                            IconButton(
                                onClick = { onRemoveEntry(entry.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete water entry")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ===========================================================================
// 2. Steps Detail Sheet
// ===========================================================================

@Composable
fun StepsDetailSheet(
    state: StepsUiState,
    sensorStatus: StepSensorController.Status,
    onRequestSensorPermission: () -> Unit,
    onDismiss: () -> Unit,
    onAddSteps: (steps: Int, walkType: WalkType) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onResetToday: () -> Unit,
    onSetGoal: (Int) -> Unit,
    onSetStride: (Double) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var walkType by remember { mutableStateOf(WalkType.BRISK) }
    var customSteps by remember { mutableStateOf("") }
    var goalInput by remember(state.goal) { mutableStateOf(state.goal.toString()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_nav_steps,
                title = "Steps & Distance",
                subtitle = "Log walking intervals, pace presets, stride & live step sensor",
                accent = bento.fitnessAccent,
                container = bento.fitnessContainer,
                onContainer = bento.onFitnessContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.fitnessContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "${state.summary.totalSteps} / ${state.goal} steps",
                        style = MaterialTheme.typography.displaySmall,
                        color = bento.onFitnessContainer
                    )
                    Text(
                        String.format(
                            Locale.US,
                            "%.2f km · %.0f kcal · %d active min",
                            state.summary.distanceKm,
                            state.summary.estimatedCalories,
                            state.summary.estimatedMinutes
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = bento.onFitnessContainer.copy(alpha = 0.85f)
                    )
                    LinearProgressIndicator(
                        progress = { (state.summary.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = bento.fitnessAccent,
                        trackColor = bento.onFitnessContainer.copy(alpha = 0.16f)
                    )
                }
            }

            Text("Walk Pace & Quick Presets", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WalkType.entries.forEach { wt ->
                    FilterChip(
                        selected = walkType == wt,
                        onClick = { walkType = wt },
                        label = { Text(wt.label) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(500, 1000, 2500, 5000).forEach { count ->
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onAddSteps(count, walkType)
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("steps_preset_$count")
                    ) {
                        Text("+$count", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Custom Steps Input
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Custom Step Entry", style = MaterialTheme.typography.titleMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = customSteps,
                            onValueChange = { customSteps = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("Step Count") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        val parsed = customSteps.toIntOrNull() ?: 0
                        Button(
                            onClick = {
                                if (parsed > 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onAddSteps(parsed, walkType)
                                    customSteps = ""
                                }
                            },
                            enabled = parsed > 0,
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("Add")
                        }
                    }
                }
            }

            // Stride, Goal & Live Sensor Status
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Stride, Daily Goal & Sensor", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(StridePreset.SHORT, StridePreset.AVERAGE, StridePreset.LONG).forEach { sp ->
                            FilterChip(
                                selected = StridePreset.fromKey(state.stride.preset) == sp,
                                onClick = { onSetStride(sp.meters) },
                                label = { Text("${sp.label} (${sp.meters}m)") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = goalInput,
                            onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(5) },
                            label = { Text("Step Goal") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                goalInput.toIntOrNull()?.let { g ->
                                    if (g in 500..100000) onSetGoal(g)
                                }
                            },
                            modifier = Modifier.heightIn(min = 52.dp)
                        ) {
                            Text("Set Goal")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hardware Step Sensor", style = MaterialTheme.typography.labelLarge)
                            Text(
                                when (sensorStatus) {
                                    StepSensorController.Status.ACTIVE_UNVERIFIED -> "Live hardware step counter active"
                                    StepSensorController.Status.PERMISSION_DENIED -> "Grant physical activity permission"
                                    StepSensorController.Status.UNAVAILABLE -> "Sensor unavailable; manual logging ready"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (sensorStatus == StepSensorController.Status.PERMISSION_DENIED) {
                            OutlinedButton(
                                onClick = onRequestSensorPermission,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Today's Walks (${state.entries.size})", style = MaterialTheme.typography.titleMedium)
                if (state.entries.isNotEmpty()) {
                    TextButton(onClick = onResetToday) {
                        Text("Reset Today")
                    }
                }
            }

            if (state.entries.isEmpty()) {
                Text(
                    "No step sessions logged yet today.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.entries.forEach { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${entry.steps} steps", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${entry.walkType.label} · ${entry.time}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveEntry(entry.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete step entry")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ===========================================================================
// 3. Exercise Detail Sheet
// ===========================================================================

@Composable
fun ExerciseDetailSheet(
    state: ExerciseUiState,
    onDismiss: () -> Unit,
    onLogExercise: (
        exerciseType: ExerciseType,
        minutes: Int,
        distanceM: Double?,
        intensity: Intensity?,
        focus: Focus?,
        notes: String,
        customName: String
    ) -> Unit,
    onRunRoutine: (ExerciseRoutine) -> Unit,
    onCreateRoutine: (
        name: String,
        exerciseType: ExerciseType,
        targetMinutes: Int,
        targetDistanceM: Double?,
        customName: String,
        hydrationPoints: List<HydrationPoint>
    ) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onRemoveRoutine: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var selectedType by remember { mutableStateOf(ExerciseType.YOGA) }
    var customName by remember { mutableStateOf("") }
    var minutesInput by remember { mutableStateOf("20") }
    var intensity by remember { mutableStateOf(Intensity.MODERATE) }

    val quickWorkouts = remember {
        listOf(
            WorkoutPreset("Surya Namaskar (15m)", ExerciseType.YOGA, 15, null, Intensity.MODERATE, Focus.FLEXIBILITY, "Surya Namaskar"),
            WorkoutPreset("Morning Walk (30m)", ExerciseType.WALKING, 30, 2400.0, Intensity.MODERATE, Focus.CARDIO, "Morning Walk"),
            WorkoutPreset("Pranayama (20m)", ExerciseType.YOGA, 20, null, Intensity.LOW, Focus.BREATHWORK, "Pranayama"),
            WorkoutPreset("Strength (25m)", ExerciseType.STRENGTH, 25, null, Intensity.HIGH, Focus.STRENGTH, "Strength Circuit"),
            WorkoutPreset("Cycling (30m)", ExerciseType.CYCLING, 30, 8000.0, Intensity.MODERATE, Focus.CARDIO, "Cycling")
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_nav_exercise,
                title = "Exercise & Routines",
                subtitle = "Indian yoga presets, active minutes & hydration checkpoints",
                accent = bento.fitnessAccent,
                container = bento.fitnessContainer,
                onContainer = bento.onFitnessContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.fitnessContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "${state.summary.totalMinutes} min active",
                        style = MaterialTheme.typography.displaySmall,
                        color = bento.onFitnessContainer
                    )
                    Text(
                        "${state.summary.exerciseCount} sessions today · ${state.routines.size} saved routines · 30 min target",
                        style = MaterialTheme.typography.bodyMedium,
                        color = bento.onFitnessContainer.copy(alpha = 0.85f)
                    )
                    LinearProgressIndicator(
                        progress = { (state.summary.totalMinutes / 30f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = bento.fitnessAccent,
                        trackColor = bento.onFitnessContainer.copy(alpha = 0.16f)
                    )
                }
            }

            Text("1-Tap Routine Presets", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickWorkouts.forEach { preset ->
                    FilledTonalButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLogExercise(
                                preset.type,
                                preset.minutes,
                                preset.distanceM,
                                preset.intensity,
                                preset.focus,
                                "",
                                preset.customName
                            )
                        },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(preset.label, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Custom Workout Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Custom Session Builder", style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExerciseType.entries.forEach { type ->
                            FilterChip(
                                selected = selectedType == type,
                                onClick = { selectedType = type },
                                label = { Text(type.label.substringBefore(" /")) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = customName,
                            onValueChange = { customName = it.take(40) },
                            label = { Text("Activity Name (optional)") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                        OutlinedTextField(
                            value = minutesInput,
                            onValueChange = { minutesInput = it.filter { c -> c.isDigit() }.take(3) },
                            label = { Text("Minutes") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Intensity.entries.forEach { level ->
                            FilterChip(
                                selected = intensity == level,
                                onClick = { intensity = level },
                                label = { Text("${level.label} Intensity") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    val mins = minutesInput.toIntOrNull() ?: 0
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (mins in 1..480) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLogExercise(
                                        selectedType,
                                        mins,
                                        null,
                                        intensity,
                                        null,
                                        "",
                                        customName.trim()
                                    )
                                }
                            },
                            enabled = mins in 1..480,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        ) {
                            Text("Log Session", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                if (mins in 1..480) {
                                    val routineName = customName.trim().ifBlank { selectedType.label }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onCreateRoutine(
                                        routineName,
                                        selectedType,
                                        mins,
                                        null,
                                        customName.trim(),
                                        listOf(HydrationPoint(type = HydrationType.AFTER, amountMl = 250))
                                    )
                                }
                            },
                            enabled = mins in 1..480,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Text("Save Routine")
                        }
                    }
                }
            }

            if (state.routines.isNotEmpty()) {
                Text("Saved Routines", style = MaterialTheme.typography.titleMedium)
                state.routines.forEach { routine ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(routine.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${routine.targetMinutes} min · ${routine.exerciseType.label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRunRoutine(routine)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Run")
                            }
                            IconButton(
                                onClick = { onRemoveRoutine(routine.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete routine")
                            }
                        }
                    }
                }
            }

            Text("Today's Exercise Sessions (${state.entries.size})", style = MaterialTheme.typography.titleMedium)
            if (state.entries.isEmpty()) {
                Text(
                    "No workouts logged today yet. Tap Surya Namaskar or log a custom session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.entries.forEach { entry ->
                    val title = entry.customName.ifBlank { entry.exerciseType.label }
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$title · ${entry.minutes} min", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    buildString {
                                        append(entry.time)
                                        entry.intensity?.let { append(" · ${it.label}") }
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveEntry(entry.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete exercise entry")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ===========================================================================
// 4. Sleep Detail Sheet
// ===========================================================================

@Composable
fun SleepDetailSheet(
    state: SleepUiState,
    onDismiss: () -> Unit,
    onLogPreset: (Double) -> Unit,
    onLogEntry: (bedtime: String, wakeTime: String, quality: Int, note: String) -> Unit,
    onRemoveEntry: (String) -> Unit,
    onUndoRemove: () -> Unit,
    onSetGoalHours: (Double) -> Unit,
    onSetRemindersEnabled: (Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var stepperHours by remember { mutableDoubleStateOf(7.5) }
    var bedtime by remember { mutableStateOf("23:00") }
    var wakeTime by remember { mutableStateOf("06:30") }
    var quality by remember { mutableIntStateOf(4) }
    var note by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_nav_sleep,
                title = "Sleep & Recovery",
                subtitle = "0.5 hr stepper, bedtime logs, quality rating & wind-down target",
                accent = bento.energyAccent,
                container = bento.energyContainer,
                onContainer = bento.onEnergyContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.energyContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "${SleepMath.formatHours(state.summary.roundedHalfHours)} / ${SleepMath.formatHours(state.goalHours)} hr",
                        style = MaterialTheme.typography.displaySmall,
                        color = bento.onEnergyContainer
                    )
                    Text(
                        "${state.summary.consistencyLabel} · 7-day avg ${SleepMath.formatHours(state.summary.multiDayAverageHalfHours)} hr",
                        style = MaterialTheme.typography.bodyMedium,
                        color = bento.onEnergyContainer.copy(alpha = 0.85f)
                    )
                    LinearProgressIndicator(
                        progress = { state.summary.progressRatio.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                        color = bento.energyAccent,
                        trackColor = bento.onEnergyContainer.copy(alpha = 0.16f)
                    )
                }
            }

            // 0.5 hr Stepper & Quick Presets
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("0.5 hr Quick Stepper", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { stepperHours = (stepperHours - 0.5).coerceAtLeast(4.0) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("-0.5 hr")
                        }
                        Text(
                            "${SleepMath.formatHours(stepperHours)} hr",
                            style = MaterialTheme.typography.headlineMedium,
                            color = bento.energyAccent
                        )
                        OutlinedButton(
                            onClick = { stepperHours = (stepperHours + 0.5).coerceAtMost(12.0) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("+0.5 hr")
                        }
                    }
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLogPreset(stepperHours)
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = bento.energyAccent,
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Log ${SleepMath.formatHours(stepperHours)} hr Sleep", fontWeight = FontWeight.SemiBold)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6.5, 7.0, 7.5, 8.0).forEach { hrs ->
                            FilledTonalButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onLogPreset(hrs)
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("${SleepMath.formatHours(hrs)} hr")
                            }
                        }
                    }
                }
            }

            // Custom Bedtime / Wake-up Logger
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Custom Bedtime & Wake-up", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = bedtime,
                            onValueChange = { bedtime = TimeUtil.sanitizeTime(it) },
                            label = { Text("Bedtime (HH:MM)") },
                            singleLine = true,
                            isError = bedtime.isNotEmpty() && !SleepMath.isValidTime(bedtime),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = wakeTime,
                            onValueChange = { wakeTime = TimeUtil.sanitizeTime(it) },
                            label = { Text("Wake (HH:MM)") },
                            singleLine = true,
                            isError = wakeTime.isNotEmpty() && !SleepMath.isValidTime(wakeTime),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    val previewMin = SleepMath.durationMinutes(bedtime, wakeTime)
                    if (previewMin > 0) {
                        Text(
                            "Computed duration: ${SleepMath.formatDuration(previewMin)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = bento.energyAccent
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Quality:", style = MaterialTheme.typography.labelLarge)
                        (1..5).forEach { q ->
                            FilterChip(
                                selected = quality == q,
                                onClick = { quality = q },
                                label = { Text("$q") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Star, contentDescription = null, modifier = Modifier.size(14.dp))
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(80) },
                        label = { Text("Recovery note (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (previewMin > 0) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLogEntry(bedtime, wakeTime, quality, note)
                                note = ""
                            }
                        },
                        enabled = previewMin > 0,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp)
                    ) {
                        Text("Save Sleep Entry", fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Goal & Wind-down reminder toggle
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Sleep Goal (${SleepMath.formatHours(state.goalHours)} hr)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Adjust daily recovery goal in 0.5 hr steps",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onSetGoalHours((state.goalHours - 0.5).coerceAtLeast(4.0)) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("-") }
                            OutlinedButton(
                                onClick = { onSetGoalHours((state.goalHours + 0.5).coerceAtMost(12.0)) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("+") }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Wind-Down Reminder", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Target bedtime: ${state.typicalBedtime ?: "23:00"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.remindersEnabled,
                            onCheckedChange = onSetRemindersEnabled
                        )
                    }
                }
            }

            if (state.lastDeleted != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sleep entry deleted", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onUndoRemove) { Text("Undo") }
                    }
                }
            }

            Text("Recent 7-Day Sleep Logs (${state.entries.size})", style = MaterialTheme.typography.titleMedium)
            if (state.entries.isEmpty()) {
                Text(
                    "No sleep sessions recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.entries.take(7).forEach { entry ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${entry.dateKey} · ${SleepMath.formatDuration(entry.durationMinutes)}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    "${entry.bedtime} -> ${entry.wakeTime} · Quality ${entry.qualityRating}/5",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveEntry(entry.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete sleep entry")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

// ===========================================================================
// 5. 7-Day Streak & Momentum Detail Sheet
// ===========================================================================

@Composable
fun StreakDetailSheet(
    sevenDayBalance: List<DayBalancePoint>,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bento = LocalBentoColors.current

    val activeDays = sevenDayBalance.count { it.activePillars > 0 }
    val avgCompletionPct = if (sevenDayBalance.isEmpty()) 0 else {
        val avg = sevenDayBalance.map {
            (it.waterRatio + it.stepsRatio + it.exerciseRatio + it.sleepRatio) / 4f
        }.average()
        (avg * 100).toInt().coerceIn(0, 100)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SheetHeaderRow(
                iconRes = R.drawable.ic_bento_streak,
                title = "7-Day Streak & Momentum",
                subtitle = "Weekly consistency across Water, Steps, Exercise, and Sleep",
                accent = bento.energyAccent,
                container = bento.energyContainer,
                onContainer = bento.onEnergyContainer
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = bento.energyContainer),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "$avgCompletionPct% Consistency",
                            style = MaterialTheme.typography.displaySmall,
                            color = bento.onEnergyContainer
                        )
                        Text(
                            "$activeDays / 7 active days with >=50% pillar momentum",
                            style = MaterialTheme.typography.bodyMedium,
                            color = bento.onEnergyContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            if (sevenDayBalance.isEmpty()) {
                Text(
                    "Log any tracker today to populate your 7-day momentum breakdown.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                sevenDayBalance.forEach { day ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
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
                                    "${day.dayLabel} · ${day.dateKey}",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Surface(
                                    color = if (day.activePillars >= 3) bento.fitnessContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                                    shape = RoundedCornerShape(50)
                                ) {
                                    Text(
                                        "${day.activePillars}/4 pillars",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (day.activePillars >= 3) bento.onFitnessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PillarMiniBar("Water", day.waterRatio, bento.fitnessAccent, Modifier.weight(1f))
                                PillarMiniBar("Steps", day.stepsRatio, bento.fitnessAccent, Modifier.weight(1f))
                                PillarMiniBar("Move", day.exerciseRatio, bento.medicineAccent, Modifier.weight(1f))
                                PillarMiniBar("Sleep", day.sleepRatio, bento.energyAccent, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PillarMiniBar(
    label: String,
    ratio: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (ratio >= 0.5f) color else MaterialTheme.colorScheme.outlineVariant)
            )
        }
        LinearProgressIndicator(
            progress = { ratio.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
        )
    }
}
