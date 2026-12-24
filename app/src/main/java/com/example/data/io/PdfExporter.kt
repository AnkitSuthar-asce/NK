package com.example.data.io

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Base64
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.ComputedBill
import com.example.domain.ComputedRow
import com.example.domain.MeasureUnit
import com.example.domain.SizeCalculator
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Generates an A4 invoice PDF matching the clean NK Wood Work reference layout:
 * - Centered bold "NK WOOD WORK" title
 * - Left-aligned Client Name, Date, Location (bold label, regular value)
 * - 7-column dark charcoal table header (#333333) repeated on every page:
 *   S.No | Description | Size | Qty | Sft/Rft | Rate | Amount
 * - Merged bold centered room headings on pure white background (never split/orphaned)
 * - Sizes normalized to feet'inch" x feet'inch" when valid 2D measurements
 * - Crisp thin black gridlines (#000000), white TOTAL row with bold TOTAL + amount
 * - Embedded lossless JSON comment for exact round-trip re-import
 */
object PdfExporter {

    const val EMBED_MARKER = "%NKWW_BILL_JSON:"

    // A4 points (72 dpi): 595 x 842
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 48f
    private const val MARGIN_TOP = 42f
    private const val MARGIN_BOTTOM = 42f
    private const val TABLE_WIDTH = PAGE_WIDTH - (MARGIN_X * 2) // 499f

    // 7 column proportions summing to 1.000f
    private val COL_WEIGHTS = floatArrayOf(
        0.066f, // S.No
        0.314f, // Description
        0.155f, // Size
        0.075f, // Qty
        0.130f, // Sft/Rft
        0.115f, // Rate
        0.145f  // Amount
    )
    private val COL_HEADERS = arrayOf("S.No", "Description", "Size", "Qty", "Sft/Rft", "Rate", "Amount")

    fun exportToBytes(context: Context, bill: Bill): ByteArray = exportToBytes(bill)

    fun exportToBytes(bill: Bill): ByteArray {
        val computed = SizeCalculator.computeBill(bill)
        val doc = PdfDocument()

        val colWidths = FloatArray(COL_WEIGHTS.size) { TABLE_WIDTH * COL_WEIGHTS[it] }
        val colX = FloatArray(COL_WEIGHTS.size + 1)
        colX[0] = MARGIN_X
        for (i in colWidths.indices) colX[i + 1] = colX[i] + colWidths[i]

        val paints = buildPaints()
        val maxContentY = PAGE_HEIGHT - MARGIN_BOTTOM

        val rows = computed.rows
        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
        var page = doc.startPage(pageInfo)
        var canvas = page.canvas
        var y = drawDocumentHeader(canvas, computed.bill, paints)
        y = drawTableHeader(canvas, y, colX, paints)

        fun startNewPage() {
            doc.finishPage(page)
            pageNumber += 1
            pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas
            y = drawTableHeader(canvas, MARGIN_TOP, colX, paints)
        }

        var i = 0
        while (i < rows.size) {
            val cr = rows[i]
            val rowHeight = measureRowHeight(cr, colWidths, paints)

            // Keep room heading together with its first item row (no orphaned or split headings)
            val neededHeight = if (cr.row.isHeading && i + 1 < rows.size && !rows[i + 1].row.isHeading) {
                rowHeight + measureRowHeight(rows[i + 1], colWidths, paints)
            } else {
                rowHeight
            }

            if (y + neededHeight > maxContentY && y > MARGIN_TOP + 60f) {
                startNewPage()
            }

            y = if (cr.row.isHeading) {
                drawHeadingRow(canvas, y, rowHeight, cr.row.description, paints)
            } else {
                drawItemRow(canvas, y, rowHeight, cr, colX, colWidths, paints)
            }
            i += 1
        }

        // Draw TOTAL row (move to next page if needed)
        val totalRowHeight = 20f
        if (y + totalRowHeight > maxContentY) {
            startNewPage()
        }
        drawTotalRow(canvas, y, totalRowHeight, computed, colX, paints)

        doc.finishPage(page)

        val rawPdfOut = ByteArrayOutputStream()
        doc.writeTo(rawPdfOut)
        doc.close()

        // Embed lossless bill JSON in a valid PDF comment before %%EOF
        val json = BillJsonCodec.encode(bill)
        val b64 = Base64.encodeToString(json.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val commentBytes = "\n$EMBED_MARKER$b64\n".toByteArray(StandardCharsets.ISO_8859_1)

        return injectCommentBeforeEof(rawPdfOut.toByteArray(), commentBytes)
    }

    private fun injectCommentBeforeEof(pdfBytes: ByteArray, commentBytes: ByteArray): ByteArray {
        val eofMarker = "%%EOF".toByteArray(StandardCharsets.ISO_8859_1)
        val eofIndex = lastIndexOf(pdfBytes, eofMarker)
        val out = ByteArrayOutputStream(pdfBytes.size + commentBytes.size)
        if (eofIndex >= 0) {
            out.write(pdfBytes, 0, eofIndex)
            out.write(commentBytes)
            out.write(pdfBytes, eofIndex, pdfBytes.size - eofIndex)
        } else {
            out.write(pdfBytes)
            out.write(commentBytes)
        }
        return out.toByteArray()
    }

    private fun lastIndexOf(haystack: ByteArray, needle: ByteArray): Int {
        outer@ for (i in haystack.size - needle.size downTo 0) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private class Paints(
        val title: Paint,
        val headerLabel: Paint,
        val headerValue: Paint,
        val thBg: Paint,
        val thText: Paint,
        val whiteBg: Paint,
        val headingText: Paint,
        val cellText: Paint,
        val cellError: Paint,
        val totalText: Paint,
        val border: Paint
    )

    private fun buildPaints(): Paints {
        val boldSans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val regularSans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        return Paints(
            title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 20f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            headerLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 10f
                typeface = boldSans
            },
            headerValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 10f
                typeface = regularSans
            },
            thBg = Paint().apply {
                color = Color.parseColor("#333333")
                style = Paint.Style.FILL
            },
            thText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.6f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            whiteBg = Paint().apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            },
            headingText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 8.8f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            cellText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 8.5f
                typeface = regularSans
            },
            cellError = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B3261E")
                textSize = 8.3f
                typeface = boldSans
            },
            totalText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = 9.0f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            border = Paint().apply {
                color = Color.BLACK
                strokeWidth = 0.6f
                style = Paint.Style.STROKE
            }
        )
    }

    private fun drawDocumentHeader(
        canvas: Canvas,
        bill: Bill,
        paints: Paints
    ): Float {
        var y = MARGIN_TOP + 18f
        canvas.drawText("NK WOOD WORK", PAGE_WIDTH / 2f, y, paints.title)
        y += 28f

        val pairs = listOf(
            "Client Name:" to bill.clientName.ifBlank { "-" },
            "Date:" to bill.date.ifBlank { "-" },
            "Location:" to bill.location.ifBlank { "-" }
        )
        for ((label, value) in pairs) {
            canvas.drawText(label, MARGIN_X, y, paints.headerLabel)
            val lw = paints.headerLabel.measureText(label)
            canvas.drawText(value, MARGIN_X + lw + 4f, y, paints.headerValue)
            y += 12.5f
        }
        return y + 1f
    }

    private fun drawTableHeader(
        canvas: Canvas,
        y: Float,
        colX: FloatArray,
        paints: Paints
    ): Float {
        val h = 20f
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.thBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)
        val textY = y + h / 2f + 2.9f
        for (i in COL_HEADERS.indices) {
            val cx = (colX[i] + colX[i + 1]) / 2f
            canvas.drawText(COL_HEADERS[i], cx, textY, paints.thText)
        }
        return y + h
    }

    private fun measureRowHeight(cr: ComputedRow, colWidths: FloatArray, paints: Paints): Float {
        if (cr.row.isHeading) return 18.6f
        val lines = wrapText(cr.displayDescription, colWidths[1] - 10f, paints.cellText)
        val lineCount = maxOf(1, lines.size)
        return maxOf(18.6f, 7.6f + lineCount * 11f)
    }

    private fun drawHeadingRow(
        canvas: Canvas,
        y: Float,
        h: Float,
        heading: String,
        paints: Paints
    ): Float {
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.whiteBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)
        canvas.drawText(
            heading.ifBlank { "Section" },
            MARGIN_X + TABLE_WIDTH / 2f,
            y + h / 2f + 3f,
            paints.headingText
        )
        return y + h
    }

    private fun drawItemRow(
        canvas: Canvas,
        y: Float,
        h: Float,
        cr: ComputedRow,
        colX: FloatArray,
        colWidths: FloatArray,
        paints: Paints
    ): Float {
        // Pure white cell fill + crisp black gridlines
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.whiteBg)
        for (i in colWidths.indices) {
            canvas.drawRect(colX[i], y, colX[i + 1], y + h, paints.border)
        }

        val midY = y + h / 2f + 2.9f

        // 0: S.No (centered, shown once per item)
        cr.displaySNo?.let { sno ->
            paints.cellText.textAlign = Paint.Align.CENTER
            canvas.drawText(sno.toString(), (colX[0] + colX[1]) / 2f, midY, paints.cellText)
        }

        // 1: Description (left-aligned, wrapped, shown once per item)
        if (cr.displayDescription.isNotBlank()) {
            val wrapped = wrapText(cr.displayDescription, colWidths[1] - 10f, paints.cellText)
            var ly = if (wrapped.size == 1) midY else y + 11.5f
            paints.cellText.textAlign = Paint.Align.LEFT
            for (line in wrapped) {
                canvas.drawText(line, colX[1] + 5f, ly, paints.cellText)
                ly += 11f
            }
        }

        // 2: Size (left-aligned, converted to ft'in" x ft'in" for 2D sizes; "1" for count-only Nos)
        val sizeDisplay = formatSizeForPdf(cr)
        val sizePaint = if (cr.isSizeInvalid) paints.cellError else paints.cellText
        sizePaint.textAlign = Paint.Align.LEFT
        canvas.drawText(sizeDisplay, colX[2] + 5f, midY, sizePaint)

        // 3: Qty (centered, e.g. 1.0, 2.0, 8.0)
        paints.cellText.textAlign = Paint.Align.CENTER
        canvas.drawText(
            SizeCalculator.formatPdfDecimal(cr.row.qty),
            (colX[3] + colX[4]) / 2f,
            midY,
            paints.cellText
        )

        // 4: Sft/Rft (centered combined area + unit, e.g. "8.0 Sft", "2.25 Sft", "8.0 Nos")
        val areaStr = if (cr.isSizeInvalid) "ERR" else "${SizeCalculator.formatPdfDecimal(cr.areaRounded)} ${cr.unit.label}"
        val areaPaint = if (cr.isSizeInvalid) paints.cellError else paints.cellText
        areaPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(areaStr, (colX[4] + colX[5]) / 2f, midY, areaPaint)

        // 5: Rate (centered, 2 decimals)
        val rateStr = cr.effectiveRate?.let { SizeCalculator.formatDecimal(it, true) } ?: "-"
        paints.cellText.textAlign = Paint.Align.CENTER
        canvas.drawText(rateStr, (colX[5] + colX[6]) / 2f, midY, paints.cellText)

        // 6: Amount (centered, 2 decimals)
        val amtStr = SizeCalculator.formatDecimal(cr.amount, true)
        paints.cellText.textAlign = Paint.Align.CENTER
        canvas.drawText(amtStr, (colX[6] + colX[7]) / 2f, midY, paints.cellText)

        return y + h
    }

    private fun drawTotalRow(
        canvas: Canvas,
        y: Float,
        h: Float,
        computed: ComputedBill,
        colX: FloatArray,
        paints: Paints
    ) {
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.whiteBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)

        val midY = y + h / 2f + 3f
        paints.totalText.textAlign = Paint.Align.CENTER
        canvas.drawText("TOTAL", (colX[5] + colX[6]) / 2f, midY, paints.totalText)
        canvas.drawText(
            SizeCalculator.formatDecimal(computed.totalAmount, true),
            (colX[6] + colX[7]) / 2f,
            midY,
            paints.totalText
        )
    }

    internal fun formatSizeForPdf(cr: ComputedRow): String {
        if (cr.row.sizeText.isBlank()) {
            return if (cr.unit == MeasureUnit.NOS) "1" else "-"
        }
        val parsed = SizeCalculator.parseAndCalculate(cr.row.sizeText, cr.row.qty, cr.row.unitOverride)
        return parsed.normalizedFeetInches ?: cr.row.sizeText
    }

    private fun wrapText(text: String, maxWidth: Float, paint: Paint): List<String> {
        if (text.isBlank()) return emptyList()
        if (paint.measureText(text) <= maxWidth) return listOf(text)
        val words = text.split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = word
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}
