package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.healthindia360.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Care & Multi-Route Quick Dock Glance Widget.
 * Surfaces strictly non-sensitive reminder timing/counts (never medication names,
 * medical bill amounts, or OCR text) alongside instant deep links to Medications,
 * AI Coach, Medical Bills, BMI & Calorie Utilities, and Fitness.
 */
class CareToolsGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (snapshot, config, appWidgetId) = withContext(Dispatchers.IO) {
            val widgetId = runCatching {
                GlanceAppWidgetManager(context).getAppWidgetId(id)
            }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
            val snap = loadExtendedWellnessWidgetSnapshot(context)
            val cfg = WidgetConfigStore(context).getConfig(widgetId, WidgetKind.CARE_TOOLS)
            Triple(snap, cfg, widgetId)
        }

        provideContent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme {
                    CareToolsWidgetContent(context, appWidgetId, snapshot, config)
                }
            } else {
                GlanceTheme(colors = HealthWidgetDefaultColors.colors) {
                    CareToolsWidgetContent(context, appWidgetId, snapshot, config)
                }
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        val fallback = RemoteViews(context.packageName, R.layout.widget_summary_initial_fallback)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }
}

class CareToolsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CareToolsGlanceWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetConfigStore(context)
        appWidgetIds.forEach { store.deleteConfig(it) }
    }
}

private data class CareShortcutSpec(
    val title: String,
    val subtitle: String,
    val iconRes: Int,
    val route: String,
    val primaryTint: Boolean
)

