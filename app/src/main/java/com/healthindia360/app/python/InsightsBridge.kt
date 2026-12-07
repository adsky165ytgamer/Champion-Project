package com.healthindia360.app.python

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import com.chaquo.python.Python
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.InsightRecommendation
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import com.healthindia360.app.data.PillarScores
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WellnessPillar
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.DeviceTier
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.ai.AiCapability
import com.projectdown.stack.ai.AiInferenceConfig
import com.projectdown.stack.ai.AiStreamEvent
import com.projectdown.stack.ai.DownAiModelSpec
import com.projectdown.stack.ai.DownAiPipeline
import com.projectdown.stack.ai.DownSharedAiPool
import com.projectdown.stack.optimizer.DownOptimizer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max

/** Deterministic local engine; it is always available and runs before any model. */
object DeterministicInsightsEngine {
    fun computePillarScores(snapshot: DailyWellnessSnapshot): PillarScores {
        val waterGoal = max(0, snapshot.waterGoalMl)
        val waterScore = if (waterGoal > 0) ((max(0, snapshot.waterTotalMl) * 100) / waterGoal).coerceIn(0, 100) else 0
        val stepsGoal = max(0, snapshot.stepsGoal)
        val stepsScore = if (stepsGoal > 0) ((max(0, snapshot.stepsTotal) * 100) / stepsGoal).coerceIn(0, 100) else 0
        val exGoal = max(0, snapshot.exerciseGoalMinutes)
        val exMin = max(0, snapshot.exerciseMinutes)
        val exScore = if (exGoal > 0) (((exMin * 100) / exGoal) + if (snapshot.routineCount > 0 && exMin > 0) 5 else 0).coerceIn(0, 100) else 0
        val sleepGoalMin = if (snapshot.sleepGoalHours > 0.0) (snapshot.sleepGoalHours * 60.0).toInt() else 0
        val sleepMin = max(0, snapshot.sleepMinutes)
        val sleepScore = if (sleepGoalMin > 0 && sleepMin > 0) ((sleepMin * 100) / sleepGoalMin).coerceIn(0, 100) else 0
        return PillarScores(waterScore, stepsScore, exScore, sleepScore)
    }

    fun computeReadinessScore(scores: PillarScores): Int = ((scores.water + scores.steps + scores.exercise + scores.sleep + 2) / 4).coerceIn(0, 100)

    fun compute(snapshot: DailyWellnessSnapshot): InsightsReport {
        val scores = computePillarScores(snapshot)
        val readiness = computeReadinessScore(scores)
        val logged = listOf(scores.water, scores.steps, scores.exercise, scores.sleep).count { it > 0 }
        val status = when { logged == 0 -> "Fresh Start"; readiness >= 80 -> "Peak Balance"; readiness >= 50 -> "Steady Momentum"; else -> "Building Up" }
        val recs = buildRecommendations(snapshot, scores)
        val headline = when {
            logged == 0 -> "Log your first water, walk, workout, or sleep entry to unlock tailored guidance."
            readiness >= 80 -> "Strong balance across your daily habits today."
            recs.isNotEmpty() -> "Focus next on ${recs[0].pillar.key} to lift today's balance score."
            else -> "Keep logging across all four pillars for daily insights."
        }
        return InsightsReport(readiness, status, headline, scores, recs, InsightSource.LOCAL_ENGINE, TimeUtil.nowTime())
    }

