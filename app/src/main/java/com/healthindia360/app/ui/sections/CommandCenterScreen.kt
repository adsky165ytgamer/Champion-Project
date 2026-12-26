package com.healthindia360.app.ui.sections

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.sdui.SduiActionId
import com.healthindia360.app.sdui.SduiSlotRenderer
import com.healthindia360.app.sdui.SduiState
import com.healthindia360.app.sync.SyncMenuUiState
import com.healthindia360.app.sync.SyncStatus
import com.healthindia360.app.ui.ExerciseUiState
import com.healthindia360.app.ui.InsightsUiState
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.SleepUiState
import com.healthindia360.app.ui.StepsUiState
import com.healthindia360.app.ui.UiState
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Home Command Center built with authoritative clinical Material 3 Expressive styling:
 * - Dynamic Material You & clinical Light/Dark color roles with paired container/onContainer contrast
 * - Interactive 7-day Compose/Canvas balance chart backed by the unified 7-day readiness pipeline
 * - Focal next due dose card (`Taken` / `+15m` / `Undo`)
 * - Full expandable schedule
 * - Equal-height 2×2 KPI summary grid & 7-day breakdown sheet
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    syncState: SyncMenuUiState,
    onSduiAction: (SduiActionId) -> Unit,
    onQuickAddWater250: () -> Unit,
    onToggleReminderTaken: (String) -> Unit,
    onSnoozeReminder15m: (String) -> Unit,
    onOpenMedications: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenRecords: () -> Unit,
    onOpenAiInsights: () -> Unit,
    onOpenFitness: (Int) -> Unit,
    onOpenAccountSheet: () -> Unit,
    bottomContentPadding: Dp = 0.dp,
    addStatusBarsPadding: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val budget = adaptiveSpec.animationBudget
    val nowMs = System.currentTimeMillis()
    var showSevenDaySheet by rememberSaveable { mutableStateOf(false) }
    var showAllSchedule by rememberSaveable { mutableStateOf(true) }

    val sortedReminders = remember(medicineState.reminders) {
        medicineState.reminders.sortedBy { it.time }
    }
    val nextDue = remember(sortedReminders) {
        sortedReminders.firstOrNull { it.enabled && !it.takenToday }
    }
    val visibleSchedule = if (showAllSchedule || sortedReminders.size <= 4) {
        sortedReminders
    } else {
        sortedReminders.take(4)
    }

    val waterRatio = if (waterState.goalMl > 0) {
        (waterState.summary.totalMl.toFloat() / waterState.goalMl.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val stepsRatio = if (stepsState.goal > 0) {
        (stepsState.summary.totalSteps.toFloat() / stepsState.goal.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val activeRemindersCount = medicineState.reminders.count { it.enabled }
    val doseRatio = if (activeRemindersCount > 0) {
        (medicineState.reminders.count { it.enabled && it.takenToday }.toFloat() / activeRemindersCount.toFloat())
            .coerceIn(0f, 1f)
    } else 0f

    val (statusLabel, statusOnContainer, statusContainer) = when {
        !syncState.isSignedIn -> Triple("Sign in", semantics.onInfoContainer, semantics.infoContainer)
        syncState.status == SyncStatus.SYNCING -> Triple("Syncing", semantics.onInfoContainer, semantics.infoContainer)
        syncState.status == SyncStatus.SYNCED -> Triple("Synced", semantics.onPositiveContainer, semantics.positiveContainer)
        syncState.status == SyncStatus.OFFLINE -> Triple("Offline", semantics.onCautionContainer, semantics.cautionContainer)
        syncState.status == SyncStatus.ERROR -> Triple("Sync issue", colors.onErrorContainer, colors.errorContainer)
        else -> Triple("Ready", semantics.onInfoContainer, semantics.infoContainer)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 860.dp)
                .then(if (addStatusBarsPadding) Modifier.statusBarsPadding() else Modifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            // Header strip: short title + 1 status pill
            ScreenAuraHeader(
                title = "Home",
                actionLabel = statusLabel,
                actionAccent = statusOnContainer,
                actionContainer = statusContainer,
                actionTestTag = "home_status_pill",
                onActionClick = onOpenAccountSheet
            )

            // Readiness focal card with real M3 Expressive CircularWavyProgressIndicator
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(28.dp))
                    .padding(HealthSpacing.Lg)
                    .testTag("dashboard_summary_card"),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Lg)
                ) {
                    Box(
                        modifier = Modifier.size(84.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularWavyProgressIndicator(
                            progress = { (insightsState.report.readinessScore / 100f).coerceIn(0f, 1f) },
                            color = colors.primary,
                            trackColor = colors.surfaceContainerHighest,
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            text = ReadinessFormatter.formatScore(insightsState.report.readinessScore),
                            style = KpiNumericStyle,
                            color = colors.primary
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Readiness score",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = insightsState.report.statusLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(
                                R.string.readiness_score_today,
                                ReadinessFormatter.formatScore(insightsState.report.readinessScore),
                                ReadinessFormatter.formatScore(100)
                            ),
                            style = TabularMonoStyle,
                            color = colors.primary
                        )
                    }
                }

                // Quick actions strip (Water +250ml, Scan Strip)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    ActionPill(
                        label = "+250 ml",
                        accent = semantics.onInfoContainer,
                        container = semantics.infoContainer,
                        iconVector = Icons.Filled.Add,
                        onClick = {
                            HealthHaptics.confirm(view, hapticsEnabled)
                            onQuickAddWater250()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_add_water_chip")
                    )
                    ActionPill(
                        label = "Scan strip",
                        accent = colors.onSecondaryContainer,
                        container = colors.secondaryContainer,
                        onClick = onOpenScanner,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_quick_scan_button")
                    )
                }
            }

            // Dynamic Remote Config SDUI slot (safe fallback-first)
            if (sduiState.payload.components.isNotEmpty()) {
                SduiSlotRenderer(
                    payload = sduiState.payload,
                    animationBudget = budget,
                    onAction = onSduiAction
                )
            }

            // Focal Next Due Dose card (Taken / +15m / Undo)
            if (nextDue != null) {
                NextDueDoseCard(
                    reminder = nextDue,
                    nowMs = nowMs,
                    onMarkTaken = {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        onToggleReminderTaken(nextDue.id)
                    },
                    onSnooze15m = {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                        onSnoozeReminder15m(nextDue.id)
                    },
                    onOpenMeds = onOpenMedications
                )
            }

            // 2×2 equal-height KPI grid (paired container + onContainer icon contrast)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                KpiMetricCard(
                    title = "Doses",
                    value = if (activeRemindersCount > 0) {
                        "${medicineState.reminders.count { it.enabled && it.takenToday }}/$activeRemindersCount"
                    } else "0",
                    subtitle = if (medicineState.reminders.size > activeRemindersCount) {
                        "${medicineState.reminders.size - activeRemindersCount} paused"
                    } else "Scheduled today",
                    progress = doseRatio,
                    iconRes = R.drawable.ic_bento_reminder,
                    accent = semantics.positive,
                    iconTint = semantics.onPositiveContainer,
                    container = semantics.positiveContainer,
                    badgeShape = MaterialShapes.Pill.toShape(),
                    onClick = onOpenMedications,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_doses")
                )
                KpiMetricCard(
                    title = "Activity",
                    value = "${stepsState.summary.totalSteps}",
                    subtitle = "${exerciseState.summary.totalMinutes} min active",
                    progress = stepsRatio,
                    iconRes = R.drawable.ic_nav_exercise,
                    accent = colors.primary,
                    iconTint = colors.onPrimaryContainer,
                    container = colors.primaryContainer,
                    badgeShape = MaterialShapes.SoftBurst.toShape(),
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
                KpiMetricCard(
                    title = "Hydration",
                    value = "${waterState.summary.totalMl} ml",
                    subtitle = "Goal ${waterState.goalMl} ml",
                    progress = waterRatio,
                    iconRes = R.drawable.ic_nav_water,
                    accent = semantics.info,
                    iconTint = semantics.onInfoContainer,
                    container = semantics.infoContainer,
                    badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                    onClick = { onOpenFitness(0) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_hydration")
                )
                KpiMetricCard(
                    title = "Bills",
                    value = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
                    subtitle = "${medicineState.bills.size} saved",
                    progress = (medicineState.bills.size / 10f).coerceIn(0f, 1f),
                    iconRes = R.drawable.ic_bento_bill,
                    accent = semantics.caution,
                    iconTint = semantics.onCautionContainer,
                    container = semantics.cautionContainer,
                    badgeShape = MaterialShapes.Cookie9Sided.toShape(),
                    onClick = onOpenRecords,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("kpi_tile_bills")
                )
            }

            // Interactive 7-Day Report Card + Canvas Chart
            SevenDayInteractiveReportCard(
                points = insightsState.sevenDayBalance,
                sleepLabel = SleepMath.formatHours(sleepState.summary.totalMinutes / 60.0),
                onOpenBreakdownSheet = { showSevenDaySheet = true }
            )

            // Full Schedule card with expandable Show all toggle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
                    .padding(HealthSpacing.Lg),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Today's schedule",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = "${sortedReminders.size} total",
                        style = TabularMonoStyle,
                        color = colors.onSurfaceVariant
                    )
                }

                if (sortedReminders.isEmpty()) {
                    Text(
                        text = "No medication reminders yet. Open Meds to schedule a daily dose.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = HealthSpacing.Sm)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceContainerLow)
                            .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
                    ) {
                        visibleSchedule.forEachIndexed { idx, rem ->
                            if (idx > 0) {
                                HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                            }
                            ScheduleSummaryRow(
                                reminder = rem,
                                nowMs = nowMs,
                                onToggleTaken = { onToggleReminderTaken(rem.id) },
                                onOpenMeds = onOpenMedications
                            )
                        }
                    }

                    if (sortedReminders.size > 4) {
                        TextButton(
                            onClick = { showAllSchedule = !showAllSchedule },
                            modifier = Modifier
                                .align(Alignment.End)
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("home_schedule_show_all")
                        ) {
                            Text(
                                if (showAllSchedule) "Show less" else "Show all (${sortedReminders.size})"
                            )
                        }
                    }
                }
            }

            // Direct Insights shortcut row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md)
                    .testTag("home_open_insights_row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                IconTile40(
                    iconRes = R.drawable.ic_nav_insights,
                    contentDescription = "Insights",
                    tint = colors.onTertiaryContainer,
                    container = colors.tertiaryContainer,
                    shape = MaterialShapes.Sunny.toShape()
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AI Wellness Insights",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = if (insightsState.geminiSummary.isNotBlank()) {
                            insightsState.geminiSummary
                        } else {
                            "Review recommendations & ask questions"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant
                )
            }

            Spacer(
                modifier = Modifier.height(
                    maxOf(HealthSpacing.Md, bottomContentPadding + HealthSpacing.Sm)
                )
            )
        }
    }

    if (showSevenDaySheet) {
        SevenDayBreakdownSheet(
            points = insightsState.sevenDayBalance,
            onDismiss = { showSevenDaySheet = false }
        )
    }
}

