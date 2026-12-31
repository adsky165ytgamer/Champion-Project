package com.healthindia360.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import com.healthindia360.app.HealthIndia360App
import com.healthindia360.app.cache.ViewCache
import com.healthindia360.app.data.Repository
import com.healthindia360.app.data.StepEntry
import com.healthindia360.app.data.StepsRepository
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WalkType
import com.healthindia360.app.data.WaterEntry
import com.healthindia360.app.python.InsightsBridge
import com.healthindia360.app.python.PythonBridge
import com.healthindia360.app.python.StepsBridge
import java.util.UUID

object WidgetActionParams {
    val AMOUNT_ML = ActionParameters.Key<Int>("amount_ml")
    val STEP_COUNT = ActionParameters.Key<Int>("step_count")
}

/**
 * Glance ActionCallback for logging hydration directly from a home-screen widget.
 * Keeps a public zero-argument constructor per Android Glance requirements.
 */
class LogWaterWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appContext = context.applicationContext
        val amountMl = (parameters[WidgetActionParams.AMOUNT_ML] ?: 250).coerceIn(50, 2000)
        val id = UUID.randomUUID().toString()
        val time = TimeUtil.nowTime()
        val date = TimeUtil.todayStr()
        val repo = Repository(appContext)
        val entry = PythonBridge.logEntry(id, time, amountMl, date)
            ?: WaterEntry(id, time, amountMl, date, WaterEntry.EntryType.ONE_OFF, true, null)
        repo.addEntry(entry)
        ViewCache.clear()
        InsightsBridge.clearPythonCache()
        (appContext as? HealthIndia360App)?.syncManager?.notifyLocalMutation(
            namespace = "water",
            mutatedIds = listOf(id)
        )
        updateAllWellnessWidgetsSuspend(appContext)
    }
}

/**
 * Glance ActionCallback for logging quick steps directly from a home-screen widget.
 * Keeps a public zero-argument constructor per Android Glance requirements.
 */
class LogStepsWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appContext = context.applicationContext
        val steps = (parameters[WidgetActionParams.STEP_COUNT] ?: 500).coerceIn(50, 25_000)
        val id = UUID.randomUUID().toString()
        val date = TimeUtil.todayStr()
        val time = TimeUtil.nowTime()
        val repo = StepsRepository(appContext)
        val entry = StepsBridge.addSteps(id, steps, date, WalkType.CASUAL, time, StepEntry.EntryType.ONE_OFF)
            ?: StepEntry(id, steps, date, WalkType.CASUAL, time, StepEntry.EntryType.ONE_OFF)
        repo.addEntry(entry)
        ViewCache.clear()
        InsightsBridge.clearPythonCache()
        (appContext as? HealthIndia360App)?.syncManager?.notifyLocalMutation(
            namespace = "steps",
            mutatedIds = listOf(id)
        )
        updateAllWellnessWidgetsSuspend(appContext)
    }
}

/**
 * Glance ActionCallback to force-refresh all active Health India 360 home-screen widgets.
 */
class RefreshWidgetsAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appContext = context.applicationContext
        ViewCache.clear()
        InsightsBridge.clearPythonCache()
        updateAllWellnessWidgetsSuspend(appContext)
    }
}

object WidgetActions {
    fun openRoute(context: Context, route: String): Action =
        actionStartActivity(HealthSummaryGlanceWidget.openAppRouteIntent(context, route))

    fun openConfig(context: Context, appWidgetId: Int, kind: WidgetKind): Action {
        val intent = Intent(context, WidgetConfigActivity::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(WidgetConfigActivity.EXTRA_WIDGET_KIND, kind.key)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return actionStartActivity(intent)
    }

    fun logWater(amountMl: Int = 250): Action = actionRunCallback<LogWaterWidgetAction>(
        actionParametersOf(WidgetActionParams.AMOUNT_ML to amountMl)
    )

    fun logSteps(stepCount: Int = 500): Action = actionRunCallback<LogStepsWidgetAction>(
        actionParametersOf(WidgetActionParams.STEP_COUNT to stepCount)
    )

    fun refreshAll(): Action = actionRunCallback<RefreshWidgetsAction>()

    fun forQuickAction(context: Context, quickAction: WidgetQuickAction): Action = when (quickAction) {
        WidgetQuickAction.LOG_WATER_250 -> logWater(250)
        WidgetQuickAction.LOG_STEPS_500 -> logSteps(500)
        else -> openRoute(context, quickAction.route ?: "home")
    }
}
