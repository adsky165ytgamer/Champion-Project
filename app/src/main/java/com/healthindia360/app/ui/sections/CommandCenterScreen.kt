package com.healthindia360.app.ui.sections

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.HomeLayoutEngine
import com.healthindia360.app.data.HomeLayoutStore
import com.healthindia360.app.data.HomeWidgetId
import com.healthindia360.app.data.MedicineReminder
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
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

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
    homeLayoutStore: HomeLayoutStore,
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val nowMs by produceState(initialValue = System.currentTimeMillis(), lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000L)
            }
        }
    }
    var showSevenDaySheet by rememberSaveable { mutableStateOf(false) }
    var editLayoutMode by rememberSaveable { mutableStateOf(false) }

    val savedPlacements by homeLayoutStore.placements.collectAsStateWithLifecycle()

    BackHandler(enabled = editLayoutMode) {
        HealthHaptics.selectionTick(view, hapticsEnabled)
        editLayoutMode = false
    }

    val sortedReminders = remember(medicineState.reminders) {
        medicineState.reminders.sortedBy { it.time }
    }
    val nextDue = remember(sortedReminders) {
        sortedReminders.firstOrNull { it.enabled && !it.takenToday }
    }
    val availableWidgetIds = remember(nextDue != null) {
        buildSet {
            addAll(HomeWidgetId.entries)
            if (nextDue == null) remove(HomeWidgetId.NEXT_DUE_DOSE)
        }
    }
    val renderedPlacements = remember(savedPlacements, availableWidgetIds, editLayoutMode) {
        if (editLayoutMode) {
            savedPlacements.filter { it.visible && it.id in availableWidgetIds }
        } else {
            HomeLayoutEngine.compactEmptyRowsForRender(savedPlacements, availableWidgetIds)
        }
    }
    val hiddenWidgets = remember(savedPlacements, availableWidgetIds) {
        savedPlacements.filter { !it.visible && it.id in availableWidgetIds }
    }
    val canHideMore = renderedPlacements.size > 1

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
            // Header strip: short title + 1 status pill with aurora mesh
            ScreenAuraHeader(
                title = "Home",
                actionLabel = statusLabel,
                actionAccent = statusOnContainer,
                actionContainer = statusContainer,
                actionTestTag = "home_status_pill",
                auroraAccentA = colors.primary,
                auroraAccentB = colors.tertiary,
                auroraAccentC = semantics.info,
                animationBudget = budget,
                onActionClick = onOpenAccountSheet
            )

            // Slim layout customization bar (Edit Layout / Done + Reset + Hidden widget restore)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editLayoutMode) "Drag widgets · Corner to resize" else "Dashboard",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                ) {
                    if (editLayoutMode) {
                        TextButton(
                            onClick = {
                                HealthHaptics.confirm(view, hapticsEnabled)
                                homeLayoutStore.resetToDefault()
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("home_layout_reset_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Reset layout",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Reset")
                        }
                        FilledTonalButton(
                            onClick = {
                                HealthHaptics.confirm(view, hapticsEnabled)
                                editLayoutMode = false
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("home_layout_done_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Done editing layout",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Done")
                        }
                    } else {
                        TextButton(
                            onClick = {
                                HealthHaptics.confirm(view, hapticsEnabled)
                                editLayoutMode = true
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("home_layout_edit_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Edit Home layout",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Edit layout")
                        }
                    }
                }
            }

            // Restore bar for any widgets hidden during customization
            AnimatedVisibility(
                visible = editLayoutMode && hiddenWidgets.isNotEmpty(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    hiddenWidgets.forEach { hidden ->
                        Surface(
                            shape = CircleShape,
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .expressivePress(
                                    role = Role.Button,
                                    onClick = {
                                        HealthHaptics.confirm(view, hapticsEnabled)
                                        homeLayoutStore.setWidgetVisible(hidden.id, true)
                                    }
                                )
                                .testTag("home_widget_restore_${hidden.id.key}")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = hidden.id.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Dynamic Remote Config SDUI slot (safe fallback-first)
            if (sduiState.payload.components.isNotEmpty() && !editLayoutMode) {
                SduiSlotRenderer(
                    payload = sduiState.payload,
                    animationBudget = budget,
                    onAction = onSduiAction
                )
            }

            val billsProgress = (medicineState.bills.size / 10f).coerceIn(0f, 1f)
            val takenDosesCount = medicineState.reminders.count { it.enabled && it.takenToday }

            // Free-form 4-column drag & resize widget canvas
            HomeWidgetGridCanvas(
                placements = renderedPlacements,
                editMode = editLayoutMode,
                canHideMore = canHideMore,
                animationBudget = budget,
                onEnterEditMode = { editLayoutMode = true },
                onMoveWidget = { id, col, row -> homeLayoutStore.moveWidget(id, col, row) },
                onResizeWidget = { id, colSpan, rowSpan -> homeLayoutStore.resizeWidget(id, colSpan, rowSpan) },
                onHideWidget = { id -> homeLayoutStore.setWidgetVisible(id, false) }
            ) { placement, sizeTier, _, _ ->
                when (placement.id) {
                    HomeWidgetId.READINESS_SCORE -> AdaptiveReadinessWidget(
                        sizeTier = sizeTier,
                        readinessScore = insightsState.report.readinessScore,
                        statusLabel = insightsState.report.statusLabel,
                        animationBudget = budget,
                        onQuickAddWater250 = onQuickAddWater250,
                        onOpenScanner = onOpenScanner,
                        onOpenAiInsights = onOpenAiInsights
                    )

                    HomeWidgetId.NEXT_DUE_DOSE -> if (nextDue != null) {
                        AdaptiveNextDueDoseWidget(
                            sizeTier = sizeTier,
                            reminder = nextDue,
                            nowMs = nowMs,
                            animationBudget = budget,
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

                    HomeWidgetId.DOSES -> AdaptiveKpiWidget(
                        sizeTier = sizeTier,
                        title = "Doses",
                        value = if (activeRemindersCount > 0) "$takenDosesCount/$activeRemindersCount" else "0",
                        compactValue = if (activeRemindersCount > 0) "$takenDosesCount/$activeRemindersCount" else "0",
                        subtitle = if (medicineState.reminders.size > activeRemindersCount) {
                            "${medicineState.reminders.size - activeRemindersCount} paused"
                        } else "Scheduled today",
                        progress = doseRatio,
                        iconRes = R.drawable.ic_bento_reminder,
                        accent = semantics.positive,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        iconTint = semantics.onPositiveContainer,
                        container = semantics.positiveContainer,
                        badgeShape = MaterialShapes.Pill.toShape(),
                        animationBudget = budget,
                        onClick = onOpenMedications,
                        modifier = Modifier.testTag("kpi_tile_doses")
                    )

                    HomeWidgetId.ACTIVITY -> AdaptiveKpiWidget(
                        sizeTier = sizeTier,
                        title = "Activity",
                        value = "${stepsState.summary.totalSteps}",
                        compactValue = if (stepsState.summary.totalSteps >= 1000) {
                            String.format(Locale.US, "%.1fk", stepsState.summary.totalSteps / 1000f)
                        } else {
                            "${stepsState.summary.totalSteps}"
                        },
                        subtitle = "${exerciseState.summary.totalMinutes} min active",
                        progress = stepsRatio,
                        iconRes = R.drawable.ic_nav_exercise,
                        accent = colors.primary,
                        accentB = colors.tertiary,
                        accentC = semantics.info,
                        iconTint = colors.onPrimaryContainer,
                        container = colors.primaryContainer,
                        badgeShape = MaterialShapes.SoftBurst.toShape(),
                        animationBudget = budget,
                        onClick = { onOpenFitness(1) },
                        modifier = Modifier.testTag("kpi_tile_activity")
                    )

                    HomeWidgetId.HYDRATION -> AdaptiveKpiWidget(
                        sizeTier = sizeTier,
                        title = "Hydration",
                        value = "${waterState.summary.totalMl} ml",
                        compactValue = "${(waterRatio * 100).toInt()}%",
                        subtitle = "Goal ${waterState.goalMl} ml",
                        progress = waterRatio,
                        iconRes = R.drawable.ic_nav_water,
                        accent = semantics.info,
                        accentB = colors.primary,
                        accentC = colors.tertiary,
                        iconTint = semantics.onInfoContainer,
                        container = semantics.infoContainer,
                        badgeShape = MaterialShapes.Clover4Leaf.toShape(),
                        animationBudget = budget,
                        onClick = { onOpenFitness(0) },
                        modifier = Modifier.testTag("kpi_tile_hydration")
                    )

                    HomeWidgetId.BILLS -> AdaptiveKpiWidget(
                        sizeTier = sizeTier,
                        title = "Bills",
                        value = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
                        compactValue = "${medicineState.bills.size}",
                        subtitle = "${medicineState.bills.size} saved",
                        progress = billsProgress,
                        iconRes = R.drawable.ic_bento_bill,
                        accent = semantics.caution,
                        accentB = colors.secondary,
                        accentC = colors.tertiary,
                        iconTint = semantics.onCautionContainer,
                        container = semantics.cautionContainer,
                        badgeShape = MaterialShapes.Cookie9Sided.toShape(),
                        animationBudget = budget,
                        onClick = onOpenRecords,
                        modifier = Modifier.testTag("kpi_tile_bills")
                    )

                    HomeWidgetId.SEVEN_DAY_BALANCE -> AdaptiveSevenDayBalanceWidget(
                        sizeTier = sizeTier,
                        points = insightsState.sevenDayBalance,
                        sleepLabel = SleepMath.formatHours(sleepState.summary.totalMinutes / 60.0),
                        animationBudget = budget,
                        onOpenBreakdownSheet = { showSevenDaySheet = true }
                    )

                    HomeWidgetId.ACTIVITY_TABLE -> AdaptiveActivityTableWidget(
                        sizeTier = sizeTier,
                        insightsState = insightsState,
                        waterRatio = waterRatio,
                        stepsRatio = stepsRatio,
                        exerciseMinutes = exerciseState.summary.totalMinutes,
                        sleepHours = sleepState.summary.totalMinutes / 60.0,
                        animationBudget = budget,
                        onOpenAiInsights = onOpenAiInsights
                    )

                    HomeWidgetId.TODAY_SCHEDULE -> AdaptiveScheduleWidget(
                        sizeTier = sizeTier,
                        rowSpan = placement.rowSpan,
                        sortedReminders = sortedReminders,
                        nowMs = nowMs,
                        animationBudget = budget,
                        onToggleReminderTaken = onToggleReminderTaken,
                        onOpenMedications = onOpenMedications
                    )

                    HomeWidgetId.AI_INSIGHTS -> AdaptiveInsightsShortcutWidget(
                        sizeTier = sizeTier,
                        summary = insightsState.geminiSummary,
                        animationBudget = budget,
                        onOpenAiInsights = onOpenAiInsights
                    )
                }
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
internal fun ScheduleSummaryRow(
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
    val (targetStatusContainer, targetStatusForeground) = when {
        !reminder.enabled -> colors.surfaceContainerHigh to colors.onSurfaceVariant
        reminder.takenToday -> semantics.positiveContainer to semantics.onPositiveContainer
        isSnoozed -> semantics.cautionContainer to semantics.onCautionContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    val statusContainer by animateColorAsState(
        targetValue = targetStatusContainer,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f),
        label = "scheduleStatusBg"
    )
    val statusForeground by animateColorAsState(
        targetValue = targetStatusForeground,
        animationSpec = spring(stiffness = 380f, dampingRatio = 0.85f),
        label = "scheduleStatusFg"
    )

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
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceContainer)
                ) {
                    points.forEachIndexed { idx, p ->
                        if (idx > 0) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = colors.outlineVariant.copy(alpha = 0.45f)
                            )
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
