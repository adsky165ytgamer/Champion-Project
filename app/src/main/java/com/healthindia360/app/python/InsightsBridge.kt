package com.healthindia360.app.python

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import com.chaquo.python.Python
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.InsightRecommendation
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import com.healthindia360.app.data.PillarScores
import com.healthindia360.app.data.ReadinessPipeline
import com.healthindia360.app.data.ReadinessResult
import com.healthindia360.app.data.TimeUtil
import com.healthindia360.app.data.WellnessPillar
import com.projectdown.stack.adaptive.DeviceProfileEngine
import com.projectdown.stack.adaptive.DeviceTier
import com.projectdown.stack.adaptive.DeviceTuningDecision
import com.projectdown.stack.adaptive.PreflightReport
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.ai.AiCapability
import com.projectdown.stack.ai.AiInferenceConfig
import com.projectdown.stack.ai.AiSharingPolicy
import com.projectdown.stack.ai.AiStreamEvent
import com.projectdown.stack.ai.DownAiModelSpec
import com.projectdown.stack.ai.DownAiPipeline
import com.projectdown.stack.ai.DownAiPreflight
import com.projectdown.stack.ai.DownSharedAiPool
import com.projectdown.stack.core.DownPlatformServices
import com.projectdown.stack.optimizer.DownOptimizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.math.max

/**
 * Deterministic Kotlin engine mirroring `app/src/main/python/insights.py` 1:1.
 * Guarantees immediate baseline insights on launch 1 with zero division errors.
 */
object DeterministicInsightsEngine {

    fun computePillarScores(snapshot: DailyWellnessSnapshot): PillarScores =
        ReadinessPipeline.evaluateSnapshot(snapshot).pillarScores

    fun computeReadinessScore(scores: PillarScores): Int {
        val avgRatio = (
            scores.water.coerceIn(0, 100) +
                scores.steps.coerceIn(0, 100) +
                scores.exercise.coerceIn(0, 100) +
                scores.sleep.coerceIn(0, 100)
            ) / 400.0
        return ReadinessPipeline.roundRatioToScore(avgRatio)
    }

