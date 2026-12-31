package com.healthindia360.app.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.healthindia360.app.R
import com.projectdown.stack.ui.DownClinicalDarkColorScheme
import com.projectdown.stack.ui.DownClinicalLightColorScheme
import java.util.Locale

object HealthWidgetDefaultColors {
    val colors = ColorProviders(
        light = DownClinicalLightColorScheme,
        dark = DownClinicalDarkColorScheme
    )
}

/**
 * Resolved Glance palette for a widget instance based on user customization
 * ([WidgetVisualTheme] + [WidgetAccent]), supporting Day/Night and Material You.
 */
data class ResolvedWidgetPalette(
    val rootBackground: androidx.glance.unit.ColorProvider,
    val cardBackground: androidx.glance.unit.ColorProvider,
    val accentPrimary: androidx.glance.unit.ColorProvider,
    val accentContainer: androidx.glance.unit.ColorProvider,
    val onAccentContainer: androidx.glance.unit.ColorProvider,
    val titleColor: androidx.glance.unit.ColorProvider,
    val subtitleColor: androidx.glance.unit.ColorProvider,
    val trackBackground: androidx.glance.unit.ColorProvider,
    val secondaryContainer: androidx.glance.unit.ColorProvider,
    val onSecondaryContainer: androidx.glance.unit.ColorProvider
)

@Composable
fun rememberWidgetPalette(config: WidgetStyleConfig): ResolvedWidgetPalette {
    val accent = config.accent
    val dynamicColors = GlanceTheme.colors

    val accentPrimary = ColorProvider(
        day = Color(accent.lightPrimary),
        night = Color(accent.darkPrimary)
    )
    val accentContainer = ColorProvider(
        day = Color(accent.lightContainer),
        night = Color(accent.darkContainer)
    )
    val onAccentContainer = ColorProvider(
        day = Color(accent.lightOnContainer),
        night = Color(accent.darkOnContainer)
    )

    return when (config.theme) {
        WidgetVisualTheme.DYNAMIC -> ResolvedWidgetPalette(
            rootBackground = dynamicColors.widgetBackground,
            cardBackground = dynamicColors.surfaceVariant,
            accentPrimary = dynamicColors.primary,
            accentContainer = dynamicColors.primaryContainer,
            onAccentContainer = dynamicColors.onPrimaryContainer,
            titleColor = dynamicColors.onSurface,
            subtitleColor = dynamicColors.onSurfaceVariant,
            trackBackground = ColorProvider(day = Color(0xFFD5E1EB), night = Color(0xFF2D3C4A)),
            secondaryContainer = dynamicColors.secondaryContainer,
            onSecondaryContainer = dynamicColors.onSecondaryContainer
        )
        WidgetVisualTheme.AURORA -> ResolvedWidgetPalette(
            rootBackground = ColorProvider(
                day = Color(accent.lightContainer).copy(alpha = 0.55f).compositeOverWhite(),
                night = Color(0xFF101920)
            ),
            cardBackground = ColorProvider(
                day = Color(0xFFFFFFFF),
                night = Color(0xFF1A2630)
            ),
            accentPrimary = accentPrimary,
            accentContainer = accentContainer,
            onAccentContainer = onAccentContainer,
            titleColor = ColorProvider(day = Color(0xFF101B24), night = Color(0xFFECF3F9)),
            subtitleColor = ColorProvider(day = Color(0xFF495A69), night = Color(0xFFA7BAC9)),
            trackBackground = ColorProvider(day = Color(0xFFD8E3EC), night = Color(0xFF283744)),
            secondaryContainer = ColorProvider(day = Color(0xFFE7EFF6), night = Color(0xFF22313E)),
            onSecondaryContainer = ColorProvider(day = Color(0xFF1C2D3B), night = Color(0xFFD9E7F3))
        )
        WidgetVisualTheme.MIDNIGHT -> ResolvedWidgetPalette(
            rootBackground = ColorProvider(day = Color(0xFF0E141B), night = Color(0xFF0B1016)),
            cardBackground = ColorProvider(day = Color(0xFF18222D), night = Color(0xFF151E28)),
            accentPrimary = ColorProvider(day = Color(accent.darkPrimary), night = Color(accent.darkPrimary)),
            accentContainer = ColorProvider(day = Color(accent.darkContainer), night = Color(accent.darkContainer)),
            onAccentContainer = ColorProvider(day = Color(accent.darkOnContainer), night = Color(accent.darkOnContainer)),
            titleColor = ColorProvider(day = Color(0xFFF2F6FA), night = Color(0xFFF2F6FA)),
            subtitleColor = ColorProvider(day = Color(0xFF9FB2C3), night = Color(0xFF9FB2C3)),
            trackBackground = ColorProvider(day = Color(0xFF2A3949), night = Color(0xFF263443)),
            secondaryContainer = ColorProvider(day = Color(0xFF1F2D3B), night = Color(0xFF1D2A37)),
            onSecondaryContainer = ColorProvider(day = Color(0xFFD8E6F2), night = Color(0xFFD8E6F2))
        )
        WidgetVisualTheme.CLINICAL -> ResolvedWidgetPalette(
            rootBackground = ColorProvider(day = Color(0xFFF9FBFD), night = Color(0xFF161D24)),
            cardBackground = ColorProvider(day = Color(0xFFEDF3F8), night = Color(0xFF202A34)),
            accentPrimary = accentPrimary,
            accentContainer = accentContainer,
            onAccentContainer = onAccentContainer,
            titleColor = ColorProvider(day = Color(0xFF111C26), night = Color(0xFFEAF1F7)),
            subtitleColor = ColorProvider(day = Color(0xFF526373), night = Color(0xFFA2B3C2)),
            trackBackground = ColorProvider(day = Color(0xFFD3DEE8), night = Color(0xFF2E3C49)),
            secondaryContainer = ColorProvider(day = Color(0xFFE1ECF5), night = Color(0xFF273543)),
            onSecondaryContainer = ColorProvider(day = Color(0xFF193044), night = Color(0xFFD9E7F4))
        )
    }
}

