package com.healthindia360.app.ui.workspaces

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.ui.GeminiCoachUiState
import com.healthindia360.app.ui.InsightsViewModel
import com.healthindia360.app.ui.MedicineUiState
import com.healthindia360.app.ui.theme.HealthColors
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.PassiveGeminiGlowBackdrop
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.passiveGeminiGlow
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.optimizer.AnimationBudget
import java.util.Locale

/**
 * Workspace 4 — AI Chat Insights (Zero-White Dark OLED + Passive Blurred Gemini Glow).
 * Strict 16dp outer / 12dp gap / 16dp card rhythm, uniform 40dp icon rails (24dp glyph),
 * equal-height summary cards, stripped filler copy, and glowing composer.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatInsightsWorkspace(
    vm: InsightsViewModel,
    medicineState: MedicineUiState,
    adaptiveSpec: AdaptiveUiSpec,
    onNavigateToFitness: (Int) -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    var promptInput by rememberSaveable { mutableStateOf("") }
    val budget = adaptiveSpec.animationBudget
    val isAiActive = state.isGeminiInsightsLoading ||
        state.coachState is GeminiCoachUiState.Loading ||
        state.coachState is GeminiCoachUiState.Streaming

    val quickChips = listOf("Doses", "Checks", "Bills", "Sleep")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HealthColors.Background)
    ) {
        // Blurred ambient Gemini glow behind header
        PassiveGeminiGlowBackdrop(
            isPulsing = isAiActive,
            intensity = if (isAiActive) 0.16f else 0.13f,
            animationBudget = budget,
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .align(Alignment.TopCenter)
        )

        // Blurred ambient Gemini glow behind bottom composer
        PassiveGeminiGlowBackdrop(
            isPulsing = isAiActive,
            intensity = if (isAiActive) 0.16f else 0.10f,
            animationBudget = budget,
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .align(Alignment.BottomCenter)
        )

        Column(
            modifier = Modifier.fillMaxSize(),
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
                // Hero Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HeroShape)
                        .background(HealthColors.SurfaceLow)
                        .passiveGeminiGlow(
                            isPulsing = isAiActive,
                            intensity = if (isAiActive) 0.16f else 0.12f,
                            animationBudget = budget
                        )
                        .border(1.dp, HealthColors.OutlineVariant, HeroShape)
                        .padding(HealthSpacing.Lg)
                        .animateContentSize(if (budget == AnimationBudget.NONE) snap() else tween(180))
                        .testTag("insights_hero_card"),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconTile40(
                            iconRes = R.drawable.ic_nav_insights,
                            contentDescription = "AI Insights",
                            tint = HealthColors.Tertiary,
                            container = HealthColors.TertiaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "AI Insights",
                                style = MaterialTheme.typography.titleMedium,
                                color = HealthColors.OnSurface,
                                maxLines = 1
                            )
                            Text(
                                text = "${state.report.readinessScore}/100 · ${state.report.source.label}",
                                style = TabularMonoStyle,
                                color = HealthColors.Tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = HealthColors.SurfaceHighest,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.forceRefresh()
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .testTag("insights_refresh_button")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Refresh",
                                    tint = HealthColors.Primary,
                                    modifier = Modifier.size(HealthSpacing.IconSize)
                                )
                            }
                        }
                    }

                    if (state.isGeminiInsightsLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = HealthColors.Tertiary,
                            trackColor = HealthColors.SurfaceHighest
                        )
                    }

                    Text(
                        text = when {
                            state.geminiSummary.isNotBlank() -> state.geminiSummary
                            state.geminiError != null -> state.geminiError.orEmpty()
                            else -> state.report.headline
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.geminiError != null) HealthColors.Error else HealthColors.OnSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Equal-height Structured Summary Cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                ) {
                    StructuredInsightMiniCard(
                        label = "Doses",
                        value = "${medicineState.takenTodayCount}/${medicineState.reminders.size}",
                        accent = HealthColors.MintAccent,
                        container = HealthColors.MintContainer,
                        iconRes = R.drawable.ic_bento_reminder,
                        modifier = Modifier.weight(1f)
                    )
                    StructuredInsightMiniCard(
                        label = "Active",
                        value = "${medicineState.activeReminderCount}",
                        accent = HealthColors.Secondary,
                        container = HealthColors.SecondaryContainer,
                        iconRes = R.drawable.ic_bento_ocr,
                        modifier = Modifier.weight(1f)
                    )
                    StructuredInsightMiniCard(
                        label = "Bills",
                        value = "₹${String.format(Locale.US, "%.0f", medicineState.totalBillsInr)}",
                        accent = HealthColors.AmberAccent,
                        container = HealthColors.AmberContainer,
                        iconRes = R.drawable.ic_bento_bill,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Compact 1-word Quick Chips
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    quickChips.forEachIndexed { idx, chip ->
                        Surface(
                            shape = CircleShape,
                            color = HealthColors.SurfaceContainer,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                vm.askCoach(chip)
                            },
                            modifier = Modifier
                                .heightIn(min = HealthSpacing.TouchTarget)
                                .border(1.dp, HealthColors.OutlineVariant, CircleShape)
                                .testTag("gemini_quick_prompt_$idx")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = chip,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = HealthColors.OnSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Conversation Thread
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_coach_card"),
                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    if (state.coachMessages.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chat",
                                style = MaterialTheme.typography.titleSmall,
                                color = HealthColors.OnSurfaceVariant
                            )
                            Surface(
                                shape = CircleShape,
                                color = HealthColors.SurfaceContainer,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    vm.clearCoachChat()
                                },
                                modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text("Clear", style = MaterialTheme.typography.labelMedium, color = HealthColors.OnSurfaceVariant)
                                }
                            }
                        }
                        state.coachMessages.forEach { msg ->
                            val isUser = msg.role == "user"
                            ChatBubbleDark(
                                speaker = if (isUser) "YOU" else "AI",
                                text = msg.text,
                                isUser = isUser
                            )
                        }
                    }

                    when (val coach = state.coachState) {
                        GeminiCoachUiState.Idle,
                        is GeminiCoachUiState.Success -> Unit
                        GeminiCoachUiState.Loading -> {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = HealthColors.SurfaceLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .passiveGeminiGlow(isPulsing = true, intensity = 0.15f, animationBudget = budget)
                                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(HealthSpacing.Lg),
                                    verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                                ) {
                                    Text("Thinking...", style = TabularMonoStyle, color = HealthColors.CyanAccent)
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape),
                                        color = HealthColors.CyanAccent,
                                        trackColor = HealthColors.SurfaceHighest
                                    )
                                }
                            }
                        }
                        is GeminiCoachUiState.Streaming -> {
                            ChatBubbleDark(speaker = "AI", text = coach.text, isUser = false)
                        }
                        is GeminiCoachUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = HealthColors.ErrorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, HealthColors.Error.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .testTag("gemini_coach_error")
                            ) {
                                Text(
                                    text = coach.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HealthColors.OnErrorContainer,
                                    modifier = Modifier.padding(HealthSpacing.Lg)
                                )
                            }
                        }
                    }
                }

                // Compact Action Rail
                if (state.report.recommendations.isNotEmpty()) {
                    Text(
                        text = "Actions",
                        style = MaterialTheme.typography.titleSmall,
                        color = HealthColors.OnSurface
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)) {
                        state.report.recommendations.take(2).forEach { rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(HealthColors.SurfaceContainer)
                                    .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
                                    .heightIn(min = 64.dp)
                                    .padding(HealthSpacing.Lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(HealthSpacing.IconContainerSize)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(HealthColors.PrimaryContainer)
                                ) {
                                    Text(
                                        text = rec.pillar.label.take(2).uppercase(),
                                        style = TabularMonoStyle,
                                        color = HealthColors.Primary
                                    )
                                }
                                Text(
                                    text = rec.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HealthColors.OnSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = HealthColors.SurfaceHigh,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onNavigateToFitness(rec.targetTab)
                                    },
                                    modifier = Modifier.heightIn(min = HealthSpacing.TouchTarget)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = "Open",
                                            tint = HealthColors.OnSurfaceVariant,
                                            modifier = Modifier.size(HealthSpacing.IconSize)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(HealthSpacing.Sm))
            }

            // Floating Glowing Bottom Composer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 860.dp)
                    .padding(horizontal = HealthSpacing.Lg, vertical = HealthSpacing.Md)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(HealthColors.SurfaceContainer)
                        .passiveGeminiGlow(
                            isPulsing = isAiActive,
                            intensity = if (isAiActive) 0.16f else 0.10f,
                            animationBudget = budget
                        )
                        .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(26.dp))
                        .padding(horizontal = HealthSpacing.Sm, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    OutlinedTextField(
                        value = promptInput,
                        onValueChange = { promptInput = it },
                        placeholder = {
                            Text(
                                "Ask AI...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = HealthColors.OnSurfaceVariant
                            )
                        },
                        singleLine = false,
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedTextColor = HealthColors.OnSurface,
                            unfocusedTextColor = HealthColors.OnSurface,
                            cursorColor = HealthColors.Primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("gemini_coach_input")
                    )

                    IconButton(
                        onClick = {
                            val trimmed = promptInput.trim()
                            if (trimmed.isNotEmpty()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                promptInput = ""
                                vm.askCoach(trimmed)
                            }
                        },
                        enabled = promptInput.isNotBlank() && state.coachState !is GeminiCoachUiState.Loading,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (promptInput.isNotBlank()) HealthColors.SurfaceHighest else HealthColors.SurfaceHigh
                            )
                            .testTag("gemini_coach_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (promptInput.isNotBlank()) HealthColors.Primary else HealthColors.OnSurfaceVariant,
                            modifier = Modifier.size(HealthSpacing.IconSize)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StructuredInsightMiniCard(
    label: String,
    value: String,
    accent: Color,
    container: Color,
    iconRes: Int,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(HealthColors.SurfaceContainer)
            .border(1.dp, HealthColors.OutlineVariant, RoundedCornerShape(18.dp))
            .padding(HealthSpacing.Md),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        IconTile40(
            iconRes = iconRes,
            contentDescription = label,
            tint = accent,
            container = container
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = HealthColors.OnSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = HealthColors.OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChatBubbleDark(
    speaker: String,
    text: String,
    isUser: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (isUser) HealthColors.PrimaryContainer else HealthColors.SurfaceContainer)
            .border(
                1.dp,
                if (isUser) HealthColors.Primary.copy(alpha = 0.25f) else HealthColors.OutlineVariant,
                RoundedCornerShape(18.dp)
            )
            .padding(HealthSpacing.Lg),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = speaker,
            style = TabularMonoStyle,
            color = if (isUser) HealthColors.Primary else HealthColors.Tertiary
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = HealthColors.OnSurface
        )
    }
}