    private fun buildRecommendations(snapshot: DailyWellnessSnapshot, scores: PillarScores): List<InsightRecommendation> {
        val waterGoal = max(1, snapshot.waterGoalMl); val waterMl = max(0, snapshot.waterTotalMl)
        val stepsGoal = max(1, snapshot.stepsGoal); val steps = max(0, snapshot.stepsTotal)
        val exGoal = max(1, snapshot.exerciseGoalMinutes); val exMin = max(0, snapshot.exerciseMinutes)
        val sleepGoal = if (snapshot.sleepGoalHours > 0.0) snapshot.sleepGoalHours else 8.0; val sleepMin = max(0, snapshot.sleepMinutes)
        val candidates = mutableListOf<Pair<Int, InsightRecommendation>>()
        if (waterMl == 0) candidates += (105 - scores.water) to InsightRecommendation("rec_water_start", WellnessPillar.WATER, "Start hydration early", "Log your first 250 ml glass toward today's $waterGoal ml target.", "Log Water", 0, 1)
        else if (waterMl < waterGoal) candidates += (100 - scores.water) to InsightRecommendation("rec_water_topup", WellnessPillar.WATER, "Stay on pace with water", "${waterGoal - waterMl} ml remaining to hit your $waterGoal ml goal.", "Log Water", 0, 1)
        if (sleepMin == 0) candidates += (103 - scores.sleep) to InsightRecommendation("rec_sleep_log", WellnessPillar.SLEEP, "Log last night's rest", String.format(Locale.US, "Record bedtime and wake-up against your %.1f hr goal.", sleepGoal), "Log Sleep", 3, 2)
        else if (snapshot.sleepRoundedHalfHours < sleepGoal - 0.5) candidates += (100 - scores.sleep) to InsightRecommendation("rec_sleep_debt", WellnessPillar.SLEEP, "Prioritize recovery tonight", String.format(Locale.US, "Logged %.1f hr vs %.1f hr goal. Aim to wind down 30 minutes earlier.", snapshot.sleepRoundedHalfHours, sleepGoal), "Sleep Settings", 3, 2)
        if (steps == 0) candidates += (102 - scores.steps) to InsightRecommendation("rec_steps_start", WellnessPillar.STEPS, "Take a short walk break", "Add a quick 1,000-step walk toward your $stepsGoal step target.", "Add Steps", 1, 3)
        else if (steps < stepsGoal) candidates += (100 - scores.steps) to InsightRecommendation("rec_steps_finish", WellnessPillar.STEPS, "Close the step gap", "${stepsGoal - steps} steps left to reach $stepsGoal.", "Add Steps", 1, 3)
        val exRemaining = max(0, exGoal - exMin)
        if (exMin == 0) candidates += (101 - scores.exercise) to InsightRecommendation("rec_exercise_start", WellnessPillar.EXERCISE, "Schedule an active session", "Log $exGoal minutes of movement or run a saved routine.", "Log Exercise", 2, 3)
        else if (exRemaining > 0 || snapshot.routineCount == 0) candidates += (100 - scores.exercise) to InsightRecommendation("rec_exercise_routine", WellnessPillar.EXERCISE, "Pair movement with hydration", if (exRemaining > 0) "$exRemaining min left for your $exGoal min target." else "Save your session as a routine to keep checkpoints consistent.", "Open Exercise", 2, 3)
        val ordered = candidates.sortedByDescending { it.first }.take(3).mapIndexed { i, pair -> pair.second.copy(priority = i + 1) }
        return when {
            ordered.isEmpty() -> listOf(InsightRecommendation("rec_all_balanced", WellnessPillar.EXERCISE, "All four targets reached", "Water, steps, exercise, and sleep are on target today.", "View Exercise", 2, 1), InsightRecommendation("rec_hydrate_maintain", WellnessPillar.WATER, "Maintain evening hydration", "Sip small amounts through the evening.", "Water Log", 0, 2))
            ordered.size == 1 -> ordered + InsightRecommendation("rec_sleep_consistency", WellnessPillar.SLEEP, "Keep a consistent sleep window", "Steady bedtime and wake-up times help recovery.", "View Sleep", 3, 2)
            else -> ordered
        }
    }
}