@Composable
private fun CareToolsWidgetContent(
    context: Context,
    appWidgetId: Int,
    snapshot: ExtendedWellnessWidgetSnapshot,
    config: WidgetStyleConfig
) {
    val size = LocalSize.current
    val tier = resolveWidgetSizeTier(size)
    val palette = rememberWidgetPalette(config)
    val title = config.effectiveTitle("Care & Tools")
    val configureAction = WidgetActions.openConfig(context, appWidgetId, WidgetKind.CARE_TOOLS)
    val cornerDp = config.cornerStyle.radiusDp

    val shortcuts = listOf(
        CareShortcutSpec("Medications", "Reminders & scan", R.drawable.ic_bento_medicine, "meds", true),
        CareShortcutSpec("AI Coach", "Ask insights", R.drawable.ic_nav_insights, "insights", true),
        CareShortcutSpec("Bills & Rx", "Records vault", R.drawable.ic_bento_bill, "bills", false),
        CareShortcutSpec("Utilities", "BMI & calories", R.drawable.ic_nav_utilities, "utilities", false)
    )

    GlanceWidgetRoot(
        config = config,
        palette = palette,
        rootClickAction = WidgetActions.openRoute(context, "meds"),
        paddingHorizontal = if (tier == WidgetSizeTier.TINY) 10.dp else 14.dp,
        paddingVertical = if (tier == WidgetSizeTier.TINY) 10.dp else 12.dp
    ) {
        when (tier) {
            WidgetSizeTier.TINY -> {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(26.dp)
                            .background(palette.accentContainer)
                            .cornerRadius(9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_bento_reminder),
                            contentDescription = "Reminders",
                            colorFilter = ColorFilter.tint(palette.onAccentContainer),
                            modifier = GlanceModifier.size(14.dp)
                        )
                    }
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    Box(
                        modifier = GlanceModifier
                            .size(24.dp)
                            .background(palette.cardBackground)
                            .cornerRadius(99.dp)
                            .clickable(configureAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_tune),
                            contentDescription = "Customize",
                            colorFilter = ColorFilter.tint(palette.subtitleColor),
                            modifier = GlanceModifier.size(13.dp)
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.height(6.dp))
                Text(
                    text = if (snapshot.base.dueReminderCount > 0) {
                        "${snapshot.base.dueReminderCount} due"
                    } else if (snapshot.base.activeReminderCount > 0) {
                        "All done"
                    } else {
                        "Care Hub"
                    },
                    style = TextStyle(
                        color = palette.titleColor,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = snapshot.base.nextReminderTimeLabel ?: "Tap for meds",
                    style = TextStyle(
                        color = palette.subtitleColor,
                        fontSize = 10.sp
                    ),
                    maxLines = 1
                )
            }

            WidgetSizeTier.STRIP -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = snapshot.base.nextReminderTimeLabel,
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = null,
                    compact = true
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    shortcuts.take(if (size.width >= 290.dp) 4 else 3).forEachIndexed { idx, spec ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                        CareShortcutTile(
                            context = context,
                            spec = spec,
                            palette = palette,
                            compact = true,
                            cornerRadiusDp = cornerDp,
                            modifier = GlanceModifier.defaultWeight()
                        )
                    }
                }
            }

            WidgetSizeTier.COMPACT -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = null,
                    palette = palette,
                    showBadge = false,
                    configureAction = configureAction,
                    refreshAction = null,
                    compact = true
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                CareReminderBanner(context, snapshot, palette, cornerDp, compact = true)
                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    CareShortcutTile(context, shortcuts[0], palette, compact = true, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    CareShortcutTile(context, shortcuts[1], palette, compact = true, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                }
            }

            WidgetSizeTier.MEDIUM -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = snapshot.base.reminderSummaryText,
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = WidgetActions.refreshAll(),
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    shortcuts.forEachIndexed { idx, spec ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                        CareShortcutTile(
                            context = context,
                            spec = spec,
                            palette = palette,
                            compact = true,
                            cornerRadiusDp = cornerDp,
                            modifier = GlanceModifier.defaultWeight()
                        )
                    }
                }
            }

            WidgetSizeTier.EXPANDED -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "${snapshot.readinessScore}/100",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = WidgetActions.refreshAll(),
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                CareReminderBanner(context, snapshot, palette, cornerDp, compact = false)
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    CareShortcutTile(context, shortcuts[0], palette, compact = false, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    CareShortcutTile(context, shortcuts[1], palette, compact = false, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                }
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    CareShortcutTile(context, shortcuts[2], palette, compact = false, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    CareShortcutTile(context, shortcuts[3], palette, compact = false, cornerRadiusDp = cornerDp, modifier = GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

@Composable
private fun CareReminderBanner(
    context: Context,
    snapshot: ExtendedWellnessWidgetSnapshot,
    palette: ResolvedWidgetPalette,
    cornerDp: Int,
    compact: Boolean
) {
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(palette.accentContainer)
            .cornerRadius(cornerDp.coerceAtMost(18).dp)
            .clickable(WidgetActions.openRoute(context, "meds"))
            .padding(horizontal = if (compact) 9.dp else 12.dp, vertical = if (compact) 7.dp else 10.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Image(
            provider = ImageProvider(R.drawable.ic_bento_reminder),
            contentDescription = "Reminders",
            colorFilter = ColorFilter.tint(palette.onAccentContainer),
            modifier = GlanceModifier.size(if (compact) 16.dp else 18.dp)
        )
        Spacer(modifier = GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = snapshot.base.reminderSummaryText,
                style = TextStyle(
                    color = palette.onAccentContainer,
                    fontSize = if (compact) 11.sp else 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            if (!compact) {
                Text(
                    text = "Tap to open Medications · Non-sensitive summary",
                    style = TextStyle(
                        color = palette.onAccentContainer,
                        fontSize = 10.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CareShortcutTile(
    context: Context,
    spec: CareShortcutSpec,
    palette: ResolvedWidgetPalette,
    compact: Boolean,
    cornerRadiusDp: Int,
    modifier: GlanceModifier = GlanceModifier
) {
    val badgeBg = if (spec.primaryTint) palette.accentContainer else palette.secondaryContainer
    val badgeFg = if (spec.primaryTint) palette.onAccentContainer else palette.onSecondaryContainer

    Column(
        modifier = modifier
            .background(palette.cardBackground)
            .cornerRadius(cornerRadiusDp.coerceAtMost(18).dp)
            .clickable(WidgetActions.openRoute(context, spec.route))
            .padding(horizontal = if (compact) 7.dp else 10.dp, vertical = if (compact) 7.dp else 10.dp),
        horizontalAlignment = Alignment.Horizontal.Start,
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .size(if (compact) 24.dp else 28.dp)
                .background(badgeBg)
                .cornerRadius(9.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(spec.iconRes),
                contentDescription = spec.title,
                colorFilter = ColorFilter.tint(badgeFg),
                modifier = GlanceModifier.size(if (compact) 13.dp else 16.dp)
            )
        }
        Spacer(modifier = GlanceModifier.height(if (compact) 4.dp else 6.dp))
        Text(
            text = spec.title,
            style = TextStyle(
                color = palette.titleColor,
                fontSize = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        if (!compact) {
            Text(
                text = spec.subtitle,
                style = TextStyle(
                    color = palette.subtitleColor,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
    }
}
