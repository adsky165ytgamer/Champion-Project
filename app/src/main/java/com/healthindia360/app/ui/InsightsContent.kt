package com.healthindia360.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.healthindia360.app.R
import com.healthindia360.app.ui.components.HeroReadinessCard
import com.healthindia360.app.ui.components.InsightActionCard
import com.healthindia360.app.ui.components.SevenDayBalanceStrip
import com.projectdown.stack.adaptive.AdaptiveUiSpec
import com.projectdown.stack.optimizer.AnimationBudget

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InsightsContent(
    vm: InsightsViewModel,
    adaptiveSpec: AdaptiveUiSpec,
    onNavigateToTab: (Int) -> Unit
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var coachPromptInput by rememberSaveable { mutableStateOf("") }
    val horizontalPad = if (adaptiveSpec.recommendedColumns > 1) 24.dp else 16.dp
    val useTwoColumnCards = adaptiveSpec.recommendedColumns >= 2 && !adaptiveSpec.isLargeFontScale

    val quickCoachPrompts = listOf(
        "How can I hit my water & step goals today?",
        "Analyze my sleep & workout recovery",
        "Suggest a quick 15-min evening routine"
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 920.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "AI Daily Insights",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (state.report.generatedAt.isNotBlank()) {
                            "Updated ${state.report.generatedAt}  ·  ${state.report.source.label}"
                        } else {
                            state.report.source.label
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                AssistChip(
                    onClick = { vm.forceRefresh() },
                    leadingIcon = {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = {
                        Text(
                            if (state.isRefreshing) "Updating" else "Refresh",
                            maxLines = 1
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("insights_refresh_button")
                )
            }

            HeroReadinessCard(
                report = state.report,
                snapshot = state.snapshot,
                animationBudget = adaptiveSpec.animationBudget,
                isLargeFontScale = adaptiveSpec.isLargeFontScale
            )

            // Gemini Daily Summary / Live Status / Error Surface
            if (state.isGeminiInsightsLoading || state.geminiSummary.isNotBlank() || state.geminiError != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (state.geminiError != null) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        }
                    ),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(
                            if (adaptiveSpec.animationBudget == AnimationBudget.NONE) snap() else tween(180)
                        )
                        .testTag("gemini_insights_summary_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_nav_insights),
                                contentDescription = null,
                                tint = if (state.geminiError != null) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                when {
                                    state.isGeminiInsightsLoading -> "Gemini Wellness Analysis"
                                    state.geminiError != null -> "Gemini AI Unavailable"
                                    else -> "Gemini Daily Analysis"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (state.geminiError != null) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }

                        if (state.isGeminiInsightsLoading) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                "Personalizing your daily insights with Gemini...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        } else if (state.geminiError != null) {
                            Text(
                                state.geminiError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                OutlinedButton(
                                    onClick = { vm.forceRefresh() },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("gemini_insights_retry_button")
                                ) {
                                    Text("Retry Gemini")
                                }
                            }
                        } else {
                            Text(
                                state.geminiSummary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            Text(
                "Recommended Actions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            if (useTwoColumnCards) {
                state.report.recommendations.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { rec ->
                            InsightActionCard(
                                recommendation = rec,
                                isLargeFontScale = adaptiveSpec.isLargeFontScale,
                                onAction = onNavigateToTab,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.report.recommendations.forEach { rec ->
                        InsightActionCard(
                            recommendation = rec,
                            isLargeFontScale = adaptiveSpec.isLargeFontScale,
                            onAction = onNavigateToTab
                        )
                    }
                }
            }

            // Interactive Multi-Turn Gemini Wellness Coach with Modes, Multimodal Attachments & Structured Tables
            val context = androidx.compose.ui.platform.LocalContext.current
            val imagePickerLauncher = rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
            ) { uri ->
                if (uri != null) {
                    val bitmap = runCatching {
                        val stream = context.contentResolver.openInputStream(uri)
                        android.graphics.BitmapFactory.decodeStream(stream)
                    }.getOrNull()
                    if (bitmap != null) {
                        vm.setAttachedCoachBitmap(bitmap)
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        if (adaptiveSpec.animationBudget == AnimationBudget.NONE) snap() else tween(180)
                    )
                    .testTag("gemini_coach_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Gemini Health Coach Pro",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Intelligent multi-turn guidance with mode switching & photo input",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.coachMessages.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { vm.clearCoachChat() },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Clear")
                            }
                        }
                    }

                    // Mode Selector Row (Standard vs Smart)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.FilterChip(
                            selected = state.coachMode == com.healthindia360.app.ai.CoachModelMode.STANDARD,
                            onClick = { vm.setCoachMode(com.healthindia360.app.ai.CoachModelMode.STANDARD) },
                            label = { Text("Standard Mode (Fast)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                        androidx.compose.material3.FilterChip(
                            selected = state.coachMode == com.healthindia360.app.ai.CoachModelMode.SMART,
                            onClick = { vm.setCoachMode(com.healthindia360.app.ai.CoachModelMode.SMART) },
                            label = { Text("Smart Mode (Deep)") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickCoachPrompts.forEachIndexed { idx, prompt ->
                            AssistChip(
                                onClick = {
                                    coachPromptInput = ""
                                    vm.askCoach(prompt)
                                },
                                label = {
                                    Text(
                                        prompt,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("gemini_quick_prompt_$idx")
                            )
                        }
                    }

                    if (state.coachMessages.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.coachMessages.forEach { msg ->
                                val isUser = msg.role == "user"
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isUser) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLowest
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            if (isUser) "You" else "Gemini Coach (${if (state.coachMode == com.healthindia360.app.ai.CoachModelMode.SMART) "Smart" else "Standard"})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isUser) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                        StructuredMessageText(text = msg.text, isUser = isUser)
                                    }
                                }
                            }
                        }
                    }

                    when (val coach = state.coachState) {
                        GeminiCoachUiState.Idle,
                        is GeminiCoachUiState.Success -> Unit
                        GeminiCoachUiState.Loading -> {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    "Gemini Coach is analyzing your health metrics...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        is GeminiCoachUiState.Streaming -> {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "Gemini Coach",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    StructuredMessageText(text = coach.text, isUser = false)
                                }
                            }
                        }
                        is GeminiCoachUiState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("gemini_coach_error")
                            ) {
                                Text(
                                    coach.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // Attached image preview if present
                    if (state.attachedCoachBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    androidx.compose.foundation.Image(
                                        bitmap = state.attachedCoachBitmap!!.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Text(
                                        "Photo attached for analysis",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                androidx.compose.material3.IconButton(
                                    onClick = { vm.clearAttachedCoachBitmap() }
                                ) {
                                    Icon(
                                        androidx.compose.material.icons.Icons.Filled.Close,
                                        contentDescription = "Remove attached photo"
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.material3.IconButton(
                            onClick = {
                                imagePickerLauncher.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = "Attach photo or report",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedTextField(
                            value = coachPromptInput,
                            onValueChange = { coachPromptInput = it },
                            label = { Text("Ask about health, labs, sleep, diet...") },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("gemini_coach_input")
                        )
                        FilledTonalButton(
                            onClick = {
                                val text = coachPromptInput.trim()
                                if (text.isNotEmpty() || state.attachedCoachBitmap != null) {
                                    coachPromptInput = ""
                                    vm.askCoach(text)
                                }
                            },
                            enabled = (coachPromptInput.isNotBlank() || state.attachedCoachBitmap != null) &&
                                state.coachState !is GeminiCoachUiState.Loading,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("gemini_coach_send_button")
                        ) {
                            Text("Ask")
                        }
                    }
                }
            }

            SevenDayBalanceStrip(
                points = state.sevenDayBalance,
                isLargeFontScale = adaptiveSpec.isLargeFontScale
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Trackers stay on-device; AI insights and coach are powered by Gemini via Firebase AI Logic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun StructuredMessageText(text: String, isUser: Boolean) {
    val lines = text.lines()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        var inTable = false
        val tableRows = mutableListOf<List<String>>()

        lines.forEach { rawLine ->
            val line = rawLine.trim()
            if (line.startsWith("|") && line.endsWith("|")) {
                inTable = true
                val cells = line.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                if (cells.isNotEmpty() && !cells.all { it.contains("---") }) {
                    tableRows.add(cells)
                }
            } else {
                if (inTable && tableRows.isNotEmpty()) {
                    TableCard(rows = tableRows, isUser = isUser)
                    tableRows.clear()
                    inTable = false
                }
                if (line.isNotEmpty()) {
                    val formatted = when {
                        line.startsWith("### ") -> line.removePrefix("### ").trim()
                        line.startsWith("## ") -> line.removePrefix("## ").trim()
                        line.startsWith("# ") -> line.removePrefix("# ").trim()
                        line.startsWith("* ") || line.startsWith("- ") -> "• " + line.substring(2).trim()
                        else -> line
                    }
                    val isHeading = line.startsWith("#")
                    Text(
                        text = formatted,
                        style = if (isHeading) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isHeading || line.startsWith("*") || line.startsWith("-")) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isUser) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }
        }
        if (inTable && tableRows.isNotEmpty()) {
            TableCard(rows = tableRows, isUser = isUser)
        }
    }
}

@Composable
fun TableCard(rows: List<List<String>>, isUser: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            rows.forEachIndexed { idx, row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    row.forEach { cell ->
                        Text(
                            text = cell,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
