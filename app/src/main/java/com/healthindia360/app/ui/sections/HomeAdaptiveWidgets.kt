package com.healthindia360.app.ui.sections

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.MedicineReminder
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.WidgetSizeTier
import com.healthindia360.app.ui.InsightsUiState
import com.healthindia360.app.ui.components.ActionPill
import com.healthindia360.app.ui.theme.HealthHaptics
import com.healthindia360.app.ui.theme.HealthSpacing
import com.healthindia360.app.ui.theme.KpiNumericStyle
import com.healthindia360.app.ui.theme.LocalHapticsEnabled
import com.healthindia360.app.ui.theme.LocalIsDarkTheme
import com.healthindia360.app.ui.theme.TabularMonoStyle
import com.healthindia360.app.ui.theme.expressivePress
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground
import com.projectdown.stack.ui.downAuroraBarBrush
import com.projectdown.stack.ui.downIdleCardColor
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Compact 1×1 square tile showing an icon badge and a single bold key metric.
 * Keeps visual polish consistent with active aurora mesh vs. dim idle state.
 */
@Composable
private fun CompactSquareTile(
    title: String,
    compactValue: String,
    progress: Float,
    iconRes: Int,
    accent: Color,
    accentB: Color,
    accentC: Color,
    iconTint: Color,
    container: Color,
    badgeShape: Shape,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isActive = progress > 0f
    Column(
        modifier = modifier
            .fillMaxSize()
            .auroraMeshBackground(
                accentA = accent,
                accentB = accentB,
                accentC = accentC,
                shape = RoundedCornerShape(22.dp),
                active = isActive,
                intensity = if (progress >= 1f) 0.85f else 0.72f,
                animationBudget = animationBudget
            )
            .expressivePress(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(badgeShape)
                .background(if (isActive) container else colors.surfaceContainerHigh.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = title,
                tint = if (isActive) iconTint else colors.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = compactValue,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isActive) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Adaptive Readiness Score widget supporting 1×1 compact ring, horizontal slim bar,
 * vertical narrow card, medium hero, and full-width hero with quick actions.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdaptiveReadinessWidget(
    sizeTier: WidgetSizeTier,
    readinessScore: Int,
    statusLabel: String,
    animationBudget: AnimationBudget,
    onQuickAddWater250: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAiInsights: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val isDark = LocalIsDarkTheme.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val readinessRatio = (readinessScore / 100f).coerceIn(0f, 1f)
    val scoreText = ReadinessFormatter.formatScore(readinessScore)

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = colors.tertiary,
                        shape = RoundedCornerShape(22.dp),
                        active = true,
                        intensity = if (readinessRatio > 0f) 0.88f else 0.55f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(10.dp)
                    .testTag("dashboard_summary_card"),
                contentAlignment = Alignment.Center
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(
                        progress = { readinessRatio },
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest.copy(alpha = if (isDark) 0.70f else 0.72f),
                        modifier = Modifier.size(62.dp)
                    )
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }
            }
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = colors.tertiary,
                        shape = RoundedCornerShape(24.dp),
                        active = true,
                        intensity = if (readinessRatio > 0f) 0.86f else 0.52f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(horizontal = HealthSpacing.Md, vertical = HealthSpacing.Sm)
                    .testTag("dashboard_summary_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                Box(modifier = Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(
                        progress = { readinessRatio },
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest.copy(alpha = if (isDark) 0.70f else 0.72f),
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Readiness",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ActionPill(
                    label = "+250 ml",
                    accent = semantics.onInfoContainer,
                    container = semantics.infoContainer,
                    iconVector = Icons.Filled.Add,
                    onClick = {
                        HealthHaptics.confirm(view, hapticsEnabled)
                        onQuickAddWater250()
                    },
                    modifier = Modifier.testTag("quick_add_water_chip")
                )
            }
        }

        WidgetSizeTier.VERTICAL_SLIM -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = colors.tertiary,
                        shape = RoundedCornerShape(24.dp),
                        active = true,
                        intensity = 0.85f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(10.dp)
                    .testTag("dashboard_summary_card"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Ready",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    maxLines = 1
                )
                Box(modifier = Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(
                        progress = { readinessRatio },
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest.copy(alpha = if (isDark) 0.70f else 0.72f),
                        modifier = Modifier.fillMaxSize()
                    )
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            val isExpanded = sizeTier == WidgetSizeTier.EXPANDED
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = colors.tertiary,
                        shape = RoundedCornerShape(28.dp),
                        active = true,
                        intensity = if (readinessRatio > 0f) 0.90f else 0.55f,
                        animationBudget = animationBudget
                    )
                    .padding(horizontal = HealthSpacing.Lg, vertical = 14.dp)
                    .testTag("dashboard_summary_card"),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isExpanded) HealthSpacing.Lg else HealthSpacing.Md)
                ) {
                    Box(
                        modifier = Modifier.size(if (isExpanded) 78.dp else 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularWavyProgressIndicator(
                            progress = { readinessRatio },
                            color = colors.primary,
                            trackColor = colors.surfaceContainerHighest.copy(alpha = if (isDark) 0.70f else 0.72f),
                            modifier = Modifier.fillMaxSize()
                        )
                        Text(
                            text = scoreText,
                            style = if (isExpanded) KpiNumericStyle else MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (isExpanded) "Readiness score" else "Readiness",
                            style = if (isExpanded) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isExpanded) {
                            Text(
                                text = stringResource(
                                    R.string.readiness_score_today,
                                    scoreText,
                                    ReadinessFormatter.formatScore(100)
                                ),
                                style = TabularMonoStyle,
                                color = colors.primary
                            )
                        }
                    }
                }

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
                    if (isExpanded) {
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
            }
        }
    }
}

