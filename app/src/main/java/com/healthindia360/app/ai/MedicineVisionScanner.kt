package com.healthindia360.app.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.healthindia360.app.data.OcrStripResult
import com.healthindia360.app.data.ScannedBillDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val VISION_TAG = "MedicineVisionScanner"
private const val VISION_PRIMARY_MODEL = "gemini-4-hydrogen"
private const val VISION_FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val VISION_PRIMARY_TIMEOUT_MS = 25_000L
private const val VISION_FALLBACK_TIMEOUT_MS = 35_000L

private val VISION_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val VISION_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val VISION_TRANSIENT_PHRASES = listOf(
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

private val ALLOWED_BILL_CATEGORIES = listOf("Medicine", "Lab", "Doctor", "Device")

/**
 * Multimodal Gemini Vision scanner (via Firebase AI Logic) for extracting structured medicine
 * strip metadata and pharmacy/lab receipt details from real camera captures or gallery photos.
 */
class MedicineVisionScanner {

    private val stripSchema = Schema.obj(
        properties = mapOf(
            "medicineName" to Schema.string(description = "Brand or generic medicine name printed on the strip."),
            "strength" to Schema.string(description = "Dosage strength such as 650 mg, 40 mg + 30 mg, or 500 mg."),
            "composition" to Schema.string(description = "Active pharmaceutical ingredients printed on the strip."),
            "expiryDate" to Schema.string(description = "Expiry date printed on the strip, e.g. 09/2027, or 'Verify on strip' if unclear."),
            "mrpInr" to Schema.double(description = "Maximum retail price in INR as a number, or 0 if not visible."),
            "manufacturer" to Schema.string(description = "Manufacturer or pharma company name if printed."),
            "usageNote" to Schema.string(description = "Brief general dosing or storage guidance printed on the packaging."),
            "rawText" to Schema.string(description = "Transcribed key label text visible on the strip.")
        )
    )

    private val receiptSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short descriptive summary of the bill items, e.g. 'Dolo 650 & Azithral strip' or 'CBC Blood Panel'."),
            "pharmacyName" to Schema.string(description = "Pharmacy, diagnostic lab, clinic, or hospital name on the receipt."),
            "amountInr" to Schema.double(description = "Final grand total payable amount in INR."),
            "category" to Schema.string(description = "Best matching category from: Medicine, Lab, Doctor, Device.")
        )
    )

    private val stripSystemInstruction = content {
        text(
            "You are a precision pharmacy label reader for Health India 360. " +
                "Extract only what is visibly printed on the medicine strip or packaging. " +
                "Do not invent brand names or dosages; if a field is unreadable, write 'Verify on strip' " +
                "or 0 for mrpInr."
        )
    }

    private val receiptSystemInstruction = content {
        text(
            "You are a precision medical receipt extractor for Health India 360. " +
                "Read the medical/pharmacy/lab/doctor receipt image and extract the bill summary title, " +
                "provider name, final grand total in INR, and one category from Medicine, Lab, Doctor, Device."
        )
    }

    private fun stripConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = stripSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun receiptConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = receiptSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primaryStripModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = VISION_PRIMARY_MODEL,
            generationConfig = stripConfig(ThinkingLevel.LOW),
            systemInstruction = stripSystemInstruction
        )
    }

    private val fallbackStripModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = VISION_FALLBACK_MODEL,
            generationConfig = stripConfig(ThinkingLevel.MINIMAL),
            systemInstruction = stripSystemInstruction
        )
    }

    private val primaryReceiptModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = VISION_PRIMARY_MODEL,
            generationConfig = receiptConfig(ThinkingLevel.LOW),
            systemInstruction = receiptSystemInstruction
        )
    }

    private val fallbackReceiptModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = VISION_FALLBACK_MODEL,
            generationConfig = receiptConfig(ThinkingLevel.MINIMAL),
            systemInstruction = receiptSystemInstruction
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || VISION_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return VISION_TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                VISION_TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(VISION_PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(VISION_TAG, "Primary vision model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(VISION_TAG, "Primary vision model transient error; falling back", e)
        }
        return withTimeout(VISION_FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun scanMedicineStrip(bitmap: Bitmap): OcrStripResult {
        val scaled = scaleForVision(bitmap, maxDim = 1280)
        val inputContent = content {
            image(scaled)
            text(
                "Inspect this medicine strip/label photo carefully and extract the medicineName, " +
                    "strength, composition, expiryDate, mrpInr, manufacturer, usageNote, and transcribed rawText."
            )
        }
        val rawJson = runWithFallback(primaryStripModel, fallbackStripModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().trim()
        }
        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini Vision returned an empty strip scan response.")
        }
        return parseStripJson(rawJson)
    }

    suspend fun scanMedicalReceipt(bitmap: Bitmap): ScannedBillDraft {
        val scaled = scaleForVision(bitmap, maxDim = 1280)
        val inputContent = content {
            image(scaled)
            text(
                "Inspect this medical or pharmacy bill/receipt photo and extract the item summary title, " +
                    "pharmacyName or clinic name, grand total amountInr, and category (Medicine, Lab, Doctor, or Device)."
            )
        }
        val rawJson = runWithFallback(primaryReceiptModel, fallbackReceiptModel) { model ->
            val sb = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().trim()
        }
        if (rawJson.isBlank()) {
            throw IllegalStateException("Gemini Vision returned an empty receipt scan response.")
        }
        return parseReceiptJson(rawJson)
    }

    companion object {
        internal fun scaleForVision(src: Bitmap, maxDim: Int = 1280): Bitmap {
            if (src.width <= maxDim && src.height <= maxDim) return src
            val ratio = minOf(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
            val w = (src.width * ratio).toInt().coerceAtLeast(1)
            val h = (src.height * ratio).toInt().coerceAtLeast(1)
            return runCatching { Bitmap.createScaledBitmap(src, w, h, true) }.getOrDefault(src)
        }

        internal fun parseStripJson(rawJson: String): OcrStripResult {
            val cleanJson = stripCodeFences(rawJson)
            val obj = JSONObject(cleanJson)
            val name = obj.optString("medicineName").trim().ifBlank { "Scanned Medicine" }
            val strength = obj.optString("strength").trim().ifBlank { "See strip" }
            val composition = obj.optString("composition").trim().ifBlank { "Verify active ingredients on strip" }
            val expiry = obj.optString("expiryDate").trim().ifBlank { "Verify on strip" }
            val mrp = obj.optDouble("mrpInr", 0.0).takeIf { !it.isNaN() && it >= 0.0 } ?: 0.0
            val manufacturer = obj.optString("manufacturer").trim().ifBlank { "See strip packaging" }
            val usageNote = obj.optString("usageNote").trim().ifBlank {
                "Follow doctor's prescription and verify expiry ($expiry) before taking."
            }
            val rawText = obj.optString("rawText").trim().ifBlank {
                listOf(name, strength, composition, "EXP $expiry").joinToString("\n")
            }
            return OcrStripResult(
                medicineName = name.take(64),
                strength = strength.take(40),
                composition = composition.take(120),
                expiryDate = expiry.take(32),
                mrpInr = mrp,
                manufacturer = manufacturer.take(64),
                usageNote = usageNote.take(180),
                rawText = rawText,
                sourceLabel = "Gemini Vision"
            )
        }

        internal fun parseReceiptJson(rawJson: String): ScannedBillDraft {
            val cleanJson = stripCodeFences(rawJson)
            val obj = JSONObject(cleanJson)
            val title = obj.optString("title").trim().ifBlank { "Medical Bill" }.take(72)
            val pharmacy = obj.optString("pharmacyName").trim().ifBlank { "Pharmacy / Clinic" }.take(64)
            val amount = obj.optDouble("amountInr", 0.0).takeIf { !it.isNaN() && it >= 0.0 } ?: 0.0
            val rawCat = obj.optString("category").trim()
            val normalizedCat = ALLOWED_BILL_CATEGORIES.firstOrNull {
                it.equals(rawCat, ignoreCase = true)
            } ?: "Medicine"
            return ScannedBillDraft(
                title = title,
                pharmacyName = pharmacy,
                amountInr = amount,
                category = normalizedCat
            )
        }

        private fun stripCodeFences(raw: String): String {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("```")) return trimmed
            val firstNewline = trimmed.indexOf('\n')
            val lastFence = trimmed.lastIndexOf("```")
            return if (firstNewline in 0 until lastFence) {
                trimmed.substring(firstNewline + 1, lastFence).trim()
            } else {
                trimmed
            }
        }
    }
}