private fun Color.compositeOverWhite(): Color {
    val inv = 1f - alpha
    return Color(
        red = red * alpha + inv,
        green = green * alpha + inv,
        blue = blue * alpha + inv,
        alpha = 1f
    )
}

/**
 * Responsive layout tiers computed dynamically from [SizeMode.Exact] DpSize.
 */
enum class WidgetSizeTier {
    TINY,      // ~1x1 (<135dp width and <135dp height)
    STRIP,     // ~2x1 or 4x1 wide short strip (<135dp height, >=135dp width)
    COMPACT,   // ~2x2 (135..235dp width, >=135dp height)
    MEDIUM,    // ~3x2 / 4x2 (235..330dp width, 135..225dp height)
    EXPANDED   // ~4x3 / 4x4 / tablet (>=235dp width and >=225dp height, or >=330dp width)
}

fun resolveWidgetSizeTier(size: DpSize): WidgetSizeTier = when {
    size.height < 135.dp && size.width < 150.dp -> WidgetSizeTier.TINY
    size.height < 135.dp -> WidgetSizeTier.STRIP
    size.width < 230.dp -> WidgetSizeTier.COMPACT
    size.height < 225.dp -> WidgetSizeTier.MEDIUM
    else -> WidgetSizeTier.EXPANDED
}

@Composable
fun GlanceWidgetRoot(
    config: WidgetStyleConfig,
    palette: ResolvedWidgetPalette,
    rootClickAction: Action,
    paddingHorizontal: Dp = 14.dp,
    paddingVertical: Dp = 12.dp,
    content: @Composable () -> Unit
) {
    val radius = config.cornerStyle.radiusDp.dp
    val modifier = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .background(palette.rootBackground)
        .then(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceModifier.cornerRadius(radius)
            } else {
                GlanceModifier.cornerRadius(R.dimen.widget_fallback_corner_radius)
            }
        )
        .clickable(rootClickAction)
        .padding(horizontal = paddingHorizontal, vertical = paddingVertical)

    Column(modifier = modifier) {
        content()
    }
}

