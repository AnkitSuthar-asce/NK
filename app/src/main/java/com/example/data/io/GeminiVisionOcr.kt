package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Log
import com.example.domain.ItemClassifier
import com.example.domain.MeasureUnit
import com.example.domain.OcrCandidateLine
import com.example.domain.SizeCalculator
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val TAG = "GeminiVisionOcr"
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

data class AiVisionResult(
    val lines: List<OcrCandidateLine>,
    val clientHint: String = "",
    val dateHint: String = "",
    val locationHint: String = "",
    val modelUsed: String = "",
    val failedPages: List<String> = emptyList()
)

/**
 * High-accuracy handwriting & document OCR powered by Firebase AI Logic (Gemini Vision).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic transient failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL). No API key or sign-in required.
 */
object GeminiVisionOcr {

    private val billExtractionSchema = Schema.obj(
        properties = mapOf(
            "clientName" to Schema.string(description = "Client name if written on the page, otherwise empty string"),
            "date" to Schema.string(description = "Bill date if written on the page, otherwise empty string"),
            "location" to Schema.string(description = "Site/city location if written on the page, otherwise empty string"),
            "rows" to Schema.array(
                description = "All extracted bill rows in reading order from top to bottom, page by page. Do NOT skip or drop any written item.",
                items = Schema.obj(
                    properties = mapOf(
                        "isHeading" to Schema.boolean(description = "True for room/section headings like Ground Floor, Living room, Rework, Outdoor, Pooja Room, Kitchen, Master Bedroom, Daughter Bedroom, Terrace Living Room"),
                        "isSubSize" to Schema.boolean(description = "Always false because every size row must repeat its parent item name in description."),
                        "description" to Schema.string(description = "Item description or room heading with obvious carpentry typos normalized (e.g. kichen->Kitchen, soport->support, domy->dummy, dor->door, mengate->Main gate, crocry->Crockery, tendom->Tandem, trolly->Trolley, drower->Drawer, flor->Floor, polmet->Pelmet). NEVER leave description empty on any row — for additional size lines under an item, repeat that item's full name."),
                        "sizeText" to Schema.string(description = "Measurement size verbatim from the handwriting (e.g. 96\" x 12\", 16'1\" x 43\", 12\" x 8', 10', 36 rft). Empty string if the item is count-only (like Drawer - 8, Trolley - 4). Do NOT convert inches to feet unless already written in feet."),
                        "qty" to Schema.double(description = "Numeric quantity, usually written at the far right after a dash (e.g. - 1, - 2, - 8). Default to 1 only if truly omitted and flag it."),
                        "unitHint" to Schema.enumeration(
                            values = listOf("SFT", "RFT", "NOS"),
                            description = "SFT for 2D dimensions, RFT for single length or rft, NOS for count-only items"
                        ),
                        "rawText" to Schema.string(description = "Exact text transcribed from the handwritten line"),
                        "isFlagged" to Schema.boolean(description = "True only if any digit or word is smudged, faint, or hard to read. Do NOT flag missing inch quote marks (\") because all measurements default to inches."),
                        "flagReason" to Schema.string(description = "Short explanation when isFlagged is true, otherwise empty string")
                    )
                )
            )
        ),
        optionalProperties = listOf("clientName", "date", "location")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = billExtractionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun collectCauses(e: Throwable): List<Throwable> {
        val list = mutableListOf<Throwable>()
        val seen = HashSet<Throwable>()
        var cur: Throwable? = e
        while (cur != null && seen.add(cur) && list.size < 6) {
            list.add(cur)
            cur = cur.cause
        }
        return list
    }

    fun formatCauseChain(e: Throwable): String =
        collectCauses(e).joinToString(" -> ") { t ->
            val msg = t.message?.trim().orEmpty()
            if (msg.isNotEmpty()) "${t.javaClass.simpleName}: $msg" else t.javaClass.simpleName
        }

    fun describeAiError(e: Throwable): String {
        val causes = collectCauses(e)
        val combinedText = causes.joinToString(" ") { it.message.orEmpty() }.lowercase()
        val deepest = causes.lastOrNull { !it.message.isNullOrBlank() && it !is UnknownException }
            ?: causes.lastOrNull { it !is UnknownException }
            ?: e

        return when {
            e is ResponseStoppedException ->
                "AI response was cut off (too many lines on one page). Try cropping closer or use Offline OCR."
            e is QuotaExceededException ->
                "AI Vision quota reached temporarily. Wait a moment and tap Retry, or use Offline OCR."
            e is RequestTimeoutException || causes.any { it is SocketTimeoutException || it is InterruptedIOException } ->
                "Connection timed out (${deepest.javaClass.simpleName}). Check internet and tap Retry."
            causes.any { it is UnknownHostException || it is ConnectException } ->
                "No internet connection or DNS error (${deepest.message ?: deepest.javaClass.simpleName})."
            causes.any { it is SSLException } ->
                "Secure connection failed (${deepest.javaClass.simpleName}: ${deepest.message.orEmpty()})."
            "app check" in combinedText || "attestation" in combinedText ->
                "App Check error: ${deepest.message ?: e.message ?: "attestation failed"}"
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combinedText) &&
                ("403" in combinedText || "401" in combinedText || "permission" in combinedText) ->
                "Access denied by AI service: ${deepest.message ?: e.message}"
            causes.any { it is EOFException || it.javaClass.name.startsWith("kotlinx.serialization.") } ->
                "AI response stream was incomplete or split (${deepest.javaClass.simpleName}). Tap Retry."
            e is UnknownException && deepest !== e -> {
                val msg = deepest.message?.trim().orEmpty()
                if (msg.isNotEmpty()) "${deepest.javaClass.simpleName}: $msg"
                else "${deepest.javaClass.simpleName} (wrapped by Firebase AI)"
            }
            else -> e.localizedMessage?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        }
    }

