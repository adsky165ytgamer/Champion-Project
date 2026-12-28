package com.healthindia360.app.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.healthindia360.app.data.DailyWellnessSnapshot
import com.healthindia360.app.data.InsightSource
import com.healthindia360.app.data.InsightsReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.Locale

private const val TAG = "GeminiWellnessCoach"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class CoachModelMode {
    STANDARD,
    SMART
}

data class GeminiInsightsOutcome(
    val report: InsightsReport,
    val aiSummary: String
)

/**
 * Gemini API (Firebase AI Logic) wellness coach & daily insights generator.
 * Uses lazy model creation, explicit thinkingConfig, structured JSON streaming for insights,
 * and streaming multi-turn chat for interactive Q&A with split-timeout failover.
 */
class GeminiWellnessCoach {

    private val insightsSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(
                description = "A concise personalized headline under 95 characters summarizing today's readiness."
            ),
            "summary" to Schema.string(
                description = "2-3 concise sentences analyzing hydration, movement, exercise, and sleep balance."
            ),
            "tips" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact recommendation id from input"),
                        "guidance" to Schema.string(description = "Actionable guidance under 125 characters")
                    )
                ),
                description = "Personalized guidance overrides matching the input recommendation ids."
            )
        )
    )

    private val insightsSystemInstruction = content {
        text(
            "You are HealthIndia360's wellness insights engine. Analyze the user's daily Water, Steps, " +
                "Exercise, and Sleep metrics and provide practical, encouraging, plain-English habit coaching. " +
                "Never diagnose disease or prescribe medicines. Keep numbers grounded strictly in the provided metrics."
        )
    }

    private val coachSystemInstruction = content {
        text(
            "You are the HealthIndia360 Gemini Wellness Coach. Give practical, concise, actionable guidance " +
                "for hydration, daily steps, workouts, sleep hygiene, and medicine routine consistency based on " +
                "the user's live daily snapshot. Never diagnose medical conditions or recommend changing prescribed doses; " +
                "advise consulting a qualified doctor for medical symptoms. Keep answers crisp and easy to scan."
        )
    }

    private fun insightsConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = insightsSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    // gemini-4-hydrogen rejects ThinkingLevel.MINIMAL with HTTP 400; use LOW on primary and MINIMAL on fallback.
    private val primaryInsightsModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = insightsConfig(ThinkingLevel.LOW),
            systemInstruction = insightsSystemInstruction
        )
    }

    private val fallbackInsightsModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = insightsConfig(ThinkingLevel.MINIMAL),
            systemInstruction = insightsSystemInstruction
        )
    }

    private val primaryChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = coachSystemInstruction
        )
    }

    private val fallbackChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = coachSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($PRIMARY_MODEL_NAME) hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private val insightsOrchestrator: com.projectdown.stack.ai.DownCloudAiOrchestrator by lazy {
        com.projectdown.stack.ai.DownCloudAiOrchestrator(
            transport = object : com.projectdown.stack.ai.DownAiTransport {
                override suspend fun generate(
                    modelName: String,
                    request: com.projectdown.stack.ai.DownAiRequest
                ): String {
                    val model = if (modelName == PRIMARY_MODEL_NAME) {
                        primaryInsightsModel
                    } else {
                        fallbackInsightsModel
                    }
                    val buffer = StringBuilder()
                    model.generateContentStream(request.prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                        }
                    }
                    return buffer.toString()
                }
            },
            config = com.projectdown.stack.ai.DownAiModelConfig(
                primaryModel = PRIMARY_MODEL_NAME,
                fallbackModel = FALLBACK_MODEL_NAME,
                primaryTimeoutMs = PRIMARY_TIMEOUT_MS,
                fallbackTimeoutMs = FALLBACK_TIMEOUT_MS
            )
        )
    }

    suspend fun generateStructuredInsights(
        snapshot: DailyWellnessSnapshot,
        baseReport: InsightsReport,
        activeRemindersCount: Int,
        takenTodayCount: Int
    ): GeminiInsightsOutcome {
        val prompt = buildString {
            appendLine("Daily HealthIndia360 snapshot (${snapshot.dateKey}):")
            appendLine("- Water: ${snapshot.waterTotalMl} / ${snapshot.waterGoalMl} ml (score ${baseReport.pillarScores.water}/100)")
            appendLine("- Steps: ${snapshot.stepsTotal} / ${snapshot.stepsGoal} (${String.format(Locale.US, "%.1f", snapshot.stepsDistanceKm)} km, score ${baseReport.pillarScores.steps}/100)")
            appendLine("- Exercise: ${snapshot.exerciseMinutes} / ${snapshot.exerciseGoalMinutes} min, sessions=${snapshot.exerciseCount}, last=${snapshot.lastExerciseType ?: "None"} (score ${baseReport.pillarScores.exercise}/100)")
            appendLine("- Sleep: ${snapshot.sleepRoundedHalfHours} / ${snapshot.sleepGoalHours} hr, 7-day avg=${snapshot.sleepSevenDayAvgHalfHours} hr (${snapshot.sleepConsistencyLabel}, score ${baseReport.pillarScores.sleep}/100)")
            appendLine("- Medicine reminders today: $takenTodayCount / $activeRemindersCount taken")
            appendLine("- ${baseReport.windowDays}-day readiness score: ${baseReport.readinessScore}/100 (${baseReport.statusLabel})")
            appendLine("Recommendations to personalize (keep exact ids):")
            baseReport.recommendations.forEach { rec ->
                appendLine("  * id=\"${rec.id}\", pillar=${rec.pillar.label}, title=\"${rec.title}\", baseline=\"${rec.guidance}\"")
            }
        }

        val outcome = insightsOrchestrator.executeStructured(
            request = com.projectdown.stack.ai.DownAiRequest(
                prompt = prompt,
                expectJson = true
            )
        ) { rawJson ->
            runCatching { JSONObject(rawJson) }.getOrNull()
        }

        val obj = when (outcome) {
            is com.projectdown.stack.ai.DownAiCallOutcome.Success -> outcome.value
            is com.projectdown.stack.ai.DownAiCallOutcome.Fallback -> {
                Log.w(TAG, "Insights fell back to ${outcome.modelUsed}: ${outcome.primaryError}")
                outcome.value
            }
            is com.projectdown.stack.ai.DownAiCallOutcome.Error -> {
                throw IllegalStateException("Gemini insights failed: ${outcome.reason}")
            }
        }

        val headline = obj.optString("headline").trim().take(120)
        val summary = obj.optString("summary").trim().take(420)
        val tipsArray = obj.optJSONArray("tips")
        val tipMap = mutableMapOf<String, String>()
        if (tipsArray != null) {
            for (i in 0 until tipsArray.length()) {
                val item = tipsArray.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                val guidance = item.optString("guidance").trim().take(150)
                if (id.isNotBlank() && guidance.isNotBlank()) {
                    tipMap[id] = guidance
                }
            }
        }

        val updatedRecs = baseReport.recommendations.map { rec ->
            val override = tipMap[rec.id]
            if (override != null) rec.copy(guidance = override) else rec
        }

        val updatedReport = baseReport.copy(
            headline = if (headline.isNotBlank()) headline else baseReport.headline,
            recommendations = updatedRecs,
            source = InsightSource.GEMINI_AI
        )

        return GeminiInsightsOutcome(
            report = updatedReport,
            aiSummary = summary
        )
    }

    suspend fun streamCoachReply(
        snapshot: DailyWellnessSnapshot,
        report: InsightsReport,
        activeRemindersCount: Int,
        takenTodayCount: Int,
        history: List<Content>,
        userQuestion: String,
        mode: CoachModelMode = CoachModelMode.SMART,
        attachedBitmap: android.graphics.Bitmap? = null,
        onPartialReply: (String) -> Unit
    ): String {
        val targetModel = if (mode == CoachModelMode.STANDARD) fallbackChatModel else primaryChatModel
        val contextualPrompt = buildString {
            appendLine("Current user metrics (${snapshot.dateKey}):")
            appendLine("Water ${snapshot.waterTotalMl}/${snapshot.waterGoalMl} ml | Steps ${snapshot.stepsTotal}/${snapshot.stepsGoal} | Exercise ${snapshot.exerciseMinutes}/${snapshot.exerciseGoalMinutes} min | Sleep ${snapshot.sleepRoundedHalfHours}/${snapshot.sleepGoalHours} hr | ${report.windowDays}-day readiness ${report.readinessScore}/100 (${report.statusLabel}) | Meds taken $takenTodayCount/$activeRemindersCount.")
            appendLine()
            append("User question: ")
            append(userQuestion.trim())
        }

        val userContent = content {
            text(contextualPrompt)
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
        }

        val fullReply = runWithFallback(
            primary = targetModel,
            fallback = fallbackChatModel
        ) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartialReply(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }

        if (fullReply.isBlank()) {
            throw IllegalStateException("Gemini returned an empty response.")
        }
        return fullReply
    }
}
