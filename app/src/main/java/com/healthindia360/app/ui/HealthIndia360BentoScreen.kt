package com.healthindia360.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.ui.theme.AppMotion
import com.healthindia360.app.ui.theme.HeroShape
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.optimizer.AnimationBudget
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

enum class BentoTarget {
    WATER,
    STEPS,
    EXERCISE,
    SLEEP,
    INSIGHTS,
    OCR_SCAN,
    BILLS,
    REMINDERS,
    PHARMACIES
}

private data class BentoTileSpec(
    val target: BentoTarget,
    val title: String,
    val metric: String,
    val subtitle: String,
    val iconRes: Int,
    val progress: Float?,
    val testTag: String,
    val emphasize: Boolean = false
)

/**
 * Clean 3x3 Bento Grid Dashboard connecting Physical Fitness (Water, Steps, Exercise, Sleep),
 * AI Daily Insights, and Medicine workflows (OCR Strip Scan, Bills, Reminders, Nearby Pharmacies).
 * Includes a fast (<260ms) first-frame entrance stagger and tactile press motion.
 */
@Composable
fun HealthIndia360BentoScreen(
    adaptiveSpec: AdaptiveUiSpec,
    waterState: UiState,
    stepsState: StepsUiState,
    exerciseState: ExerciseUiState,
    sleepState: SleepUiState,
    insightsState: InsightsUiState,
    medicineState: MedicineUiState,
    onQuickAddWater250: () -> Unit,
    onLoadSampleDay: () -> Unit,
    onOpenTile: (BentoTarget) -> Unit
) {
    val waterRatio = if (waterState.goalMl > 0) {
        (waterState.summary.totalMl.toFloat() / waterState.goalMl.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val stepsRatio = if (stepsState.goal > 0) {
        (stepsState.summary.totalSteps.toFloat() / stepsState.goal.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val exRatio = (exerciseState.summary.totalMinutes.toFloat() / 30f).coerceIn(0f, 1f)
    val sleepRatio = sleepState.summary.progressRatio.coerceIn(0f, 1f)
    val readinessRatio = (insightsState.report.readinessScore / 100f).coerceIn(0f, 1f)

    val tiles = listOf(
        BentoTileSpec(
            target = BentoTarget.WATER,
            title = "Water",
            metric = "${waterState.summary.totalMl} ml",
            subtitle = "Goal ${waterState.goalMl}",
            iconRes = R.drawable.ic_nav_water,
            progress = waterRatio,
            testTag = "bento_tile_water"
        ),
        BentoTileSpec(
            target = BentoTarget.STEPS,
            title = "Steps",
            metric = "${stepsState.summary.totalSteps}",
            subtitle = "Goal ${stepsState.goal}",
            iconRes = R.drawable.ic_nav_steps,
            progress = stepsRatio,
            testTag = "bento_tile_steps"
        ),
        BentoTileSpec(
            target = BentoTarget.EXERCISE,
            title = "Exercise",
            metric = "${exerciseState.summary.totalMinutes} min",
            subtitle = "${exerciseState.summary.exerciseCount} sessions",
            iconRes = R.drawable.ic_nav_exercise,
            progress = exRatio,
            testTag = "bento_tile_exercise"
        ),
        BentoTileSpec(
            target = BentoTarget.SLEEP,
            title = "Sleep",
            metric = "${SleepMath.formatHours(sleepState.summary.roundedHalfHours)} hr",
            subtitle = "Goal ${SleepMath.formatHours(sleepState.goalHours)} hr",
            iconRes = R.drawable.ic_nav_sleep,
            progress = sleepRatio,
            testTag = "bento_tile_sleep"
        ),
        BentoTileSpec(
            target = BentoTarget.INSIGHTS,
            title = "Insights",
            metric = stringResource(
                R.string.readiness_score_out_of_100,
                ReadinessFormatter.formatScore(insightsState.report.readinessScore),
                ReadinessFormatter.formatScore(100)
            ),
            subtitle = insightsState.report.statusLabel,
            iconRes = R.drawable.ic_nav_insights,
            progress = readinessRatio,
            testTag = "bento_tile_insights",
            emphasize = true
        ),
        BentoTileSpec(
            target = BentoTarget.OCR_SCAN,
            title = "OCR Scan",
            metric = medicineState.ocrResult.medicineName,
            subtitle = "Strip label",
            iconRes = R.drawable.ic_bento_ocr,
            progress = null,
            testTag = "bento_tile_ocr"
        ),
        BentoTileSpec(
            target = BentoTarget.BILLS,
            title = "Bills",
            metric = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
            subtitle = "${medicineState.bills.size} receipts",
            iconRes = R.drawable.ic_bento_bill,
            progress = null,
            testTag = "bento_tile_bills"
        ),
        BentoTileSpec(
            target = BentoTarget.REMINDERS,
            title = "Reminders",
            metric = "${medicineState.activeReminderCount} active",
            subtitle = "${medicineState.takenTodayCount} taken",
            iconRes = R.drawable.ic_bento_reminder,
            progress = null,
            testTag = "bento_tile_reminders"
        ),
        BentoTileSpec(
            target = BentoTarget.PHARMACIES,
            title = "Pharmacies",
            metric = "${medicineState.pharmacies.size} nearby",
            subtitle = "Open now",
            iconRes = R.drawable.ic_bento_pharmacy,
            progress = null,
            testTag = "bento_tile_pharmacies"
        )
    )

    val columns = if (adaptiveSpec.isLargeFontScale) 2 else 3
    val rowChunks = tiles.chunked(columns)
    val budget = adaptiveSpec.animationBudget

    var hasPlayedStartupReveal by rememberSaveable { mutableStateOf(false) }
    val initialProgress = if (hasPlayedStartupReveal || budget == AnimationBudget.NONE) 1f else 0f
    val heroReveal = remember { Animatable(initialProgress) }
    val rowReveals = remember(rowChunks.size) {
        List(rowChunks.size) { Animatable(initialProgress) }
    }

    LaunchedEffect(Unit) {
        if (!hasPlayedStartupReveal && budget != AnimationBudget.NONE) {
            val duration = if (budget == AnimationBudget.REDUCED) 100 else 180
            val staggerStepMs = if (budget == AnimationBudget.REDUCED) 0L else 35L
            launch {
                heroReveal.animateTo(1f, tween(duration, easing = FastOutSlowInEasing))
            }
            rowReveals.forEachIndexed { idx, anim ->
                launch {
                    if (staggerStepMs > 0L) delay(staggerStepMs * (idx + 1))
                    anim.animateTo(1f, tween(duration, easing = FastOutSlowInEasing))
                }
            }
            hasPlayedStartupReveal = true
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Compact clean Readiness + Quick Demo Header
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = HeroShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = heroReveal.value
                        alpha = p
                        translationY = (1f - p) * 14.dp.toPx()
                        val s = 0.97f + 0.03f * p
                        scaleX = s
                        scaleY = s
                    }
                    .testTag("dashboard_summary_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    R.string.readiness_daily_score_label,
                                    ReadinessFormatter.formatScore(insightsState.report.readinessScore),
                                    ReadinessFormatter.formatScore(100)
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                insightsState.report.headline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AssistChip(
                            onClick = onQuickAddWater250,
                            leadingIcon = {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("+250 ml Water", maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("quick_add_water_chip")
                        )
                        AssistChip(
                            onClick = onLoadSampleDay,
                            label = { Text("Sample Day", maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("load_sample_day_chip")
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { alpha = heroReveal.value },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Health & Medicine Hub",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "3×3 Bento",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 3x3 Bento Grid (wraps cleanly to 2-col under large font scale)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rowChunks.forEachIndexed { rowIdx, rowTiles ->
                    val rowProgress = rowReveals.getOrNull(rowIdx)?.value ?: 1f
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = rowProgress
                                translationY = (1f - rowProgress) * 14.dp.toPx()
                                val s = 0.96f + 0.04f * rowProgress
                                scaleX = s
                                scaleY = s
                            },
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            BentoGridCard(
                                spec = tile,
                                animationBudget = budget,
                                onClick = { onOpenTile(tile.target) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(columns - rowTiles.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun BentoGridCard(
    spec: BentoTileSpec,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerColor = if (spec.emphasize) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (spec.emphasize) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconContainerColor = if (spec.emphasize) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val iconTint = if (spec.emphasize) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && animationBudget != AnimationBudget.NONE) 0.97f else 1f,
        animationSpec = if (animationBudget == AnimationBudget.NONE) snap() else AppMotion.pressSpring(),
        label = "bentoPressScale"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = spec.progress ?: 0f,
        animationSpec = when (animationBudget) {
            AnimationBudget.NONE -> snap()
            AnimationBudget.REDUCED -> tween(120)
            AnimationBudget.FULL -> spring(stiffness = 260f, dampingRatio = 0.85f)
        },
        label = "bentoTileProgress"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .heightIn(min = 122.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(20.dp)
            )
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .testTag(spec.testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = iconContainerColor,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(spec.iconRes),
                        contentDescription = spec.title,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    spec.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    spec.metric,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    spec.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (spec.progress != null) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(contentColor.copy(alpha = 0.14f)),
                    color = if (spec.emphasize) contentColor else MaterialTheme.colorScheme.primary,
                    trackColor = Color.Transparent
                )
            }
        }
    }
}