/**
 * Adaptive KPI Metric card (Doses, Activity, Hydration, Bills) morphing smoothly between
 * 1×1 compact square, horizontal slim bar, vertical narrow column, medium card, and expanded card.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdaptiveKpiWidget(
    sizeTier: WidgetSizeTier,
    title: String,
    value: String,
    compactValue: String,
    subtitle: String,
    progress: Float,
    iconRes: Int,
    accent: Color,
    accentB: Color,
    accentC: Color,
    iconTint: Color,
    container: Color,
    badgeShape: Shape,
    animationBudget: AnimationBudget,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isActive = progress > 0f
    val colorSpec = when (animationBudget) {
        AnimationBudget.NONE -> snap<Color>()
        AnimationBudget.REDUCED -> spring(stiffness = 500f, dampingRatio = 0.9f)
        AnimationBudget.FULL -> spring(stiffness = 300f, dampingRatio = 0.85f)
    }
    val badgeBg by animateColorAsState(
        targetValue = if (isActive) container else colors.surfaceContainerHigh.copy(alpha = 0.72f),
        animationSpec = colorSpec,
        label = "adaptiveKpiBadgeBg"
    )
    val badgeTint by animateColorAsState(
        targetValue = if (isActive) iconTint else colors.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "adaptiveKpiBadgeTint"
    )
    val valueInk by animateColorAsState(
        targetValue = if (isActive) colors.onSurface else colors.onSurfaceVariant,
        animationSpec = colorSpec,
        label = "adaptiveKpiValueInk"
    )

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = title,
                compactValue = compactValue,
                progress = progress,
                iconRes = iconRes,
                accent = accent,
                accentB = accentB,
                accentC = accentC,
                iconTint = iconTint,
                container = container,
                badgeShape = badgeShape,
                animationBudget = animationBudget,
                onClick = onClick,
                modifier = modifier
            )
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = accent,
                        accentB = accentB,
                        accentC = accentC,
                        shape = RoundedCornerShape(22.dp),
                        active = isActive,
                        intensity = if (progress >= 1f) 0.80f else 0.70f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onClick)
                    .padding(horizontal = HealthSpacing.Md, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                IconTile40(
                    iconRes = iconRes,
                    contentDescription = title,
                    tint = badgeTint,
                    container = badgeBg,
                    shape = badgeShape
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isActive) colors.onSurface else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = valueInk,
                            maxLines = 1
                        )
                    }
                    DownAuroraProgressBar(
                        progress = progress,
                        accentA = accent,
                        accentB = accentB,
                        accentC = accentC,
                        height = 6.dp,
                        animationBudget = animationBudget,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        WidgetSizeTier.VERTICAL_SLIM -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = accent,
                        accentB = accentB,
                        accentC = accentC,
                        shape = RoundedCornerShape(22.dp),
                        active = isActive,
                        intensity = if (progress >= 1f) 0.82f else 0.70f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onClick)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                IconTile40(
                    iconRes = iconRes,
                    contentDescription = title,
                    tint = badgeTint,
                    container = badgeBg,
                    shape = badgeShape
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = compactValue,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = valueInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                DownAuroraProgressBar(
                    progress = progress,
                    accentA = accent,
                    accentB = accentB,
                    accentC = accentC,
                    height = 6.dp,
                    animationBudget = animationBudget,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = accent,
                        accentB = accentB,
                        accentC = accentC,
                        shape = RoundedCornerShape(24.dp),
                        active = isActive,
                        intensity = if (progress >= 1f) 0.80f else 0.72f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onClick)
                    .padding(HealthSpacing.Lg),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                ) {
                    IconTile40(
                        iconRes = iconRes,
                        contentDescription = title,
                        tint = badgeTint,
                        container = badgeBg,
                        shape = badgeShape
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isActive) colors.onSurface else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = value,
                        style = KpiNumericStyle,
                        color = valueInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    DownAuroraProgressBar(
                        progress = progress,
                        accentA = accent,
                        accentB = accentB,
                        accentC = accentC,
                        height = 8.dp,
                        animationBudget = animationBudget,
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
        }
    }
}

/**
 * Adaptive "Your Activity Table" widget placed directly on Home showing live pillar progress
 * and readiness total; tapping opens the full Insights / Your Activity Table view.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdaptiveActivityTableWidget(
    sizeTier: WidgetSizeTier,
    insightsState: InsightsUiState,
    waterRatio: Float,
    stepsRatio: Float,
    exerciseMinutes: Int,
    sleepHours: Double,
    animationBudget: AnimationBudget,
    onOpenAiInsights: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val totalScoreText = ReadinessFormatter.formatScoreOutOf100(insightsState.readinessResult.score)
    val shortScore = ReadinessFormatter.formatScore(insightsState.readinessResult.score)

    val rows = remember(waterRatio, stepsRatio, exerciseMinutes, sleepHours) {
        listOf(
            Triple("Hydration", "${(waterRatio * 100).roundToInt()}%", waterRatio),
            Triple("Steps", "${(stepsRatio * 100).roundToInt()}%", stepsRatio),
            Triple("Exercise", "${exerciseMinutes}m", (exerciseMinutes / 30f).coerceIn(0f, 1f)),
            Triple("Sleep", SleepMath.formatHours(sleepHours), (sleepHours / 8.0).toFloat().coerceIn(0f, 1f))
        )
    }

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = "Table",
                compactValue = shortScore,
                progress = (insightsState.readinessResult.score / 100.0).toFloat().coerceIn(0f, 1f),
                iconRes = R.drawable.ic_table_chart,
                accent = colors.tertiary,
                accentB = colors.primary,
                accentC = semantics.info,
                iconTint = colors.onTertiaryContainer,
                container = colors.tertiaryContainer,
                badgeShape = RoundedCornerShape(10.dp),
                animationBudget = animationBudget,
                onClick = onOpenAiInsights,
                modifier = modifier.testTag("home_activity_table_card")
            )
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.tertiary,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(22.dp),
                        active = true,
                        intensity = 0.34f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(horizontal = HealthSpacing.Md, vertical = 10.dp)
                    .testTag("home_activity_table_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Md)
            ) {
                IconTile40(
                    iconRes = R.drawable.ic_table_chart,
                    contentDescription = stringResource(R.string.insights_activity_table_title),
                    tint = colors.onTertiaryContainer,
                    container = colors.tertiaryContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.insights_activity_table_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Score $totalScoreText · ${insightsState.readinessResult.statusLabel}",
                        style = TabularMonoStyle,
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
        }

        WidgetSizeTier.VERTICAL_SLIM -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.tertiary,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(22.dp),
                        active = true,
                        intensity = 0.36f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(10.dp)
                    .testTag("home_activity_table_card"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Table",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                rows.forEach { (label, _, ratio) ->
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = label.take(5),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                        DownAuroraProgressBar(
                            progress = ratio,
                            accentA = colors.tertiary,
                            accentB = colors.primary,
                            accentC = semantics.info,
                            height = 4.dp,
                            animationBudget = animationBudget,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = totalScoreText,
                    style = TabularMonoStyle,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary
                )
            }
        }

        WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            val isExpanded = sizeTier == WidgetSizeTier.EXPANDED
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.tertiary,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(24.dp),
                        active = true,
                        intensity = 0.30f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(HealthSpacing.Lg)
                    .testTag("home_activity_table_card"),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_table_chart),
                            contentDescription = stringResource(R.string.insights_activity_table_title),
                            tint = colors.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (isExpanded) {
                                stringResource(R.string.insights_activity_table_title)
                            } else {
                                "Activity Table"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer
                    ) {
                        Text(
                            text = totalScoreText,
                            style = TabularMonoStyle,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEachIndexed { idx, (label, metric, ratio) ->
                        val barAccent = when (idx) {
                            0 -> semantics.info
                            1 -> colors.primary
                            2 -> semantics.positive
                            else -> colors.tertiary
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurface,
                                maxLines = 1,
                                modifier = Modifier.weight(0.34f)
                            )
                            DownAuroraProgressBar(
                                progress = ratio,
                                accentA = barAccent,
                                accentB = colors.primary,
                                accentC = semantics.info,
                                height = 6.dp,
                                animationBudget = animationBudget,
                                modifier = Modifier.weight(0.46f)
                            )
                            Text(
                                text = metric,
                                style = TabularMonoStyle,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.weight(0.20f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Adaptive 7-day balance interactive chart widget.
 */
