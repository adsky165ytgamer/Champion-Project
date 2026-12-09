package com.healthindia360.app.python

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import com.chaquo.python.Python
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.healthindia360.app.HealthIndia360App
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
import com.projectdown.stack.ai.AiSharingPolicy
import com.projectdown.stack.ai.AiStreamEvent
import com.projectdown.stack.ai.DownAiModelSpec
import com.projectdown.stack.ai.DownAiPipeline
import com.projectdown.stack.ai.DownAiPreflight
import com.projectdown.stack.core.DownPlatformServices
import com.projectdown.stack.optimizer.DownOptimizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic Kotlin engine mirroring `app/src/main/python/insights.py` 1:1.
 * Guarantees immediate baseline insights on launch 1 with zero division errors.
 */
object DeterministicInsightsEngine {

    fun computePillarScores(snapshot: DailyWellnessSnapshot): PillarScores {
        val waterGoal = max(0, snapshot.waterGoalMl)
        val waterScore = if (waterGoal > 0) {
            ((max(0, snapshot.waterTotalMl) * 100) / waterGoal).coerceIn(0, 100)
        } else 0

        val stepsGoal = max(0, snapshot.stepsGoal)
        val stepsScore = if (stepsGoal > 0) {
            ((max(0, snapshot.stepsTotal) * 100) / stepsGoal).coerceIn(0, 100)
        } else 0

        val exGoal = max(0, snapshot.exerciseGoalMinutes)
        val exMin = max(0, snapshot.exerciseMinutes)
        val exScore = if (exGoal > 0) {
            val base = ((exMin * 100) / exGoal).coerceIn(0, 100)
            val bonus = if (snapshot.routineCount > 0 && exMin > 0) 5 else 0
            (base + bonus).coerceIn(0, 100)
        } else 0

        val sleepGoalMin = if (snapshot.sleepGoalHours > 0.0) {
            (snapshot.sleepGoalHours * 60.0).toInt()
        } else 0
        val sleepMin = max(0, snapshot.sleepMinutes)
        val sleepScore = if (sleepGoalMin > 0 && sleepMin > 0) {
            ((sleepMin * 100) / sleepGoalMin).coerceIn(0, 100)
        } else 0

        return PillarScores(
            water = waterScore,
            steps = stepsScore,
            exercise = exScore,
            sleep = sleepScore
        )
    }

    fun computeReadinessScore(scores: PillarScores): Int {
        val total = scores.water + scores.steps + scores.exercise + scores.sleep
        return ((total + 2) / 4).coerceIn(0, 100)
    }

    fun compute(snapshot: DailyWellnessSnapshot): InsightsReport {
        val scores = computePillarScores(snapshot)
        val readiness = computeReadinessScore(scores)
        val loggedPillars = listOf(scores.water, scores.steps, scores.exercise, scores.sleep).count { it > 0 }
        val status = when {
            loggedPillars == 0 -> "Fresh Start"
            readiness >= 80 -> "Peak Balance"
            readiness >= 50 -> "Steady Momentum"
            else -> "Building Up"
        }
        val recs = buildRecommendations(snapshot, scores)
        val headline = when {
            loggedPillars == 0 -> "Log your first water, walk, workout, or sleep entry to unlock tailored guidance."
            readiness >= 80 -> "Strong balance across your daily habits today."
            recs.isNotEmpty() -> "Focus next on ${recs[0].pillar.key} to lift today's balance score."
            else -> "Keep logging across all four pillars for daily insights."
        }
        return InsightsReport(
            readinessScore = readiness,
            statusLabel = status,
            headline = headline,
            pillarScores = scores,
            recommendations = recs,
            source = InsightSource.LOCAL_ENGINE,
            generatedAt = TimeUtil.nowTime()
        )
    }

