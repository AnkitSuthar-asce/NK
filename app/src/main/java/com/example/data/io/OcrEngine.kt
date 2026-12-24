package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import com.example.domain.OcrCandidateLine
import com.example.domain.OcrLineParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class OcrBatchResult(
    val lines: List<OcrCandidateLine>,
    val filteredNoiseLines: List<String>,
    val enhancedPreviews: List<Bitmap>
)

/**
 * Free, offline, on-device OCR powered by Google ML Kit Text Recognition.
 * Preprocesses ruled notebook photos to remove bleed-through, shadows, and lines
 * before clustering ML Kit fragments into horizontal spreadsheet rows.
 */
object OcrEngine {

    private data class PositionedLine(
        val text: String,
        val rect: Rect,
        val confidence: Float
    ) {
        val centerY: Int get() = (rect.top + rect.bottom) / 2
        val height: Int get() = max(1, rect.bottom - rect.top)
    }

    suspend fun recognizeImages(
        context: Context,
        uris: List<Uri>,
        mode: OcrEnhanceMode = OcrEnhanceMode.NOTEBOOK_CLEAN,
        onProgress: ((Int, Int) -> Unit)? = null
    ): OcrBatchResult {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val allLines = mutableListOf<OcrCandidateLine>()
        val filteredNoise = mutableListOf<String>()
        val previews = mutableListOf<Bitmap>()

        try {
            uris.forEachIndexed { index, uri ->
                onProgress?.invoke(index + 1, uris.size)
                val rawBmp = ImagePreprocessor.loadExifCorrectedBitmap(context, uri)
                val processedBmp = ImagePreprocessor.preprocess(rawBmp, mode)
                previews.add(ImagePreprocessor.createPreviewThumbnail(processedBmp))

                var visionText = recognizer.processAwait(InputImage.fromBitmap(processedBmp, 0))
                var reconstructed = reconstructRows(visionText)

                // Automatic safety fallback: if aggressive notebook cleanup wiped faint ink,
                // retry automatically with softer contrast so nothing is lost.
                val meaningfulChars = reconstructed.count { it.isLetterOrDigit() }
                if (mode == OcrEnhanceMode.NOTEBOOK_CLEAN && meaningfulChars < 12) {
                    val softBmp = ImagePreprocessor.preprocess(rawBmp, OcrEnhanceMode.SOFT_CONTRAST)
                    val softText = recognizer.processAwait(InputImage.fromBitmap(softBmp, 0))
                    val softRows = reconstructRows(softText)
                    if (softRows.count { it.isLetterOrDigit() } > meaningfulChars) {
                        visionText = softText
                        reconstructed = softRows
                        previews[previews.lastIndex].recycle()
                        previews[previews.lastIndex] = ImagePreprocessor.createPreviewThumbnail(softBmp)
                    }
                    softBmp.recycle()
                }

                processedBmp.recycle()
                rawBmp.recycle()

                val label = "Photo ${index + 1}"
                val parsed = OcrLineParser.parseLinesDetailed(reconstructed, sourcePageLabel = label)
                allLines.addAll(parsed.lines)
                filteredNoise.addAll(parsed.noiseLines)
            }
        } finally {
            recognizer.close()
        }

        return OcrBatchResult(
            lines = allLines,
            filteredNoiseLines = filteredNoise,
            enhancedPreviews = previews
        )
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        pageLabel: String,
        mode: OcrEnhanceMode = OcrEnhanceMode.SOFT_CONTRAST
    ): List<OcrCandidateLine> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val processed = ImagePreprocessor.preprocess(bitmap, mode)
        return try {
            val visionText = recognizer.processAwait(InputImage.fromBitmap(processed, 0))
            val reconstructed = reconstructRows(visionText)
            OcrLineParser.parseLines(reconstructed, sourcePageLabel = pageLabel)
        } finally {
            processed.recycle()
            recognizer.close()
        }
    }

    /**
     * Groups ML Kit Text.Line fragments that lie on the same horizontal ruled line
     * using vertical overlap + height-aware clustering, dropping pure tiny symbol junk.
     */
    private fun reconstructRows(visionText: Text): String {
        val fragments = mutableListOf<PositionedLine>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val txt = line.text.trim()
                if (txt.isEmpty()) continue
                // Skip ultra-low-confidence solitary punctuation artifacts from lines/bleed-through
                val hasAlnum = txt.any { it.isLetterOrDigit() }
                if (!hasAlnum && txt.length <= 3) continue
                val conf = runCatching { line.confidence }.getOrDefault(1f)
                if (conf < 0.20f && txt.length <= 2) continue
                fragments.add(PositionedLine(txt, box, conf))
            }
        }
        if (fragments.isEmpty()) return ""

        fragments.sortBy { it.centerY }
        val clusters = mutableListOf<MutableList<PositionedLine>>()

        for (frag in fragments) {
            val matching = clusters.lastOrNull { cluster ->
                val avgY = cluster.map { it.centerY }.average()
                val avgH = cluster.map { it.height }.average()
                val overlap = cluster.any { other ->
                    val top = max(frag.rect.top, other.rect.top)
                    val bottom = min(frag.rect.bottom, other.rect.bottom)
                    val ov = max(0, bottom - top)
                    val minH = min(frag.height, other.height).coerceAtLeast(1)
                    ov.toFloat() / minH.toFloat() >= 0.40f
                }
                overlap || abs(frag.centerY - avgY) <= max(12.0, avgH * 0.48)
            }
            if (matching != null) {
                matching.add(frag)
            } else {
                clusters.add(mutableListOf(frag))
            }
        }

        return clusters.joinToString("\n") { cluster ->
            cluster.sortedBy { it.rect.left }
                .joinToString("   ") { it.text }
        }
    }

    private suspend fun com.google.mlkit.vision.text.TextRecognizer.processAwait(image: InputImage): Text {
        return suspendCancellableCoroutine { cont ->
            process(image)
                .addOnSuccessListener { result -> cont.resume(result) }
                .addOnFailureListener { e -> cont.resumeWithException(e) }
        }
    }
}
