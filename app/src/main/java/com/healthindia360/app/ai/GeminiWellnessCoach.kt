package com.healthindia360.app.ai

import android.graphics.Bitmap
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
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "GeminiWellnessCoach"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_INLINE_IMAGE_EDGE_PX = 1280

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

enum class CoachModelMode(
    val title: String,
    val badgeLabel: String,
    val subtitle: String
) {
    STANDARD(
        title = "Standard",
        badgeLabel = "Standard",
        subtitle = "Fast, crisp daily answers"
    ),
    SMART(
        title = "Smart",
        badgeLabel = "Smart AI",
        subtitle = "Deep reasoning & structured tables"
    )
}

data class GeminiInsightsOutcome(
    val report: InsightsReport,
    val aiSummary: String
)

/**
 * Gemini API (Firebase AI Logic) wellness coach & daily insights generator.
 * Uses lazy model creation, explicit thinkingConfig, structured JSON streaming for insights,
 * Standard vs. Smart chat modes, multimodal image support, and split-timeout failover.
 */
class GeminiWellnessCoach {

    private val insightsSchema = Schema.obj(
        properties = mapOf(
            "headline" to Schema.string(
                description = "A concise personalized headline under 90 characters summarizing today's readiness."
            ),
            "summary" to Schema.string(
                description = "2-3 well-crafted sentences connecting today's water, steps, exercise, sleep, and medicine adherence."
            ),
            "tips" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "id" to Schema.string(description = "Exact recommendation id from input"),
                        "title" to Schema.string(description = "Crisp action-oriented title under 45 characters"),
                        "guidance" to Schema.string(description = "Specific, realistic coaching step under 150 characters"),
                        "whyNote" to Schema.string(description = "Short 1-sentence reason grounded in user metrics under 105 characters"),
                        "coachPrompt" to Schema.string(description = "Follow-up prompt for the AI Coach to build a personalized plan/table under 140 characters")
                    )
                ),
                description = "Personalized recommendation refinements matching the input recommendation ids."
            )
        )
    )

    private val insightsSystemInstruction = content {
        text(
            "You are HealthIndia360's personal wellness insights engine. Analyze the user's live Water, " +
                "Steps, Exercise, Sleep, and Medicine Reminder data to craft sharp, motivating, realistic habit advice. " +
                "Avoid generic filler; cite exact numbers from the snapshot. Never diagnose disease or change prescribed medicines."
        )
    }

    private val standardCoachSystemInstruction = content {
        text(
            "You are HealthIndia360 Standard Coach — fast, practical, and ultra-clean.\n" +
                "Formatting rules (ALWAYS follow):\n" +
                "1. Give airy, well-spaced responses with blank lines between sections.\n" +
                "2. Use crisp `###` headings and short bullet lists (`- **Bold lead**: clear point`).\n" +
                "3. When comparing options, schedules, or metrics, include a compact Markdown table (`| Col | Col |` + `| --- | --- |`).\n" +
                "4. Ground every number in the user's live snapshot (or attached photo if present). Keep replies focused (~120–200 words).\n" +
                "5. Never diagnose medical conditions or alter prescribed doses; advise consulting a qualified doctor for medical symptoms."
        )
    }

    private val smartCoachSystemInstruction = content {
        text(
            "You are HealthIndia360 Smart Coach — an analytical, deeply personalized health & habit strategist.\n" +
                "Formatting rules (ALWAYS follow for maximum readability):\n" +
                "1. Open with a single crisp highlight block: `> **Key Takeaway:** <1-2 sentence direct answer>`.\n" +
                "2. Leave blank lines between every section, paragraph, list, and table so the response breathes cleanly.\n" +
                "3. Organize insights under clear `###` headings (e.g. `### Snapshot Analysis`, `### Action Plan`, `### Routine Schedule`).\n" +
                "4. Include at least one clean Markdown table (`| Item | Detail | Target |` with `| --- | --- | --- |`) whenever comparing foods, nutrients, workouts, sleep habits, medicine schedules, daily metrics, or lab/photo details.\n" +
                "5. End with numbered, immediately actionable next steps (`1. ...`, `2. ...`).\n" +
                "6. If a photo is attached (medicine strip, lab report, meal, receipt, or fitness metric), carefully summarize visible items in a table first, note any blurred/unclear fields honestly, and connect it to the user's daily routine.\n" +
                "7. Never diagnose disease or recommend changing prescribed medicines; suggest consulting a qualified doctor for symptoms or clinical decisions."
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

    private fun chatConfig(level: ThinkingLevel, maxTokens: Int) = generationConfig {
        maxOutputTokens = maxTokens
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

    private val smartChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = chatConfig(ThinkingLevel.LOW, maxTokens = 4096),
            systemInstruction = smartCoachSystemInstruction
        )
    }

    private val smartFailoverChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = chatConfig(ThinkingLevel.MINIMAL, maxTokens = 3072),
            systemInstruction = smartCoachSystemInstruction
        )
    }

    private val standardChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = chatConfig(ThinkingLevel.MINIMAL, maxTokens = 2048),
            systemInstruction = standardCoachSystemInstruction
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
        if (primary === fallback) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        }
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
        val summary = obj.optString("summary").trim().take(480)
        val tipsArray = obj.optJSONArray("tips")
        val tipMap = mutableMapOf<String, TipOverride>()
        if (tipsArray != null) {
            for (i in 0 until tipsArray.length()) {
                val item = tipsArray.optJSONObject(i) ?: continue
                val id = item.optString("id").trim()
                if (id.isNotBlank()) {
                    tipMap[id] = TipOverride(
                        title = item.optString("title").trim().take(60),
                        guidance = item.optString("guidance").trim().take(180),
                        whyNote = item.optString("whyNote").trim().take(120),
                        coachPrompt = item.optString("coachPrompt").trim().take(180)
                    )
                }
            }
        }

        val updatedRecs = baseReport.recommendations.map { rec ->
            val override = tipMap[rec.id]
            if (override != null) {
                rec.copy(
                    title = override.title.ifBlank { rec.title },
                    guidance = override.guidance.ifBlank { rec.guidance },
                    whyNote = override.whyNote.ifBlank { rec.whyNote },
                    coachPrompt = override.coachPrompt.ifBlank { rec.coachPrompt }
                )
            } else {
                rec
            }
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
        attachedBitmap: Bitmap? = null,
        extraContext: String = "",
        onPartialReply: (String) -> Unit
    ): String {
        val (primaryModel, fallbackModel) = when (mode) {
            CoachModelMode.STANDARD -> standardChatModel to standardChatModel
            CoachModelMode.SMART -> smartChatModel to smartFailoverChatModel
        }

        val preparedBitmap = attachedBitmap?.let { downscaleBitmap(it, MAX_INLINE_IMAGE_EDGE_PX) }

        val contextualPrompt = buildString {
            appendLine("=== LIVE HEALTHINDIA360 CONTEXT (${snapshot.dateKey}) ===")
            appendLine("- Readiness (${report.windowDays}-day): ${report.readinessScore}/100 (${report.statusLabel})")
            appendLine("- Hydration: ${snapshot.waterTotalMl} / ${snapshot.waterGoalMl} ml (7d score ${report.pillarScores.water}%)")
            appendLine("- Steps: ${snapshot.stepsTotal} / ${snapshot.stepsGoal} (${String.format(Locale.US, "%.1f", snapshot.stepsDistanceKm)} km, 7d score ${report.pillarScores.steps}%)")
            appendLine("- Exercise: ${snapshot.exerciseMinutes} / ${snapshot.exerciseGoalMinutes} min, sessions today=${snapshot.exerciseCount}, routines=${snapshot.routineCount}, last=${snapshot.lastExerciseType ?: "None"} (7d score ${report.pillarScores.exercise}%)")
            appendLine("- Sleep: ${snapshot.sleepRoundedHalfHours} / ${snapshot.sleepGoalHours} hr (7d avg=${snapshot.sleepSevenDayAvgHalfHours} hr, ${snapshot.sleepConsistencyLabel}, 7d score ${report.pillarScores.sleep}%)")
            appendLine("- Medicines taken today: $takenTodayCount / $activeRemindersCount active")
            if (extraContext.isNotBlank()) {
                appendLine(extraContext.trim())
            }
            if (preparedBitmap != null) {
                appendLine("- Attachment: User attached a photo for visual analysis.")
            }
            appendLine()
            appendLine("Mode: ${mode.title}")
            append("User request: ")
            append(userQuestion.trim())
        }

        val userContent = content {
            text(contextualPrompt)
            if (preparedBitmap != null) {
                image(preparedBitmap)
            }
        }

        val fullReply = runWithFallback(
            primary = primaryModel,
            fallback = fallbackModel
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

    private data class TipOverride(
        val title: String,
        val guidance: String,
        val whyNote: String,
        val coachPrompt: String
    )

    companion object {
        fun downscaleBitmap(bitmap: Bitmap, maxEdgePx: Int = MAX_INLINE_IMAGE_EDGE_PX): Bitmap {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return bitmap
            val largest = max(width, height)
            if (largest <= maxEdgePx) return bitmap
            val scale = maxEdgePx.toFloat() / largest.toFloat()
            val targetW = (width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (height * scale).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }
    }
}