    fun compute(
        snapshot: DailyWellnessSnapshot,
        readinessResult: ReadinessResult = ReadinessPipeline.evaluateSnapshot(snapshot)
    ): InsightsReport {
        val scores = readinessResult.pillarScores
        val readiness = readinessResult.score
        val hasAnyActivity = readinessResult.loggedDayCount > 0
        val status = readinessResult.statusLabel
        val recs = buildRecommendations(snapshot, scores)
        val headline = when {
            !hasAnyActivity -> "Log your first water, walk, workout, or sleep entry to unlock tailored guidance."
            readiness >= 80 -> "Strong balance across your 7-day habits."
            recs.isNotEmpty() -> "Focus next on ${recs[0].pillar.key} to lift your balance score."
            else -> "Keep logging across all four pillars for daily insights."
        }
        return InsightsReport(
            readinessScore = readiness,
            statusLabel = status,
            headline = headline,
            pillarScores = scores,
            recommendations = recs,
            source = InsightSource.LOCAL_ENGINE,
            generatedAt = TimeUtil.nowTime(),
            windowDays = readinessResult.windowDays,
            averageRatio = readinessResult.averageRatio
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
        val waterRatio = (waterMl.toFloat() / waterGoal.toFloat()).coerceIn(0f, 1f)
        val stepsRatio = (stepsTotal.toFloat() / stepsGoal.toFloat()).coerceIn(0f, 1f)
        val exerciseRatio = (exMin.toFloat() / exGoal.toFloat()).coerceIn(0f, 1f)
        val sleepRatio = (snapshot.sleepRoundedHalfHours / sleepGoalHr).toFloat().coerceIn(0f, 1f)

        val waterRem = max(0, waterGoal - waterMl)
        if (waterMl == 0) {
            candidates += (100 - scores.water + 5) to InsightRecommendation(
                id = "rec_water_start",
                pillar = WellnessPillar.WATER,
                title = "Kick off hydration early",
                guidance = "Drink your first 250–300 ml glass now to kick-start metabolism and alertness toward $waterGoal ml.",
                actionLabel = "Log Water",
                targetTab = WellnessPillar.WATER.targetTab,
                priority = 1,
                impactLabel = "0 / $waterGoal ml",
                whyNote = "Early hydration boosts morning focus and sets up steady intake.",
                coachPrompt = "Build a simple hourly hydration schedule table to hit my $waterGoal ml water goal today without waking up at night.",
                progressRatio = waterRatio
            )
        } else if (waterRem > 0) {
            val glassesLeft = max(1, (waterRem + 249) / 250)
            candidates += (100 - scores.water) to InsightRecommendation(
                id = "rec_water_topup",
                pillar = WellnessPillar.WATER,
                title = "Pace remaining hydration",
                guidance = "$waterRem ml left (~$glassesLeft glasses) to hit $waterGoal ml. Space sips evenly before dinner.",
                actionLabel = "Log Water",
                targetTab = WellnessPillar.WATER.targetTab,
                priority = 1,
                impactLabel = "$waterMl / $waterGoal ml",
                whyNote = "Steady sipping keeps energy even and supports medicine absorption.",
                coachPrompt = "I'm at $waterMl / $waterGoal ml water today. Give me a practical hydration pacing table for the rest of the day.",
                progressRatio = waterRatio
            )
        }

        if (sleepMin == 0) {
            val avgNote = if (snapshot.sleepSevenDayAvgHalfHours > 0.0) {
                String.format(Locale.US, " 7-day avg: %.1f hr.", snapshot.sleepSevenDayAvgHalfHours)
            } else ""
            candidates += (100 - scores.sleep + 3) to InsightRecommendation(
                id = "rec_sleep_log",
                pillar = WellnessPillar.SLEEP,
                title = "Log last night's recovery",
                guidance = String.format(
                    Locale.US,
                    "Add bedtime and wake-up against your %.1f hr goal so readiness reflects your true recovery.%s",
                    sleepGoalHr,
                    avgNote
                ),
                actionLabel = "Log Sleep",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2,
                impactLabel = String.format(Locale.US, "Goal %.1f hr", sleepGoalHr),
                whyNote = "Sleep drives 25% of your readiness score and workout recovery.",
                coachPrompt = "Give me a structured evening wind-down checklist and sleep timing table for a ${String.format(Locale.US, "%.1f", sleepGoalHr)} hr target.",
                progressRatio = sleepRatio
            )
        } else if (snapshot.sleepRoundedHalfHours < sleepGoalHr - 0.5) {
            val deficitHr = (sleepGoalHr - snapshot.sleepRoundedHalfHours).coerceAtLeast(0.5)
            candidates += (100 - scores.sleep) to InsightRecommendation(
                id = "rec_sleep_debt",
                pillar = WellnessPillar.SLEEP,
                title = "Recover sleep deficit tonight",
                guidance = String.format(
                    Locale.US,
                    "You slept %.1f hr vs %.1f hr goal (-%.1f hr). Dim screens and start winding down 30 min earlier.",
                    snapshot.sleepRoundedHalfHours,
                    sleepGoalHr,
                    deficitHr
                ),
                actionLabel = "Sleep Settings",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2,
                impactLabel = String.format(Locale.US, "%.1f / %.1f hr", snapshot.sleepRoundedHalfHours, sleepGoalHr),
                whyNote = "Closing even 30 minutes of sleep debt improves focus and readiness.",
                coachPrompt = "I slept ${String.format(Locale.US, "%.1f", snapshot.sleepRoundedHalfHours)} hr vs my ${String.format(Locale.US, "%.1f", sleepGoalHr)} hr goal. Create a tonight recovery plan table.",
                progressRatio = sleepRatio
            )
        }

        val stepsRem = max(0, stepsGoal - stepsTotal)
        if (stepsTotal == 0) {
            candidates += (100 - scores.steps + 2) to InsightRecommendation(
                id = "rec_steps_start",
                pillar = WellnessPillar.STEPS,
                title = "Start with a brisk 10-min walk",
                guidance = "A quick 1,000-step walk after a meal wakes up circulation and launches your $stepsGoal step goal.",
                actionLabel = "Add Steps",
                targetTab = WellnessPillar.STEPS.targetTab,
                priority = 3,
                impactLabel = "0 / $stepsGoal steps",
                whyNote = "Post-meal light walking helps glucose balance and daily momentum.",
                coachPrompt = "Create a realistic 3-slot daily walking schedule table to help me reach $stepsGoal steps.",
                progressRatio = stepsRatio
            )
        } else if (stepsRem > 0) {
            val estMins = max(5, ((stepsRem / 100.0)).toInt())
            candidates += (100 - scores.steps) to InsightRecommendation(
                id = "rec_steps_finish",
                pillar = WellnessPillar.STEPS,
                title = "Close the remaining step gap",
                guidance = "$stepsRem steps left (~$estMins min brisk walk) to reach $stepsGoal steps today.",
                actionLabel = "Add Steps",
                targetTab = WellnessPillar.STEPS.targetTab,
                priority = 3,
                impactLabel = "$stepsTotal / $stepsGoal",
                whyNote = "Short evening walks close step gaps without heavy fatigue.",
                coachPrompt = "I have $stepsTotal / $stepsGoal steps today ($stepsRem left). Suggest practical ways and time blocks in a table to finish strong.",
                progressRatio = stepsRatio
            )
        }

        val exRem = max(0, exGoal - exMin)
        if (exMin == 0) {
            candidates += (100 - scores.exercise + 1) to InsightRecommendation(
                id = "rec_exercise_start",
                pillar = WellnessPillar.EXERCISE,
                title = "Fit in a focused movement block",
                guidance = "Aim for $exGoal min of structured movement or a guided routine with hydration checkpoints.",
                actionLabel = "Log Exercise",
                targetTab = WellnessPillar.EXERCISE.targetTab,
                priority = 3,
                impactLabel = "0 / $exGoal min",
                whyNote = "Even 15–30 minutes of deliberate movement lifts readiness rapidly.",
                coachPrompt = "Design a structured $exGoal-minute low-impact workout & hydration routine table based on my current readiness.",
                progressRatio = exerciseRatio
            )
        } else if (exRem > 0 || snapshot.routineCount == 0) {
            candidates += (100 - scores.exercise) to InsightRecommendation(
                id = "rec_exercise_routine",
                pillar = WellnessPillar.EXERCISE,
                title = "Complete movement & routine lock-in",
                guidance = if (exRem > 0) {
                    "$exRem min left to finish your $exGoal min goal. Pair light mobility or cardio with 250 ml water."
                } else {
                    "Turn today's workout into a repeatable routine with built-in water checkpoints."
                },
                actionLabel = "Open Exercise",
                targetTab = WellnessPillar.EXERCISE.targetTab,
                priority = 3,
                impactLabel = "$exMin / $exGoal min",
                whyNote = "Repeatable routines reduce decision fatigue on busy days.",
                coachPrompt = "I've done $exMin / $exGoal min exercise today. Build a balanced follow-up cooldown & recovery table.",
                progressRatio = exerciseRatio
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
                    title = "All four pillars on target",
                    guidance = "Hydration, steps, exercise, and sleep are balanced today. Keep your evening rhythm steady.",
                    actionLabel = "View Exercise",
                    targetTab = WellnessPillar.EXERCISE.targetTab,
                    priority = 1,
                    impactLabel = "4 / 4 goals hit",
                    whyNote = "Consistency across consecutive days drives sustainable readiness.",
                    coachPrompt = "All 4 daily health goals are complete! Build a light maintenance & recovery plan table for tomorrow.",
                    progressRatio = 1f
                ),
                InsightRecommendation(
                    id = "rec_hydrate_maintain",
                    pillar = WellnessPillar.WATER,
                    title = "Protect tonight's sleep & hydration",
                    guidance = "Switch to light sips in the final hour before bed so recovery stays uninterrupted.",
                    actionLabel = "Water Log",
                    targetTab = WellnessPillar.WATER.targetTab,
                    priority = 2,
                    impactLabel = "$waterMl / $waterGoal ml",
                    whyNote = "Tapering fluids late prevents nighttime sleep disruptions.",
                    coachPrompt = "Compare morning vs evening hydration habits and give me an optimal cutoff table for better sleep.",
                    progressRatio = waterRatio
                )
            )
            ordered.size == 1 -> ordered + InsightRecommendation(
                id = "rec_sleep_consistency",
                pillar = WellnessPillar.SLEEP,
                title = "Lock in a steady sleep window",
                guidance = "Keeping bedtime and wake-up within 30 minutes stabilizes your 7-day readiness trend.",
                actionLabel = "View Sleep",
                targetTab = WellnessPillar.SLEEP.targetTab,
                priority = 2,
                impactLabel = snapshot.sleepConsistencyLabel,
                whyNote = "Regular circadian timing boosts deep sleep quality.",
                coachPrompt = "Give me a practical 7-day sleep consistency plan table tailored to my ${String.format(Locale.US, "%.1f", snapshot.sleepSevenDayAvgHalfHours)} hr average.",
                progressRatio = sleepRatio
            )
            else -> ordered
        }
    }
}