    private fun buildRecommendations(
        snapshot: DailyWellnessSnapshot,
        scores: PillarScores
    ): List<InsightRecommendation> {
        val waterGoal = max(1, snapshot.waterGoalMl)
        val waterMl = max(0, snapshot.waterTotalMl)
        val stepsGoal = max(1, snapshot.stepsGoal)
        val stepsTotal = max(0, snapshot.stepsTotal)
        val exGoal = max(1, snapshot.exerciseGoalMinutes)
        val exMin = max(0, snapshot.exerciseMinutes)
        val sleepGoalHr = if (snapshot.sleepGoalHours > 0.0) snapshot.sleepGoalHours else 8.0
        val sleepMin = max(0, snapshot.sleepMinutes)

        val candidates = mutableListOf<Pair<Int, InsightRecommendation>>()

        val waterRem = max(0, waterGoal - waterMl)
        if (waterMl == 0) {
            candidates += (100 - scores.water + 5) to InsightRecommendation(
                id = "rec_water_start",
                pillar = WellnessPillar.WATER,
                title = "Start hydration early",
                guidance = "Log your first 250 ml glass toward today's $waterGoal ml target.",
                actionLabel = "Log Water",
                targetTab = WellnessPillar.WATER.targetTab,
                priority = 1
            )
        } else if (waterRem > 0) {
            val glassesLeft = max(1, (waterRem + 249) / 250)
            candidates += (100 - scores.water) to InsightRecommendation(
                id = "rec_water_topup",
                pillar = WellnessPillar.WATER,
                title = "Stay on pace with water",
                guidance = "$waterRem ml remaining ($glassesLeft glasses) to hit your $waterGoal ml goal.",
                actionLabel = "Log Water",
                targetTab = WellnessPillar.WATER.targetTab,
                priority = 1
            )
        }

        if (sleepMin == 0) {
            val avgNote = if (snapshot.sleepSevenDayAvgHalfHours > 0.0) {
                String.format(Locale.US, " Your 7-day average is %.1f hr.", snapshot.sleepSevenDayAvgHalfHours)
            } else ""
            candidates += (100 - scores.sleep + 3) to InsightRecommendation(
                id = "rec_sleep_log",
                pillar = WellnessPillar.SLEEP,
                title = "Log last night's rest",
                guidance = String.format(
                    Locale.US,
                    "Record bedtime and wake-up to track recovery against your %.1f hr goal.%s",
                    sleepGoalHr,
                    avgNote
                ),
                actionLabel = "Log Sleep",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2
            )
        } else if (snapshot.sleepRoundedHalfHours < sleepGoalHr - 0.5) {
            candidates += (100 - scores.sleep) to InsightRecommendation(
                id = "rec_sleep_debt",
                pillar = WellnessPillar.SLEEP,
                title = "Prioritize recovery tonight",
                guidance = String.format(
                    Locale.US,
                    "Logged %.1f hr vs %.1f hr goal. Aim to wind down 30 minutes earlier.",
                    snapshot.sleepRoundedHalfHours,
                    sleepGoalHr
                ),
                actionLabel = "Sleep Settings",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2
            )
        }

        val stepsRem = max(0, stepsGoal - stepsTotal)
        if (stepsTotal == 0) {
            candidates += (100 - scores.steps + 2) to InsightRecommendation(
                id = "rec_steps_start",
                pillar = WellnessPillar.STEPS,
                title = "Take a short walk break",
                guidance = "Add a quick 1,000-step walk to kick off your $stepsGoal step daily target.",
                actionLabel = "Add Steps",
                targetTab = WellnessPillar.STEPS.targetTab,
                priority = 3
            )
        } else if (stepsRem > 0) {
            candidates += (100 - scores.steps) to InsightRecommendation(
                id = "rec_steps_finish",
                pillar = WellnessPillar.STEPS,
                title = "Close the step gap",
                guidance = "$stepsRem steps left to reach $stepsGoal. A brisk 10-minute walk adds roughly 1,000 steps.",
                actionLabel = "Add Steps",
                targetTab = WellnessPillar.STEPS.targetTab,
                priority = 3
            )
        }

        val exRem = max(0, exGoal - exMin)
        if (exMin == 0) {
            candidates += (100 - scores.exercise + 1) to InsightRecommendation(
                id = "rec_exercise_start",
                pillar = WellnessPillar.EXERCISE,
                title = "Schedule an active session",
                guidance = "Log $exGoal minutes of movement or run a saved routine with hydration checkpoints.",
                actionLabel = "Log Exercise",
                targetTab = WellnessPillar.EXERCISE.targetTab,
                priority = 3
            )
        } else if (exRem > 0 || snapshot.routineCount == 0) {
            candidates += (100 - scores.exercise) to InsightRecommendation(
                id = "rec_exercise_routine",
                pillar = WellnessPillar.EXERCISE,
                title = "Pair movement with hydration",
                guidance = if (exRem > 0) {
                    "$exRem min left for your $exGoal min target. Save a routine to track water checkpoints."
                } else {
                    "Save your session as a routine to keep hydration checkpoints consistent."
                },
                actionLabel = "Open Exercise",
                targetTab = WellnessPillar.EXERCISE.targetTab,
                priority = 3
            )
        }

        val ordered = candidates
            .sortedByDescending { it.first }
            .take(3)
            .mapIndexed { index, (_, rec) -> rec.copy(priority = index + 1) }

        return when {
            ordered.isEmpty() -> listOf(
                InsightRecommendation(
                    id = "rec_all_balanced",
                    pillar = WellnessPillar.EXERCISE,
                    title = "All four targets reached",
                    guidance = "Water, steps, exercise, and sleep are on target today. Keep the steady rhythm tomorrow.",
                    actionLabel = "View Exercise",
                    targetTab = WellnessPillar.EXERCISE.targetTab,
                    priority = 1
                ),
                InsightRecommendation(
                    id = "rec_hydrate_maintain",
                    pillar = WellnessPillar.WATER,
                    title = "Maintain evening hydration",
                    guidance = "Sip small amounts through the evening without disrupting your bedtime window.",
                    actionLabel = "Water Log",
                    targetTab = WellnessPillar.WATER.targetTab,
                    priority = 2
                )
            )
            ordered.size == 1 -> ordered + InsightRecommendation(
                id = "rec_sleep_consistency",
                pillar = WellnessPillar.SLEEP,
                title = "Keep a consistent sleep window",
                guidance = "Steady bedtime and wake-up times help lock in your 7-day sleep average.",
                actionLabel = "View Sleep",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2
            )
            else -> ordered
        }
    }
}

