package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.OcrCandidateLine
import com.example.domain.OcrLineParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.InflaterInputStream

sealed class PdfImportResult {
    data class ExactBill(val bill: Bill) : PdfImportResult()
    data class ReviewLines(
        val lines: List<OcrCandidateLine>,
        val extractedFromText: Boolean,
        val headerHintClient: String = "",
        val headerHintDate: String = "",
        val headerHintLocation: String = ""
    ) : PdfImportResult()
}

/**
 * Imports PDFs completely offline and free:
 * 1) Checks for lossless embedded NK Wood Work JSON metadata -> exact restore!
 * 2) Extracts typed PDF text streams directly (supporting FlateDecode + Tj/TJ operators).
 * 3) Falls back to rendering pages with PdfRenderer + free on-device ML Kit OCR for scanned PDFs.
 */
object PdfImporter {

    suspend fun importFromUri(context: Context, uri: Uri): PdfImportResult {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open PDF file")
        return importFromBytes(context, bytes)
    }

    suspend fun importFromBytes(context: Context, bytes: ByteArray): PdfImportResult {
        // 1. Check embedded lossless NK Wood Work bill metadata
        extractEmbeddedBill(bytes)?.let { return PdfImportResult.ExactBill(it) }

        // 2. Try reading typed PDF text directly from content streams
        val rawText = extractTypedText(bytes)
        if (rawText.length >= 25) {
            val clientHint = Regex("""Client\s*Name\s*:\s*(.+)""", RegexOption.IGNORE_CASE)
                .find(rawText)?.groupValues?.get(1)?.trim() ?: ""
            val dateHint = Regex("""Date\s*:\s*(.+)""", RegexOption.IGNORE_CASE)
                .find(rawText)?.groupValues?.get(1)?.trim() ?: ""
            val locHint = Regex("""Location\s*:\s*(.+)""", RegexOption.IGNORE_CASE)
                .find(rawText)?.groupValues?.get(1)?.trim() ?: ""

            val lines = OcrLineParser.parseLines(rawText, sourcePageLabel = "PDF Text")
            if (lines.isNotEmpty()) {
                return PdfImportResult.ReviewLines(
                    lines = lines,
                    extractedFromText = true,
                    headerHintClient = clientHint,
                    headerHintDate = dateHint,
                    headerHintLocation = locHint
                )
            }
        }

        // 3. Fallback: Scanned PDF -> render pages via PdfRenderer & run free ML Kit OCR
        val tempFile = File.createTempFile("import_scan_", ".pdf", context.cacheDir)
        return try {
            tempFile.writeBytes(bytes)
            val ocrLines = mutableListOf<OcrCandidateLine>()
            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val maxPages = renderer.pageCount.coerceAtMost(20)
                    for (idx in 0 until maxPages) {
                        renderer.openPage(idx).use { pdfPage ->
                            val scale = 2.0f
                            val w = (pdfPage.width * scale).toInt().coerceAtMost(2200)
                            val h = (pdfPage.height * scale).toInt().coerceAtMost(3000)
                            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            ocrLines.addAll(OcrEngine.recognizeBitmap(bitmap, "PDF Page ${idx + 1}"))
                            bitmap.recycle()
                        }
                    }
                }
            }
            PdfImportResult.ReviewLines(lines = ocrLines, extractedFromText = false)
        } finally {
            tempFile.delete()
        }
    }

    fun extractEmbeddedBill(bytes: ByteArray): Bill? {
        val raw = String(bytes, StandardCharsets.ISO_8859_1)
        val markerIdx = raw.lastIndexOf(PdfExporter.EMBED_MARKER)
        if (markerIdx < 0) return null
        val start = markerIdx + PdfExporter.EMBED_MARKER.length
        val end = raw.indexOf('\n', start).let { if (it < 0) raw.length else it }
        val b64 = raw.substring(start, end).trim()
        return runCatching {
            val decoded = Base64.decode(b64, Base64.DEFAULT)
            BillJsonCodec.decode(String(decoded, StandardCharsets.UTF_8))
        }.getOrNull()
    }

    /**
     * Lightweight pure-Kotlin PDF content-stream text extractor supporting FlateDecode streams.
     */
    private fun extractTypedText(pdfBytes: ByteArray): String {
        val content = String(pdfBytes, StandardCharsets.ISO_8859_1)
        val collected = StringBuilder()

        var searchPos = 0
        while (true) {
            val streamStart = content.indexOf("stream", searchPos)
            if (streamStart < 0) break
            // Verify keyword boundary (not part of another token like "endstream")
            if (streamStart > 0 && content[streamStart - 1].isLetter()) {
                searchPos = streamStart + 6
                continue
            }
            var dataStart = streamStart + 6
            if (dataStart < content.length && content[dataStart] == '\r') dataStart++
            if (dataStart < content.length && content[dataStart] == '\n') dataStart++

            val streamEnd = content.indexOf("endstream", dataStart)
            if (streamEnd < 0) break

            val headerWindowStart = (streamStart - 240).coerceAtLeast(0)
            val dictHeader = content.substring(headerWindowStart, streamStart)
            val isFlate = dictHeader.contains("/FlateDecode")

            val rawSlice = pdfBytes.copyOfRange(dataStart, streamEnd)
            val decodedStream = if (isFlate) {
                runCatching {
                    InflaterInputStream(ByteArrayInputStream(rawSlice)).use { inp ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        var len: Int
                        while (inp.read(buf).also { len = it } != -1) {
                            out.write(buf, 0, len)
                        }
                        String(out.toByteArray(), StandardCharsets.ISO_8859_1)
                    }
                }.getOrNull()
            } else {
                String(rawSlice, StandardCharsets.ISO_8859_1)
            }

            if (decodedStream != null && decodedStream.contains("BT") && decodedStream.contains("ET")) {
                parseTextOperators(decodedStream, collected)
            }
            searchPos = streamEnd + 9
        }

        return collected.toString().trim()
    }

    private fun parseTextOperators(stream: String, out: StringBuilder) {
        val btBlocks = Regex("""BT\b(.*?)ET\b""", RegexOption.DOT_MATCHES_ALL).findAll(stream)
        val tjSingle = Regex("""\((?:\\.|[^\\()])*\)\s*Tj""")
        val tjArray = Regex("""\[(.*?)]\s*TJ""", RegexOption.DOT_MATCHES_ALL)
        val parenText = Regex("""\((?:\\.|[^\\()])*\)""")

        for (block in btBlocks) {
            val body = block.groupValues[1]
            val lineTexts = mutableListOf<String>()

            // Parse line breaks and text operators in order
            val lines = body.lines()
            for (line in lines) {
                val sb = StringBuilder()
                tjArray.findAll(line).forEach { arrMatch ->
                    parenText.findAll(arrMatch.groupValues[1]).forEach { p ->
                        sb.append(unescapePdfString(p.value.drop(1).dropLast(1)))
                    }
                    sb.append(' ')
                }
                if (sb.isEmpty()) {
                    tjSingle.findAll(line).forEach { m ->
                        val inner = parenText.find(m.value)?.value ?: return@forEach
                        sb.append(unescapePdfString(inner.drop(1).dropLast(1))).append(' ')
                    }
                }
                val cleaned = sb.toString().trim()
                if (cleaned.isNotEmpty()) {
                    lineTexts.add(cleaned)
                }
            }
            if (lineTexts.isNotEmpty()) {
                out.append(lineTexts.joinToString("\n")).append('\n')
            }
        }
    }

    private fun unescapePdfString(s: String): String {
        return s
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
            .replace("\\r", "")
            .replace("\\t", " ")
    }
}