/** Local-first router. No AICore or ML Kit GenAI class is referenced. */
object InsightsBridge {
    private const val AI_GENERATE_TIMEOUT_MS = 4_000L
    private const val AI_BACKOFF_MS = 5 * 60_000L
    private const val MODEL_ID = "healthindia360-local"
    private const val MODEL_FILE = "healthindia360.task"
    private var backoffUntilMs = 0L
    private var pool: DownSharedAiPool? = null

    private fun module() = Python.getInstance().getModule("insights")
    private fun jsonModule() = Python.getInstance().getModule("json")

    fun snapshotToJson(snapshot: DailyWellnessSnapshot): String = JSONObject().apply {
        put("dateKey", snapshot.dateKey); put("waterTotalMl", snapshot.waterTotalMl); put("waterGoalMl", snapshot.waterGoalMl)
        put("stepsTotal", snapshot.stepsTotal); put("stepsGoal", snapshot.stepsGoal); put("stepsDistanceKm", snapshot.stepsDistanceKm)
        put("exerciseMinutes", snapshot.exerciseMinutes); put("exerciseGoalMinutes", snapshot.exerciseGoalMinutes); put("exerciseCount", snapshot.exerciseCount); put("routineCount", snapshot.routineCount)
        snapshot.lastExerciseType?.let { put("lastExerciseType", it) }; put("sleepMinutes", snapshot.sleepMinutes); put("sleepRoundedHalfHours", snapshot.sleepRoundedHalfHours)
        put("sleepSevenDayAvgHalfHours", snapshot.sleepSevenDayAvgHalfHours); put("sleepGoalHours", snapshot.sleepGoalHours); put("sleepConsistencyLabel", snapshot.sleepConsistencyLabel)
    }.toString()

    fun computeBaseReport(snapshot: DailyWellnessSnapshot): InsightsReport {
        if (PythonBridge.isAvailable()) runCatching {
            val result = module().callAttr("compute_daily_insights", snapshotToJson(snapshot))
            parseReportJson(jsonModule().callAttr("dumps", result).toString())
        }.getOrNull()?.let { return it }
        return DeterministicInsightsEngine.compute(snapshot)
    }

    suspend fun generateInsights(context: Context, snapshot: DailyWellnessSnapshot, optimizer: DownOptimizer?): InsightsReport {
        val base = computeBaseReport(snapshot)
        val spec = localModelSpec(context) ?: return base
        if (optimizer == null || !deviceAllowsAi(context, spec, optimizer)) return base
        if (System.currentTimeMillis() < backoffUntilMs) return base
        val report = runCatching { PreflightSystemScanner(context.applicationContext).scan() }.getOrNull() ?: return base
        val aiPool = synchronized(this) { pool ?: DownSharedAiPool(context.applicationContext, optimizer).also { pool = it } }
        return try {
            val tokens = StringBuilder()
            val completed = withTimeoutOrNull(AI_GENERATE_TIMEOUT_MS) {
                DownAiPipeline(aiPool).streamOnce("healthindia360", AiCapability.SUMMARIZATION, spec, report, buildPrompt(base, snapshot), AiInferenceConfig(topK = 20, topP = 0.9f, temperature = 0.2f)).collect { event ->
                    if (event is AiStreamEvent.Token) tokens.append(event.text)
                }
                true
            } ?: false
            if (completed && tokens.isNotBlank()) applyAiRefinement(base, tokens.toString()) else base
        } catch (_: Throwable) {
            backoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            base
        }
    }

    private fun localModelSpec(context: Context): DownAiModelSpec? {
        val file = File(context.filesDir, "models/$MODEL_FILE")
        if (!file.exists() || !file.isFile) return null
        return DownAiModelSpec(MODEL_ID, file.absolutePath, setOf(AiCapability.TEXT_GENERATION, AiCapability.SUMMARIZATION), minDeviceRamMb = 3072L)
    }