    private fun isNonTransientText(text: String): Boolean {
        val lower = text.lowercase()
        return "app check" in lower ||
            "attestation" in lower ||
            "permission" in lower ||
            "unauthenticated" in lower ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lower)
    }

    private fun isStreamDecodeError(e: Exception): Boolean {
        val causes = collectCauses(e)
        val combinedText = causes.joinToString(" ") { it.message.orEmpty() }
        if (isNonTransientText(combinedText)) return false
        return causes.any { cause ->
            cause is EOFException ||
                cause.javaClass.name.startsWith("kotlinx.serialization.") ||
                (cause is IOException && "unexpected end of stream" in cause.message.orEmpty().lowercase())
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        val causes = collectCauses(e)
        val combinedText = causes.joinToString(" ") { it.message.orEmpty() }
        if (isNonTransientText(combinedText)) return false

        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        if (e is UnknownException) {
            return causes.any { cause ->
                cause is SocketTimeoutException ||
                    cause is InterruptedIOException ||
                    cause is EOFException ||
                    (cause is IOException && cause.message.orEmpty().lowercase().let {
                        "unexpected end of stream" in it || "reset" in it || "broken pipe" in it || "timeout" in it
                    }) ||
                    cause.javaClass.name.startsWith("kotlinx.serialization.")
            }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        pageLabel: String,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                block(primaryModel, "gemini-4-hydrogen")
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "$pageLabel: Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$pageLabel: Primary model failed -> ${formatCauseChain(e)}", e)
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "$pageLabel: Retrying with fallback model gemini-3.5-flash-lite")
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) {
            block(fallbackModel, "gemini-3.5-flash-lite")
        }
    }

    /**
     * Reads one or more handwritten notebook photos with Gemini Vision.
     * Processes 1 page per streaming request for maximum accuracy, low latency,
     * and to never hit maxOutputTokens on multi-page bills.
     */
    suspend fun readPhotos(
        context: Context,
        uris: List<Uri>,
        onProgress: ((Int, Int) -> Unit)? = null
    ): AiVisionResult {
        val allLines = mutableListOf<OcrCandidateLine>()
        val failedPages = mutableListOf<String>()
        var firstError: Exception? = null
        var clientHint = ""
        var dateHint = ""
        var locationHint = ""
        var lastModel = "gemini-4-hydrogen"
        var lastItemDesc = ""

        uris.forEachIndexed { idx, uri ->
            currentCoroutineContext().ensureActive()
            val pageNum = idx + 1
            val pageLabel = "Photo $pageNum"
            onProgress?.invoke(pageNum, uris.size)
            val rawBitmap = ImagePreprocessor.loadExifCorrectedBitmap(context, uri, maxDim = 1280)
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && rawBitmap.config == Bitmap.Config.HARDWARE) {
                rawBitmap.copy(Bitmap.Config.ARGB_8888, false).also { rawBitmap.recycle() }
            } else {
                rawBitmap
            }
            try {
                val pageResult = readSingleBitmap(
                    bitmap = bitmap,
                    pageLabel = pageLabel,
                    pageNum = pageNum,
                    initialLastDescription = lastItemDesc
                )
                pageResult.lines.forEach { line ->
                    if (line.isHeading) {
                        lastItemDesc = ""
                    } else if (line.description.isNotBlank()) {
                        lastItemDesc = line.description
                    }
                }
                allLines.addAll(pageResult.lines)
                if (clientHint.isBlank() && pageResult.clientHint.isNotBlank()) clientHint = pageResult.clientHint
                if (dateHint.isBlank() && pageResult.dateHint.isNotBlank()) dateHint = pageResult.dateHint
                if (locationHint.isBlank() && pageResult.locationHint.isNotBlank()) locationHint = pageResult.locationHint
                if (pageResult.modelUsed.isNotBlank()) lastModel = pageResult.modelUsed
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.e(TAG, "$pageLabel timed out: ${formatCauseChain(e)}", e)
                if (firstError == null) firstError = e
                failedPages.add("$pageLabel (timed out)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$pageLabel failed: ${formatCauseChain(e)}", e)
                if (firstError == null) firstError = e
                val desc = describeAiError(e)
                failedPages.add("$pageLabel ($desc)")
                // If it's a fatal non-transient error (e.g., App Check 403 / offline DNS) and nothing succeeded yet, stop right away.
                if (allLines.isEmpty() && !isTransientAiFailure(e)) {
                    throw e
                }
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        if (allLines.isEmpty() && firstError != null) {
            throw firstError!!
        }

        return AiVisionResult(
            lines = allLines,
            clientHint = clientHint,
            dateHint = dateHint,
            locationHint = locationHint,
            modelUsed = lastModel,
            failedPages = failedPages
        )
    }

    suspend fun readSingleBitmap(
        bitmap: Bitmap,
        pageLabel: String,
        pageNum: Int = 1,
        initialLastDescription: String = ""
    ): AiVisionResult {
        val promptText = """
You are reading a photo of a handwritten woodwork / carpentry measurement bill sheet written on a ruled notebook page.

CRITICAL INSTRUCTIONS:
1. Read ONLY the REAL foreground ink written on the front of this page. COMPLETELY IGNORE faint reversed/mirrored bleed-through text coming from the back side of the paper, ruled lines, red margin lines, and printed "Date / Page" stamps.
2. Transcribe EVERY room heading and EVERY line item in order from top to bottom. Never skip or drop any written line.
3. For each item row:
   - ALL measurements are in INCHES by default unless explicitly marked with a feet symbol (`'`). For example `92" x 30`, `159 x 6"`, or `60 x 90` are all inches — output them cleanly (e.g. `92 x 30` or `92" x 30"`), and do NOT flag them just because `"` is missing. Preserve explicit feet marks like `16'1" x 43"` or `12" x 8'`.
   - For count-only items with no size (e.g. `Drawer - 8`, `Trolly - 4`, `Tendon Box - 3`, `Round Dumy Box - 2`), set `sizeText = ""`, `unitHint = "NOS"`, and put the count in `qty`.
   - Read the quantity carefully from the far right column (usually after `-`).
   - Normalize common carpentry spelling mistakes in `description` (e.g. `kichen`→`Kitchen`, `soport`→`support`, `domy`/`dumy`→`dummy`, `dor`→`door`, `mengate`/`men gate`→`Main gate`, `crocry`→`Crockery`, `tendom`→`Tandem`, `trolly`→`Trolley`, `drower`→`Drawer`, `flor`→`Floor`, `daughtor`→`Daughter`, `polmet`→`Pelmet`).
   - NEVER leave `description` empty on any row. If a line only shows another size directly under the previous item (indented with `-` and no new name), REPEAT the parent item's full description (e.g. `Round paneling (cover)`) and set `isSubSize = false`.
   - Look closely at handwritten digits: distinguish 1 vs 7, 3 vs 8, 5 vs 6, 4 vs 9, 0 vs 6, 12 vs 13, 157 vs 159 carefully. If ANY digit looks uncertain, set `isFlagged = true` and explain which digit to double-check.
4. For room headings (like `Ground Floor`, `Living room`, `Rework`, `Outdoor`, `Daughter Bedroom`, `Terrace Living Room`, `Master Bedroom`, `Pooja Room`, `Kitchen`), set `isHeading = true`. Note: items like `Kitchen counter`, `Kitchen door frame`, or `Ceiling outdoor` are ITEMS, NOT headings.
        """.trimIndent()

        val prompt = content {
            image(bitmap)
            text(promptText)
        }

        var skipStreaming = false
        val (jsonString, usedModel) = runWithFallback(pageLabel) { model, name ->
            if (!skipStreaming) {
                try {
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    return@runWithFallback buffer.toString() to name
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isStreamDecodeError(e)) throw e
                    // firebase-ai SSE decoder can crash on split/multi-line `data: {` frames; retry full unary response.
                    skipStreaming = true
                    Log.w(TAG, "$pageLabel ($name): SSE decode failed (${formatCauseChain(e)}); retrying unary generateContent")
                }
            }
            val response = model.generateContent(prompt)
            response.text.orEmpty() to name
        }

        if (jsonString.isBlank()) {
            error("AI Vision returned an empty response for $pageLabel.")
        }

        return parseAiJson(jsonString, pageLabel, pageNum, usedModel, initialLastDescription)
    }

    private fun parseAiJson(
        jsonString: String,
        pageLabel: String,
        defaultPageNum: Int,
        modelUsed: String,
        initialLastDescription: String = ""
    ): AiVisionResult {
        val root = JSONObject(jsonString)
        val clientHint = root.optString("clientName", "").trim()
        val dateHint = root.optString("date", "").trim()
        val locationHint = root.optString("location", "").trim()
        val rowsArr = root.optJSONArray("rows") ?: return AiVisionResult(emptyList(), clientHint, dateHint, locationHint, modelUsed)

        val candidates = mutableListOf<OcrCandidateLine>()
        var lastItemDesc = initialLastDescription
        for (i in 0 until rowsArr.length()) {
            val obj = rowsArr.getJSONObject(i)
            val isHeading = obj.optBoolean("isHeading", false)
            val rawDesc = obj.optString("description", "").trim()
            val normalizedDesc = if (isHeading || rawDesc.isNotEmpty()) ItemClassifier.normalizeSpelling(rawDesc) else ""
            val desc = when {
                isHeading -> {
                    lastItemDesc = ""
                    normalizedDesc.ifBlank { "Room" }
                }
                normalizedDesc.isNotBlank() -> {
                    lastItemDesc = normalizedDesc
                    normalizedDesc
                }
                lastItemDesc.isNotBlank() -> lastItemDesc
                else -> ""
            }
            val sizeText = if (isHeading) "" else obj.optString("sizeText", "").trim()
            val rawQty = obj.optDouble("qty", 1.0)
            val qtyVal = if (!rawQty.isFinite() || rawQty <= 0.0) 1.0 else rawQty
            val qtyClean = if (qtyVal % 1.0 == 0.0) qtyVal.toInt().toString() else qtyVal.toString()
            val unitHint = obj.optString("unitHint", "SFT")
            val unit = when {
                isHeading -> null
                sizeText.isBlank() -> MeasureUnit.NOS
                else -> MeasureUnit.fromString(unitHint)
            }
            val rawText = obj.optString("rawText", "").trim()
            var isFlagged = obj.optBoolean("isFlagged", false)
            var flagReason = obj.optString("flagReason", "").trim().ifEmpty { null }
            if (!isHeading && desc.isBlank()) {
                isFlagged = true
                if (flagReason.isNullOrBlank()) flagReason = "Missing item description — please fill"
            }

            // Double-check extracted size with our strict calculator — flag any unreadable size honestly!
            if (!isHeading && sizeText.isNotBlank()) {
                val parsed = SizeCalculator.parseAndCalculate(
                    sizeText,
                    qtyClean.toBigDecimalOrNull() ?: java.math.BigDecimal.ONE
                )
                if (!parsed.isValid) {
                    isFlagged = true
                    if (flagReason.isNullOrBlank()) flagReason = parsed.errorReason
                }
            }

            candidates.add(
                OcrCandidateLine(
                    included = true,
                    isHeading = isHeading,
                    isSubSize = false,
                    description = desc,
                    sizeText = sizeText,
                    qtyText = qtyClean,
                    unit = unit,
                    rawText = rawText,
                    isFlagged = isFlagged,
                    flagReason = flagReason,
                    sourcePageLabel = pageLabel
                )
            )
        }

        return AiVisionResult(
            lines = candidates,
            clientHint = clientHint,
            dateHint = dateHint,
            locationHint = locationHint,
            modelUsed = modelUsed
        )
    }
}