/**
 * Coordinates Python (`insights.py`), Project Down Stack runtime gating,
 * and on-device ML Kit GenAI Prompt refinement with guaranteed local fallback.
 */
object InsightsBridge {

    private const val AI_STATUS_TIMEOUT_MS = 1_500L
    private const val AI_GENERATE_TIMEOUT_MS = 4_000L
    private const val DOWN_AI_GENERATE_TIMEOUT_MS = 15_000L
    private const val AI_BACKOFF_MS = 5 * 60_000L
    private val AICORE_PACKAGES = listOf("com.google.android.aicore", "com.samsung.android.aicore")
    private val PREFERRED_MODEL_FILENAMES = listOf(
        "gemma-3-270m-it-int8.litertlm",
        "gemma3-1b-it-int4.litertlm",
        "gemma3-1b-int4.litertlm",
        "gemma-3n-e2b-it-int4.litertlm"
    )

    @Volatile
    private var aiClient: GenerativeModel? = null

    @Volatile
    private var aicoreBackoffUntilMs: Long = 0L

    @Volatile
    private var downAiBackoffUntilMs: Long = 0L

    private fun module() = Python.getInstance().getModule("insights")
    private fun jsonModule() = Python.getInstance().getModule("json")

    fun snapshotToJson(snapshot: DailyWellnessSnapshot): String = JSONObject().apply {
        put("dateKey", snapshot.dateKey)
        put("waterTotalMl", snapshot.waterTotalMl)
        put("waterGoalMl", snapshot.waterGoalMl)
        put("stepsTotal", snapshot.stepsTotal)
        put("stepsGoal", snapshot.stepsGoal)
        put("stepsDistanceKm", snapshot.stepsDistanceKm)
        put("exerciseMinutes", snapshot.exerciseMinutes)
        put("exerciseGoalMinutes", snapshot.exerciseGoalMinutes)
        put("exerciseCount", snapshot.exerciseCount)
        put("routineCount", snapshot.routineCount)
        if (snapshot.lastExerciseType != null) put("lastExerciseType", snapshot.lastExerciseType)
        put("sleepMinutes", snapshot.sleepMinutes)
        put("sleepRoundedHalfHours", snapshot.sleepRoundedHalfHours)
        put("sleepSevenDayAvgHalfHours", snapshot.sleepSevenDayAvgHalfHours)
        put("sleepGoalHours", snapshot.sleepGoalHours)
        put("sleepConsistencyLabel", snapshot.sleepConsistencyLabel)
    }.toString()