@Composable
fun WidgetHeaderBar(
    title: String,
    badgeText: String?,
    palette: ResolvedWidgetPalette,
    showBadge: Boolean,
    configureAction: Action?,
    refreshAction: Action?,
    compact: Boolean
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Text(
            text = title,
            style = TextStyle(
                color = palette.titleColor,
                fontSize = if (compact) 12.sp else 14.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        if (showBadge && !badgeText.isNullOrBlank() && !compact) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .background(palette.accentContainer)
                    .cornerRadius(99.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    style = TextStyle(
                        color = palette.onAccentContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
        if (refreshAction != null && !compact) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .size(26.dp)
                    .background(palette.cardBackground)
                    .cornerRadius(99.dp)
                    .clickable(refreshAction),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_refresh),
                    contentDescription = "Refresh widget",
                    colorFilter = ColorFilter.tint(palette.subtitleColor),
                    modifier = GlanceModifier.size(14.dp)
                )
            }
        }
        if (configureAction != null) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            Box(
                modifier = GlanceModifier
                    .size(26.dp)
                    .background(palette.cardBackground)
                    .cornerRadius(99.dp)
                    .clickable(configureAction),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_tune),
                    contentDescription = "Customize widget",
                    colorFilter = ColorFilter.tint(palette.subtitleColor),
                    modifier = GlanceModifier.size(14.dp)
                )
            }
        }
    }
}

data class MetricDisplayInfo(
    val title: String,
    val primaryValue: String,
    val secondaryValue: String,
    val progressRatio: Float,
    val iconRes: Int,
    val route: String,
    val accentTinted: Boolean
)

fun resolveMetricDisplay(
    slot: WidgetMetricSlot,
    snapshot: ExtendedWellnessWidgetSnapshot
): MetricDisplayInfo = when (slot) {
    WidgetMetricSlot.WATER -> MetricDisplayInfo(
        title = "Hydration",
        primaryValue = snapshot.waterShortText,
        secondaryValue = "${snapshot.waterPercent}% of ${String.format(Locale.US, "%,d", snapshot.waterGoalMl)} ml",
        progressRatio = (snapshot.waterPercent / 100f).coerceIn(0f, 1f),
        iconRes = R.drawable.ic_nav_water,
        route = slot.route,
        accentTinted = true
    )
    WidgetMetricSlot.STEPS -> MetricDisplayInfo(
        title = "Steps",
        primaryValue = String.format(Locale.US, "%,d", snapshot.base.todaySteps),
        secondaryValue = "${snapshot.base.stepsProgressPercent}% of ${String.format(Locale.US, "%,d", snapshot.base.stepsGoal)}",
        progressRatio = (snapshot.base.stepsProgressPercent / 100f).coerceIn(0f, 1f),
        iconRes = R.drawable.ic_nav_steps,
        route = slot.route,
        accentTinted = true
    )
    WidgetMetricSlot.EXERCISE -> MetricDisplayInfo(
        title = "Exercise",
        primaryValue = snapshot.exerciseShortText,
        secondaryValue = "${snapshot.exercisePercent}% · ${snapshot.exerciseSessions} session${if (snapshot.exerciseSessions == 1) "" else "s"}",
        progressRatio = (snapshot.exercisePercent / 100f).coerceIn(0f, 1f),
        iconRes = R.drawable.ic_nav_exercise,
        route = slot.route,
        accentTinted = false
    )
    WidgetMetricSlot.SLEEP -> MetricDisplayInfo(
        title = "Sleep",
        primaryValue = snapshot.sleepHoursLabel,
        secondaryValue = "${snapshot.sleepPercent}% of goal",
        progressRatio = (snapshot.sleepPercent / 100f).coerceIn(0f, 1f),
        iconRes = R.drawable.ic_nav_sleep,
        route = slot.route,
        accentTinted = false
    )
    WidgetMetricSlot.REMINDERS -> {
        val ratio = if (snapshot.base.activeReminderCount > 0) {
            val done = (snapshot.base.activeReminderCount - snapshot.base.dueReminderCount).coerceAtLeast(0)
            (done.toFloat() / snapshot.base.activeReminderCount.toFloat()).coerceIn(0f, 1f)
        } else 1f
        MetricDisplayInfo(
            title = "Reminders",
            primaryValue = when {
                snapshot.base.activeReminderCount == 0 -> "None active"
                snapshot.base.dueReminderCount == 0 -> "All done"
                else -> "${snapshot.base.dueReminderCount} due"
            },
            secondaryValue = snapshot.base.reminderSummaryText,
            progressRatio = ratio,
            iconRes = R.drawable.ic_bento_reminder,
            route = slot.route,
            accentTinted = false
        )
    }
    WidgetMetricSlot.READINESS -> MetricDisplayInfo(
        title = "Readiness",
        primaryValue = "${snapshot.readinessScore}/100",
        secondaryValue = snapshot.readinessStatus,
        progressRatio = (snapshot.readinessScore / 100f).coerceIn(0f, 1f),
        iconRes = R.drawable.ic_nav_insights,
        route = slot.route,
        accentTinted = true
    )
}

