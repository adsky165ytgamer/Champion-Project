package com.healthindia360.app.ui.workspaces

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.sdui.SduiActionId
import com.healthindia360.app.sdui.SduiSlotRenderer
import com.healthindia360.app.sdui.SduiState
import com.healthindia360.app.ui.ExerciseUiState
import com.healthindia360.app.ui.InsightsUiState
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.SleepUiState
import com.healthindia360.app.ui.StepsUiState
import com.healthindia360.app.ui.UiState
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.PassiveGeminiGlowBackdrop
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePressScale
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Workspace 1 — Home Command Center (Zero-White Dark OLED M3 Expressive).
 * Strict 16dp outer / 12dp gap / 16dp card rhythm, uniform 40dp icon rails (24dp glyph),
 * equal-height 2×2 KPI grid, restored 7-Day Report Card + breakdown sheet,
 * passive blurred Gemini ambient glow, and stripped filler copy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandCenterScreen(
    adaptiveSpec: AdaptiveUiSpec,
    sduiState: SduiState,
    waterState: UiState,
    stepsState: StepsUiState,
    exerciseState: ExerciseUiState,
    sleepState: SleepUiState,
    insightsState: InsightsUiState,
    medicineState: MedicineUiState,
    isPullSyncParked: Boolean,
    onSduiAction: (SduiActionId) -> Unit,
    onQuickAddWater250: () -> Unit,
    onLoadSampleDay: () -> Unit,
    onToggleReminderTaken: (String) -> Unit,
    onOpenMedications: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenAiInsights: () -> Unit,
    onOpenFitness: (Int) -> Unit,
    onOpenAccountSheet: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val budget = adaptiveSpec.animationBudget
    val snoozedIds = remember { mutableStateMapOf<String, Boolean>() }
    var showSevenDaySheet by rememberSaveable { mutableStateOf(false) }

    val waterRatio = if (waterState.goalMl > 0) {
        (waterState.summary.totalMl.toFloat() / waterState.goalMl.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val stepsRatio = if (stepsState.goal > 0) {
        (stepsState.summary.totalSteps.toFloat() / stepsState.goal.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val doseRatio = if (medicineState.reminders.isNotEmpty()) {
        (medicineState.takenTodayCount.toFloat() / medicineState.reminders.size.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HealthColors.Background),
        contentAlignment = Alignment.TopCenter
    ) {
        // Passive Gemini-style blurred mesh glow behind the top header & active hero card
        PassiveGeminiGlowBackdrop(
            isPulsing = insightsState.isGeminiInsightsLoading,
            intensity = 0.14f,
            animationBudget = budget,
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.TopCenter)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            // 1. Compact Icon-First Readiness Hero Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(HeroShape)
                    .background(HealthColors.SurfaceLow)
                    .passiveGeminiGlow(
                        isPulsing = insightsState.isGeminiInsightsLoading,
                        intensity = 0.14f,
                        animationBudget = budget
                    )
                    .border(1.dp, HealthColors.OutlineVariant, HeroShape)
                    .padding(HealthSpacing.Lg)
                    .testTag("dashboard_summary_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                IconTile40(
                    iconRes = R.drawable.ic_nav_insights,
                    contentDescription = "Readiness",
                    tint = HealthColors.Primary,
                    container = HealthColors.PrimaryContainer
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                    ) {
                        Text(
                            text = "Readiness",
                            style = MaterialTheme.typography.titleMedium,
                            color = HealthColors.OnSurface,
                            maxLines = 1
                        )
                        Text(
                            text = "${insightsState.report.readinessScore}",
                            style = KpiNumericStyle,
                            color = HealthColors.Primary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { (insightsState.report.readinessScore / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape),
                        color = HealthColors.Primary,
                        trackColor = HealthColors.SurfaceHighest
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (isPullSyncParked) HealthColors.CyanContainer else HealthColors.MintContainer,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenAccountSheet()
                    },
                    modifier = Modifier
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .border(1.dp, HealthColors.OutlineVariant, CircleShape)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isPullSyncParked) HealthColors.CyanAccent else HealthColors.MintAccent)
                        )
                        Text(
                            text = if (isPullSyncParked) "Local-first" else "Synced",
                            style = TabularMonoStyle,
                            color = if (isPullSyncParked) HealthColors.CyanAccent else HealthColors.MintAccent,
                            maxLines = 1
                        )
                    }
                }
            }

            // 2. Fallback-first SDUI Slot
            SduiSlotRenderer(
                payload = sduiState.payload,
                animationBudget = budget,
                onAction = onSduiAction
            )

            // 3. 2×2 Equal-Width & Equal-Height KPI Grid
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                CommandKpiTile(
                    title = "Doses",
                    value = "${medicineState.takenTodayCount}/${medicineState.reminders.size}",
                    detail = "${(medicineState.activeReminderCount - medicineState.takenTodayCount).coerceAtLeast(0)} left",
                    iconRes = R.drawable.ic_bento_reminder,
                    accent = HealthColors.MintAccent,
                    container = HealthColors.MintContainer,
                    progress = doseRatio,
                    animationBudget = budget,
                    onClick = onOpenMedications,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_doses")
                )
                CommandKpiTile(
                    title = "Steps",
                    value = "${stepsState.summary.totalSteps}",
                    detail = "${exerciseState.summary.totalMinutes} min",
                    iconRes = R.drawable.ic_nav_steps,
                    accent = HealthColors.Secondary,
                    container = HealthColors.SecondaryContainer,
                    progress = stepsRatio,
                    animationBudget = budget,
                    onClick = { onOpenFitness(1) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_activity")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                CommandKpiTile(
                    title = "Water",
                    value = "${waterState.summary.totalMl} ml",
                    detail = "${SleepMath.formatHours(sleepState.summary.roundedHalfHours)}h sleep",
                    iconRes = R.drawable.ic_nav_water,
                    accent = HealthColors.CyanAccent,
                    container = HealthColors.CyanContainer,
                    progress = waterRatio,
                    animationBudget = budget,
                    onClick = { onOpenFitness(0) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_hydration")
                )
                CommandKpiTile(
                    title = "Bills",
                    value = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
                    detail = "${medicineState.bills.size} saved",
                    iconRes = R.drawable.ic_bento_bill,
                    accent = HealthColors.AmberAccent,
                    container = HealthColors.AmberContainer,
                    progress = null,
                    animationBudget = budget,
                    onClick = onOpenRecords,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_bills")
                )
            }

            // 4. Restored 7-Day Report Card (directly below KPI grid, clickable for full breakdown)
            SevenDayReportCard(
                points = insightsState.sevenDayBalance,
                animationBudget = budget,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSevenDaySheet = true
                },
                modifier = Modifier.testTag("seven_day_report_card")
            )

            // 5. Today Doses Action Feed (icon-first, straight rail)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Schedule",
                    style = MaterialTheme.typography.titleMedium,
                    color = HealthColors.OnSurface
                )
                if (medicineState.reminders.isNotEmpty()) {
                    Text(
                        text = "${medicineState.takenTodayCount}/${medicineState.reminders.size}",
                        style = TabularMonoStyle,
                        color = HealthColors.OnSurfaceVariant
                    )
                }
            }

            val feedItems = medicineState.reminders.sortedBy { it.time }.take(4)
            if (feedItems.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(HealthColors.SurfaceContainer)
                        .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenScanner()
                        }
                        .padding(HealthSpacing.Lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    IconTile40(
                        iconVector = Icons.Filled.DateRange,
                        contentDescription = "No doses",
                        tint = HealthColors.Primary,
                        container = HealthColors.PrimaryContainer
                    )
                    Text(
                        text = "No doses",
                        style = MaterialTheme.typography.titleSmall,
                        color = HealthColors.OnSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = HealthColors.SurfaceHighest
                    ) {
                        Text(
                            text = "Scan",
                            style = TabularMonoStyle,
                            color = HealthColors.Primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    feedItems.forEach { reminder ->
                        val isSnoozed = snoozedIds[reminder.id] == true
                        FeedActionRow(
                            time = reminder.time,
                            title = reminder.medicineName,
                            completed = reminder.takenToday,
                            snoozed = isSnoozed,
                            animationBudget = budget,
                            onComplete = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                snoozedIds.remove(reminder.id)
                                onToggleReminderTaken(reminder.id)
                            },
                            onSnooze = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                snoozedIds[reminder.id] = !(snoozedIds[reminder.id] ?: false)
                            }
                        )
                    }
                }
            }

            // 6. Thumb-Zone Quick Actions Toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(HealthColors.SurfaceContainer)
                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(20.dp))
                    .padding(HealthSpacing.Sm)
                    .testTag("command_thumb_toolbar"),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                ThumbToolbarAction(
                    label = "Scan",
                    iconRes = R.drawable.ic_bento_ocr,
                    accent = HealthColors.Primary,
                    container = HealthColors.PrimaryContainer,
                    onClick = onOpenScanner,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("thumb_action_scan")
                )
                ThumbToolbarAction(
                    label = "+250ml",
                    iconRes = R.drawable.ic_nav_water,
                    accent = HealthColors.CyanAccent,
                    container = HealthColors.CyanContainer,
                    onClick = onQuickAddWater250,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_add_water_chip")
                )
                ThumbToolbarAction(
                    label = "Sample",
                    iconRes = R.drawable.ic_nav_exercise,
                    accent = HealthColors.MintAccent,
                    container = HealthColors.MintContainer,
                    onClick = onLoadSampleDay,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("load_sample_day_chip")
                )
                ThumbToolbarAction(
                    label = "AI",
                    iconRes = R.drawable.ic_nav_insights,
                    accent = HealthColors.Tertiary,
                    container = HealthColors.TertiaryContainer,
                    onClick = onOpenAiInsights,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("thumb_action_ai")
                )
            }

            Spacer(modifier = Modifier.height(HealthSpacing.Md))
        }
    }

    if (showSevenDaySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSevenDaySheet = false },
            sheetState = sheetState,
            containerColor = HealthColors.SurfaceLow,
            contentColor = HealthColors.OnSurface,
            scrimColor = HealthColors.SurfaceLowest.copy(alpha = 0.78f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            SevenDayBreakdownSheetContent(
                points = insightsState.sevenDayBalance,
                onOpenFitness = { tab ->
                    showSevenDaySheet = false
                    onOpenFitness(tab)
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CommandKpiTile(
    title: String,
    value: String,
    detail: String,
    iconRes: Int,
    accent: Color,
    container: Color,
    progress: Float?,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .height(128.dp)
            .expressivePressScale(pressed, animationBudget)
            .clip(shape)
            .background(HealthColors.SurfaceContainer)
            .border(1.dp, HealthColors.OutlineVariant, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(HealthSpacing.Lg),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconTile40(
                iconRes = iconRes,
                contentDescription = title,
                tint = accent,
                container = container
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = HealthColors.OnSurfaceVariant,
                maxLines = 1
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = value,
                style = KpiNumericStyle,
                color = HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = detail,
                    style = TabularMonoStyle,
                    color = HealthColors.OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(if (progress != null) HealthColors.SurfaceHighest else Color.Transparent)
        ) {
            if (progress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(accent)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SevenDayReportCard(
    points: List<DayBalancePoint>,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(20.dp)

    val safePoints = if (points.isNotEmpty()) points.takeLast(7) else listOf(
        DayBalancePoint("", "M", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "T", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "W", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "T", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "F", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "S", 0f, 0f, 0f, 0f),
        DayBalancePoint("", "S", 0f, 0f, 0f, 0f)
    )

    val avgScore = (safePoints.map { point ->
        ((point.waterRatio + point.stepsRatio + point.exerciseRatio + point.sleepRatio) / 4f).coerceIn(0f, 1f)
    }.average() * 100.0).roundToInt().coerceIn(0, 100)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .expressivePressScale(pressed, animationBudget)
            .clip(shape)
            .background(HealthColors.SurfaceContainer)
            .border(1.dp, HealthColors.OutlineVariant, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .padding(HealthSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            IconTile40(
                iconVector = Icons.Filled.DateRange,
                contentDescription = "7-Day Report",
                tint = HealthColors.Secondary,
                container = HealthColors.SecondaryContainer
            )
            Text(
                text = "7-Day Report",
                style = MaterialTheme.typography.titleMedium,
                color = HealthColors.OnSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = CircleShape,
                color = HealthColors.SurfaceHighest
            ) {
                Text(
                    text = "$avgScore%",
                    style = TabularMonoStyle.copy(fontWeight = FontWeight.Bold),
                    color = if (avgScore >= 60) HealthColors.MintAccent else HealthColors.Primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open breakdown",
                tint = HealthColors.OnSurfaceVariant,
                modifier = Modifier.size(HealthSpacing.IconSize)
            )
        }

        // Compact 7-day adherence/activity bars
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
            verticalAlignment = Alignment.Bottom
        ) {
            safePoints.forEachIndexed { idx, point ->
                val dayAvg = ((point.waterRatio + point.stepsRatio + point.exerciseRatio + point.sleepRatio) / 4f)
                    .coerceIn(0f, 1f)
                val isToday = idx == safePoints.lastIndex
                val barColor = when {
                    dayAvg >= 0.7f -> HealthColors.MintAccent
                    dayAvg >= 0.4f -> HealthColors.Primary
                    dayAvg > 0f -> HealthColors.Secondary
                    else -> HealthColors.OutlineVariant
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(HealthColors.SurfaceHigh),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(dayAvg.coerceAtLeast(if (dayAvg > 0f) 0.14f else 0.06f))
                                .clip(RoundedCornerShape(8.dp))
                                .background(barColor)
                        )
                    }
                    Text(
                        text = point.dayLabel.take(1).uppercase(Locale.ROOT),
                        style = TabularMonoStyle,
                        color = if (isToday) HealthColors.OnSurface else HealthColors.OnSurfaceVariant,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SevenDayBreakdownSheetContent(
    points: List<DayBalancePoint>,
    onOpenFitness: (Int) -> Unit
) {
    val activeDays = points.count { it.activePillars > 0 }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HealthSpacing.Lg)
            .padding(bottom = HealthSpacing.Xxl)
            .testTag("seven_day_breakdown_sheet"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "7-Day Report",
                style = MaterialTheme.typography.titleLarge,
                color = HealthColors.OnSurface
            )
            Surface(
                shape = CircleShape,
                color = HealthColors.SurfaceHighest
            ) {
                Text(
                    text = "$activeDays/7 days",
                    style = TabularMonoStyle,
                    color = HealthColors.MintAccent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(HealthColors.SurfaceContainer)
                .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
        ) {
            val rows = points.takeLast(7).reversed()
            if (rows.isEmpty()) {
                Text(
                    text = "No logs",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HealthColors.OnSurfaceVariant,
                    modifier = Modifier.padding(HealthSpacing.Lg)
                )
            } else {
                rows.forEachIndexed { idx, point ->
                    val pct = (((point.waterRatio + point.stepsRatio + point.exerciseRatio + point.sleepRatio) / 4f) * 100f)
                        .roundToInt()
                        .coerceIn(0, 100)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(HealthSpacing.IconContainerSize)
                                .clip(RoundedCornerShape(12.dp))
                                .background(HealthColors.SurfaceHigh)
                        ) {
                            Text(
                                text = point.dayLabel.take(3),
                                style = TabularMonoStyle,
                                color = HealthColors.OnSurface
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${point.activePillars}/4 pillars",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HealthColors.OnSurface
                                )
                                Text(
                                    text = "$pct%",
                                    style = TabularMonoStyle,
                                    color = if (pct >= 60) HealthColors.MintAccent else HealthColors.Primary
                                )
                            }
                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = if (pct >= 60) HealthColors.MintAccent else HealthColors.Primary,
                                trackColor = HealthColors.SurfaceHighest
                            )
                        }
                    }
                    if (idx < rows.lastIndex) {
                        HorizontalDivider(color = HealthColors.OutlineVariant)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
        ) {
            ThumbToolbarAction("Water", R.drawable.ic_nav_water, HealthColors.CyanAccent, HealthColors.CyanContainer, { onOpenFitness(0) }, Modifier.weight(1f))
            ThumbToolbarAction("Steps", R.drawable.ic_nav_steps, HealthColors.Secondary, HealthColors.SecondaryContainer, { onOpenFitness(1) }, Modifier.weight(1f))
            ThumbToolbarAction("Move", R.drawable.ic_nav_exercise, HealthColors.MintAccent, HealthColors.MintContainer, { onOpenFitness(2) }, Modifier.weight(1f))
            ThumbToolbarAction("Sleep", R.drawable.ic_nav_sleep, HealthColors.Tertiary, HealthColors.TertiaryContainer, { onOpenFitness(3) }, Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeedActionRow(
    time: String,
    title: String,
    completed: Boolean,
    snoozed: Boolean,
    animationBudget: AnimationBudget,
    onComplete: () -> Unit,
    onSnooze: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(18.dp)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePressScale(pressed, animationBudget)
            .clip(shape)
            .background(if (completed) HealthColors.SurfaceLow else HealthColors.SurfaceContainer)
            .border(
                1.dp,
                if (snoozed) HealthColors.AmberAccent.copy(alpha = 0.45f) else HealthColors.OutlineVariant,
                shape
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onComplete,
                onLongClick = onSnooze
            )
            .padding(HealthSpacing.Lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        IconTile40(
            iconRes = R.drawable.ic_bento_reminder,
            contentDescription = title,
            tint = when {
                completed -> HealthColors.MintAccent
                snoozed -> HealthColors.AmberAccent
                else -> HealthColors.Primary
            },
            container = when {
                completed -> HealthColors.MintContainer
                snoozed -> HealthColors.AmberContainer
                else -> HealthColors.PrimaryContainer
            }
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (completed) HealthColors.OnSurfaceVariant else HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (snoozed) "$time · Snoozed" else time,
                style = TabularMonoStyle,
                color = if (snoozed) HealthColors.AmberAccent else HealthColors.OnSurfaceVariant,
                maxLines = 1
            )
        }
        Surface(
            shape = CircleShape,
            color = if (snoozed) HealthColors.AmberContainer else HealthColors.SurfaceHigh,
            onClick = onSnooze,
            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Snooze",
                    tint = if (snoozed) HealthColors.AmberAccent else HealthColors.OnSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = if (completed) HealthColors.MintContainer else HealthColors.SurfaceHighest,
            onClick = onComplete,
            modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Icon(
                    imageVector = if (completed) Icons.Filled.Check else Icons.Filled.Add,
                    contentDescription = if (completed) "Taken" else "Take",
                    tint = if (completed) HealthColors.MintAccent else HealthColors.Primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun IconTile40(
    iconRes: Int? = null,
    iconVector: androidx.compose.ui.graphics.vector.ImageVector? = null,
    contentDescription: String?,
    tint: Color,
    container: Color,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(HealthSpacing.IconContainerSize)
            .clip(RoundedCornerShape(12.dp))
            .background(container)
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(HealthSpacing.IconSize)
            )
        } else if (iconVector != null) {
            Icon(
                imageVector = iconVector,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(HealthSpacing.IconSize)
            )
        }
    }
}

@Composable
private fun ThumbToolbarAction(
    label: String,
    iconRes: Int,
    accent: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        modifier = modifier.heightIn(min = HealthSpacing.TouchTarget)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(HealthSpacing.IconSize)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
