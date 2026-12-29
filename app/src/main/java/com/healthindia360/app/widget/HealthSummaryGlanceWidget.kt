package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import com.healthindia360.app.MainActivity
import com.healthindia360.app.R
import com.projectdown.stack.ui.DownClinicalDarkColorScheme
import com.projectdown.stack.ui.DownClinicalLightColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object HealthSummaryWidgetGlanceColors {
    val colors = ColorProviders(
        light = DownClinicalLightColorScheme,
        dark = DownClinicalDarkColorScheme
    )
}

/**
 * First Home-Screen Widget for Health India 360 built with Jetpack Glance.
 *
 * Displays strictly non-sensitive summary metrics only:
 * - Today's activity / steps progress toward the daily goal
 * - Next upcoming reminder time and due count (no medication names, bills, or OCR text)
 */
class HealthSummaryGlanceWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_SIZES)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            loadWellnessWidgetSnapshot(context)
        }
        provideContent {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceTheme {
                    HealthSummaryWidgetContent(context = context, snapshot = snapshot)
                }
            } else {
                GlanceTheme(colors = HealthSummaryWidgetGlanceColors.colors) {
                    HealthSummaryWidgetContent(context = context, snapshot = snapshot)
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
        private val COMPACT_SIZE = DpSize(140.dp, 100.dp)
        private val WIDE_SIZE = DpSize(240.dp, 110.dp)
        private val EXPANDED_SIZE = DpSize(240.dp, 190.dp)

        private val RESPONSIVE_SIZES = setOf(
            COMPACT_SIZE,
            WIDE_SIZE,
            EXPANDED_SIZE
        )

        internal fun openAppRouteIntent(context: Context, route: String): Intent {
            val uri = Uri.parse("${context.packageName}://open/$route")
            return Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
        }
    }
}

@Composable
private fun HealthSummaryWidgetContent(
    context: Context,
    snapshot: WellnessWidgetSnapshot
) {
    val size = LocalSize.current
    val isCompact = size.width < 220.dp
    val showExpandedHeader = size.height >= 160.dp

    val openHomeAction = actionStartActivity(
        HealthSummaryGlanceWidget.openAppRouteIntent(context, "home")
    )
    val openStepsAction = actionStartActivity(
        HealthSummaryGlanceWidget.openAppRouteIntent(context, "steps")
    )
    val openMedsAction = actionStartActivity(
        HealthSummaryGlanceWidget.openAppRouteIntent(context, "meds")
    )

    val containerModifier = GlanceModifier
        .fillMaxSize()
        .appWidgetBackground()
        .then(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GlanceModifier
                    .background(GlanceTheme.colors.widgetBackground)
                    .cornerRadius(android.R.dimen.system_app_widget_background_radius)
            } else {
                GlanceModifier
                    .background(ImageProvider(R.drawable.widget_background_fallback))
                    .cornerRadius(R.dimen.widget_fallback_corner_radius)
            }
        )
        .clickable(openHomeAction)
        .padding(horizontal = 14.dp, vertical = 12.dp)

    Column(
        modifier = containerModifier,
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Text(
                text = "Health India 360",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (isCompact) 13.sp else 14.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight()
            )
            if (!isCompact) {
                Box(
                    modifier = GlanceModifier
                        .background(GlanceTheme.colors.primaryContainer)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${snapshot.stepsProgressPercent}% goal",
                        style = TextStyle(
                            color = GlanceTheme.colors.onPrimaryContainer,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
            }
        }

        if (showExpandedHeader) {
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = "Daily summary",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        // Activity / Steps row -> deep links directly to Fitness -> Steps
        WidgetMetricRow(
            iconRes = R.drawable.ic_nav_steps,
            iconTint = GlanceTheme.colors.onPrimaryContainer,
            iconContainerBg = GlanceTheme.colors.primaryContainer,
            cardBg = GlanceTheme.colors.surfaceVariant,
            label = "Activity",
            value = snapshot.stepsSummaryText,
            isCompact = isCompact,
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(openStepsAction)
        )

        Spacer(modifier = GlanceModifier.height(6.dp))

        // Reminders row -> deep links directly to Medications (time + count only, never names)
        WidgetMetricRow(
            iconRes = R.drawable.ic_bento_reminder,
            iconTint = GlanceTheme.colors.onSecondaryContainer,
            iconContainerBg = GlanceTheme.colors.secondaryContainer,
            cardBg = GlanceTheme.colors.surfaceVariant,
            label = "Reminders",
            value = snapshot.reminderSummaryText,
            isCompact = isCompact,
            modifier = GlanceModifier
                .fillMaxWidth()
                .clickable(openMedsAction)
        )
    }
}

@Composable
private fun WidgetMetricRow(
    iconRes: Int,
    iconTint: androidx.glance.unit.ColorProvider,
    iconContainerBg: androidx.glance.unit.ColorProvider,
    cardBg: androidx.glance.unit.ColorProvider,
    label: String,
    value: String,
    isCompact: Boolean,
    modifier: GlanceModifier = GlanceModifier
) {
    Row(
        modifier = modifier
            .background(cardBg)
            .cornerRadius(14.dp)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .size(if (isCompact) 26.dp else 30.dp)
                .background(iconContainerBg)
                .cornerRadius(9.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = label,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = GlanceModifier.size(if (isCompact) 15.dp else 17.dp)
            )
        }
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            if (!isCompact) {
                Text(
                    text = label,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
            Text(
                text = value,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (isCompact) 12.sp else 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}