/**
 * Coordinates Python (`insights.py`), Project Down Stack (`:down-ai` MediaPipe LLM pool),
 * and strictly-gated Android 14+ AICore Prompt fallback with guaranteed local deterministic output.
 */
object InsightsBridge {

    private const val APP_POOL_ID = "com.healthindia360.app.insights"
    private val aiCorePackages = listOf(
        "com.google.android.aicore",
        "com.samsung.android.aicore"
    )
    private const val MODELS_DIR_NAME = "models"
    private const val AI_STATUS_TIMEOUT_MS = 1_500L
    private const val AI_GENERATE_TIMEOUT_MS = 4_500L
    private const val AI_BACKOFF_MS = 5 * 60_000L

    private val preferredModelFiles = listOf(
        "gemma3-1b-int4.task",
        "gemma-3n-e2b.task",
        "gemma-2b-it-gpu-int4.task",
        "gemma-2b-it-cpu-int4.task"
    )

    @Volatile
    private var aiClient: GenerativeModel? = null

    @Volatile
    private var backoffUntilMs: Long = 0L

    private fun module() = Python.getInstance().getModule("insights")
    private fun jsonModule() = Python.getInstance().getModule("json")

    fun snapshotToJson(
        snapshot: DailyWellnessSnapshot,
        readinessResult: ReadinessResult? = null
    ): String = JSONObject().apply {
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
        if (readinessResult != null) {
            put("readinessWindowDays", readinessResult.windowDays)
            put("readinessScoreOverride", readinessResult.score)
            put("readinessAverageRatio", readinessResult.averageRatio)
            put("sevenDayRatios", JSONArray().apply {
                readinessResult.days.forEach { day ->
                    put(JSONObject().apply {
                        put("dateKey", day.dateKey)
                        put("waterRatio", day.waterRatio)
                        put("stepsRatio", day.stepsRatio)
                        put("exerciseRatio", day.exerciseRatio)
                        put("sleepRatio", day.sleepRatio)
                    })
                }
            })
        }
    }.toString()