    private fun deviceAllowsAi(context: Context, spec: DownAiModelSpec, optimizer: DownOptimizer): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        if (power.isPowerSaveMode) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return false
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        if (battery?.isCharging == false && battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) in 0..14) return false
        if (optimizer.resourcePressure.value.shouldEvictIdleAssets) return false
        val report = runCatching { PreflightSystemScanner(context.applicationContext).scan() }.getOrNull() ?: return false
        if (report.telemetry.totalRamMb in 1 until spec.minDeviceRamMb) return false
        return DeviceProfileEngine().classifyAndTune(report, optimizer).tier != DeviceTier.LOW
    }

    private fun buildPrompt(base: InsightsReport, snapshot: DailyWellnessSnapshot) = buildString {
        append("Return compact JSON only: {\"headline\":\"...\",\"tips\":[{\"id\":\"...\",\"guidance\":\"...\"}]}. No emojis or medical claims. ")
        append("Water ${snapshot.waterTotalMl}/${snapshot.waterGoalMl}ml, steps ${snapshot.stepsTotal}/${snapshot.stepsGoal}, exercise ${snapshot.exerciseMinutes}/${snapshot.exerciseGoalMinutes}min, sleep ${snapshot.sleepRoundedHalfHours}/${snapshot.sleepGoalHours}hr. Readiness ${base.readinessScore}/100. Tips: ")
        base.recommendations.forEach { append("${it.id}: ${it.guidance}; ") }
    }

    @Synchronized fun close() { pool?.shutdown(); pool = null }
    fun clearPythonCache() { if (PythonBridge.isAvailable()) runCatching { module().callAttr("clear_cache") } }

    private fun applyAiRefinement(base: InsightsReport, rawText: String): InsightsReport {
        val cleaned = rawText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val start = cleaned.indexOf('{'); val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return base
        return runCatching {
            val obj = JSONObject(cleaned.substring(start, end + 1)); val headline = obj.optString("headline").sanitize(110)
            val tips = obj.optJSONArray("tips"); val overrides = mutableMapOf<String, String>()
            if (tips != null) for (i in 0 until tips.length()) tips.optJSONObject(i)?.let { item -> item.optString("id").takeIf(String::isNotBlank)?.let { id -> item.optString("guidance").sanitize(140).takeIf(String::isNotBlank)?.let { overrides[id] = it } } }
            base.copy(headline = headline.ifBlank { base.headline }, recommendations = base.recommendations.map { it.copy(guidance = overrides[it.id] ?: it.guidance) }, source = InsightSource.ON_DEVICE_AI)
        }.getOrDefault(base)
    }

    private fun String.sanitize(maxLen: Int) = replace(Regex("[\\r\\n]+"), " ").replace(Regex("[^\\p{ASCII}]"), "").trim().take(maxLen)

    private fun parseReportJson(json: String): InsightsReport? = runCatching {
        val obj = JSONObject(json); val p = obj.optJSONObject("pillarScores") ?: JSONObject(); val scores = PillarScores(p.optInt("water").coerceIn(0, 100), p.optInt("steps").coerceIn(0, 100), p.optInt("exercise").coerceIn(0, 100), p.optInt("sleep").coerceIn(0, 100))
        val arr = obj.optJSONArray("recommendations") ?: JSONArray(); val recs = List(arr.length()) { i -> arr.getJSONObject(i).let { r -> val pillar = WellnessPillar.fromKey(r.optString("pillar", "water")); InsightRecommendation(r.optString("id", "rec_$i"), pillar, r.optString("title"), r.optString("guidance"), r.optString("actionLabel", "Open"), r.optInt("targetTab", pillar.targetTab), r.optInt("priority", i + 1)) } }
        InsightsReport(obj.optInt("readinessScore").coerceIn(0, 100), obj.optString("statusLabel", "Fresh Start"), obj.optString("headline"), scores, recs, InsightSource.LOCAL_ENGINE, obj.optString("generatedAt", TimeUtil.nowTime()))
    }.getOrNull()
}