@Composable
private fun NextDueDoseCard(
    reminder: MedicineReminder,
    nowMs: Long,
    onMarkTaken: () -> Unit,
    onSnooze15m: () -> Unit,
    onOpenMeds: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val isSnoozed = reminder.snoozedUntilMillis > nowMs
    val snoozeMins = ((reminder.snoozedUntilMillis - nowMs) / 60_000L).coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(semantics.positiveContainer.copy(alpha = 0.55f))
            .border(1.dp, semantics.positive.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
            .expressivePress(role = Role.Button, onClick = onOpenMeds)
            .padding(HealthSpacing.Lg)
            .testTag("home_next_due_card"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            IconTile40(
                iconRes = R.drawable.ic_bento_reminder,
                contentDescription = "Next due dose",
                tint = semantics.onPositiveContainer,
                container = semantics.positiveContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isSnoozed) "Snoozed · ${snoozeMins}m left" else "Next due · ${reminder.time}",
                    style = TabularMonoStyle,
                    color = semantics.onPositiveContainer
                )
                Text(
                    text = reminder.medicineName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${reminder.dosage} · ${reminder.scheduleNote}",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
        ) {
            ActionPill(
                label = "Taken",
                accent = semantics.onPositiveContainer,
                container = semantics.positiveContainer,
                iconVector = Icons.Filled.Check,
                onClick = onMarkTaken,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_next_due_taken")
            )
            ActionPill(
                label = "+15m",
                accent = semantics.onCautionContainer,
                container = semantics.cautionContainer,
                iconVector = Icons.Filled.Refresh,
                onClick = onSnooze15m,
                modifier = Modifier
                    .weight(1f)
                    .testTag("home_next_due_snooze")
            )
        }
    }
}

