package com.healthindia360.app.ui.sections

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.InsightRecommendation
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.ReadinessPipeline
import com.healthindia360.app.data.ReadinessResult
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.ui.CoachMessage
import com.healthindia360.app.ui.GeminiCoachUiState
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineUiState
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
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleImeComposerPadding
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleSheetPadding
import java.text.NumberFormat
import java.util.Locale

/**
 * Authoritative clinical AI Insights Section:
 * - Visible `Doses` / `Active` / `Bills` quick summary tiles
 * - Structured **Readiness Snapshot Table** sheet backed by the exact same `ReadinessResult` & `DailyWellnessSnapshot`
 * - Confined `imePadding()` on the bottom composer container so headers and action pills stay intact
 * - Separated **Clear Chat** vs **Refresh AI** + explicit **Retry Gemini** on error
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AiChatInsightsSection(
    vm: InsightsViewModel,
    medicineState: MedicineUiState,
    @Suppress("UNUSED_PARAMETER") adaptiveSpec: AdaptiveUiSpec,
    onNavigateToFitness: (Int) -> Unit,
    floatingBarClearance: Dp = 0.dp
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var promptInput by rememberSaveable { mutableStateOf("") }
    var expandSummary by rememberSaveable { mutableStateOf(false) }
    var showReadinessTableSheet by rememberSaveable { mutableStateOf(false) }

    val isAiActive = state.isGeminiInsightsLoading ||
        state.coachState is GeminiCoachUiState.Loading ||
        state.coachState is GeminiCoachUiState.Streaming

    val quickChips = listOf(
        "Doses" to "Review my medication schedule today (${medicineState.takenTodayCount}/${medicineState.reminders.size} taken, ${medicineState.activeReminderCount} active) and suggest practical adherence tips.",
        "Bills" to "Summarize my recent medical bills totaling ₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)} across ${medicineState.bills.size} saved entries and ways to track recurring costs.",
        "Sleep" to "Analyze my sleep consistency (${state.snapshot.sleepConsistencyLabel}, ${state.snapshot.sleepRoundedHalfHours} hr vs ${state.snapshot.sleepGoalHours} hr goal) and give one wind-down tip for tonight.",
        "Checks" to "Based on my readiness score (${state.readinessResult.score}/100), steps (${state.snapshot.stepsTotal}), water (${state.snapshot.waterTotalMl} ml), and sleep, what should I focus on next today?"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 860.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            ScreenAuraHeader(
                title = "Insights",
                actionLabel = "Refresh AI",
                actionAccent = colors.onTertiaryContainer,
                actionContainer = colors.tertiaryContainer,
                actionIconVector = Icons.Filled.Refresh,
                actionTestTag = "insights_refresh_ai_button",
                onActionClick = { vm.forceRefresh() }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                ContextStatTile(
                    label = "Doses",
                    value = "${medicineState.takenTodayCount}/${medicineState.reminders.size}",
                    modifier = Modifier.weight(1f)
                )
                ContextStatTile(
                    label = "Active",
                    value = "${medicineState.activeReminderCount}",
                    modifier = Modifier.weight(1f)
                )
                ContextStatTile(
                    label = "Bills",
                    value = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
                    modifier = Modifier.weight(1f)
                )
            }

            // Focal summary & readiness card + structured Readiness Table trigger
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainer)
                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
                    .animateContentSize()
                    .padding(HealthSpacing.Lg)
                    .testTag("insights_hero_card"),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.readinessResult.statusLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(
                                R.string.readiness_score_out_of_100,
                                ReadinessFormatter.formatScore(state.readinessResult.score),
                                ReadinessFormatter.formatScore(100)
                            ),
                            style = KpiNumericStyle,
                            color = colors.primary,
                            modifier = Modifier.testTag("insights_readiness_score")
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            showReadinessTableSheet = true
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("insights_readiness_table_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_table_chart),
                            contentDescription = stringResource(R.string.insights_readiness_table_button),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.insights_readiness_table_button),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                if (isAiActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        ContainedLoadingIndicator(modifier = Modifier.size(40.dp))
                        Text(
                            text = "Analyzing your daily health context…",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                val summaryText = when {
                    state.geminiSummary.isNotBlank() -> state.geminiSummary
                    else -> state.report.headline
                }
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                    maxLines = if (expandSummary) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("insights_summary_text")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (summaryText.length > 120) {
                        TextButton(
                            onClick = { expandSummary = !expandSummary },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("insights_summary_expand_button")
                        ) {
                            Text(if (expandSummary) "Show less" else "Read more")
                        }
                    } else {
                        Spacer(Modifier.size(1.dp))
                    }

                    if (state.coachMessages.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                promptInput = ""
                                vm.clearCoachChat()
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("insights_clear_chat_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(4.dp))
                            Text("Clear chat")
                        }
                    }
                }

                if (state.geminiError != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.errorContainer)
                            .padding(HealthSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                    ) {
                        Text(
                            text = state.geminiError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer
                        )
                        ActionPill(
                            label = "Retry Gemini",
                            accent = colors.onErrorContainer,
                            container = colors.error.copy(alpha = 0.16f),
                            iconVector = Icons.Filled.Refresh,
                            onClick = { vm.forceRefresh() },
                            modifier = Modifier.testTag("insights_retry_gemini_button")
                        )
                    }
                }
            }

            if (state.report.recommendations.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                    Text(
                        text = "Recommendations (${state.report.recommendations.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    state.report.recommendations.forEach { rec ->
                        RecommendationCard(
                            rec = rec,
                            onAction = { onNavigateToFitness(rec.targetTab) }
                        )
                    }
                }
            }

            if (state.coachMessages.isNotEmpty() || state.coachState is GeminiCoachUiState.Streaming || state.coachState is GeminiCoachUiState.Error) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surfaceContainer)
                        .border(1.dp, colors.outlineVariant, RoundedCornerShape(20.dp))
                        .padding(HealthSpacing.Lg),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    Text(
                        text = "Conversation",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant
                    )
                    state.coachMessages.forEach { msg ->
                        ChatBubble(message = msg)
                    }
                    when (val cs = state.coachState) {
                        is GeminiCoachUiState.Streaming -> {
                            ChatBubble(CoachMessage(role = "model", text = cs.text))
                        }
                        is GeminiCoachUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(HealthSpacing.Md),
                                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
                                ) {
                                    Text(
                                        text = cs.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onErrorContainer
                                    )
                                    TextButton(
                                        onClick = {
                                            val lastUser = state.coachMessages.lastOrNull { it.role == "user" }?.text
                                            if (!lastUser.isNullOrBlank()) vm.askCoach(lastUser)
                                        }
                                    ) {
                                        Text("Retry prompt")
                                    }
                                }
                            }
                        }
                        else -> Unit
                    }
                }
            }

            Spacer(modifier = Modifier.height(HealthSpacing.Xs))
        }

        // Bottom composer with single-owner IME + floating pill clearance
        Surface(
            color = colors.surfaceContainerLow,
            shadowElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, colors.outlineVariant)
                    .downSingleImeComposerPadding(floatingBarClearance)
                    .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Sm),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    quickChips.forEach { (chipLabel, fullPrompt) ->
                        AssistChip(
                            onClick = {
                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                vm.askCoach(fullPrompt)
                            },
                            label = { Text(chipLabel, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("insights_chip_${chipLabel.lowercase()}")
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                        .align(Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        placeholder = { Text("Ask about doses, sleep, or bills") },
                        maxLines = 3,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gemini_coach_input")
                    )
                    FilledIconButton(
                        onClick = {
                            val trimmed = promptInput.trim()
                            if (trimmed.isNotEmpty()) {
                                HealthHaptics.confirm(view, hapticsEnabled)
                                promptInput = ""
                                vm.askCoach(trimmed)
                            }
                        },
                        shape = MaterialShapes.Cookie9Sided.toShape(),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (promptInput.isNotBlank()) colors.primary else colors.surfaceContainerHigh,
                            contentColor = if (promptInput.isNotBlank()) colors.onPrimary else colors.onSurfaceVariant
                        ),
                        modifier = Modifier
                            .size(HealthSpacing.TouchTarget)
                            .testTag("gemini_coach_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send prompt"
                        )
                    }
                }
            }
        }
    }

    if (showReadinessTableSheet) {
        ReadinessSnapshotTableSheet(
            readinessResult = state.readinessResult,
            snapshot = state.snapshot,
            medicineState = medicineState,
            onDismiss = { showReadinessTableSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadinessSnapshotTableSheet(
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
                        text = "Readiness snapshot table",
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

            // Pillar Parity Table (backed by same ReadinessResult & Snapshot)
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

            // 7-Day Window Breakdown Table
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
private fun ContextStatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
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

@Composable
private fun RecommendationCard(
    rec: InsightRecommendation,
    onAction: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            .expressivePress(role = Role.Button, onClick = onAction)
            .padding(HealthSpacing.Lg)
            .testTag("insight_rec_${rec.id}"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = rec.pillar.label,
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = rec.actionLabel,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        Text(
            text = rec.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        Text(
            text = rec.guidance,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        if (rec.actionLabel.isNotBlank()) {
            Text(
                text = rec.actionLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
        }
    }
}

@Composable
private fun ChatBubble(message: CoachMessage) {
    val colors = MaterialTheme.colorScheme
    val isUser = message.role == "user"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isUser) colors.primaryContainer else colors.surfaceContainerLow)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(14.dp))
            .padding(HealthSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = if (isUser) "You" else "Assistant",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isUser) colors.onPrimaryContainer else colors.tertiary
        )
        Text(
            text = message.text,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isUser) colors.onPrimaryContainer else colors.onSurface
        )
    }
}