    /**
     * Compute deterministic base report via Python (`insights.py` + `cache.py`),
     * falling back to [DeterministicInsightsEngine] if Chaquopy is still booting.
     */
    fun computeBaseReport(snapshot: DailyWellnessSnapshot): InsightsReport {
        val rawJson = snapshotToJson(snapshot)
        if (PythonBridge.isAvailable()) {
            val pyJson = runCatching {
                val res = module().callAttr("compute_daily_insights", rawJson)
                jsonModule().callAttr("dumps", res).toString()
            }.getOrNull()
            if (pyJson != null) {
                parseReportJson(pyJson)?.let { return it }
            }
        }
        return DeterministicInsightsEngine.compute(snapshot)
    }

    /**
     * Three-tier on-device AI refinement with guaranteed deterministic fallback:
     * 1. Primary: Local `.litertlm` model in `filesDir/models/` executed off the main thread via
     *    [DownSharedAiPool] / [DownAiPipeline] (native LiteRT-LM `Engine`) when disk, RAM,
     *    and thermal preflight checks pass.
     * 2. Secondary: ML Kit GenAI (Gemini Nano via AICore) on supported Android 14+ devices.
     * 3. Instant Safe Fallback: [base] (`insights.py` or [DeterministicInsightsEngine]).
     *
     * Never throws (except coroutine cancellation), hangs, or blocks the UI thread.
     */
    suspend fun generateInsights(
        context: Context,
        snapshot: DailyWellnessSnapshot,
        optimizer: DownOptimizer?,
        base: InsightsReport = computeBaseReport(snapshot)
    ): InsightsReport {
        val appContext = context.applicationContext

        // Primary path: local .litertlm model via Project Down SharedAiPool / DownAiPipeline
        val downAiResult = try {
            refineWithDownAiPool(appContext, snapshot, optimizer, base)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            downAiBackoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            null
        }
        if (downAiResult != null) return downAiResult

        // Secondary path: AICore / ML Kit GenAI Prompt API
        if (!shouldAttemptOnDeviceAi(appContext, optimizer)) return base
        return try {
            refineWithOnDeviceAi(snapshot, base) ?: base
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Includes GenAiException (BUSY, quota, background block, ...) and any linkage error.
            aicoreBackoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            discardAiClient()
            base
        }
    }

    private suspend fun refineWithDownAiPool(
        appContext: Context,
        snapshot: DailyWellnessSnapshot,
        optimizer: DownOptimizer?,
        base: InsightsReport
    ): InsightsReport? {
        if (System.currentTimeMillis() < downAiBackoffUntilMs) return null
        val modelFile = findLocalLiteRtLmModel(appContext) ?: return null

        val app = appContext as? HealthIndia360App
        val resolvedOptimizer = optimizer ?: app?.downOptimizer ?: DownOptimizer(appContext)
        val pool = app?.downSharedAiPool ?: return null
        val pipeline = app.downAiPipeline

        val power = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power?.isPowerSaveMode == true) return null