    /**
     * Compute deterministic base report via Python (`insights.py` + `cache.py`) if already
     * started, always anchoring scores to the unified Kotlin [ReadinessPipeline] output so
     * every screen and payload reports the exact same 7-day readiness score.
     */
    fun computeBaseReport(
        snapshot: DailyWellnessSnapshot,
        readinessResult: ReadinessResult = ReadinessPipeline.evaluateSnapshot(snapshot)
    ): InsightsReport {
        val rawJson = snapshotToJson(snapshot, readinessResult)
        if (PythonBridge.isAvailable()) {
            val pyJson = runCatching {
                val res = module().callAttr("compute_daily_insights", rawJson)
                jsonModule().callAttr("dumps", res).toString()
            }.getOrNull()
            if (pyJson != null) {
                parseReportJson(pyJson)?.let { parsed ->
                    return parsed.copy(
                        readinessScore = readinessResult.score,
                        statusLabel = readinessResult.statusLabel,
                        pillarScores = readinessResult.pillarScores,
                        windowDays = readinessResult.windowDays,
                        averageRatio = readinessResult.averageRatio
                    )
                }
            }
        }
        return DeterministicInsightsEngine.compute(snapshot, readinessResult)
    }

    /**
     * Refine the deterministic baseline report on-device when [allowAiRefinement] is true
     * and hardware/thermal/battery gates allow:
     *  1. Prefer `:down-ai` ([DownAiPipeline]) when a local `.task` model file exists on disk.
     *  2. Otherwise, check ML Kit GenAI Prompt ONLY on Android 14+ (API 34+) when
     *     `com.google.android.aicore` is verified via [PackageManager].
     *  3. Never block startup or crash: always fall back cleanly to [base].
     */
    suspend fun generateInsights(
        context: Context,
        snapshot: DailyWellnessSnapshot,
        optimizer: DownOptimizer?,
        aiPipeline: DownAiPipeline? = null,
        aiPool: DownSharedAiPool? = null,
        allowAiRefinement: Boolean = true
    ): InsightsReport {
        val base = computeBaseReport(snapshot)
        if (!allowAiRefinement) {
            return base
        }

        val appContext = context.applicationContext
        if (!passesPowerAndThermalGates(appContext, optimizer)) {
            return base
        }

        val platformServices = DownPlatformServices(appContext)
        val report = runCatching {
            PreflightSystemScanner(appContext, platformServices).scan()
        }.getOrNull() ?: return base

        val decision = DeviceProfileEngine().classifyAndTune(report, optimizer)
        optimizer?.pressureMonitor?.reportThermalStatus(report.telemetry.thermalStatus)

        val promptText = buildPromptText(snapshot, base)

        // 1. Primary on-device runtime: :down-ai MediaPipe shared pool (only when local .task exists)
        if (aiPipeline != null && aiPool != null) {
            val localModelSpec = findLocalTaskModelSpec(appContext)
            if (localModelSpec != null) {
                val downAiReport = tryDownAiRefinement(
                    base = base,
                    promptText = promptText,
                    modelSpec = localModelSpec,
                    report = report,
                    decision = decision,
                    aiPipeline = aiPipeline,
                    aiPool = aiPool
                )
                if (downAiReport != null) {
                    return downAiReport
                }
            }
        }

        // 2. Secondary fallback: AICore GenAI Prompt, strictly gated behind API 34+ & PackageManager check
        if (isAiCoreEligible(appContext, report, decision)) {
            val aiCoreReport = tryAiCoreRefinement(base, promptText)
            if (aiCoreReport != null) {
                return aiCoreReport
            }
        }

        return base
    }

