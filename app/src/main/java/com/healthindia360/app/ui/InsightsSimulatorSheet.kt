@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.healthindia360.app.ui

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.WellnessPillar
import com.healthindia360.app.python.DeterministicInsightsEngine
import com.healthindia360.app.ui.theme.LocalBentoColors
import java.util.Locale

@Composable
fun InsightsSimulatorSheet(
    state: InsightsUiState,
    onDismiss: () -> Unit,
    onForceRefresh: () -> Unit,
    onOpenPillarSheet: (WellnessPillar) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val bento = LocalBentoColors.current

    var simWaterMl by remember { mutableFloatStateOf(0f) }
    var simSteps by remember { mutableFloatStateOf(0f) }
    var simExerciseMin by remember { mutableFloatStateOf(0f) }
    var simSleepHours by remember { mutableFloatStateOf(0f) }

    val hasSimulation = simWaterMl > 0f || simSteps > 0f || simExerciseMin > 0f || simSleepHours > 0f

    val simSnapshot = remember(state.snapshot, simWaterMl, simSteps, simExerciseMin, simSleepHours) {
        val addedSleepMin = (simSleepHours * 60f).toInt()
        val totalSleepMin = state.snapshot.sleepMinutes + addedSleepMin
        state.snapshot.copy(
            waterTotalMl = state.snapshot.waterTotalMl + simWaterMl.toInt(),
            stepsTotal = state.snapshot.stepsTotal + simSteps.toInt(),
            exerciseMinutes = state.snapshot.exerciseMinutes + simExerciseMin.toInt(),
            sleepMinutes = totalSleepMin,
            sleepRoundedHalfHours = SleepMath.roundToHalfHour(totalSleepMin)
        )
    }

    val simReport = remember(simSnapshot, state.report, hasSimulation) {
        if (!hasSimulation) state.report else DeterministicInsightsEngine.compute(simSnapshot)
    }

    val animatedScore by animateIntAsState(
        targetValue = simReport.readinessScore,
        animationSpec = tween(durationMillis = 360),
        label = "sim_score"
    )
    val delta = simReport.readinessScore - state.report.readinessScore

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
                iconRes = R.drawable.ic_nav_insights,
                title = "360° AI Insights & Coach",
                subtitle = "100% On-device intelligence & live What-If simulator",
                accent = MaterialTheme.colorScheme.primary,
                container = MaterialTheme.colorScheme.primaryContainer,
                onContainer = MaterialTheme.colorScheme.onPrimaryContainer
            )

            // Live 360 Score & Delta Hero Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "$animatedScore / 100",
                                    style = MaterialTheme.typography.displayMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (hasSimulation && delta > 0) {
                                    Surface(
                                        color = bento.fitnessAccent,
                                        contentColor = Color.White,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            "+$delta pts",
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                "${simReport.statusLabel} · ${state.report.source.label}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onForceRefresh()
                            },
                            enabled = !state.isRefreshing,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("insights_refresh_button")
                        ) {
                            if (state.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Refresh AI")
                        }
                    }

                    Text(
                        simReport.headline,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SimulatedPillarBar("Water", simReport.pillarScores.water, bento.fitnessAccent, Modifier.weight(1f))
                        SimulatedPillarBar("Steps", simReport.pillarScores.steps, bento.fitnessAccent, Modifier.weight(1f))
                        SimulatedPillarBar("Exercise", simReport.pillarScores.exercise, bento.medicineAccent, Modifier.weight(1f))
                        SimulatedPillarBar("Sleep", simReport.pillarScores.sleep, bento.energyAccent, Modifier.weight(1f))
                    }
                }
            }

            // What-If Simulator Interactive Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                shape = RoundedCornerShape(22.dp),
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
                            Text("What-If Coach Simulator", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Test how extra habits boost today's 360° readiness score",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (hasSimulation) {
                            TextButton(onClick = {
                                simWaterMl = 0f
                                simSteps = 0f
                                simExerciseMin = 0f
                                simSleepHours = 0f
                            }) {
                                Text("Reset")
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = simWaterMl >= 500f,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                simWaterMl = if (simWaterMl >= 500f) 0f else 500f
                            },
                            label = { Text("+500 ml Water") },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("whatif_water_chip")
                        )
                        FilterChip(
                            selected = simSteps >= 2000f,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                simSteps = if (simSteps >= 2000f) 0f else 2000f
                            },
                            label = { Text("+2,000 Steps") },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("whatif_steps_chip")
                        )
                        FilterChip(
                            selected = simExerciseMin >= 20f,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                simExerciseMin = if (simExerciseMin >= 20f) 0f else 20f
                            },
                            label = { Text("+20 min Exercise") },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("whatif_exercise_chip")
                        )
                        FilterChip(
                            selected = simSleepHours >= 1f,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                simSleepHours = if (simSleepHours >= 1f) 0f else 1f
                            },
                            label = { Text("+1.0 hr Sleep") },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("whatif_sleep_chip")
                        )
                    }

                    WhatIfSliderRow(
                        label = "Extra Hydration",
                        valueText = "+${simWaterMl.toInt()} ml",
                        value = simWaterMl,
                        range = 0f..1500f,
                        steps = 5,
                        onValueChange = { simWaterMl = (it / 250f).toInt() * 250f }
                    )
                    WhatIfSliderRow(
                        label = "Extra Steps",
                        valueText = "+${simSteps.toInt()} steps",
                        value = simSteps,
                        range = 0f..6000f,
                        steps = 5,
                        onValueChange = { simSteps = (it / 1000f).toInt() * 1000f }
                    )
                    WhatIfSliderRow(
                        label = "Extra Exercise",
                        valueText = "+${simExerciseMin.toInt()} min",
                        value = simExerciseMin,
                        range = 0f..60f,
                        steps = 5,
                        onValueChange = { simExerciseMin = (it / 10f).toInt() * 10f }
                    )
                    WhatIfSliderRow(
                        label = "Extra Sleep Recovery",
                        valueText = String.format(Locale.US, "+%.1f hr", simSleepHours),
                        value = simSleepHours,
                        range = 0f..3f,
                        steps = 5,
                        onValueChange = { simSleepHours = kotlin.math.round(it * 2f) / 2f }
                    )
                }
            }

            // Prioritized Recommendations
            Text("Prioritized Action Plan", style = MaterialTheme.typography.titleMedium)
            simReport.recommendations.forEach { rec ->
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
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = RoundedCornerShape(50)
                            ) {
                                Text(
                                    "#${rec.priority} · ${rec.pillar.label}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            FilledTonalButton(
                                onClick = { onOpenPillarSheet(rec.pillar) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(rec.actionLabel, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Text(rec.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            rec.guidance,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SimulatedPillarBar(
    label: String,
    score: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text("$score%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        LinearProgressIndicator(
            progress = { (score / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50)),
            color = accent,
            trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
        )
    }
}

@Composable
private fun WhatIfSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(
                valueText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}