        val platformServices = DownPlatformServices(appContext)
        val preflightReport = PreflightSystemScanner(appContext, platformServices).scan()
        val tuningDecision = DeviceProfileEngine().classifyAndTune(preflightReport, resolvedOptimizer)
        val aiPreflight = DownAiPreflight().inspect(preflightReport, tuningDecision, pool)
        if (!aiPreflight.isUniversalOnDeviceReady) return null

        val spec = buildModelSpec(modelFile)
        val prompt = buildDownAiPrompt(snapshot, base)
        val buffer = StringBuilder()
        var rejected = false
        var completed = false

        val collected = withTimeoutOrNull(DOWN_AI_GENERATE_TIMEOUT_MS) {
            pipeline.streamOnce(
                appId = appContext.packageName,
                capability = AiCapability.SUMMARIZATION,
                preferredSpec = spec,
                preflight = preflightReport,
                prompt = prompt,
                config = AiInferenceConfig(
                    topK = 32.coerceAtMost(spec.maxTopK),
                    topP = 0.9f,
                    temperature = 0.35f
                ),
                sharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY
            ).collect { event ->
                when (event) {
                    is AiStreamEvent.Started -> Unit
                    is AiStreamEvent.Token -> buffer.append(event.text)
                    is AiStreamEvent.Completed -> completed = true
                    is AiStreamEvent.Rejected -> rejected = true
                }
            }
            true
        } ?: false

        if (!collected || rejected) {
            downAiBackoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            return null
        }

        val rawText = buffer.toString()
        if (!completed && rawText.isBlank()) return null