    private suspend fun tryDownAiRefinement(
        base: InsightsReport,
        promptText: String,
        modelSpec: DownAiModelSpec,
        report: PreflightReport,
        decision: DeviceTuningDecision,
        aiPipeline: DownAiPipeline,
        aiPool: DownSharedAiPool
    ): InsightsReport? {
        val aiPreflight = DownAiPreflight().inspect(report, decision, aiPool)
        if (!aiPreflight.isUniversalOnDeviceReady) return null

        val totalRam = report.telemetry.totalRamMb
        if (totalRam > 0L && totalRam < modelSpec.minDeviceRamMb) return null

        val fullPrompt =
            "You are a concise on-device wellness coach. Output valid JSON only, no markdown fences, no emojis, no medical claims.\n" +
                promptText

        val rawOutput = withTimeoutOrNull(AI_GENERATE_TIMEOUT_MS) {
            try {
                val buffer = StringBuilder()
                var rejected = false
                aiPipeline.streamOnce(
                    appId = APP_POOL_ID,
                    capability = AiCapability.SUMMARIZATION,
                    preferredSpec = modelSpec,
                    preflight = report,
                    prompt = fullPrompt,
                    config = AiInferenceConfig(topK = 32, topP = 0.9f, temperature = 0.2f),
                    sharingPolicy = AiSharingPolicy.SHARE_BY_CAPABILITY
                ).collect { event ->
                    when (event) {
                        is AiStreamEvent.Token -> buffer.append(event.text)
                        is AiStreamEvent.Rejected -> rejected = true
                        is AiStreamEvent.Started,
                        is AiStreamEvent.Completed -> Unit
                    }
                }
                if (rejected) null else buffer.toString()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
        } ?: return null

        if (rawOutput.isBlank()) return null
        val refined = applyAiRefinement(base, rawOutput)
        return if (refined.source == InsightSource.ON_DEVICE_AI) refined else null
    }

    private suspend fun tryAiCoreRefinement(
        base: InsightsReport,
        promptText: String
    ): InsightsReport? {
        val client = getOrCreateAiClient() ?: return null
        val status = runCatching {
            withTimeoutOrNull(AI_STATUS_TIMEOUT_MS) { client.checkStatus() }
        }.getOrNull()

        if (status != FeatureStatus.AVAILABLE) {
            return null
        }

        return try {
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
            val refined = applyAiRefinement(base, raw)
            if (refined.source == InsightSource.ON_DEVICE_AI) refined else null
        } catch (_: GenAiException) {
            backoffUntilMs = System.currentTimeMillis() + AI_BACKOFF_MS
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun passesPowerAndThermalGates(context: Context, optimizer: DownOptimizer?): Boolean {
        val now = System.currentTimeMillis()
        if (now < backoffUntilMs) return false
        if (optimizer?.resourcePressure?.value?.shouldEvictIdleAssets == true) return false

        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power?.isPowerSaveMode == true) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val thermal = power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
            if (thermal >= PowerManager.THERMAL_STATUS_MODERATE) return false
        }
        return true
    }

    private fun isAiCoreEligible(
        context: Context,
        report: PreflightReport,
        decision: DeviceTuningDecision
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        if (decision.tier == DeviceTier.LOW) return false
        if (!report.playServices.isAvailable) return false
        return aiCorePackages.any { isPackageInstalledAndEnabled(context, it) }
    }

    private fun isPackageInstalledAndEnabled(context: Context, packageName: String): Boolean {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            info.applicationInfo?.enabled != false
        }.getOrDefault(false)
    }