@Composable
internal fun AdaptiveSevenDayBalanceWidget(
    sizeTier: WidgetSizeTier,
    points: List<DayBalancePoint>,
    sleepLabel: String,
    animationBudget: AnimationBudget,
    onOpenBreakdownSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val isDark = LocalIsDarkTheme.current
    val view = LocalView.current
    val hapticsEnabled = LocalHapticsEnabled.current

    var selectedIdx by rememberSaveable(points.size) { mutableIntStateOf(points.lastIndex.coerceAtLeast(0)) }
    val selected = points.getOrNull(selectedIdx)
    val averagePillars = remember(points) {
        if (points.isEmpty()) 0f else points.map { it.activePillars }.average().toFloat()
    }
    val hasPoints = points.isNotEmpty()
    val avgShort = String.format(Locale.US, "%.1f/4", averagePillars)

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = "7-day",
                compactValue = avgShort,
                progress = (averagePillars / 4f).coerceIn(0f, 1f),
                iconRes = R.drawable.ic_nav_sleep,
                accent = colors.primary,
                accentB = semantics.info,
                accentC = semantics.positive,
                iconTint = colors.onPrimaryContainer,
                container = colors.primaryContainer,
                badgeShape = RoundedCornerShape(10.dp),
                animationBudget = animationBudget,
                onClick = onOpenBreakdownSheet,
                modifier = modifier.testTag("seven_day_report_card")
            )
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = semantics.positive,
                        shape = RoundedCornerShape(22.dp),
                        active = hasPoints,
                        intensity = 0.28f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenBreakdownSheet)
                    .padding(horizontal = HealthSpacing.Md, vertical = 10.dp)
                    .testTag("seven_day_report_card"),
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
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Text(
                    text = "$avgShort · $sleepLabel",
                    style = TabularMonoStyle,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        WidgetSizeTier.VERTICAL_SLIM, WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            val isExpanded = sizeTier == WidgetSizeTier.EXPANDED
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = semantics.positive,
                        shape = RoundedCornerShape(24.dp),
                        active = hasPoints,
                        intensity = 0.28f,
                        animationBudget = animationBudget
                    )
                    .padding(if (isExpanded) HealthSpacing.Lg else HealthSpacing.Md),
                verticalArrangement = Arrangement.SpaceBetween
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
                        horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DateRange,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (sizeTier == WidgetSizeTier.VERTICAL_SLIM) "7-day" else "7-day balance",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (sizeTier != WidgetSizeTier.VERTICAL_SLIM) {
                        Text(
                            text = if (isExpanded) "$avgShort avg · $sleepLabel" else avgShort,
                            style = TabularMonoStyle,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                if (points.isNotEmpty()) {
                    val activeBarBrush = downAuroraBarBrush(
                        isDark = isDark,
                        accentA = colors.primary,
                        accentB = semantics.info,
                        accentC = colors.tertiary,
                        vertical = true
                    )
                    val selectedBarBrush = downAuroraBarBrush(
                        isDark = isDark,
                        accentA = semantics.positive,
                        accentB = semantics.info,
                        accentC = colors.primary,
                        vertical = true
                    )
                    val trackColor = colors.surfaceContainerHighest.copy(alpha = if (isDark) 0.65f else 0.72f)
                    val gridColor = colors.outlineVariant.copy(alpha = 0.35f)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .heightIn(min = 52.dp)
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
                        val topPad = 4.dp.toPx()
                        val bottomPad = 4.dp.toPx()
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
                            val rawAvg = (point.waterRatio + point.stepsRatio + point.exerciseRatio + point.sleepRatio) / 4f
                            val cx = slotW * idx + slotW / 2f
                            val left = cx - barW / 2f
                            drawRoundRect(
                                color = trackColor,
                                topLeft = Offset(left, topPad),
                                size = Size(barW, chartH),
                                cornerRadius = CornerRadius(barW / 2f)
                            )
                            if (rawAvg > 0.01f) {
                                val clamped = rawAvg.coerceIn(0.08f, 1f)
                                val filledH = chartH * clamped
                                drawRoundRect(
                                    brush = if (idx == selectedIdx) selectedBarBrush else activeBarBrush,
                                    topLeft = Offset(left, topPad + chartH - filledH),
                                    size = Size(barW, filledH),
                                    cornerRadius = CornerRadius(barW / 2f)
                                )
                            }
                        }
                    }

                    if (sizeTier != WidgetSizeTier.VERTICAL_SLIM) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            points.forEachIndexed { idx, p ->
                                Text(
                                    text = p.dayLabel.take(if (isExpanded) 3 else 1),
                                    style = TabularMonoStyle,
                                    fontWeight = if (idx == selectedIdx) FontWeight.Bold else FontWeight.Normal,
                                    color = if (idx == selectedIdx) semantics.positive else colors.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (isExpanded && selected != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceContainerLowest.copy(alpha = if (isDark) 0.14f else 0.72f))
                                .padding(horizontal = HealthSpacing.Md, vertical = 6.dp),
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
                        text = "Log hydration, steps, exercise, or sleep to populate your 7-day chart.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Adaptive Next Due Dose widget.
 */
@Composable
internal fun AdaptiveNextDueDoseWidget(
    sizeTier: WidgetSizeTier,
    reminder: MedicineReminder,
    nowMs: Long,
    animationBudget: AnimationBudget,
    onMarkTaken: () -> Unit,
    onSnooze15m: () -> Unit,
    onOpenMeds: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val isSnoozed = reminder.snoozedUntilMillis > nowMs
    val snoozeMins = ((reminder.snoozedUntilMillis - nowMs) / 60_000L).coerceAtLeast(1L)

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = "Next",
                compactValue = reminder.time,
                progress = 1f,
                iconRes = R.drawable.ic_bento_reminder,
                accent = if (isSnoozed) semantics.caution else semantics.positive,
                accentB = colors.primary,
                accentC = semantics.info,
                iconTint = semantics.onPositiveContainer,
                container = semantics.positiveContainer,
                badgeShape = RoundedCornerShape(10.dp),
                animationBudget = animationBudget,
                onClick = onOpenMeds,
                modifier = modifier.testTag("home_next_due_card")
            )
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = if (isSnoozed) semantics.caution else semantics.positive,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(22.dp),
                        active = true,
                        intensity = 0.42f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenMeds)
                    .padding(horizontal = HealthSpacing.Md, vertical = 8.dp)
                    .testTag("home_next_due_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                IconTile40(
                    iconRes = R.drawable.ic_bento_reminder,
                    contentDescription = "Next due dose",
                    tint = semantics.onPositiveContainer,
                    container = semantics.positiveContainer
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = reminder.medicineName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isSnoozed) "Snoozed · ${snoozeMins}m" else reminder.time,
                        style = TabularMonoStyle,
                        color = semantics.onPositiveContainer
                    )
                }
                ActionPill(
                    label = "Taken",
                    accent = semantics.onPositiveContainer,
                    container = semantics.positiveContainer,
                    iconVector = Icons.Filled.Check,
                    onClick = onMarkTaken,
                    modifier = Modifier.testTag("home_next_due_taken")
                )
            }
        }

        WidgetSizeTier.VERTICAL_SLIM, WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .auroraMeshBackground(
                        accentA = if (isSnoozed) semantics.caution else semantics.positive,
                        accentB = colors.primary,
                        accentC = semantics.info,
                        shape = RoundedCornerShape(24.dp),
                        active = true,
                        intensity = 0.42f,
                        animationBudget = animationBudget
                    )
                    .expressivePress(role = Role.Button, onClick = onOpenMeds)
                    .padding(if (sizeTier == WidgetSizeTier.EXPANDED) HealthSpacing.Lg else HealthSpacing.Md)
                    .testTag("home_next_due_card"),
                verticalArrangement = Arrangement.SpaceBetween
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
                            color = semantics.onPositiveContainer,
                            maxLines = 1
                        )
                        Text(
                            text = reminder.medicineName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (sizeTier == WidgetSizeTier.EXPANDED) {
                            Text(
                                text = "${reminder.dosage} · ${reminder.scheduleNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (sizeTier != WidgetSizeTier.VERTICAL_SLIM) {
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
        }
    }
}

