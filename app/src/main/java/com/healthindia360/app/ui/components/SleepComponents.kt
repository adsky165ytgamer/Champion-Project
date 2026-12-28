package com.healthindia360.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.healthindia360.app.R
import com.healthindia360.app.data.SleepDailySummary
import com.healthindia360.app.data.SleepEntry
import com.healthindia360.app.data.SleepMath
import com.healthindia360.app.ui.theme.HeroShape
import com.healthindia360.app.ui.theme.HeroShapeAlt
import com.healthindia360.app.ui.theme.semanticColors
import com.projectdown.stack.ui.DownAuroraProgressBar
import com.projectdown.stack.ui.auroraMeshBackground

/**
 * A big number that never wraps: single line, no soft wrap, and the font shrinks step by
 * step until it fits the available width (narrow phones, large font scales).
 */
@Composable
fun AdaptiveHeroNumber(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    baseSize: TextUnit = 56.sp,
    minSize: TextUnit = 28.sp
) {
    var size by remember(text) { mutableStateOf(baseSize) }
    Text(
        text = text,
        modifier = modifier,
        color = color,
        maxLines = 1,
        softWrap = false,
        style = MaterialTheme.typography.displayLarge.copy(
            fontSize = size,
            lineHeight = TextUnit.Unspecified,
            fontWeight = FontWeight.Bold
        ),
        onTextLayout = { result ->
            if (result.didOverflowWidth && size.value > minSize.value) {
                size = (size.value * 0.9f).coerceAtLeast(minSize.value).sp
            }
        }
    )
}

/** Hero card: today's sleep rounded to 0.5 hr, goal progress, 7-day average and a status pill. */
@Composable
fun HeroSleepCard(
    summary: SleepDailySummary,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val semantics = MaterialTheme.semanticColors
    val onHero = colors.onSurface
    val progressRatio = summary.progressRatio.coerceIn(0f, 1f)

    Card(
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        shape = HeroShape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .auroraMeshBackground(
                    accentA = colors.tertiary,
                    accentB = colors.secondary,
                    accentC = colors.primary,
                    shape = HeroShape,
                    active = true,
                    intensity = if (progressRatio > 0f) 0.90f else 0.55f
                )
                .padding(start = 28.dp, end = 24.dp, top = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_nav_sleep),
                    contentDescription = null,
                    tint = colors.tertiary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text("Today's Sleep", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }

            Row(verticalAlignment = Alignment.Bottom) {
                AdaptiveHeroNumber(
                    text = SleepMath.formatHours(summary.roundedHalfHours),
                    color = onHero,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                Text("hr", style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant, maxLines = 1)
            }
            Text(
                if (summary.entryCount == 0) "Nothing logged yet today"
                else "${SleepMath.formatDuration(summary.totalMinutes)} exact  ·  ${summary.entryCount} " +
                    if (summary.entryCount == 1) "entry" else "entries",
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurfaceVariant
            )

            Column {
                DownAuroraProgressBar(
                    progress = progressRatio,
                    accentA = colors.tertiary,
                    accentB = colors.primary,
                    accentC = semantics.info,
                    height = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Goal ${SleepMath.formatHours(summary.goalHours)} hr",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                    Text(
                        "${(progressRatio * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "7-Day Avg (0.5 hr): ${SleepMath.formatHours(summary.multiDayAverageHalfHours)} hr",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                ConsistencyPill(summary.consistencyLabel)
            }
        }
    }
}

@Composable
fun ConsistencyPill(label: String) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (label) {
        "On Target" -> scheme.tertiary to scheme.onTertiary
        "Sleep Debt" -> scheme.error to scheme.onError
        "Rested" -> scheme.primary to scheme.onPrimary
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = bg, contentColor = fg) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
}

/** One-tap standard overnight blocks. */
@Composable
fun SleepPresets(
    onPreset: (Double) -> Unit,
    onCustom: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(7.0, 7.5, 8.0).forEach { h ->
                FilledTonalButton(
                    onClick = { onPreset(h) },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text("${SleepMath.formatHours(h)} hr", maxLines = 1, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Button(
            onClick = onCustom,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp)
        ) {
            Icon(painterResource(R.drawable.ic_nav_sleep), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Log Bedtime & Wake-Up", fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

/** 1-5 star quality selector. */
@Composable
fun SleepQualitySelector(
    rating: Int,
    onRatingChange: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { star ->
            IconButton(onClick = { onRatingChange(star) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Filled.Star,
                    contentDescription = "Quality $star of 5",
                    tint = if (star <= rating) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    }
}

/** A single sleep log card: bedtime to wake-up, exact + rounded duration, quality, delete. */
@Composable
fun SleepRow(
    entry: SleepEntry,
    today: String,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val whenLabel = if (entry.dateKey == today) "Today" else entry.dateKey
    val kind = if (entry.entryType == SleepEntry.EntryType.ROUTINE) "Routine" else "One-off"
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = HeroShapeAlt,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${entry.bedtime} \u2192 ${entry.wakeTime}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    "${SleepMath.formatDuration(entry.durationMinutes)}  (${SleepMath.formatHours(SleepMath.roundToHalfHour(entry.durationMinutes))} hr)",
                    style = MaterialTheme.typography.bodyLarge
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    (1..5).forEach { star ->
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            tint = if (star <= entry.qualityRating) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Quality ${entry.qualityRating}/5",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "$whenLabel  ·  $kind",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (entry.note.isNotBlank()) {
                    Text(
                        entry.note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete sleep entry",
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
fun SleepEmptyState(modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                painterResource(R.drawable.ic_nav_sleep),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp)
            )
            Text(
                "No sleep logged this week",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Tap a preset or log your bedtime and wake-up time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