    /**
     * Locate a pre-provisioned `.task` bundle in `filesDir/models/` without ever bundling
     * multi-hundred-MB weights inside the APK/AAB.
     */
    fun findLocalTaskModelSpec(context: Context): DownAiModelSpec? {
        val modelsDir = File(context.filesDir, MODELS_DIR_NAME)
        if (!modelsDir.exists() || !modelsDir.isDirectory) return null

        val preferred = preferredModelFiles
            .map { File(modelsDir, it) }
            .firstOrNull { it.exists() && it.isFile && it.length() > 0L }

        val discovered = preferred ?: modelsDir.listFiles()
            ?.firstOrNull { it.isFile && it.name.endsWith(".task", ignoreCase = true) && it.length() > 0L }
            ?: return null

        val modelId = discovered.nameWithoutExtension.ifBlank { "local-llm-task" }
        return DownAiModelSpec(
            modelId = modelId,
            modelPath = discovered.absolutePath,
            capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.SUMMARIZATION),
            minDeviceRamMb = 3072L
        )
    }

    private fun buildPromptText(snapshot: DailyWellnessSnapshot, base: InsightsReport): String = buildString {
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

    @Synchronized
    private fun getOrCreateAiClient(): GenerativeModel? {
        aiClient?.let { return it }
        return runCatching {
            Generation.getClient().also { aiClient = it }
        }.getOrNull()
    }

    /** Release optional ML Kit client and evict idle shared handles on lifecycle teardown. */
    @Synchronized
    fun close(aiPool: DownSharedAiPool? = null) {
        runCatching { aiClient?.close() }
        aiClient = null
        runCatching { aiPool?.evictUnused() }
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
        if (start < 0 || end <= start) return base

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
            val anyChanged = aiHeadline.isNotBlank() || tipOverrides.isNotEmpty()
            if (!anyChanged) return@runCatching base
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
