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

/**
 * Free, offline, on-device OCR powered by Google ML Kit Text Recognition.
 * Reconstructs horizontal notebook rows by clustering bounding boxes vertically
 * so left-column descriptions/sizes and right-column quantities stay together.
 */
object OcrEngine {

    private data class PositionedLine(
        val text: String,
        val rect: Rect
    ) {
        val centerY: Int get() = (rect.top + rect.bottom) / 2
        val height: Int get() = max(1, rect.bottom - rect.top)
    }

    suspend fun recognizeImages(
        context: Context,
        uris: List<Uri>,
        onProgress: ((Int, Int) -> Unit)? = null
    ): List<OcrCandidateLine> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val allLines = mutableListOf<OcrCandidateLine>()
        try {
            uris.forEachIndexed { index, uri ->
                onProgress?.invoke(index + 1, uris.size)
                val image = InputImage.fromFilePath(context, uri)
                val visionText = recognizer.processAwait(image)
                val reconstructed = reconstructRows(visionText)
                val label = "Photo ${index + 1}"
                val parsed = OcrLineParser.parseLines(reconstructed, sourcePageLabel = label)
                allLines.addAll(parsed)
            }
        } finally {
            recognizer.close()
        }
        return allLines
    }

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        pageLabel: String
    ): List<OcrCandidateLine> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val visionText = recognizer.processAwait(image)
            val reconstructed = reconstructRows(visionText)
            OcrLineParser.parseLines(reconstructed, sourcePageLabel = pageLabel)
        } finally {
            recognizer.close()
        }
    }

    /**
     * Groups ML Kit Text.Line fragments that lie on the same horizontal ruled line
     * and joins them left-to-right with spacing so trailing quantities remain attached.
     */
    private fun reconstructRows(visionText: Text): String {
        val fragments = mutableListOf<PositionedLine>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val txt = line.text.trim()
                if (txt.isNotEmpty()) {
                    fragments.add(PositionedLine(txt, box))
                }
            }
        }
        if (fragments.isEmpty()) return visionText.text

        fragments.sortBy { it.centerY }
        val clusters = mutableListOf<MutableList<PositionedLine>>()

        for (frag in fragments) {
            val matching = clusters.lastOrNull { cluster ->
                val avgY = cluster.map { it.centerY }.average()
                val avgH = cluster.map { it.height }.average()
                abs(frag.centerY - avgY) <= max(14.0, avgH * 0.55)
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
