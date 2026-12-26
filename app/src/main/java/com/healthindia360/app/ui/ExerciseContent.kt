package com.healthindia360.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.data.ExerciseType
import com.healthindia360.app.data.Focus
import com.healthindia360.app.data.HydrationPoint
import com.healthindia360.app.data.HydrationType
import com.healthindia360.app.data.Intensity
import com.healthindia360.app.ui.components.ExerciseTypeSelector
import com.healthindia360.app.ui.components.ExerciseRow
import com.healthindia360.app.ui.components.ExerciseEmptyState
import com.healthindia360.app.ui.components.FocusSelector
import com.healthindia360.app.ui.components.HeroExerciseCard
import com.healthindia360.app.ui.components.IntensitySelector
import com.healthindia360.app.ui.components.RoutineCard
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding

/**
 * Exercise Tracker screen (Material 3 Expressive):
 * - Hero: Today's Exercise Time (X minutes)
 * - Log a session: type selector + DYNAMIC per-type fields + Save
 * - Routines: create/save routine with hydration timing + run
 * - Session log: today's exercises
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseContent(
    vm: ExerciseViewModel,
    bottomContentPadding: Dp = 0.dp
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime)
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // ---- Hero ----
        HeroExerciseCard(
            totalMinutes = state.summary.totalMinutes,
            exerciseCount = state.summary.exerciseCount,
            totalDistanceM = state.summary.totalDistanceM,
            hydrationCount = state.summary.hydrationCount
        )

        // Reset control
        AssistChip(
            onClick = { vm.resetToday() },
            label = { Text("Reset today's exercise") },
            modifier = Modifier.height(48.dp)
        )

        // ---- Log a session ----
        LogExerciseSection(vm)

        // ---- Routines ----
        RoutinesSection(vm)

        // ---- Session log ----
        if (state.entries.isEmpty()) {
            ExerciseEmptyState()
        } else {
            Text(
                "Today's Sessions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
            state.entries.forEach { entry ->
                ExerciseRow(
                    entry = entry,
                    onDelete = { vm.removeEntry(entry.id) }
                )
            }
        }

        Spacer(Modifier.height(maxOf(24.dp, bottomContentPadding + 16.dp)))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = 6.dp)
    )
}

/** Log a session with dynamic fields per exercise type. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogExerciseSection(vm: ExerciseViewModel) {
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    var type by remember { mutableStateOf(ExerciseType.RUNNING) }
    var minutes by remember { mutableStateOf("20") }
    var distanceKm by remember { mutableStateOf("") }
    var intensity by remember { mutableStateOf<Intensity?>(Intensity.MODERATE) }
    var focus by remember { mutableStateOf<Focus?>(null) }
    var notes by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    fun save() {
        val mins = minutes.toIntOrNull()
        if (mins == null || mins <= 0) return
        HealthHaptics.confirm(view, hapticsEnabled)
        val distM = distanceKm.trim().toDoubleOrNull()?.times(1000.0)
        vm.logExercise(
            exerciseType = type,
            minutes = mins,
            distanceM = distM,
            intensity = intensity,
            focus = focus,
            notes = notes.trim(),
            customName = customName.trim()
        )
        minutes = "20"
        distanceKm = ""
        notes = ""
        customName = ""
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionTitle("Log a Session")
            ExerciseTypeSelector(current = type, onSelected = { type = it })

            TextField(
                value = minutes,
                onValueChange = { minutes = it.filter { c -> c.isDigit() }.take(3) },
                label = { Text("Minutes") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType =
                    androidx.compose.ui.text.input.KeyboardType.Number)
            )

            // Dynamic field: distance applies to Running / Cycling / Walking / Custom
            if (type != ExerciseType.STRENGTH && type != ExerciseType.YOGA) {
                TextField(
                    value = distanceKm,
                    onValueChange = { distanceKm = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Distance (km, optional)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Dynamic field: intensity for Running / Cycling / Strength
            if (type == ExerciseType.RUNNING || type == ExerciseType.CYCLING ||
                type == ExerciseType.STRENGTH || type == ExerciseType.CUSTOM
            ) {
                Text(
                    "Intensity",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                IntensitySelector(current = intensity, onSelected = { intensity = it })
            }

            // Dynamic field: session focus for Yoga/Stretching (and Custom)
            if (type == ExerciseType.YOGA || type == ExerciseType.CUSTOM) {
                Text(
                    "Session Focus",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FocusSelector(current = focus, onSelected = { focus = it })
            }

            // Custom free-text name
            if (type == ExerciseType.CUSTOM) {
                TextField(
                    value = customName,
                    onValueChange = { customName = it.take(60) },
                    label = { Text("Custom Activity Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            TextField(
                value = notes,
                onValueChange = { notes = it.take(200) },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            Button(
                onClick = { save() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(24.dp)
            ) {
                Text("Save Exercise", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Create and run routines with hydration timing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutinesSection(vm: ExerciseViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()

    var showBuilder by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    SectionTitle("Saved Routines")
                    Text(
                        "${state.routines.size} routines with hydration timing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = { showBuilder = true },
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Create Routine", fontWeight = FontWeight.SemiBold)
                }
            }

            if (state.routines.isEmpty()) {
                Text(
                    "No routines yet. Create a routine with a target exercise, duration and hydration points.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.routines.forEach { routine ->
                    RoutineCard(
                        routine = routine,
                        onRun = { vm.runRoutine(routine) },
                        onDelete = { vm.removeRoutine(routine.id) }
                    )
                }
            }
        }
    }

    if (showBuilder) {
        RoutineBuilderSheet(
            onDismiss = { showBuilder = false },
            onSave = { name, exerciseType, targetMinutes, targetDistanceM, customName, hydrationPoints ->
                vm.createRoutine(name, exerciseType, targetMinutes, targetDistanceM, customName, hydrationPoints)
                showBuilder = false
            }
        )
    }
}

/** Modal routine builder: target type, duration/distance, hydration schedule. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineBuilderSheet(
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        exerciseType: ExerciseType,
        targetMinutes: Int,
        targetDistanceM: Double?,
        customName: String,
        hydrationPoints: List<HydrationPoint>
    ) -> Unit
) {
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    var name by remember { mutableStateOf("Morning Run") }
    var type by remember { mutableStateOf(ExerciseType.RUNNING) }
    var targetMinutes by remember { mutableStateOf("30") }
    var targetDistanceKm by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }

    // Hydration points (simple list editor)
    val hydration = remember {
        mutableStateListOf(HydrationPoint(HydrationType.BEFORE, null, null, 250))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .downSingleSheetPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Create Routine",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            TextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Routine name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            ExerciseTypeSelector(current = type, onSelected = { type = it })

            TextField(
                value = targetMinutes,
                onValueChange = { targetMinutes = it.filter { c -> c.isDigit() }.take(3) },
                label = { Text("Target minutes") },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )

            if (type != ExerciseType.STRENGTH && type != ExerciseType.YOGA) {
                TextField(
                    value = targetDistanceKm,
                    onValueChange = { targetDistanceKm = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Target distance (km, optional)") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (type == ExerciseType.CUSTOM) {
                TextField(
                    value = customName,
                    onValueChange = { customName = it.take(60) },
                    label = { Text("Custom activity name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SectionTitle("Water Schedule")
            hydration.forEachIndexed { index, point ->
                HydrationPointEditor(
                    point = point,
                    onChange = { hydration[index] = it },
                    onRemove = { if (hydration.size > 1) hydration.removeAt(index) }
                )
            }
            Button(
                onClick = {
                    hydration.add(HydrationPoint(HydrationType.INTERVAL, 15, null, 200))
                },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text("+ Add hydration point", fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = {
                    val mins = targetMinutes.toIntOrNull()
                    if (mins == null || mins <= 0 || name.isBlank()) return@Button
                    HealthHaptics.confirm(view, hapticsEnabled)
                    val distM = targetDistanceKm.trim().toDoubleOrNull()?.times(1000.0)
                    onSave(name.trim(), type, mins, distM, customName.trim(), hydration.toList())
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(24.dp)
            ) {
                Text("Save Routine", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Editor row for a single hydration point. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HydrationPointEditor(
    point: HydrationPoint,
    onChange: (HydrationPoint) -> Unit,
    onRemove: () -> Unit
) {
    var everyText by remember(point.type) { mutableStateOf((point.everyMinutes ?: 15).toString()) }
    var offsetText by remember(point.type) { mutableStateOf(point.offsetMinutes?.toString().orEmpty()) }
    var amountText by remember { mutableStateOf(point.amountMl.toString()) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = point.type == HydrationType.BEFORE,
                        onClick = { onChange(point.copy(type = HydrationType.BEFORE)) },
                        label = { Text("Before") },
                        modifier = Modifier.height(48.dp)
                    )
                    FilterChip(
                        selected = point.type == HydrationType.INTERVAL,
                        onClick = {
                            onChange(
                                point.copy(
                                    type = HydrationType.INTERVAL,
                                    everyMinutes = point.everyMinutes ?: 15
                                )
                            )
                        },
                        label = { Text("Every min") },
                        modifier = Modifier.height(48.dp)
                    )
                    FilterChip(
                        selected = point.type == HydrationType.AFTER,
                        onClick = { onChange(point.copy(type = HydrationType.AFTER)) },
                        label = { Text("After") },
                        modifier = Modifier.height(48.dp)
                    )
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
                    Text("×", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.error)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (point.type == HydrationType.INTERVAL) {
                    TextField(
                        value = everyText,
                        onValueChange = { raw ->
                            val digits = raw.filter { c -> c.isDigit() }.take(3)
                            everyText = digits
                            digits.toIntOrNull()?.takeIf { it > 0 }?.let { mins ->
                                onChange(point.copy(everyMinutes = mins))
                            }
                        },
                        label = { Text("Every (min)") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    TextField(
                        value = offsetText,
                        onValueChange = { raw ->
                            val digits = raw.filter { c -> c.isDigit() }.take(3)
                            offsetText = digits
                            onChange(point.copy(offsetMinutes = digits.toIntOrNull()))
                        },
                        label = { Text("Offset (min, optional)") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                TextField(
                    value = amountText,
                    onValueChange = { raw ->
                        val digits = raw.filter { c -> c.isDigit() }.take(4)
                        amountText = digits
                        digits.toIntOrNull()?.takeIf { it in 1..2000 }?.let { ml ->
                            onChange(point.copy(amountMl = ml))
                        }
                    },
                    label = { Text("ml") },
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
