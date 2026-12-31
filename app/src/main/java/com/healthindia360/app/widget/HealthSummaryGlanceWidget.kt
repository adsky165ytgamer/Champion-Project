package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import com.healthindia360.app.MainActivity
import com.healthindia360.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Upgraded Daily Wellness Hub Glance Widget using [SizeMode.Exact] for continuous
 * launcher resizing, customizable themes/metrics, and multi-route + live quick actions.
 *
 * Displays strictly non-sensitive summary metrics only (never medication names,
 * dosages, medical bill titles/amounts, or OCR text).
 */
class HealthSummaryGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val (snapshot, config, appWidgetId) = withContext(Dispatchers.IO) {
            val widgetId = runCatching {
                GlanceAppWidgetManager(context).getAppWidgetId(id)
            }.getOrDefault(AppWidgetManager.INVALID_APPWIDGET_ID)
            val snap = loadExtendedWellnessWidgetSnapshot(context)
            val cfg = WidgetConfigStore(context).getConfig(widgetId, WidgetKind.WELLNESS_HUB)
            Triple(snap, cfg, widgetId)
        }

        provideContent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme {
                    HealthSummaryHubContent(context, appWidgetId, snapshot, config)
                }
            } else {
                GlanceTheme(colors = HealthWidgetDefaultColors.colors) {
                    HealthSummaryHubContent(context, appWidgetId, snapshot, config)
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
        val fallback = RemoteViews(
            context.packageName,
            R.layout.widget_summary_initial_fallback
        )
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    companion object {
        internal fun openAppRouteIntent(context: Context, route: String): Intent {
            val uri = Uri.parse("${context.packageName}://open/$route")
            return Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}

@Composable
private fun HealthSummaryHubContent(
    context: Context,
    appWidgetId: Int,
    snapshot: ExtendedWellnessWidgetSnapshot,
    config: WidgetStyleConfig
) {
    val size = LocalSize.current
    val tier = resolveWidgetSizeTier(size)
    val palette = rememberWidgetPalette(config)
    val title = config.effectiveTitle("Health India 360")
    val configureAction = WidgetActions.openConfig(context, appWidgetId, WidgetKind.WELLNESS_HUB)
    val refreshAction = WidgetActions.refreshAll()
    val cornerDp = config.cornerStyle.radiusDp

    GlanceWidgetRoot(
        config = config,
        palette = palette,
        rootClickAction = WidgetActions.openRoute(context, "home"),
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
                        text = "${snapshot.readinessScore}",
                        style = TextStyle(
                            color = palette.accentPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Box(
                        modifier = GlanceModifier
                            .size(24.dp)
                            .background(palette.accentContainer)
                            .cornerRadius(99.dp)
                            .clickable(configureAction),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            provider = ImageProvider(R.drawable.ic_widget_tune),
                            contentDescription = "Customize",
                            colorFilter = ColorFilter.tint(palette.onAccentContainer),
                            modifier = GlanceModifier.size(13.dp)
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "%,d steps", snapshot.base.todaySteps),
                    style = TextStyle(
                        color = palette.titleColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = snapshot.base.reminderSummaryText,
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
                    badgeText = "${snapshot.readinessScore}/100",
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
                    val leftInfo = resolveMetricDisplay(
                        config.metrics.getOrElse(0) { WidgetMetricSlot.STEPS },
                        snapshot
                    )
                    val rightInfo = resolveMetricDisplay(
                        config.metrics.getOrElse(1) { WidgetMetricSlot.REMINDERS },
                        snapshot
                    )
                    WidgetMetricTile(
                        context = context,
                        info = leftInfo,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = true,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WidgetMetricTile(
                        context = context,
                        info = rightInfo,
                        palette = palette,
                        showProgress = false,
                        compact = true,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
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
                val slots = config.metrics.take(2)
                slots.forEachIndexed { idx, slot ->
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
                    badgeText = "Readiness ${snapshot.readinessScore}/100",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = refreshAction,
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    val left = resolveMetricDisplay(config.metrics.getOrElse(0) { WidgetMetricSlot.STEPS }, snapshot)
                    val right = resolveMetricDisplay(config.metrics.getOrElse(1) { WidgetMetricSlot.WATER }, snapshot)
                    WidgetMetricTile(
                        context = context,
                        info = left,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Spacer(modifier = GlanceModifier.width(8.dp))
                    WidgetMetricTile(
                        context = context,
                        info = right,
                        palette = palette,
                        showProgress = config.showProgressBars,
                        compact = false,
                        cornerRadiusDp = cornerDp,
                        modifier = GlanceModifier.defaultWeight()
                    )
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
                    badgeText = "${snapshot.readinessScore}/100 · ${snapshot.readinessStatus}",
                    palette = palette,
                    showBadge = config.showHeaderBadge,
                    configureAction = configureAction,
                    refreshAction = refreshAction,
                    compact = false
                )
                Spacer(modifier = GlanceModifier.height(8.dp))

                // Readiness highlight bar
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(palette.accentContainer)
                        .cornerRadius(cornerDp.coerceAtMost(18).dp)
                        .clickable(WidgetActions.openRoute(context, "insights"))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Vertical.CenterVertically
                ) {
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = "Daily Readiness · ${snapshot.readinessStatus}",
                            style = TextStyle(
                                color = palette.onAccentContainer,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = (snapshot.readinessScore / 100f).coerceIn(0f, 1f),
                            color = palette.accentPrimary,
                            backgroundColor = palette.trackBackground,
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .cornerRadius(99.dp)
                        )
                    }
                    Spacer(modifier = GlanceModifier.width(10.dp))
                    Text(
                        text = "${snapshot.readinessScore}%",
                        style = TextStyle(
                            color = palette.onAccentContainer,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }

                Spacer(modifier = GlanceModifier.height(8.dp))
                val slots = config.metrics.ifEmpty {
                    listOf(
                        WidgetMetricSlot.STEPS,
                        WidgetMetricSlot.WATER,
                        WidgetMetricSlot.REMINDERS,
                        WidgetMetricSlot.SLEEP
                    )
                }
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
