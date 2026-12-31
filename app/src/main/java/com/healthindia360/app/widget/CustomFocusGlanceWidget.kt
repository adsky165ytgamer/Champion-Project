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
import androidx.glance.appwidget.LinearProgressIndicator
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
 * Fully user-customizable Glance widget:
 * Users configure its title, theme, accent color, corner style, 1..4 live metric cards,
 * progress bar visibility, and up to 4 live / deep-link action buttons per widget instance.
 */
class CustomFocusGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (snapshot, config, appWidgetId) = withContext(Dispatchers.IO) {
            val widgetId = runCatching {
                GlanceAppWidgetManager(context).getAppWidgetId(id)
            }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
            val snap = loadExtendedWellnessWidgetSnapshot(context)
            val cfg = WidgetConfigStore(context).getConfig(widgetId, WidgetKind.CUSTOM_FOCUS)
            Triple(snap, cfg, widgetId)
        }

        provideContent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme {
                    CustomFocusWidgetContent(context, appWidgetId, snapshot, config)
                }
            } else {
                GlanceTheme(colors = HealthWidgetDefaultColors.colors) {
                    CustomFocusWidgetContent(context, appWidgetId, snapshot, config)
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

class CustomFocusWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CustomFocusGlanceWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetConfigStore(context)
        appWidgetIds.forEach { store.deleteConfig(it) }
    }
}

@Composable
private fun CustomFocusWidgetContent(
    context: Context,
    appWidgetId: Int,
    snapshot: ExtendedWellnessWidgetSnapshot,
    config: WidgetStyleConfig
) {
    val size = LocalSize.current
    val tier = resolveWidgetSizeTier(size)
    val palette = rememberWidgetPalette(config)
    val slots = config.metrics.ifEmpty { listOf(WidgetMetricSlot.WATER) }
    val primarySlot = slots.first()
    val primaryInfo = resolveMetricDisplay(primarySlot, snapshot)
    val title = config.effectiveTitle(primaryInfo.title)
    val configureAction = WidgetActions.openConfig(context, appWidgetId, WidgetKind.CUSTOM_FOCUS)
    val refreshAction = WidgetActions.refreshAll()
    val cornerDp = config.cornerStyle.radiusDp

    GlanceWidgetRoot(
        config = config,
        palette = palette,
        rootClickAction = WidgetActions.openRoute(context, primaryInfo.route),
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
                            .size(24.dp)
                            .background(palette.accentContainer)
                            .cornerRadius(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(primaryInfo.iconRes),
                            contentDescription = primaryInfo.title,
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
                    text = primaryInfo.primaryValue,
                    style = TextStyle(
                        color = palette.titleColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = primaryInfo.title,
                    style = TextStyle(
                        color = palette.subtitleColor,
                        fontSize = 10.sp
                    ),
                    maxLines = 1
                )
                if (config.showProgressBars) {
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = primaryInfo.progressRatio,
                        color = palette.accentPrimary,
                        backgroundColor = palette.trackBackground,
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .cornerRadius(99.dp)
                    )
                }
            }

            WidgetSizeTier.STRIP -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "${snapshot.readinessScore}%",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = null,
                    compact = true
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    val visibleSlots = slots.take(if (size.width >= 290.dp) 3 else 2)
                    visibleSlots.forEachIndexed { idx, slot ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(6.dp))
                        WidgetMetricTile(
                            context = context,
                            info = resolveMetricDisplay(slot, snapshot),
                            palette = palette,
                            showProgress = config.showProgressBars,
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
                    badgeText = "${snapshot.readinessScore}/100",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = null,
                    compact = true
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                slots.take(2).forEachIndexed { idx, slot ->
                    if (idx > 0) Spacer(modifier = GlanceModifier.height(6.dp))
                    WidgetMetricTile(
                        context = context,
                        info = resolveMetricDisplay(slot, snapshot),
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = true,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.fillMaxWidth()
                    )
                }
                if (config.showActionDock && config.quickActions.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    WidgetQuickActionDock(
                        context = context,
                        actions = config.quickActions,
                        palette = palette,
                        maxVisible = 2,
                        compact = true
                    )
                }
            }

            WidgetSizeTier.MEDIUM -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "Custom · ${slots.size} tiles",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = refreshAction,
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                val rowSlots = slots.take(if (size.width >= 310.dp) 3 else 2)
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    rowSlots.forEachIndexed { idx, slot ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(8.dp))
                        WidgetMetricTile(
                            context = context,
                            info = resolveMetricDisplay(slot, snapshot),
                            palette = palette,
                            showProgress = config.showProgressBars,
                            compact = false,
                            cornerRadiusDp = cornerDp,
                            modifier = GlanceModifier.defaultWeight()
                        )
                    }
                }
                if (config.showActionDock && config.quickActions.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    WidgetQuickActionDock(
                        context = context,
                        actions = config.quickActions,
                        palette = palette,
                        maxVisible = 3,
                        compact = true
                    )
                }
            }

            WidgetSizeTier.EXPANDED -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "${snapshot.readinessScore}/100",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = refreshAction,
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                val topRow = slots.take(2)
                val bottomRow = slots.drop(2).take(2)
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    topRow.forEachIndexed { idx, slot ->
                        if (idx > 0) Spacer(modifier = GlanceModifier.width(8.dp))
                        WidgetMetricTile(
                            context = context,
                            info = resolveMetricDisplay(slot, snapshot),
                            palette = palette,
                            showProgress = config.showProgressBars,
                            compact = false,
                            cornerRadiusDp = cornerDp,
                            modifier = GlanceModifier.defaultWeight()
                        )
                    }
                }
                if (bottomRow.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        bottomRow.forEachIndexed { idx, slot ->
                            if (idx > 0) Spacer(modifier = GlanceModifier.width(8.dp))
                            WidgetMetricTile(
                                context = context,
                                info = resolveMetricDisplay(slot, snapshot),
                                palette = palette,
                                showProgress = config.showProgressBars,
                                compact = false,
                                cornerRadiusDp = cornerDp,
                                modifier = GlanceModifier.defaultWeight()
                            )
                        }
                    }
                }
                if (config.showActionDock && config.quickActions.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    WidgetQuickActionDock(
                        context = context,
                        actions = config.quickActions,
                        palette = palette,
                        maxVisible = 4,
                        compact = false
                    )
                }
            }
        }
    }
}
