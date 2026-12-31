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
 * Interactive Fitness & Hydration Live Glance Widget.
 * Features live progress bars and one-tap +250 ml water and +500 steps actions
 * directly on the home screen alongside per-pillar deep links.
 */
class HydrationStepsGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (snapshot, config, appWidgetId) = withContext(Dispatchers.IO) {
            val widgetId = runCatching {
                GlanceAppWidgetManager(context).getAppWidgetId(id)
            }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
            val snap = loadExtendedWellnessWidgetSnapshot(context)
            val cfg = WidgetConfigStore(context).getConfig(widgetId, WidgetKind.FITNESS_LIVE)
            Triple(snap, cfg, widgetId)
        }

        provideContent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme {
                    HydrationStepsWidgetContent(context, appWidgetId, snapshot, config)
                }
            } else {
                GlanceTheme(colors = HealthWidgetDefaultColors.colors) {
                    HydrationStepsWidgetContent(context, appWidgetId, snapshot, config)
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

class HydrationStepsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HydrationStepsGlanceWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val store = WidgetConfigStore(context)
        appWidgetIds.forEach { store.deleteConfig(it) }
    }
}

@Composable
private fun HydrationStepsWidgetContent(
    context: Context,
    appWidgetId: Int,
    snapshot: ExtendedWellnessWidgetSnapshot,
    config: WidgetStyleConfig
) {
    val size = LocalSize.current
    val tier = resolveWidgetSizeTier(size)
    val palette = rememberWidgetPalette(config)
    val title = config.effectiveTitle("Fitness & Hydration")
    val configureAction = WidgetActions.openConfig(context, appWidgetId, WidgetKind.FITNESS_LIVE)
    val cornerDp = config.cornerStyle.radiusDp

    val waterInfo = resolveMetricDisplay(WidgetMetricSlot.WATER, snapshot)
    val stepsInfo = resolveMetricDisplay(WidgetMetricSlot.STEPS, snapshot)
    val exerciseInfo = resolveMetricDisplay(WidgetMetricSlot.EXERCISE, snapshot)
    val sleepInfo = resolveMetricDisplay(WidgetMetricSlot.SLEEP, snapshot)

    GlanceWidgetRoot(
        config = config,
        palette = palette,
        rootClickAction = WidgetActions.openRoute(context, "water"),
        paddingHorizontal = if (tier == WidgetSizeTier.TINY) 10.dp else 14.dp,
        paddingVertical = if (tier == WidgetSizeTier.TINY) 10.dp else 12.dp
    ) {
        when (tier) {
            WidgetSizeTier.TINY -> {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    Text(
                        text = "${snapshot.waterPercent}%",
                        style = TextStyle(
                            color = palette.accentPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Box(
                        modifier = GlanceModifier
                            .background(palette.accentContainer)
                            .cornerRadius(99.dp)
                            .clickable(WidgetActions.logWater(250))
                            .padding(horizontal = 7.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+250",
                            style = TextStyle(
                                color = palette.onAccentContainer,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.height(5.dp))
                Text(
                    text = snapshot.waterShortText,
                    style = TextStyle(
                        color = palette.titleColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                LinearProgressIndicator(
                    progress = waterInfo.progressRatio,
                    color = palette.accentPrimary,
                    backgroundColor = palette.trackBackground,
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .cornerRadius(99.dp)
                )
            }

            WidgetSizeTier.STRIP -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "${snapshot.waterPercent}% H₂O",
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
                    WidgetMetricTile(
                        context = context,
                        info = waterInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = true,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WidgetMetricTile(
                        context = context,
                        info = stepsInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = true,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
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
                WidgetMetricTile(
                    context = context,
                    info = waterInfo,
                    palette = palette,
                    showProgress = config.showProgressBars,
                    compact = true,
                    cornerRadiusDp = cornerDp,
                    modifier = GlanceModifier.fillMaxWidth()
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                WidgetMetricTile(
                    context = context,
                    info = stepsInfo,
                    palette = palette,
                    showProgress = config.showProgressBars,
                    compact = true,
                    cornerRadiusDp = cornerDp,
                    modifier = GlanceModifier.fillMaxWidth()
                )
                Spacer(modifier = GlanceModifier.height(6.dp))
                WidgetQuickActionDock(
                    context = context,
                    actions = listOf(WidgetQuickAction.LOG_WATER_250, WidgetQuickAction.LOG_STEPS_500),
                    palette = palette,
                    maxVisible = 2,
                    compact = true
                )
            }

            WidgetSizeTier.MEDIUM -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "Live · ${snapshot.readinessScore}%",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = WidgetActions.refreshAll(),
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetMetricTile(
                        context = context,
                        info = waterInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    WidgetMetricTile(
                        context = context,
                        info = stepsInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
                if (config.showActionDock) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    WidgetQuickActionDock(
                        context = context,
                        actions = config.quickActions.ifEmpty {
                            listOf(
                                WidgetQuickAction.LOG_WATER_250,
                                WidgetQuickAction.LOG_STEPS_500,
                                WidgetQuickAction.OPEN_FITNESS
                            )
                        },
                        palette = palette,
                        maxVisible = 3,
                        compact = true
                    )
                }
            }

            WidgetSizeTier.EXPANDED -> {
                WidgetHeaderBar(
                    title = title,
                    badgeText = "4 Pillars · ${snapshot.readinessScore}/100",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = WidgetActions.refreshAll(),
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetMetricTile(
                        context = context,
                        info = waterInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    WidgetMetricTile(
                        context = context,
                        info = stepsInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(modifier = GlanceModifier.fillMaxWidth()) {
                    WidgetMetricTile(
                        context = context,
                        info = exerciseInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    WidgetMetricTile(
                        context = context,
                        info = sleepInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                }
                if (config.showActionDock) {
                    Spacer(modifier = GlanceModifier.height(8.dp))
                    WidgetQuickActionDock(
                        context = context,
                        actions = listOf(
                            WidgetQuickAction.LOG_WATER_250,
                            WidgetQuickAction.LOG_STEPS_500,
                            WidgetQuickAction.OPEN_FITNESS,
                            WidgetQuickAction.OPEN_AI_COACH
                        ),
                        palette = palette,
                        maxVisible = 4,
                        compact = false
                    )
                }
            }
        }
    }
}