/**
 * Adaptive Today's Schedule widget.
 */
@Composable
internal fun AdaptiveScheduleWidget(
    sizeTier: WidgetSizeTier,
    rowSpan: Int,
    sortedReminders: List<MedicineReminder>,
    nowMs: Long,
    animationBudget: AnimationBudget,
    onToggleReminderTaken: (String) -> Unit,
    onOpenMedications: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val takenCount = sortedReminders.count { it.enabled && it.takenToday }

    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = "Sched",
                compactValue = "$takenCount/${sortedReminders.size}",
                progress = if (sortedReminders.isNotEmpty()) takenCount.toFloat() / sortedReminders.size else 0f,
                iconRes = R.drawable.ic_bento_medicine,
                accent = semantics.positive,
                accentB = colors.primary,
                accentC = semantics.info,
                iconTint = semantics.onPositiveContainer,
                container = semantics.positiveContainer,
                badgeShape = RoundedCornerShape(10.dp),
                animationBudget = animationBudget,
                onClick = onOpenMedications,
                modifier = modifier.testTag("home_schedule_card")
            )
        }

        WidgetSizeTier.HORIZONTAL_SLIM -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (sortedReminders.isEmpty()) downIdleCardColor() else colors.surfaceContainer)
                    .expressivePress(role = Role.Button, onClick = onOpenMedications)
                    .padding(horizontal = HealthSpacing.Md, vertical = 10.dp)
                    .testTag("home_schedule_card"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Today's schedule",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = "${sortedReminders.size} total",
                    style = TabularMonoStyle,
                    color = colors.onSurfaceVariant
                )
            }
        }

        WidgetSizeTier.VERTICAL_SLIM, WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            val maxItems = when {
                sizeTier == WidgetSizeTier.VERTICAL_SLIM -> 2
                rowSpan <= 2 -> 2
                rowSpan == 3 -> 4
                else -> 6
            }
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (sortedReminders.isEmpty()) downIdleCardColor() else colors.surfaceContainer)
                    .padding(HealthSpacing.Lg)
                    .testTag("home_schedule_card"),
                verticalArrangement = Arrangement.spacedBy(HealthSpacing.Sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (sizeTier == WidgetSizeTier.VERTICAL_SLIM) "Schedule" else "Today's schedule",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                            .clip(RoundedCornerShape(16.dp))
                            .background(colors.surfaceContainerLow)
                    ) {
                        sortedReminders.take(maxItems).forEachIndexed { idx, rem ->
                            if (idx > 0) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = colors.outlineVariant.copy(alpha = 0.45f)
                                )
                            }
                            ScheduleSummaryRow(
                                reminder = rem,
                                nowMs = nowMs,
                                onToggleTaken = { onToggleReminderTaken(rem.id) },
                                onOpenMeds = onOpenMedications
                            )
                        }
                    }
                    if (sortedReminders.size > maxItems) {
                        Text(
                            text = "+${sortedReminders.size - maxItems} more in Meds",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            modifier = Modifier
                                .align(Alignment.End)
                                .expressivePress(role = Role.Button, onClick = onOpenMedications)
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Adaptive AI Wellness Insights shortcut widget.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AdaptiveInsightsShortcutWidget(
    sizeTier: WidgetSizeTier,
    summary: String,
    animationBudget: AnimationBudget,
    onOpenAiInsights: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    when (sizeTier) {
        WidgetSizeTier.COMPACT_SQUARE -> {
            CompactSquareTile(
                title = "Insights",
                compactValue = "AI",
                progress = 1f,
                iconRes = R.drawable.ic_nav_insights,
                accent = colors.tertiary,
                accentB = colors.primary,
                accentC = colors.secondary,
                iconTint = colors.onTertiaryContainer,
                container = colors.tertiaryContainer,
                badgeShape = MaterialShapes.Sunny.toShape(),
                animationBudget = animationBudget,
                onClick = onOpenAiInsights,
                modifier = modifier.testTag("home_open_insights_row")
            )
        }

        WidgetSizeTier.VERTICAL_SLIM -> {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceContainer)
                    .expressivePress(role = Role.Button, onClick = onOpenAiInsights)
                    .padding(10.dp)
                    .testTag("home_open_insights_row"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                IconTile40(
                    iconRes = R.drawable.ic_nav_insights,
                    contentDescription = "Insights",
                    tint = colors.onTertiaryContainer,
                    container = colors.tertiaryContainer,
                    shape = MaterialShapes.Sunny.toShape()
                )
                Text(
                    text = "AI\nInsights",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
        }

        WidgetSizeTier.HORIZONTAL_SLIM, WidgetSizeTier.MEDIUM, WidgetSizeTier.EXPANDED -> {
            Row(
                modifier = modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceContainer)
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
                        text = if (sizeTier == WidgetSizeTier.EXPANDED) "AI Wellness Insights" else "AI Insights",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summary.ifBlank { "Review recommendations & ask questions" },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = if (sizeTier == WidgetSizeTier.EXPANDED) 1 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant
                )
            }
        }
    }
}
