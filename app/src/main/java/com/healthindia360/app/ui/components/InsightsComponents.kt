package com.healthindia360.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.healthindia360.app.R
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.DayBalancePoint
import com.healthindia360.app.data.InsightRecommendation
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import com.healthindia360.app.data.ReadinessFormatter
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.data.WellnessPillar
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.optimizer.AnimationBudget
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeroReadinessCard(
    report: InsightsReport,
    snapshot: DailyWellnessSnapshot,
    animationBudget: AnimationBudget,
    isLargeFontScale: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val onHero = colors.onSurface
    val targetProgress = (report.readinessScore / 100f).coerceIn(0f, 1f)

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = HeroShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("insights_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .auroraMeshBackground(
                    accentA = colors.primary,
                    accentB = colors.tertiary,
                    accentC = semantics.info,
                    shape = HeroShape,
                    active = true,
                    intensity = if (targetProgress > 0f) 0.90f else 0.55f,
                    animationBudget = animationBudget
                )
                .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_nav_insights),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Daily Readiness",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                InsightSourcePill(source = report.source)
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    AdaptiveHeroNumber(
                        text = ReadinessFormatter.formatScore(report.readinessScore),
                        color = onHero,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "/ ${ReadinessFormatter.formatScore(100)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer
                ) {
                    Text(
                        report.statusLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Text(
                report.headline,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = if (isLargeFontScale) 4 else 2,
                overflow = TextOverflow.Ellipsis
            )

            DownAuroraProgressBar(
                progress = targetProgress,
                accentA = colors.primary,
                accentB = colors.tertiary,
                accentC = semantics.info,
                height = 10.dp,
                animationBudget = animationBudget,
                modifier = Modifier.fillMaxWidth()
            )

            // 4-pillar summary row (wraps cleanly into 2x2 under large font scale)
            val pillars = listOf(
                PillarSummaryItem(
                    label = "Water",
                    score = report.pillarScores.water,
                    detail = "${snapshot.waterTotalMl} ml",
                    iconRes = R.drawable.ic_nav_water,
                    onHero = onHero
                ),
                PillarSummaryItem(
                    label = "Steps",
                    score = report.pillarScores.steps,
                    detail = "${snapshot.stepsTotal}",
                    iconRes = R.drawable.ic_nav_steps,
                    onHero = onHero
                ),
                PillarSummaryItem(
                    label = "Exercise",
                    score = report.pillarScores.exercise,
                    detail = "${snapshot.exerciseMinutes} min",
                    iconRes = R.drawable.ic_nav_exercise,
                    onHero = onHero
                ),
                PillarSummaryItem(
                    label = "Sleep",
                    score = report.pillarScores.sleep,
                    detail = "${SleepMath.formatHours(snapshot.sleepRoundedHalfHours)} hr",
                    iconRes = R.drawable.ic_nav_sleep,
                    onHero = onHero
                )
            )

            if (isLargeFontScale) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PillarMiniTile(pillars[0], Modifier.weight(1f))
                        PillarMiniTile(pillars[1], Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PillarMiniTile(pillars[2], Modifier.weight(1f))
                        PillarMiniTile(pillars[3], Modifier.weight(1f))
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pillars.forEach { item ->
                        PillarMiniTile(item, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private data class PillarSummaryItem(
    val label: String,
    val score: Int,
    val detail: String,
    val iconRes: Int,
    val onHero: Color
)

@Composable
private fun PillarMiniTile(
    item: PillarSummaryItem,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = item.onHero.copy(alpha = 0.10f),
        contentColor = item.onHero,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    painterResource(item.iconRes),
                    contentDescription = null,
                    tint = item.onHero,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    item.label,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                "${item.score}%",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                item.detail,
                style = MaterialTheme.typography.labelSmall,
                color = item.onHero.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InsightSourcePill(
    source: InsightSource,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (source) {
        InsightSource.GEMINI_AI -> scheme.primary to scheme.onPrimary
        InsightSource.ON_DEVICE_AI -> scheme.tertiary to scheme.onTertiary
        InsightSource.LOCAL_ENGINE -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        contentColor = fg,
        modifier = modifier.testTag("insights_source_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (source == InsightSource.GEMINI_AI || source == InsightSource.ON_DEVICE_AI) {
                Icon(
                    painterResource(R.drawable.ic_nav_insights),
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                source.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun InsightActionCard(
    recommendation: InsightRecommendation,
    isLargeFontScale: Boolean,
    onAction: (Int) -> Unit,
    onAskCoach: ((InsightRecommendation) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val iconRes = when (recommendation.pillar) {
        WellnessPillar.WATER -> R.drawable.ic_nav_water
        WellnessPillar.STEPS -> R.drawable.ic_nav_steps
        WellnessPillar.EXERCISE -> R.drawable.ic_nav_exercise
        WellnessPillar.SLEEP -> R.drawable.ic_nav_sleep
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = colors.surfaceContainerHigh
        ),
        shape = HeroShapeAlt,
        modifier = modifier
            .fillMaxWidth()
            .testTag("insight_card_${recommendation.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(iconRes),
                            contentDescription = recommendation.pillar.label,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            recommendation.pillar.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                        if (recommendation.impactLabel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = colors.secondaryContainer
                            ) {
                                Text(
                                    recommendation.impactLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSecondaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        recommendation.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (isLargeFontScale) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (recommendation.progressRatio > 0f || recommendation.impactLabel.isNotBlank()) {
                LinearProgressIndicator(
                    progress = { recommendation.progressRatio.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                )
            }

            Text(
                recommendation.guidance,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = if (isLargeFontScale) 5 else 3,
                overflow = TextOverflow.Ellipsis
            )

            if (recommendation.whyNote.isNotBlank()) {
                Text(
                    recommendation.whyNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onAskCoach != null) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = { onAskCoach(recommendation) },
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_nav_insights),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Ask Coach", maxLines = 1)
                    }
                }
                FilledTonalButton(
                    onClick = { onAction(recommendation.targetTab) },
                    shape = RoundedCornerShape(24.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("insight_action_${recommendation.id}")
                ) {
                    Text(
                        recommendation.actionLabel,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SevenDayBalanceStrip(
    points: List<DayBalancePoint>,
    isLargeFontScale: Boolean,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainer),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("seven_day_balance_strip")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "7-Day Balance",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Daily consistency across Water, Steps, Exercise, and Sleep",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            if (points.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    points.forEach { day ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HabitSegmentBar(day.waterRatio, scheme.primary)
                                HabitSegmentBar(day.stepsRatio, scheme.tertiary)
                                HabitSegmentBar(day.exerciseRatio, scheme.secondary)
                                HabitSegmentBar(day.sleepRatio, scheme.primary.copy(alpha = 0.72f))
                            }
                            Text(
                                day.dayLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Clip
                            )
                        }
                    }
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isLargeFontScale) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HabitLegendDot("Water", scheme.primary)
                HabitLegendDot("Steps", scheme.tertiary)
                HabitLegendDot("Exercise", scheme.secondary)
                HabitLegendDot("Sleep", scheme.primary.copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun HabitSegmentBar(ratio: Float, activeColor: Color) {
    val active = ratio >= 0.5f
    val partial = ratio > 0f && !active
    val fillColor = when {
        active -> activeColor
        partial -> activeColor.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(fillColor)
    )
}

@Composable
private fun HabitLegendDot(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
