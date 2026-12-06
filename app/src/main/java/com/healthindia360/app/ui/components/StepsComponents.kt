package com.healthindia360.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StridePreset
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt

/** Hero card: today's steps, distance, goal progress, and (labelled) estimates. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HeroStepCard(
    totalSteps: Int,
    distanceKm: Double,
    distanceM: Int,
    goal: Int,
    progress: Float,
    estimatedCalories: Double,
    estimatedMinutes: Int,
    goalReached: Boolean,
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
            .height(230.dp)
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
                    Icon(
                        Icons.Filled.DateRange,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Today's Steps",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Column {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            "$totalSteps",
                            style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "steps",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        "$distanceKm km  ·  $distanceM m",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }

                Column {
                    LinearProgressIndicator(
                        progress = { (progress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.2f)),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        trackColor = Color.Transparent
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Goal $goal · $progress%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "≈ ${estimatedCalories.toInt()} kcal est.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "≈ $estimatedMinutes min est.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            if (goalReached) {
                                Spacer(Modifier.width(8.dp))
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = "Goal reached",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quick-add step presets: +500, +1000, +2500. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StepPresets(
    selected: Int?,
    onSelected: (Int) -> Unit
) {
    val presets = listOf(500, 1000, 2500)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.forEach { s ->
            FilterChip(
                selected = selected == s,
                onClick = { onSelected(s) },
                label = { Text("+$s") },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** Stride-length preset selector (Short / Average / Long / Custom). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StridePresetSelector(
    current: StridePreset,
    onSelected: (StridePreset) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StridePreset.entries.forEach { p ->
            FilterChip(
                selected = current == p,
                onClick = { onSelected(p) },
                label = { Text(p.label) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** Walk type / pace selector. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalkTypeSelector(
    current: WalkType,
    onSelected: (WalkType) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WalkType.entries.forEach { w ->
            FilterChip(
                selected = current == w,
                onClick = { onSelected(w) },
                label = { Text(w.label) },
                modifier = Modifier.height(48.dp)
            )
        }
    }
}

/** A single step log card with delete. */
@Composable
fun StepRow(
    entry: StepEntry,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = if (entry.type == StepEntry.EntryType.SENSOR) "Sensor (unverified)" else "Manual"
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
                Text(
                    "${entry.steps} steps",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "${entry.walkType.label} · $source · ${entry.time}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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

/** Empty state for a day with no steps logged. */
@Composable
fun StepEmptyState(modifier: Modifier = Modifier) {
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
                androidx.compose.ui.res.painterResource(com.healthindia360.app.R.drawable.ic_nav_steps),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                "No steps logged yet today",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Tap a preset or enter steps manually, then hit Save Steps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