@Composable
fun WidgetMetricTile(
    context: Context,
    info: MetricDisplayInfo,
    palette: ResolvedWidgetPalette,
    showProgress: Boolean,
    compact: Boolean,
    cornerRadiusDp: Int,
    modifier: GlanceModifier = GlanceModifier
) {
    val iconContainer = if (info.accentTinted) palette.accentContainer else palette.secondaryContainer
    val iconTint = if (info.accentTinted) palette.onAccentContainer else palette.onSecondaryContainer

    Column(
        modifier = modifier
            .background(palette.cardBackground)
            .cornerRadius(cornerRadiusDp.coerceAtMost(18).dp)
            .clickable(WidgetActions.openRoute(context, info.route))
            .padding(horizontal = if (compact) 8.dp else 10.dp, vertical = if (compact) 7.dp else 9.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(if (compact) 22.dp else 26.dp)
                    .background(iconContainer)
                    .cornerRadius(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(info.iconRes),
                    contentDescription = info.title,
                    colorFilter = ColorFilter.tint(iconTint),
                    modifier = GlanceModifier.size(if (compact) 13.dp else 15.dp)
                )
            }
            Spacer(modifier = GlanceModifier.width(7.dp))
            Text(
                text = info.title,
                style = TextStyle(
                    color = palette.subtitleColor,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
        }
        Spacer(modifier = GlanceModifier.height(if (compact) 4.dp else 6.dp))
        Text(
            text = info.primaryValue,
            style = TextStyle(
                color = palette.titleColor,
                fontSize = if (compact) 14.sp else 16.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        if (!compact) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = info.secondaryValue,
                style = TextStyle(
                    color = palette.subtitleColor,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
        if (showProgress) {
            Spacer(modifier = GlanceModifier.height(if (compact) 4.dp else 6.dp))
            LinearProgressIndicator(
                progress = info.progressRatio,
                color = palette.accentPrimary,
                backgroundColor = palette.trackBackground,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .cornerRadius(99.dp)
            )
        }
    }
}

@Composable
fun WidgetQuickActionDock(
    context: Context,
    actions: List<WidgetQuickAction>,
    palette: ResolvedWidgetPalette,
    maxVisible: Int,
    compact: Boolean
) {
    val visible = actions.take(maxVisible)
    if (visible.isEmpty()) return
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        visible.forEachIndexed { idx, quickAction ->
            if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
            val isLiveMutation = quickAction == WidgetQuickAction.LOG_WATER_250 ||
                quickAction == WidgetQuickAction.LOG_STEPS_500
            val pillBg = if (isLiveMutation) palette.accentContainer else palette.secondaryContainer
            val pillFg = if (isLiveMutation) palette.onAccentContainer else palette.onSecondaryContainer

            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(pillBg)
                    .cornerRadius(99.dp)
                    .clickable(WidgetActions.forQuickAction(context, quickAction))
                    .padding(horizontal = 6.dp, vertical = if (compact) 6.dp else 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.Vertical.CenterVertically) {
                    if (isLiveMutation && !compact) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_add),
                            contentDescription = quickAction.label,
                            colorFilter = ColorFilter.tint(pillFg),
                            modifier = GlanceModifier.size(12.dp)
                        )
                        Spacer(modifier = GlanceModifier.width(3.dp))
                    }
                    Text(
                        text = quickAction.shortLabel,
                        style = TextStyle(
                            color = pillFg,
                            fontSize = if (compact) 10.sp else 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}
