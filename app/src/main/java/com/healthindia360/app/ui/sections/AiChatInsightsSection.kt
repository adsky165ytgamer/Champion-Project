package com.healthindia360.app.ui.sections

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.ai.CoachModelMode
import com.healthindia360.app.data.InsightRecommendation
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.WellnessPillar
import com.healthindia360.app.ui.CoachMessage
import com.healthindia360.app.ui.GeminiCoachUiState
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.components.ScreenAuraHeader
import com.healthindia360.app.ui.components.StructuredAiResponse
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.adaptive.DownEdgeToEdgePolicy.downSingleImeComposerPadding
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground
import java.util.Locale

/**
 * Authoritative clinical AI Insights & Multimodal Coach Section:
 * - Quick daily context tiles (`Doses`, `Active`, `Bills`) + **Your Activity Table** sheet
 * - Personalized Recommendations with metric progress, rationale, tracker jump & "Ask Coach" deep-dive
 * - Interactive AI Health Coach with **Standard / Smart** mode switching, structured Markdown & Tables
 * - Slim multimodal composer supporting Gallery photos, Camera capture, Tap/Hold voice dictation, and single-owner IME padding
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AiChatInsightsSection(
    vm: InsightsViewModel,
    medicineState: MedicineUiState,
    adaptiveSpec: AdaptiveUiSpec,
    onNavigateToFitness: (Int) -> Unit,
    floatingBarClearance: Dp = 0.dp,
    integratedNavBar: (@Composable () -> Unit)? = null
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val listState = rememberLazyListState()

    var promptInput by rememberSaveable { mutableStateOf("") }
    var expandSummary by rememberSaveable { mutableStateOf(false) }
    var showReadinessTableSheet by rememberSaveable { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            HealthHaptics.confirm(view, hapticsEnabled)
            vm.attachImageFromUri(uri)
        }
    }

    val cameraPreviewLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            HealthHaptics.confirm(view, hapticsEnabled)
            vm.setAttachedCoachBitmap(bitmap)
        }
    }

    val voiceState = rememberVoicePromptState { captured ->
        val cleaned = captured.trim()
        if (cleaned.isNotEmpty()) {
            promptInput = if (promptInput.isBlank()) cleaned else "${promptInput.trim()} $cleaned"
        }
    }

    val isRefreshing = state.isRefreshing || state.isGeminiInsightsLoading
    val isCoachBusy = state.coachState is GeminiCoachUiState.Loading ||
        state.coachState is GeminiCoachUiState.Streaming
    val isAiActive = isRefreshing || isCoachBusy

    val currentGeminiError by rememberUpdatedState(state.geminiError)
    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (wasRefreshing && !isRefreshing) {
            if (currentGeminiError != null) {
                HealthHaptics.reject(view, hapticsEnabled)
            } else {
                HealthHaptics.confirm(view, hapticsEnabled)
            }
        }
        wasRefreshing = isRefreshing
    }

    val streamingLength = (state.coachState as? GeminiCoachUiState.Streaming)?.text?.length ?: 0
    val isCoachError = state.coachState is GeminiCoachUiState.Error

    // Smoothly scroll conversation into view on new messages, loading, streaming tokens, or error
    LaunchedEffect(
        state.coachMessages.size,
        state.coachState is GeminiCoachUiState.Loading,
        streamingLength,
        isCoachError
    ) {
        if (state.coachMessages.isNotEmpty() || isCoachBusy || isCoachError) {
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                val lastIdx = totalItems - 1
                listState.animateScrollToItem(lastIdx)
                val lastItem = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                if (lastItem != null && lastItem.index == lastIdx) {
                    val overflow = (lastItem.offset + lastItem.size) - listState.layoutInfo.viewportEndOffset
                    if (overflow > 0) {
                        listState.animateScrollBy(overflow.toFloat())
                    }
                }
            }
        }
    }

    DisposableEffect(vm) {
        onDispose { vm.cancelInFlightRefresh() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 860.dp)
                .testTag("insights_lazy_list"),
            contentPadding = PaddingValues(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md),
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
        ) {
            item(key = "header") {
            ScreenAuraHeader(
                title = "Insights",
                actionLabel = "Refresh AI",
                actionRefreshingLabel = "Refreshing…",
                actionAccent = colors.onTertiaryContainer,
                actionContainer = colors.tertiaryContainer,
                actionIconVector = Icons.Filled.Refresh,
                actionTestTag = "insights_refresh_ai_button",
                actionRefreshing = isRefreshing,
                auroraAccentA = colors.tertiary,
                auroraAccentB = colors.primary,
                auroraAccentC = semantics.info,
                animationBudget = adaptiveSpec.animationBudget,
                onActionClick = { vm.forceRefresh() }
            )
            }

            item(key = "context_stats") {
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
            }

            item(key = "readiness_hero") {

            // Focal Readiness Hero Card + Your Activity Table sheet trigger
            val readinessRatio = (state.readinessResult.score / 100f).coerceIn(0f, 1f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .auroraMeshBackground(
                        accentA = colors.tertiary,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(24.dp),
                        active = true,
                        intensity = if (readinessRatio > 0f) 0.90f else 0.55f
                    )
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

                DownAuroraProgressBar(
                    progress = readinessRatio,
                    accentA = colors.primary,
                    accentB = colors.tertiary,
                    accentC = semantics.info,
                    height = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isAiActive) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        ContainedLoadingIndicator(modifier = Modifier.size(36.dp))
                        Text(
                            text = if (isCoachBusy) {
                                "${state.coachMode.title} AI is crafting a structured reply…"
                            } else {
                                "Analyzing your daily health context…"
                            },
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
                    lineHeight = 21.sp,
                    color = colors.onSurface,
                    maxLines = if (expandSummary) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("insights_summary_text")
                )

                if (summaryText.length > 120) {
                    TextButton(
                        onClick = { expandSummary = !expandSummary },
                        modifier = Modifier
                            .heightIn(min = HealthSpacing.TouchTarget)
                            .testTag("insights_summary_expand_button")
                    ) {
                        Text(if (expandSummary) "Show less" else "Read more")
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
            }

            // Upgraded Actionable Recommendations
            if (state.report.recommendations.isNotEmpty()) {
                item(key = "recommendations_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Actionable Focus (${state.report.recommendations.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "Tap Ask Coach for a plan table",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                items(
                    items = state.report.recommendations,
                    key = { rec -> "rec_${rec.id}" }
                ) { rec ->
                    RecommendationCard(
                        rec = rec,
                        onOpenTracker = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            onNavigateToFitness(rec.targetTab)
                        },
                        onAskCoach = {
                            HealthHaptics.confirm(view, hapticsEnabled)
                            vm.askCoachAboutRecommendation(rec)
                        }
                    )
                }
            }

            // AI Health Coach Studio: Mode Switcher (Standard vs Smart), Quick Prompts, & Structured Chat
            item(key = "coach_studio_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surfaceContainer)
                    .padding(HealthSpacing.Lg)
                    .testTag("ai_coach_studio_card"),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.coach_header_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = state.coachMode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (state.coachMessages.isNotEmpty() || isCoachBusy) {
                        OutlinedButton(
                            onClick = {
                                HealthHaptics.selectionTick(view, hapticsEnabled)
                                promptInput = ""
                                vm.clearCoachChat()
                            },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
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
                            Text("Clear", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Segmented Standard vs Smart AI Mode Switcher
                CoachModeSwitcher(
                    selectedMode = state.coachMode,
                    onSelectMode = { mode ->
                        if (mode != state.coachMode) {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            vm.setCoachMode(mode)
                        }
                    }
                )

                // Quick Coaching Prompts (always accessible, horizontally scrollable so it stays clean)
                val quickPrompts = remember {
                    listOf(
                        "Build daily routine table" to "Build a clean, time-blocked daily routine table for water, steps, workout, and sleep based on my live snapshot.",
                        "Compare 7-day pillars" to "Compare my 7-day Water, Steps, Exercise, and Sleep scores in a structured table and tell me my highest-leverage fix.",
                        "Medicine & water timing" to "Create a practical timing table pairing my active medicine reminders with hydration and meals.",
                        "15-min recovery plan" to "Suggest a concise 15-minute evening recovery plan to lift my readiness tomorrow."
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPrompts.forEachIndexed { idx, (label, fullPrompt) ->
                        AssistChip(
                            onClick = {
                                HealthHaptics.confirm(view, hapticsEnabled)
                                promptInput = ""
                                vm.askCoach(fullPrompt)
                            },
                            label = {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("coach_quick_prompt_$idx")
                        )
                    }
                }

                if (state.coachMessages.isEmpty() && state.coachState is GeminiCoachUiState.Idle) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(HealthSpacing.Md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Ask anything or attach a report / meal photo",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Switch between Standard for crisp everyday answers or Smart for deeper comparisons, structured schedules, and clean data tables.",
                                style = MaterialTheme.typography.bodySmall,
                                lineHeight = 18.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            }

            itemsIndexed(
                items = state.coachMessages,
                key = { index, msg -> "coach_msg_${index}_${msg.role}" }
            ) { _, msg ->
                ChatBubble(message = msg)
            }

            if (state.coachState !is GeminiCoachUiState.Idle && state.coachState !is GeminiCoachUiState.Success) {
                item(key = "coach_active_status") {
                when (val cs = state.coachState) {
                    is GeminiCoachUiState.Loading -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(HealthSpacing.Md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    ContainedLoadingIndicator(modifier = Modifier.size(28.dp))
                                    Text(
                                        text = "${state.coachMode.badgeLabel} is structuring your reply…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = { vm.stopCoachStreaming() },
                                    modifier = Modifier
                                        .heightIn(min = HealthSpacing.TouchTarget)
                                        .testTag("gemini_coach_stop_button")
                                ) {
                                    Text(stringResource(R.string.coach_stop_generating))
                                }
                            }
                        }
                    }

                    is GeminiCoachUiState.Streaming -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ChatBubble(
                                message = CoachMessage(
                                    role = "model",
                                    text = cs.text,
                                    mode = state.coachMode
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = { vm.stopCoachStreaming() },
                                    modifier = Modifier
                                        .heightIn(min = HealthSpacing.TouchTarget)
                                        .testTag("gemini_coach_stop_button")
                                ) {
                                    Text(stringResource(R.string.coach_stop_generating))
                                }
                            }
                        }
                    }

                    is GeminiCoachUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("gemini_coach_error")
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
                                    onClick = { vm.retryLastCoachPrompt() },
                                    modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                ) {
                                    Text("Retry prompt")
                                }
                            }
                        }
                    }

                    GeminiCoachUiState.Idle,
                    is GeminiCoachUiState.Success -> Unit
                }
                }
            }

            item(key = "transcript_bottom_spacer") {
                Spacer(modifier = Modifier.height(HealthSpacing.Xs))
            }
        }

        // Single-owner bottom footer: voice banner, photo preview, slim multimodal composer, & optional nav pill
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerLowest)
                .downSingleImeComposerPadding(
                    if (integratedNavBar != null) 0.dp else floatingBarClearance
                )
                .padding(top = HealthSpacing.Xs, bottom = HealthSpacing.Xs),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HealthSpacing.Xs)
        ) {
            AnimatedVisibility(visible = voiceState.isListening || voiceState.statusMessage != null) {
                val isListeningNow = voiceState.isListening
                val statusText = when {
                    isListeningNow && voiceState.livePartialText.isNotBlank() -> voiceState.livePartialText
                    isListeningNow -> stringResource(R.string.insights_voice_listening)
                    else -> voiceState.statusMessage.orEmpty()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                        .padding(horizontal = HealthSpacing.Lg)
                        .clip(CircleShape)
                        .background(
                            if (isListeningNow) colors.tertiaryContainer else colors.surfaceContainerHigh
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("insights_voice_status_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isListeningNow) colors.onTertiaryContainer else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isListeningNow && voiceState.statusMessage != null) {
                        TextButton(
                            onClick = { voiceState.clearStatusMessage() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) {
                            Text("OK", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.attachmentError != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                        .padding(horizontal = HealthSpacing.Lg)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.errorContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.attachmentError.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { vm.clearAttachmentError() }) {
                        Text("Dismiss")
                    }
                }
            }

            AnimatedVisibility(visible = state.attachedCoachBitmap != null) {
                state.attachedCoachBitmap?.let { attached ->
                    AttachedPhotoPreviewBar(
                        bitmap = attached,
                        onSelectSuggestion = { suggested ->
                            promptInput = suggested
                        },
                        onRemove = {
                            HealthHaptics.selectionTick(view, hapticsEnabled)
                            vm.clearAttachedCoachBitmap()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 860.dp)
                            .padding(horizontal = HealthSpacing.Lg)
                    )
                }
            }

            IntegratedComposerBar(
                promptInput = promptInput,
                hasAttachedPhoto = state.attachedCoachBitmap != null,
                isListening = voiceState.isListening,
                onPromptChange = { promptInput = it },
                onPickPhoto = {
                    HealthHaptics.selectionTick(view, hapticsEnabled)
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onTakePhoto = {
                    HealthHaptics.selectionTick(view, hapticsEnabled)
                    cameraPreviewLauncher.launch(null)
                },
                onSendClick = {
                    val trimmed = promptInput.trim()
                    if (trimmed.isNotEmpty() || state.attachedCoachBitmap != null) {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        promptInput = ""
                        vm.askCoach(trimmed)
                    }
                },
                onVoiceToggle = {
                    val started = voiceState.toggleTapToSpeak()
                    if (started) {
                        HealthHaptics.confirm(view, hapticsEnabled)
                    } else {
                        HealthHaptics.selectionTick(view, hapticsEnabled)
                    }
                },
                onVoiceStart = {
                    if (voiceState.beginHoldToSpeak()) {
                        HealthHaptics.longPress(view, hapticsEnabled)
                    }
                },
                onVoiceStop = {
                    val wasListening = voiceState.isListening
                    voiceState.finishHoldToSpeak()
                    if (wasListening) {
                        HealthHaptics.confirm(view, hapticsEnabled)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
                    .padding(horizontal = HealthSpacing.Lg)
            )

            integratedNavBar?.invoke()
        }
    }

    if (voiceState.showRationaleDialog) {
        AlertDialog(
            onDismissRequest = { voiceState.dismissRationale() },
            title = { Text(stringResource(R.string.insights_voice_rationale_title)) },
            text = { Text(stringResource(R.string.insights_voice_rationale_body)) },
            confirmButton = {
                TextButton(
                    onClick = { voiceState.confirmRationaleAndRequest() },
                    modifier = Modifier.testTag("insights_voice_allow_button")
                ) {
                    Text(stringResource(R.string.insights_voice_allow_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { voiceState.dismissRationale() }) {
                    Text("Not now")
                }
            }
        )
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

@Composable
private fun CoachModeSwitcher(
    selectedMode: CoachModelMode,
    onSelectMode: (CoachModelMode) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        CoachModelMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val bg = if (selected) colors.primaryContainer else Color.Transparent
            val fg = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            val iconRes = if (mode == CoachModelMode.SMART) R.drawable.ic_nav_insights else R.drawable.ic_bolt
            Surface(
                shape = CircleShape,
                color = bg,
                onClick = { onSelectMode(mode) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("coach_mode_${mode.name.lowercase(Locale.US)}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachedPhotoPreviewBar(
    bitmap: Bitmap,
    onSelectSuggestion: (String) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.coach_photo_attached_label),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.coach_photo_attached_label),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "Tap Send or pick a quick question below",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("gemini_coach_remove_photo")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.coach_remove_attachment),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "Explain in a table" to "Read this image and organize the key findings and takeaways into a clean comparison table.",
                    "Check medicine details" to "Summarize the medicine name, purpose, and general timing considerations from this image.",
                    "Meal & nutrition score" to "Estimate the nutritional balance of this meal in a table and how it fits today's wellness goals."
                ).forEach { (chipLabel, promptText) ->
                    AssistChip(
                        onClick = { onSelectSuggestion(promptText) },
                        label = { Text(chipLabel, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IntegratedComposerBar(
    promptInput: String,
    hasAttachedPhoto: Boolean,
    isListening: Boolean,
    onPromptChange: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onTakePhoto: () -> Unit,
    onSendClick: () -> Unit,
    onVoiceToggle: () -> Unit,
    onVoiceStart: () -> Unit,
    onVoiceStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val canSend = promptInput.isNotBlank() || hasAttachedPhoto

    Row(
        modifier = modifier
            .heightIn(min = 54.dp)
            .clip(CircleShape)
            .background(
                if (isListening) colors.tertiaryContainer.copy(alpha = 0.45f)
                else colors.surfaceContainerHigh
            )
            .border(
                width = 1.dp,
                color = if (isListening) colors.tertiary else colors.outlineVariant.copy(alpha = 0.35f),
                shape = CircleShape
            )
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        IconButton(
            onClick = onPickPhoto,
            modifier = Modifier.testTag("gemini_coach_pick_photo")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_photo_library),
                contentDescription = stringResource(R.string.coach_attach_gallery),
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = onTakePhoto,
            modifier = Modifier.testTag("gemini_coach_take_photo")
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_camera),
                contentDescription = stringResource(R.string.coach_attach_camera),
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (promptInput.isEmpty()) {
                Text(
                    text = if (isListening) {
                        stringResource(R.string.insights_voice_listening)
                    } else {
                        stringResource(R.string.coach_composer_placeholder)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = promptInput,
                onValueChange = onPromptChange,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                maxLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (canSend) onSendClick()
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_coach_input")
            )
        }

        val actionBg = when {
            isListening -> colors.tertiary
            canSend -> colors.primary
            else -> colors.secondaryContainer
        }
        val actionTint = when {
            isListening -> colors.onTertiary
            canSend -> colors.onPrimary
            else -> colors.onSecondaryContainer
        }
        val showSendIcon = canSend && !isListening
        val actionDescription = when {
            isListening -> "Stop voice dictation"
            showSendIcon -> "Send prompt (hold for voice)"
            else -> "Tap or hold to speak"
        }

        Box(
            modifier = Modifier
                .size(HealthSpacing.TouchTarget)
                .clip(CircleShape)
                .background(actionBg)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = if (showSendIcon) "Send prompt" else if (isListening) "Stop listening" else "Speak",
                    onLongClickLabel = "Voice dictation",
                    onClick = {
                        if (showSendIcon) {
                            onSendClick()
                        } else {
                            onVoiceToggle()
                        }
                    },
                    onLongClick = {
                        if (isListening) {
                            onVoiceStop()
                        } else {
                            onVoiceStart()
                        }
                    }
                )
                .semantics {
                    contentDescription = actionDescription
                }
                .testTag("gemini_coach_send_button"),
            contentAlignment = Alignment.Center
        ) {
            if (showSendIcon) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = null,
                    tint = actionTint,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = null,
                    tint = actionTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun RecommendationCard(
    rec: InsightRecommendation,
    onOpenTracker: () -> Unit,
    onAskCoach: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isTopFocus = rec.priority == 1
    val iconRes = when (rec.pillar) {
        WellnessPillar.WATER -> R.drawable.ic_nav_water
        WellnessPillar.STEPS -> R.drawable.ic_nav_steps
        WellnessPillar.EXERCISE -> R.drawable.ic_nav_exercise
        WellnessPillar.SLEEP -> R.drawable.ic_nav_sleep
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (isTopFocus) colors.surfaceContainerHigh else colors.surfaceContainer)
            .border(
                width = if (isTopFocus) 1.dp else 0.5.dp,
                color = if (isTopFocus) colors.primary.copy(alpha = 0.28f) else colors.outlineVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(22.dp)
            )
            .expressivePress(onClick = onOpenTracker)
            .padding(HealthSpacing.Lg)
            .testTag("insight_rec_${rec.id}"),
        verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isTopFocus) colors.primaryContainer else colors.secondaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = rec.pillar.label,
                            tint = if (isTopFocus) colors.onPrimaryContainer else colors.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = if (isTopFocus) "#1 ${rec.pillar.label}" else rec.pillar.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isTopFocus) colors.primary else colors.onSurfaceVariant,
                    maxLines = 1
                )
            }

            if (rec.impactLabel.isNotBlank()) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHighest
                ) {
                    Text(
                        text = rec.impactLabel,
                        style = TabularMonoStyle,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (rec.progressRatio > 0f || rec.impactLabel.isNotBlank()) {
            LinearProgressIndicator(
                progress = { rec.progressRatio.coerceIn(0f, 1f) },
                color = if (isTopFocus) colors.primary else colors.tertiary,
                trackColor = colors.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(CircleShape)
            )
        }

        Text(
            text = rec.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface
        )

        Text(
            text = rec.guidance,
            style = MaterialTheme.typography.bodyMedium,
            lineHeight = 20.sp,
            color = colors.onSurface
        )

        if (rec.whyNote.isNotBlank()) {
            Text(
                text = rec.whyNote,
                style = MaterialTheme.typography.bodySmall,
                lineHeight = 18.sp,
                color = colors.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onAskCoach,
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = HealthSpacing.TouchTarget)
                    .testTag("insight_rec_coach_${rec.id}")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_nav_insights),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.recommendations_ask_coach),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }

            if (rec.actionLabel.isNotBlank()) {
                FilledTonalButton(
                    onClick = onOpenTracker,
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = HealthSpacing.TouchTarget)
                        .testTag("insight_rec_action_${rec.id}")
                ) {
                    Text(
                        text = rec.actionLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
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
            .clip(RoundedCornerShape(18.dp))
            .background(if (isUser) colors.primaryContainer else colors.surfaceContainerLow)
            .padding(HealthSpacing.Md),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isUser) "You" else "Health Coach",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isUser) colors.onPrimaryContainer else colors.primary
            )
            Surface(
                shape = CircleShape,
                color = if (isUser) {
                    colors.primary.copy(alpha = 0.14f)
                } else if (message.mode == CoachModelMode.SMART) {
                    colors.tertiaryContainer
                } else {
                    colors.secondaryContainer
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!isUser) {
                        Icon(
                            painter = painterResource(
                                if (message.mode == CoachModelMode.SMART) {
                                    R.drawable.ic_nav_insights
                                } else {
                                    R.drawable.ic_bolt
                                }
                            ),
                            contentDescription = null,
                            tint = if (message.mode == CoachModelMode.SMART) {
                                colors.onTertiaryContainer
                            } else {
                                colors.onSecondaryContainer
                            },
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = if (isUser && message.attachedBitmap != null) {
                            "Photo · ${message.mode.title}"
                        } else {
                            message.mode.badgeLabel
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isUser) {
                            colors.onPrimaryContainer
                        } else if (message.mode == CoachModelMode.SMART) {
                            colors.onTertiaryContainer
                        } else {
                            colors.onSecondaryContainer
                        }
                    )
                }
            }
        }

        if (message.attachedBitmap != null) {
            Image(
                bitmap = message.attachedBitmap.asImageBitmap(),
                contentDescription = stringResource(R.string.coach_photo_attached_label),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        }

        StructuredAiResponse(
            markdown = message.text,
            isUser = isUser
        )
    }
}
