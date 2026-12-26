package com.healthindia360.app.ui

import android.content.Context
import android.net.Uri
import com.healthindia360.app.HealthIndia360App
import com.projectdown.stack.adaptive.PreflightSystemScanner
import com.projectdown.stack.ai.AiCapability
import com.projectdown.stack.ai.AiStreamEvent
import com.projectdown.stack.ai.DownAiModelSpec
import com.projectdown.stack.core.DownRuntimeFallbackGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class HealthTalkMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val sourceLabel: String = ""
)

data class InstalledAiModelInfo(
    val fileName: String,
    val absolutePath: String,
    val sizeMb: Long
)

/**
 * Aggregates live state from EVERY section of HealthIndia360 (Water, Steps, Exercise,
 * Sleep, OCR Scans, Reminders, Pharmacy Bills, and 7-Day Readiness) so Health Talk AI
 * has deep app-wide context.
 */
object HealthContextBuilder {

    fun buildPrompt(
        userQuestion: String,
        waterState: UiState,
        stepsState: StepsUiState,
        exerciseState: ExerciseUiState,
        sleepState: SleepUiState,
        insightsState: InsightsUiState,
        medicineState: MedicineUiState
    ): String {
        val totalBills = medicineState.bills.sumOf { it.amountInr }
        val takenDoses = medicineState.reminders.count { it.takenToday }
        val medsList = medicineState.reminders.joinToString("; ") {
            "${it.medicineName} ${it.dosage} (${it.time}: ${if (it.takenToday) "taken" else "pending"})"
        }.ifBlank { "none" }
        val scan = medicineState.ocrResult
        val scansList = "${scan.medicineName} ${scan.strength}".ifBlank { "none" }

        return buildString {
            appendLine("You are HealthIndia360's on-device wellness assistant. Answer concisely and practically using the user's real app data below.")
            appendLine("--- TODAY'S HEALTH SNAPSHOT ---")
            appendLine("Readiness (${insightsState.report.windowDays}-day): ${insightsState.report.readinessScore}/100 (${insightsState.report.statusLabel})")
            appendLine("Water: ${waterState.summary.totalMl}/${waterState.summary.goalMl} mL")
            appendLine("Steps: ${stepsState.summary.totalSteps}/${stepsState.summary.goal} (${String.format(Locale.US, "%.1f", stepsState.summary.distanceKm)} km)")
            appendLine("Exercise: ${exerciseState.summary.totalMinutes}/${insightsState.snapshot.exerciseGoalMinutes} min")
            appendLine("Sleep: ${String.format(Locale.US, "%.1f", sleepState.summary.roundedHalfHours)}/${sleepState.summary.goalHours} hr (${sleepState.summary.consistencyLabel})")
            appendLine("Medication Reminders ($takenDoses/${medicineState.reminders.size} taken): $medsList")
            appendLine("Scanned Strips: $scansList")
            appendLine("Pharmacy Bills: ${medicineState.bills.size} bills totaling ₹$totalBills")
            appendLine("--- USER QUESTION ---")
            append(userQuestion)
        }
    }
}

object HealthTalkController {

    fun modelsDir(context: Context): File =
        File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    fun findInstalledModel(context: Context): InstalledAiModelInfo? {
        val dir = modelsDir(context)
        val file = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".litertlm", ignoreCase = true) }
            ?.maxByOrNull { it.lastModified() }
            ?: return null
        return InstalledAiModelInfo(
            fileName = file.name,
            absolutePath = file.absolutePath,
            sizeMb = (file.length() / (1024L * 1024L)).coerceAtLeast(1L)
        )
    }

    suspend fun importModelFromUri(
        context: Context,
        uri: Uri,
        displayName: String
    ): Result<InstalledAiModelInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val requestedName = displayName.substringAfterLast('/').substringAfterLast('\\').trim()
            val safeStem = requestedName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                .trim('.', '_', '-')
                .ifBlank { "custom-model.litertlm" }
            val safeName = if (safeStem.endsWith(".litertlm", true)) safeStem else "$safeStem.litertlm"
            require(safeName.endsWith(".litertlm", ignoreCase = true)) {
                "LiteRT-LM requires a .litertlm model file."
            }
            val target = File(modelsDir(context), safeName)
            val temp = File(target.parentFile, ".${target.name}.importing")
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            } ?: error("Unable to open selected model file")
            require(temp.length() > 1024L * 1024L) { "Selected LiteRT-LM model is empty or incomplete" }
            val validation = DownRuntimeFallbackGuard.validateLiteRtLmModel(temp.absolutePath)
            require(validation.isCompatible) { validation.reason }
            check(temp.renameTo(target) || temp.copyTo(target, overwrite = true).let { temp.delete() }) {
                "Unable to commit imported model"
            }
            InstalledAiModelInfo(
                fileName = target.name,
                absolutePath = target.absolutePath,
                sizeMb = (target.length() / (1024L * 1024L)).coerceAtLeast(1L)
            )
        }
    }

    fun askStream(
        context: Context,
        prompt: String,
        waterState: UiState,
        stepsState: StepsUiState,
        exerciseState: ExerciseUiState,
        sleepState: SleepUiState,
        insightsState: InsightsUiState,
        medicineState: MedicineUiState
    ): Flow<AiStreamEvent> = flow {
        val app = context.applicationContext as? HealthIndia360App
        val preflight = PreflightSystemScanner(context.applicationContext).scan()
        val modelInfo = findInstalledModel(context)

        if (app == null || modelInfo == null) {
            emit(
                AiStreamEvent.Rejected(
                    if (modelInfo == null) {
                        "No on-device .litertlm model installed in filesDir/models/. Import a LiteRT-LM model to enable local AI."
                    } else {
                        "Runtime preflight scan still initializing."
                    }
                )
            )
            return@flow
        }

        val fullPrompt = HealthContextBuilder.buildPrompt(
            userQuestion = prompt,
            waterState = waterState,
            stepsState = stepsState,
            exerciseState = exerciseState,
            sleepState = sleepState,
            insightsState = insightsState,
            medicineState = medicineState
        )
        val validation = DownRuntimeFallbackGuard.validateLiteRtLmModel(modelInfo.absolutePath)
        if (!validation.isCompatible) {
            emit(AiStreamEvent.Rejected(validation.reason))
            return@flow
        }
        val spec = DownAiModelSpec(
            modelId = modelInfo.fileName,
            modelPath = modelInfo.absolutePath,
            capabilities = setOf(AiCapability.TEXT_GENERATION, AiCapability.SUMMARIZATION)
        )

        app.downAiPipeline.streamOnce(
            appId = "com.healthindia360.healthtalk",
            capability = AiCapability.TEXT_GENERATION,
            preferredSpec = spec,
            preflight = preflight,
            prompt = fullPrompt
        ).collect { emit(it) }
    }.flowOn(Dispatchers.Default)
}
