package com.healthindia360.app.ui.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.ReadinessPipeline
import com.healthindia360.app.data.ReadinessResult
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import com.projectdown.stack.ui.downIdleCardColor
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadinessSnapshotTableSheet(
    readinessResult: ReadinessResult,
    snapshot: DailyWellnessSnapshot,
    medicineState: MedicineUiState,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val intFormat = NumberFormat.getIntegerInstance(Locale.getDefault())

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
                .testTag("insights_readiness_table_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.insights_activity_table_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Text(
                        text = "${readinessResult.statusLabel} · ${readinessResult.loggedDayCount}/${readinessResult.windowDays} active days",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.primaryContainer
                ) {
                    Text(
                        text = ReadinessFormatter.formatScoreOutOf100(readinessResult.score),
                        style = TabularMonoStyle,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("insights_table_total_score")
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceContainerHigh)
                        .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                ) {
                    Text("Pillar", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.32f))
                    Text("Today / Goal", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.46f))
                    Text("7d Avg", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.22f))
                }
                val rows = listOf(
                    Triple(
                        "Hydration",
                        "${String.format(Locale.getDefault(), "%.2f", snapshot.waterTotalMl / 1000.0)} / ${String.format(Locale.getDefault(), "%.1f", snapshot.waterGoalMl / 1000.0)} L",
                        ReadinessFormatter.formatPercent(readinessResult.pillarScores.water)
                    ),
                    Triple(
                        "Steps",
                        "${intFormat.format(snapshot.stepsTotal)} / ${intFormat.format(snapshot.stepsGoal)}",
                        ReadinessFormatter.formatPercent(readinessResult.pillarScores.steps)
                    ),
                    Triple(
                        "Exercise",
                        "${intFormat.format(snapshot.exerciseMinutes)} / ${intFormat.format(snapshot.exerciseGoalMinutes)} min",
                        ReadinessFormatter.formatPercent(readinessResult.pillarScores.exercise)
                    ),
                    Triple(
                        "Sleep",
                        "${SleepMath.formatHours(snapshot.sleepRoundedHalfHours)} / ${SleepMath.formatHours(snapshot.sleepGoalHours)} hr",
                        ReadinessFormatter.formatPercent(readinessResult.pillarScores.sleep)
                    ),
                    Triple(
                        "Doses",
                        "${medicineState.takenTodayCount} / ${medicineState.activeReminderCount} active",
                        if (medicineState.activeReminderCount > 0) {
                            ReadinessFormatter.formatPercent(
                                ((medicineState.takenTodayCount * 100.0) / medicineState.activeReminderCount).toInt().coerceIn(0, 100)
                            )
                        } else "—"
                    )
                )
                rows.forEach { (pillar, todayGoal, avgPct) ->
                    HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pillar,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier.weight(0.32f)
                        )
                        Text(
                            text = todayGoal,
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.weight(0.46f)
                        )
                        Text(
                            text = avgPct,
                            style = TabularMonoStyle,
                            fontWeight = FontWeight.SemiBold,
                            color = semantics.positive,
                            modifier = Modifier.weight(0.22f)
                        )
                    }
                }
            }

            if (readinessResult.days.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceContainerHigh)
                            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                    ) {
                        Text("Day", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.24f))
                        Text("W", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.14f))
                        Text("St", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.14f))
                        Text("Ex", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.14f))
                        Text("Sl", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.14f))
                        Text("Score", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(0.20f))
                    }
                    readinessResult.days.forEach { day ->
                        HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = day.dayLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface,
                                modifier = Modifier.weight(0.24f)
                            )
                            Text(
                                text = ReadinessFormatter.formatScore(ReadinessPipeline.roundRatioToScore(day.waterRatio)),
                                style = TabularMonoStyle,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(0.14f)
                            )
                            Text(
                                text = ReadinessFormatter.formatScore(ReadinessPipeline.roundRatioToScore(day.stepsRatio)),
                                style = TabularMonoStyle,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(0.14f)
                            )
                            Text(
                                text = ReadinessFormatter.formatScore(ReadinessPipeline.roundRatioToScore(day.exerciseRatio)),
                                style = TabularMonoStyle,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(0.14f)
                            )
                            Text(
                                text = ReadinessFormatter.formatScore(ReadinessPipeline.roundRatioToScore(day.sleepRatio)),
                                style = TabularMonoStyle,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.weight(0.14f)
                            )
                            Text(
                                text = ReadinessFormatter.formatScore(ReadinessPipeline.roundRatioToScore(day.overallRatio)),
                                style = TabularMonoStyle,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                                modifier = Modifier.weight(0.20f)
                            )
                        }
                    }
                }
            }

            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = HealthSpacing.TouchTarget)
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
internal fun ContextStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(downIdleCardColor())
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = TabularMonoStyle,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