@Composable
private fun ScheduleSummaryRow(
    reminder: MedicineReminder,
    nowMs: Long,
    onToggleTaken: () -> Unit,
    onOpenMeds: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val isSnoozed = reminder.enabled && !reminder.takenToday && reminder.snoozedUntilMillis > nowMs
    val statusLabel = when {
        !reminder.enabled -> "Paused"
        reminder.takenToday -> "Taken"
        isSnoozed -> "Snoozed"
        else -> reminder.time
    }
    val (statusContainer, statusForeground) = when {
        !reminder.enabled -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        reminder.takenToday -> semantics.positiveContainer to semantics.onPositiveContainer
        isSnoozed -> semantics.cautionContainer to semantics.onCautionContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .expressivePress(role = Role.Button, onClick = onOpenMeds)
            .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Text(
            text = reminder.time,
            style = TabularMonoStyle,
            color = colors.onSurfaceVariant
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = reminder.medicineName,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = reminder.dosage,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = statusContainer,
            modifier = Modifier
                .heightIn(min = HealthSpacing.TouchTarget)
                .expressivePress(
                    enabled = reminder.enabled,
                    role = Role.Button,
                    onClick = onToggleTaken
                )
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Text(
                    text = if (reminder.takenToday) "Undo" else statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = statusForeground,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KpiMetricCard(
    title: String,
    value: String,
    subtitle: String,
    progress: Float,
    iconRes: Int,
    accent: Color,
    iconTint: Color,
    container: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeShape: Shape = MaterialShapes.Cookie9Sided.toShape()
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(24.dp))
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(HealthSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
        ) {
            IconTile40(
                iconRes = iconRes,
                contentDescription = title,
                tint = iconTint,
                container = container,
                shape = badgeShape
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            style = KpiNumericStyle,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            color = accent,
            trackColor = colors.surfaceContainerHighest,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SevenDayInteractiveReportCard(
    points: List<DayBalancePoint>,
    sleepLabel: String,
    onOpenBreakdownSheet: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var selectedIdx by rememberIntSelection(points.lastIndex.coerceAtLeast(0), points.size)
    val selected = points.getOrNull(selectedIdx)
    val averagePillars = remember(points) {
        if (points.isEmpty()) 0f else points.map { it.activePillars }.average().toFloat()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
            .padding(HealthSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HealthSpacing.TouchTarget)
                .clip(RoundedCornerShape(12.dp))
                .expressivePress(role = Role.Button, onClick = onOpenBreakdownSheet)
                .padding(horizontal = 4.dp)
                .testTag("seven_day_report_card"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Icon(
                    imageVector = Icons.Filled.DateRange,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "7-day balance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = String.format(Locale.US, "%.1f/4 avg · %s", averagePillars, sleepLabel),
                    style = TabularMonoStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open 7-day breakdown",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (points.isNotEmpty()) {
            val barColor = colors.primary
            val selectedColor = semantics.positive
            val trackColor = colors.surfaceContainerHighest
            val gridColor = colors.outlineVariant

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .semantics {
                        contentDescription = "Interactive 7-day wellness balance chart. Tap a bar to inspect that day."
                    }
                    .pointerInput(points) {
                        detectTapGestures { offset ->
                            val count = points.size.coerceAtLeast(1)
                            val slotW = size.width.toFloat() / count
                            val idx = (offset.x / slotW).toInt().coerceIn(0, count - 1)
                            selectedIdx = idx
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                        }
                    }
                    .testTag("seven_day_canvas_chart")
            ) {
                val w = size.width
                val h = size.height
                val topPad = 6.dp.toPx()
                val bottomPad = 6.dp.toPx()
                val chartH = (h - topPad - bottomPad).coerceAtLeast(1f)

                listOf(0f, 0.5f, 1f).forEach { frac ->
                    val y = topPad + chartH * (1f - frac)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val slotW = w / points.size
                val barW = (slotW * 0.52f).coerceAtMost(32.dp.toPx())
                points.forEachIndexed { idx, point ->
                    val avg = ((point.waterRatio + point.stepsRatio + point.exerciseRatio + point.sleepRatio) / 4f)
                        .coerceIn(0.05f, 1f)
                    val cx = slotW * idx + slotW / 2f
                    val left = cx - barW / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(left, topPad),
                        size = Size(barW, chartH),
                        cornerRadius = CornerRadius(6.dp.toPx())
                    )
                    val filledH = chartH * avg
                    drawRoundRect(
                        color = if (idx == selectedIdx) selectedColor else barColor.copy(alpha = 0.72f),
                        topLeft = Offset(left, topPad + chartH - filledH),
                        size = Size(barW, filledH),
                        cornerRadius = CornerRadius(6.dp.toPx())
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEachIndexed { idx, p ->
                    Text(
                        text = p.dayLabel.take(3),
                        style = TabularMonoStyle,
                        fontWeight = if (idx == selectedIdx) FontWeight.Bold else FontWeight.Normal,
                        color = if (idx == selectedIdx) semantics.positive else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }

            if (selected != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceContainerLow)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(12.dp))
                        .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selected.dayLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    Text(
                        text = "W ${(selected.waterRatio * 100).roundToInt()}% · S ${(selected.stepsRatio * 100).roundToInt()}% · E ${(selected.exerciseRatio * 100).roundToInt()}% · Sl ${(selected.sleepRatio * 100).roundToInt()}%",
                        style = TabularMonoStyle,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else {
            Text(
                text = "Log hydration, steps, exercise, or sleep to populate your 7-day balance chart.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun rememberIntSelection(defaultIndex: Int, size: Int) = rememberSaveable(size) {
    mutableIntStateOf(defaultIndex)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SevenDayBreakdownSheet(
    points: List<DayBalancePoint>,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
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
                .testTag("seven_day_breakdown_sheet"),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            Text(
                text = "7-day breakdown",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )

            if (points.isEmpty()) {
                Text(
                    text = "No daily wellness points recorded yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
                ) {
                    points.forEachIndexed { idx, p ->
                        if (idx > 0) {
                            HorizontalDivider(thickness = 1.dp, color = colors.outlineVariant)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = p.dayLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    text = p.dateKey,
                                    style = TabularMonoStyle,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            Text(
                                text = "${p.activePillars}/4 pillars",
                                style = TabularMonoStyle,
                                color = if (p.activePillars >= 3) semantics.positive else colors.onSurfaceVariant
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun IconTile40(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    container: Color,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialShapes.Cookie9Sided.toShape()
) {
    Box(
        modifier = modifier
            .size(HealthSpacing.IconContainerSize)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
    }
}
