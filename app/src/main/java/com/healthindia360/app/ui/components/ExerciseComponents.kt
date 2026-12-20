package com.healthindia360.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.healthindia360.app.data.ExerciseEntry
import com.healthindia360.app.data.ExerciseRoutine
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt

/** Hero card: Today's Exercise Time + distance, count, and hydration checkpoints. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeroExerciseCard(
    totalMinutes: Int,
    exerciseCount: Int,
    totalDistanceM: Double,
    hydrationCount: Int,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = androidx.compose.animation.core.spring(stiffness = 300f, dampingRatio = 0.7f)
    )

    val gradient = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.primaryContainer
        )
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = HeroShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .scale(pressScale.value)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient, HeroShape)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = HeroShape
                )
                .clickable(
                    interactionSource = interaction,
                    indication = androidx.compose.foundation.LocalIndication.current
                ) {}
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 28.dp, end = 24.dp, top = 22.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(
                        androidx.compose.ui.res.painterResource(com.healthindia360.app.R.drawable.ic_nav_exercise),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Today's Exercise",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "Exercise Time: $totalMinutes",
                            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "min",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        "$exerciseCount sessions · ${formatDistance(totalDistanceM)} · $hydrationCount hydration checkpoints",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(
                        Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Distance covered: ${formatDistance(totalDistanceM)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

/** Exercise type selector chips. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseTypeSelector(
    current: com.healthindia360.app.data.ExerciseType,
    onSelected: (com.healthindia360.app.data.ExerciseType) -> Unit
) {
    val types = com.healthindia360.app.data.ExerciseType.entries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        types.forEach { t ->
            FilterChip(
                selected = current == t,
                onClick = { onSelected(t) },
                label = { Text(t.label) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** Intensity selector chips. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IntensitySelector(
    current: com.healthindia360.app.data.Intensity?,
    onSelected: (com.healthindia360.app.data.Intensity?) -> Unit
) {
    val options = listOf(
        null to "None",
        com.healthindia360.app.data.Intensity.LOW to "Low",
        com.healthindia360.app.data.Intensity.MODERATE to "Moderate",
        com.healthindia360.app.data.Intensity.HIGH to "High"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = current == value,
                onClick = { onSelected(value) },
                label = { Text(label) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** Focus selector chips (used by Yoga / Stretching and others). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusSelector(
    current: com.healthindia360.app.data.Focus?,
    onSelected: (com.healthindia360.app.data.Focus?) -> Unit
) {
    val options = listOf(
        null to "None",
        com.healthindia360.app.data.Focus.MOBILITY to "Mobility",
        com.healthindia360.app.data.Focus.BREATHWORK to "Breathwork",
        com.healthindia360.app.data.Focus.RECOVERY to "Recovery",
        com.healthindia360.app.data.Focus.STRENGTH to "Strength",
        com.healthindia360.app.data.Focus.CARDIO to "Cardio",
        com.healthindia360.app.data.Focus.FLEXIBILITY to "Flexibility"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = current == value,
                onClick = { onSelected(value) },
                label = { Text(label) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** A single exercise session log card with delete. */
@Composable
fun ExerciseRow(
    entry: ExerciseEntry,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayName = if (entry.exerciseType == com.healthindia360.app.data.ExerciseType.CUSTOM && entry.customName.isNotBlank())
        entry.customName else entry.exerciseType.label
    val details = buildString {
        append("${entry.minutes} min")
        if (entry.distanceM != null && entry.distanceM > 0) append(" · ${formatDistance(entry.distanceM)}")
        if (entry.intensity != null) append(" · ${entry.intensity.label}")
        if (entry.focus != null) append(" · ${entry.focus.label}")
        if (entry.routineId != null) append(" · routine")
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = HeroShapeAlt,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (entry.notes.isNotBlank()) {
                    Text(
                        entry.notes,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

/** A saved routine card with run + delete. */
@Composable
fun RoutineCard(
    routine: ExerciseRoutine,
    onRun: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = HeroShapeAlt,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(routine.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${routine.exerciseType.label} · ${routine.targetMinutes} min" +
                            if (routine.targetDistanceM != null && routine.targetDistanceM > 0)
                                " · ${formatDistance(routine.targetDistanceM)}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete routine",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            if (routine.hydrationPoints.isNotEmpty()) {
                Text(
                    "Hydration: " + routine.hydrationPoints.joinToString(", ") { p ->
                        val whenPart = when (p.type) {
                            com.healthindia360.app.data.HydrationType.BEFORE -> "before"
                            com.healthindia360.app.data.HydrationType.INTERVAL ->
                                "every ${p.everyMinutes ?: 0} min"
                            com.healthindia360.app.data.HydrationType.AFTER -> "after"
                        }
                        "$whenPart · ${p.amountMl}ml"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onRun,
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text("Run routine")
            }
        }
    }
}

/** Empty state for a day with no exercise logged. */
@Composable
fun ExerciseEmptyState(modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.ui.res.painterResource(com.healthindia360.app.R.drawable.ic_nav_exercise),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                "No exercise logged yet today",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Log a session or create a routine with hydration timing to start tracking.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatDistance(meters: Double): String {
    if (meters <= 0) return "0 m"
    if (meters < 1000) return "${meters.toInt()} m"
    return "%.2f km".format(meters / 1000.0)
}
