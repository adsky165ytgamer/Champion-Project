package com.healthindia360.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.supercore.BrokerUiState
import com.healthindia360.app.supercore.PhysicalActivityType
import com.healthindia360.app.supercore.SuperCoreBrokerClient
import com.healthindia360.app.supercore.SuperCoreErrorAction
import com.healthindia360.app.ui.components.AmountPresets
import com.healthindia360.app.ui.components.EmptyState
import com.healthindia360.app.ui.components.EntryRow
import com.healthindia360.app.ui.components.HeroIntakeCard
import com.healthindia360.app.ui.components.HeroStepCard
import com.healthindia360.app.ui.components.StepEmptyState
import com.healthindia360.app.ui.components.StepPresets
import com.healthindia360.app.ui.components.StepRow
import com.healthindia360.app.ui.components.StridePresetSelector
import com.healthindia360.app.ui.components.WalkTypeSelector
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.LocalHapticsEnabled

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaterScreenContent(
    viewModel: WaterTrackerViewModel,
    state: UiState,
    bottomContentPadding: Dp = 0.dp
) {
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    var showLogDialog by remember { mutableStateOf(false) }
    var logTime by remember { mutableStateOf(state.nowTime) }
    var logAmount by remember { mutableStateOf(250) }
    var logAmountText by remember { mutableStateOf("250") }

    var showScheduleDialog by remember { mutableStateOf(false) }
    var schStart by remember { mutableStateOf("08:00") }
    var schEnd by remember { mutableStateOf("20:00") }
    var schInterval by remember { mutableStateOf("2") }
    var schAmount by remember { mutableStateOf(250) }

    var showGoalDialog by remember { mutableStateOf(false) }
    var goalInput by remember { mutableStateOf(state.goalMl.toString()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroIntakeCard(
            totalMl = state.summary.totalMl,
            goalMl = state.goalMl,
            glasses = state.summary.glasses,
            progress = state.summary.progressPercent,
            goalReached = state.summary.isGoalReached
        )

        // Instant 1-tap hydration increments for live demo & daily ease
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(150, 250, 500).forEach { ml ->
                FilledTonalButton(
                    onClick = {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        viewModel.addOneOff(TimeUtil.nowTime(), ml)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("water_quick_$ml"),
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text("+$ml ml", maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    logTime = TimeUtil.nowTime()
                    logAmount = 250
                    logAmountText = "250"
                    showLogDialog = true
                },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Log Water", fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = { showScheduleDialog = true },
                modifier = Modifier.weight(1f).height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text("Hourly Schedule", fontWeight = FontWeight.SemiBold)
            }
            AssistChip(
                onClick = { showGoalDialog = true; goalInput = state.goalMl.toString() },
                label = { Text("Goal ${state.goalMl}ml") },
                modifier = Modifier.height(56.dp)
            )
        }

        Text(
            "Today's Log",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )

        val todays = state.entries
        if (todays.isEmpty()) {
            EmptyState()
        } else {
            todays.forEach { entry ->
                EntryRow(
                    entry = entry,
                    onToggle = { viewModel.toggleDrunk(entry.id) },
                    onDelete = { viewModel.removeEntry(entry.id) }
                )
            }
        }
        Spacer(Modifier.height(maxOf(24.dp, bottomContentPadding + 16.dp)))
    }

    if (showLogDialog) {
        val parsedAmount = logAmountText.toIntOrNull()
        val isAmountValid = parsedAmount != null && parsedAmount in 1..5000
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("Log Water") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = logTime,
                        onValueChange = { logTime = TimeUtil.sanitizeTime(it) },
                        label = { Text("Time (HH:MM)") },
                        singleLine = true,
                        isError = logTime.isNotEmpty() && !TimeUtil.isValidTime(logTime),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AmountPresets(
                        selected = logAmount,
                        onSelected = {
                            logAmount = it
                            logAmountText = it.toString()
                        }
                    )
                    TextField(
                        value = logAmountText,
                        onValueChange = { raw ->
                            val digits = raw.filter { c -> c.isDigit() }.take(4)
                            logAmountText = digits
                            digits.toIntOrNull()?.takeIf { v -> v in 1..5000 }?.let { logAmount = it }
                        },
                        label = { Text("Amount (ml) — custom") },
                        singleLine = true,
                        isError = logAmountText.isNotEmpty() && !isAmountValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        parsedAmount?.takeIf { it in 1..5000 }?.let { amount ->
                            HealthHaptics.confirm(view, hapticsEnabled)
                            viewModel.addOneOff(logTime, amount)
                            showLogDialog = false
                        }
                    },
                    enabled = TimeUtil.isValidTime(logTime) && isAmountValid
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showLogDialog = false }) { Text("Cancel") } }
        )
    }

    if (showScheduleDialog) {
        AlertDialog(
            onDismissRequest = { showScheduleDialog = false },
            title = { Text("Repeat Hourly Schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextField(
                        value = schStart,
                        onValueChange = { schStart = TimeUtil.sanitizeTime(it) },
                        label = { Text("Start (HH:MM)") },
                        singleLine = true,
                        isError = schStart.isNotEmpty() && !TimeUtil.isValidTime(schStart),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = schEnd,
                        onValueChange = { schEnd = TimeUtil.sanitizeTime(it) },
                        label = { Text("End (HH:MM)") },
                        singleLine = true,
                        isError = schEnd.isNotEmpty() && !TimeUtil.isValidTime(schEnd),
                        supportingText = {
                            if (TimeUtil.isValidTime(schStart) && TimeUtil.isValidTime(schEnd) && schEnd < schStart) {
                                Text("End must be after start")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextField(
                        value = schInterval,
                        onValueChange = { schInterval = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("Every N hours") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    AmountPresets(selected = schAmount, onSelected = { schAmount = it })
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        schInterval.toIntOrNull()?.let { n ->
                            if (n in 1..12) {
                                viewModel.addHourlySchedule(schStart, schEnd, n, schAmount)
                                showScheduleDialog = false
                            }
                        }
                    },
                    enabled = TimeUtil.isValidTime(schStart) &&
                        TimeUtil.isValidTime(schEnd) &&
                        schEnd >= schStart &&
                        (schInterval.toIntOrNull() in 1..12)
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showScheduleDialog = false }) { Text("Cancel") } }
        )
    }

    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Goal") },
            text = {
                TextField(
                    value = goalInput,
                    onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Goal (ml)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        goalInput.toIntOrNull()?.let { viewModel.setGoal(it) }
                        showGoalDialog = false
                    },
                    enabled = (goalInput.toIntOrNull() ?: 0) > 0
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepsScreenContent(
    viewModel: StepsViewModel,
    state: StepsUiState,
    bottomContentPadding: Dp = 0.dp
) {
    val context = LocalContext.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var stepInput by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf<Int?>(null) }
    var walkType by remember { mutableStateOf(WalkType.CASUAL) }

    var showGoalDialog by remember { mutableStateOf(false) }
    var goalInput by remember { mutableStateOf(state.goal.toString()) }
    var showStrideDialog by remember { mutableStateOf(false) }
    var customStride by remember { mutableStateOf(state.stride.strideMeters.toString()) }

    LaunchedEffect(Unit) {
        viewModel.refreshDeviceActivity()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        HeroStepCard(
            totalSteps = state.summary.totalSteps,
            distanceKm = state.summary.distanceKm,
            distanceM = state.summary.distanceM,
            goal = state.goal,
            progress = state.summary.progressPercent,
            estimatedCalories = state.summary.estimatedCalories,
            estimatedMinutes = state.summary.estimatedMinutes,
            goalReached = state.summary.isGoalReached
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Log Steps",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                TextField(
                    value = stepInput,
                    onValueChange = {
                        stepInput = it.filter { c -> c.isDigit() }.take(6)
                        selectedPreset = null
                    },
                    label = { Text("Enter Your Steps") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                )
                StepPresets(
                    selected = selectedPreset,
                    onSelected = { s -> selectedPreset = s; stepInput = s.toString() }
                )
                Text("Walk type", style = MaterialTheme.typography.labelLarge)
                WalkTypeSelector(current = walkType, onSelected = { walkType = it })

                val stepsToSave = stepInput.toIntOrNull() ?: selectedPreset ?: 0
                Button(
                    onClick = {
                        if (stepsToSave > 0) {
                            HealthHaptics.confirm(view, hapticsEnabled)
                            viewModel.addSteps(stepsToSave, walkType)
                            stepInput = ""
                            selectedPreset = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    enabled = stepsToSave > 0
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Steps", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Text("Settings", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Stride length", style = MaterialTheme.typography.labelLarge)
                StridePresetSelector(
                    current = StridePreset.fromKey(state.stride.preset),
                    onSelected = { p ->
                        viewModel.setStride(p.meters)
                        if (p == StridePreset.CUSTOM) showStrideDialog = true
                    }
                )
                AssistChip(
                    onClick = { showStrideDialog = true; customStride = state.stride.strideMeters.toString() },
                    label = { Text("Stride ${state.stride.strideMeters} m") },
                    modifier = Modifier.height(48.dp)
                )
                AssistChip(
                    onClick = { showGoalDialog = true; goalInput = state.goal.toString() },
                    label = { Text("Goal ${state.goal} steps") },
                    modifier = Modifier.height(48.dp)
                )
                AssistChip(
                    onClick = { viewModel.resetToday() },
                    label = { Text("Reset today's steps") },
                    modifier = Modifier.height(48.dp)
                )

                when (val activityState = state.deviceActivityState) {
                    is BrokerUiState.Loading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("steps_activity_loading"),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                "Checking device activity via SuperCore...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is BrokerUiState.Success -> {
                        val overview = activityState.data
                        val status = overview.status
                        val snapshot = overview.snapshot
                        val activityLabel = when (snapshot?.activityType) {
                            PhysicalActivityType.WALKING -> "Walking"
                            PhysicalActivityType.STILL -> "Still"
                            else -> "Unknown"
                        }
                        val stepText = if (snapshot?.stepCountAvailable == true) {
                            "${snapshot.stepCount} sensor steps reported"
                        } else {
                            "Step counter unavailable"
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("steps_activity_success_card"),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Device Activity (SuperCore)",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        "State: $activityLabel · $stepText",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        if (status.sensorAvailable) {
                                            if (status.active) "Sensor active via SuperCore"
                                            else "Sensor available · waiting for motion"
                                        } else {
                                            "Hardware activity sensor unavailable"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshDeviceActivity() },
                                    enabled = !state.isRefreshingDeviceActivity,
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("steps_refresh_activity_button")
                                ) {
                                    Text("Refresh")
                                }
                            }
                            if (snapshot != null && snapshot.stepCountAvailable && snapshot.stepCount > 0L) {
                                FilledTonalButton(
                                    onClick = {
                                        HealthHaptics.confirm(view, hapticsEnabled)
                                        viewModel.addSensorSteps(snapshot.stepCount.toInt())
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("steps_sync_snapshot_button")
                                ) {
                                    Text("Log ${snapshot.stepCount} SuperCore Steps")
                                }
                            }
                        }
                    }

                    is BrokerUiState.Error -> {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("steps_activity_error_card"),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Device Activity (SuperCore)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    activityState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.refreshDeviceActivity() },
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("steps_refresh_activity_button")
                                    ) {
                                        Text("Retry")
                                    }
                                    if (activityState.action == SuperCoreErrorAction.OPEN_SUPERCORE_SETTINGS ||
                                        activityState.action == SuperCoreErrorAction.OPEN_SUPERCORE_PERMISSIONS
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                SuperCoreBrokerClient.openSuperCoreManageIntent(context)
                                            },
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("steps_open_supercore_button")
                                        ) {
                                            Text("Open SuperCore")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Text("Today's Steps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val todays = state.entries
        if (todays.isEmpty()) {
            StepEmptyState()
        } else {
            todays.forEach { entry ->
                StepRow(entry = entry, onDelete = { viewModel.removeEntry(entry.id) })
            }
        }
        Spacer(Modifier.height(maxOf(24.dp, bottomContentPadding + 16.dp)))
    }

    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Step Goal") },
            text = {
                TextField(
                    value = goalInput,
                    onValueChange = { goalInput = it.filter { c -> c.isDigit() }.take(5) },
                    label = { Text("Goal (steps)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        goalInput.toIntOrNull()?.let { if (it in 100..100000) viewModel.setGoal(it) }
                        showGoalDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showGoalDialog = false }) { Text("Cancel") } }
        )
    }

    if (showStrideDialog) {
        AlertDialog(
            onDismissRequest = { showStrideDialog = false },
            title = { Text("Custom Stride") },
            text = {
                TextField(
                    value = customStride,
                    onValueChange = { customStride = it.filter { c -> c.isDigit() || c == '.' }.take(4) },
                    label = { Text("Stride (m)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        customStride.toDoubleOrNull()?.let { m ->
                            if (m in 0.30..1.50) {
                                viewModel.setStride(m)
                                showStrideDialog = false
                            }
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showStrideDialog = false }) { Text("Cancel") } }
        )
    }
}