        val refined = applyAiRefinement(base, rawText)
        return if (refined.source == InsightSource.ON_DEVICE_AI) refined else null
    }

    private fun findLocalLiteRtLmModel(context: Context): File? {
        val candidateDirs = listOfNotNull(
            File(context.filesDir, "models"),
            context.getExternalFilesDir("models")
        )
        for (dir in candidateDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            for (preferredName in PREFERRED_MODEL_FILENAMES) {
                val exact = File(dir, preferredName)
                if (exact.exists() && exact.isFile && exact.length() > 0L) {
                    return exact
                }
            }
            val anyLiteRtLm = dir.listFiles { file ->
                file.isFile &&
                    file.length() > 0L &&
                    file.name.endsWith(".litertlm", ignoreCase = true)
            }?.minByOrNull { it.length() }
            if (anyLiteRtLm != null) return anyLiteRtLm
        }
        return null
    }

    private fun buildModelSpec(modelFile: File): DownAiModelSpec {
        val lowerName = modelFile.name.lowercase(Locale.US)
        val is270m = "270m" in lowerName
        val is1b = "1b" in lowerName
        return DownAiModelSpec(
            modelId = modelFile.nameWithoutExtension,
            modelPath = modelFile.absolutePath,
            capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.SUMMARIZATION),
            quantization = if ("q8" in lowerName) "INT8" else "INT4",
            maxTokens = if (is270m) 384 else 512,
            maxTopK = 40,
            minDeviceRamMb = when {
                is270m -> 1536L
                is1b -> 3072L
                else -> 2048L
            },
            estimatedPeakRamMb = when {
                is270m -> 384
                is1b -> 768
                else -> 512
            }
        )
    }

    private fun buildDownAiPrompt(
        snapshot: DailyWellnessSnapshot,
        base: InsightsReport
    ): String = buildString {
        append("<start_of_turn>user\n")
        append("You are an on-device wellness coach. Output valid JSON only, no markdown fences, no emojis, no medical claims.\n")
        append(buildInsightsMetricsPrompt(snapshot, base))
        append("\n<end_of_turn>\n<start_of_turn>model\n")
    }

    private fun buildInsightsMetricsPrompt(
        snapshot: DailyWellnessSnapshot,
        base: InsightsReport
    ): String = buildString {
        append("Wellness metrics today: ")
        append("Water ${snapshot.waterTotalMl}/${snapshot.waterGoalMl}ml, ")
        append("Steps ${snapshot.stepsTotal}/${snapshot.stepsGoal}, ")
        append("Exercise ${snapshot.exerciseMinutes}/${snapshot.exerciseGoalMinutes}min, ")
        append("Sleep ${snapshot.sleepRoundedHalfHours}/${snapshot.sleepGoalHours}hr ")
        append("(7d avg ${snapshot.sleepSevenDayAvgHalfHours}hr, ${snapshot.sleepConsistencyLabel}). ")
        append("Readiness=${base.readinessScore}/100 (${base.statusLabel}). ")
        append("Top recs: ")
        base.recommendations.forEach { rec ->
            append("[${rec.id}: ${rec.title} - ${rec.guidance}] ")
        }
        append("Respond ONLY with compact JSON: {\"headline\":\"...\",\"tips\":[{\"id\":\"...\",\"guidance\":\"...\"}]}. ")
        append("Keep headline under 95 chars and each guidance under 125 chars. Plain English, no emojis.")
    }

    /** Runs the GenAI request. Returns null (caller keeps the deterministic report) when the model is not ready. */
    private suspend fun refineWithOnDeviceAi(
        snapshot: DailyWellnessSnapshot,
        base: InsightsReport
    ): InsightsReport? {
        val client = getOrCreateAiClient() ?: return null

        val status = withTimeoutOrNull(AI_STATUS_TIMEOUT_MS) { client.checkStatus() }
        if (status != FeatureStatus.AVAILABLE) {
            // Not provisioned (UNAVAILABLE / DOWNLOADABLE / DOWNLOADING) or the status call timed out.
            // Never download or wait here: release the client and do not retry for a while.
            aicoreBackoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            discardAiClient()
            return null
        }

        val promptText = buildInsightsMetricsPrompt(snapshot, base)

        val request = generateContentRequest(
            SystemInstruction(
                "You are a concise on-device wellness coach. Output valid JSON only, no markdown fences, no emojis, no medical claims."
            ),
            TextPart(promptText)
        ) {
            temperature = 0.2f
            maxOutputTokens = 220
        }

        val response = withTimeoutOrNull(AI_GENERATE_TIMEOUT_MS) {
            client.generateContent(request)
        } ?: return null

        val raw = response.candidates.firstOrNull()?.text.orEmpty()
        return applyAiRefinement(base, raw)
    }

    /**
     * Cheap checks first, so the device is never asked to touch ML Kit / AICore unless it can work:
     * Android 14+, AICore installed, back-off, battery saver, thermal state, Play services, device tier.
     * Any exception in any check means "no AI".
     */
    private fun shouldAttemptOnDeviceAi(context: Context, optimizer: DownOptimizer?): Boolean = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return@runCatching false
        if (System.currentTimeMillis() < aicoreBackoffUntilMs) return@runCatching false
        if (!isAiCoreInstalled(context)) return@runCatching false

        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power?.isPowerSaveMode == true) return@runCatching false
        val thermal = power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
        if (thermal >= PowerManager.THERMAL_STATUS_MODERATE) return@runCatching false

        val platformServices = DownPlatformServices(context.applicationContext)
        if (!platformServices.checkPlayServices().isAvailable) return@runCatching false

        val report = PreflightSystemScanner(context.applicationContext, platformServices).scan()
        DeviceProfileEngine().classifyAndTune(report, optimizer).tier != DeviceTier.LOW
    }.getOrDefault(false)

    /**
     * True if an enabled AICore package (Google, or Samsung's) is installed. Never throws.
     * Visibility comes from the <queries> entries in AndroidManifest.xml (package visibility, Android 11+).
     */
    private fun isAiCoreInstalled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val pm = context.packageManager
        for (pkg in AICORE_PACKAGES) {
            val installed = runCatching {
                val info = pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
                info.applicationInfo?.enabled != false
            }.getOrDefault(false)
            if (installed) return true
        }
        return false
    }

    @Synchronized
    private fun getOrCreateAiClient(): GenerativeModel? {
        aiClient?.let { return it }
        return runCatching {
            Generation.getClient().also { aiClient = it }
        }.getOrNull()
    }

    /** Close and forget the current client (used on any failure so the next attempt starts clean). */
    @Synchronized
    private fun discardAiClient() {
        runCatching { aiClient?.close() }
        aiClient = null
    }

    /** Release on-device ML Kit client on lifecycle teardown (`ViewModel.onCleared`). */
    @Synchronized
    fun close(context: Context? = null) {
        runCatching { aiClient?.close() }
        aiClient = null
        (context?.applicationContext as? HealthIndia360App)?.evictIdleAiAssets()
    }

    fun clearPythonCache() {
        if (!PythonBridge.isAvailable()) return
        runCatching { module().callAttr("clear_cache") }
    }

    private fun applyAiRefinement(base: InsightsReport, rawText: String): InsightsReport {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) {
            val plainHeadline = cleaned
                .removeSuffix("<end_of_turn>")
                .sanitizePlainText(110)
            return if (plainHeadline.length >= 16 && !plainHeadline.startsWith("{")) {
                base.copy(headline = plainHeadline, source = InsightSource.ON_DEVICE_AI)
            } else {
                base
            }
        }
        return runCatching {
            val obj = JSONObject(cleaned.substring(start, end + 1))
            val aiHeadline = obj.optString("headline").sanitizePlainText(110)
            val tipsArr = obj.optJSONArray("tips")
            val tipOverrides = mutableMapOf<String, String>()
            if (tipsArr != null) {
                for (i in 0 until tipsArr.length()) {
                    val item = tipsArr.optJSONObject(i) ?: continue
                    val id = item.optString("id")
                    val guidance = item.optString("guidance").sanitizePlainText(140)
                    if (id.isNotBlank() && guidance.isNotBlank()) {
                        tipOverrides[id] = guidance
                    }
                }
            }
            val refinedRecs = base.recommendations.map { rec ->
                val override = tipOverrides[rec.id]
                if (override != null) rec.copy(guidance = override) else rec
            }
            base.copy(
                headline = if (aiHeadline.isNotBlank()) aiHeadline else base.headline,
                recommendations = refinedRecs,
                source = InsightSource.ON_DEVICE_AI
            )
        }.getOrDefault(base)
    }

    private fun String.sanitizePlainText(maxLen: Int): String =
        replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("[^\\p{ASCII}]"), "")
            .trim()
            .take(maxLen)

    private fun parseReportJson(json: String): InsightsReport? = runCatching {
        val o = JSONObject(json)
        val pObj = o.optJSONObject("pillarScores") ?: JSONObject()
        val pillarScores = PillarScores(
            water = pObj.optInt("water", 0).coerceIn(0, 100),
            steps = pObj.optInt("steps", 0).coerceIn(0, 100),
            exercise = pObj.optInt("exercise", 0).coerceIn(0, 100),
            sleep = pObj.optInt("sleep", 0).coerceIn(0, 100)
        )
        val recsArr = o.optJSONArray("recommendations") ?: JSONArray()
        val recs = List(recsArr.length()) { idx ->
            val r = recsArr.getJSONObject(idx)
            val pillar = WellnessPillar.fromKey(r.optString("pillar", "water"))
            InsightRecommendation(
                id = r.optString("id", "rec_$idx"),
                pillar = pillar,
                title = r.optString("title"),
                guidance = r.optString("guidance"),
                actionLabel = r.optString("actionLabel", "Open"),
                targetTab = r.optInt("targetTab", pillar.targetTab),
                priority = r.optInt("priority", idx + 1)
            )
        }
        InsightsReport(
            readinessScore = o.optInt("readinessScore", 0).coerceIn(0, 100),
            statusLabel = o.optString("statusLabel", "Fresh Start"),
            headline = o.optString("headline"),
            pillarScores = pillarScores,
            recommendations = recs,
            source = InsightSource.LOCAL_ENGINE,
            generatedAt = o.optString("generatedAt", TimeUtil.nowTime())
        )
    }.getOrNull()
}
