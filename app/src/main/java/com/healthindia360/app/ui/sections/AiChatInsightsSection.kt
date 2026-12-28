package com.healthindia360.app.ui.sections

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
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
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground
import com.projectdown.stack.ui.downIdleCardColor
import java.text.NumberFormat
import java.util.Locale

/**
 * Authoritative clinical AI Insights Section:
 * - Visible `Doses` / `Active` / `Bills` quick summary tiles
 * - Structured **Your Activity Table** sheet backed by `ReadinessResult` & `DailyWellnessSnapshot`
 * - Slim capsule composer with hold-to-speak voice input and single-owner IME padding
 * - Optional integrated bottom navigation pill docked seamlessly under the composer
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

    var promptInput by rememberSaveable { mutableStateOf("") }
    var expandSummary by rememberSaveable { mutableStateOf(false) }
    var showReadinessTableSheet by rememberSaveable { mutableStateOf(false) }

    val voiceState = rememberVoicePromptState { captured ->
        val cleaned = captured.trim()
        if (cleaned.isNotEmpty()) {
            promptInput = cleaned
        }
    }

    val isRefreshing = state.isRefreshing || state.isGeminiInsightsLoading
    val isAiActive = isRefreshing ||
        state.coachState is GeminiCoachUiState.Loading ||
        state.coachState is GeminiCoachUiState.Streaming

    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (wasRefreshing && !isRefreshing) {
            if (state.geminiError != null) {
                HealthHaptics.reject(view, hapticsEnabled)
            } else {
                HealthHaptics.confirm(view, hapticsEnabled)
            }
        }
        wasRefreshing = isRefreshing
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

            // Focal summary & readiness card with vibrant aurora mesh + structured Readiness Table trigger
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
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.surfaceContainer)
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

        // Single-owner bottom footer: slim capsule composer + optional integrated navigation pill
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

            IntegratedComposerBar(
                promptInput = promptInput,
                isListening = voiceState.isListening,
                onPromptChange = { promptInput = it },
                onSendClick = {
                    val trimmed = promptInput.trim()
                    if (trimmed.isNotEmpty()) {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        promptInput = ""
                        vm.askCoach(trimmed)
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
private fun IntegratedComposerBar(
    promptInput: String,
    isListening: Boolean,
    onPromptChange: (String) -> Unit,
    onSendClick: () -> Unit,
    onVoiceStart: () -> Unit,
    onVoiceStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val hasText = promptInput.isNotBlank()

    Row(
        modifier = modifier
            .heightIn(min = 52.dp)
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
            .padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (promptInput.isEmpty()) {
                Text(
                    text = if (isListening) {
                        stringResource(R.string.insights_voice_listening)
                    } else {
                        "Ask about doses, sleep, or bills"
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gemini_coach_input")
            )
        }

        val actionBg = when {
            isListening -> colors.tertiary
            hasText -> colors.primary
            else -> colors.secondaryContainer
        }
        val actionTint = when {
            isListening -> colors.onTertiary
            hasText -> colors.onPrimary
            else -> colors.onSecondaryContainer
        }

        val currentSend by androidx.compose.runtime.rememberUpdatedState(onSendClick)
        val currentVoiceStart by androidx.compose.runtime.rememberUpdatedState(onVoiceStart)
        val currentVoiceStop by androidx.compose.runtime.rememberUpdatedState(onVoiceStop)
        val currentHasText by androidx.compose.runtime.rememberUpdatedState(hasText)

        Box(
            modifier = Modifier
                .size(HealthSpacing.TouchTarget)
                .clip(CircleShape)
                .background(actionBg)
                .pointerInput(Unit) {
                    var longPressTriggered = false
                    detectTapGestures(
                        onTap = {
                            if (currentHasText) {
                                currentSend()
                            }
                        },
                        onLongPress = {
                            longPressTriggered = true
                            currentVoiceStart()
                        },
                        onPress = {
                            longPressTriggered = false
                            try {
                                tryAwaitRelease()
                            } finally {
                                if (longPressTriggered) {
                                    longPressTriggered = false
                                    currentVoiceStop()
                                }
                            }
                        }
                    )
                }
                .testTag("gemini_coach_send_button"),
            contentAlignment = Alignment.Center
        ) {
            if (hasText && !isListening) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send prompt (hold for voice)",
                    tint = actionTint,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = "Hold to speak",
                    tint = actionTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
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

@Composable
private fun RecommendationCard(
    rec: InsightRecommendation,
    onAction: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceContainer)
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
            .clip(RoundedCornerShape(16.dp))
            .background(if (isUser) colors.primaryContainer else colors.surfaceContainerLow)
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
