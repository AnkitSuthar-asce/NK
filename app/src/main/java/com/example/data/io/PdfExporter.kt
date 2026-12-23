package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.util.Base64
import com.example.R
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.ComputedBill
import com.example.domain.ComputedRow
import com.example.domain.SizeCalculator
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * Generates an A4 invoice PDF matching NK Wood Work layout:
 * - Centered NK Wood Work logo + title
 * - Client Name, Date, Location
 * - Dark header row repeated on every page
 * - Merged bold centered room heading rows (never split or orphaned across pages)
 * - Grouped multi-size rows (S.No and Description shown once)
 * - Total row at the end
 * - Embedded lossless JSON comment for exact round-trip re-import
 */
object PdfExporter {

    const val EMBED_MARKER = "%NKWW_BILL_JSON:"

    // A4 points (72 dpi): 595 x 842
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_X = 36f
    private const val MARGIN_TOP = 38f
    private const val MARGIN_BOTTOM = 44f
    private const val TABLE_WIDTH = PAGE_WIDTH - (MARGIN_X * 2) // 523f

    // Column proportions summing to 1.0f
    private val COL_WEIGHTS = floatArrayOf(
        0.068f, // S.No
        0.312f, // Description
        0.155f, // Size
        0.075f, // Qty
        0.105f, // Area
        0.065f, // Unit
        0.100f, // Rate
        0.120f  // Amount
    )
    private val COL_HEADERS = arrayOf("S.No", "Description", "Size", "Qty", "Area", "Unit", "Rate", "Amount")

    fun exportToBytes(context: Context, bill: Bill): ByteArray {
        val computed = SizeCalculator.computeBill(bill)
        val doc = PdfDocument()
        val logoBitmap = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.nk_launcher_fg_1798019934950)
        }.getOrNull()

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
        var y = drawDocumentHeader(canvas, computed.bill, logoBitmap, paints)
        y = drawTableHeader(canvas, y, colX, paints)

        fun startNewPage() {
            drawFooter(canvas, pageNumber, paints)
            doc.finishPage(page)
            pageNumber += 1
            pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = doc.startPage(pageInfo)
            canvas = page.canvas
            y = drawTableHeader(canvas, MARGIN_TOP, colX, paints)
        }

        val rowIndexList = rows.indices.toList()
        var i = 0
        while (i < rowIndexList.size) {
            val cr = rows[i]
            val rowHeight = measureRowHeight(cr, colWidths, paints)

            // Keep heading row together with its following item row (no orphaned or split headings!)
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
        val totalRowHeight = 24f
        if (y + totalRowHeight > maxContentY) {
            startNewPage()
        }
        drawTotalRow(canvas, y, totalRowHeight, computed, colX, paints)

        // Draw page footer on last page
        drawFooter(canvas, pageNumber, paints)
        doc.finishPage(page)

        // Note: PdfDocument finalizes pages on finishPage; write to bytes
        val rawPdfOut = ByteArrayOutputStream()
        doc.writeTo(rawPdfOut)
        doc.close()
        logoBitmap?.recycle()

        // Embed lossless bill JSON in a valid PDF comment before %%EOF
        val json = BillJsonCodec.encode(bill)
        val b64 = Base64.encodeToString(json.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val commentBytes = "\n$EMBED_MARKER$b64\n".toByteArray(StandardCharsets.ISO_8859_1)

        val pdfBytes = rawPdfOut.toByteArray()
        return injectCommentBeforeEof(pdfBytes, commentBytes)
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
        val headingBg: Paint,
        val headingText: Paint,
        val cellText: Paint,
        val cellTextMono: Paint,
        val cellError: Paint,
        val totalBg: Paint,
        val totalText: Paint,
        val border: Paint,
        val footer: Paint
    )

    private fun buildPaints(): Paints {
        val boldSans = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val regularSans = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        val monoBold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

        return Paints(
            title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 20f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            headerLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 10.5f
                typeface = boldSans
            },
            headerValue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#2B211B")
                textSize = 10.5f
                typeface = regularSans
            },
            thBg = Paint().apply {
                color = Color.parseColor("#2C2622")
                style = Paint.Style.FILL
            },
            thText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.8f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            headingBg = Paint().apply {
                color = Color.parseColor("#F1EBE2")
                style = Paint.Style.FILL
            },
            headingText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 9.5f
                typeface = boldSans
                textAlign = Paint.Align.CENTER
            },
            cellText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 8.6f
                typeface = regularSans
            },
            cellTextMono = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 8.4f
                typeface = mono
            },
            cellError = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B3261E")
                textSize = 8.2f
                typeface = boldSans
            },
            totalBg = Paint().apply {
                color = Color.parseColor("#EBE2D5")
                style = Paint.Style.FILL
            },
            totalText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E1915")
                textSize = 9.5f
                typeface = monoBold
                textAlign = Paint.Align.RIGHT
            },
            border = Paint().apply {
                color = Color.parseColor("#4D423A")
                strokeWidth = 0.65f
                style = Paint.Style.STROKE
            },
            footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#7A6D62")
                textSize = 8f
                typeface = regularSans
                textAlign = Paint.Align.CENTER
            }
        )
    }

    private fun drawDocumentHeader(
        canvas: Canvas,
        bill: Bill,
        logo: Bitmap?,
        paints: Paints
    ): Float {
        var y = MARGIN_TOP
        val titleText = "NK WOOD WORK"
        val titleW = paints.title.measureText(titleText)
        val logoSize = 30f
        if (logo != null) {
            val totalW = logoSize + 10f + titleW
            val startX = (PAGE_WIDTH - totalW) / 2f
            canvas.drawBitmap(logo, null, RectF(startX, y, startX + logoSize, y + logoSize), null)
            paints.title.textAlign = Paint.Align.LEFT
            canvas.drawText(titleText, startX + logoSize + 10f, y + 22f, paints.title)
            paints.title.textAlign = Paint.Align.CENTER
        } else {
            canvas.drawText(titleText, PAGE_WIDTH / 2f, y + 22f, paints.title)
        }
        y += 44f

        val pairs = listOf(
            "Client Name:" to bill.clientName.ifBlank { "-" },
            "Date:" to bill.date.ifBlank { "-" },
            "Location:" to bill.location.ifBlank { "-" }
        )
        for ((label, value) in pairs) {
            canvas.drawText(label, MARGIN_X, y, paints.headerLabel)
            val lw = paints.headerLabel.measureText(label)
            canvas.drawText(value, MARGIN_X + lw + 6f, y, paints.headerValue)
            y += 14.5f
        }
        return y + 8f
    }

    private fun drawTableHeader(
        canvas: Canvas,
        y: Float,
        colX: FloatArray,
        paints: Paints
    ): Float {
        val h = 21f
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.thBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)
        val textY = y + h / 2f + 3f
        for (i in COL_HEADERS.indices) {
            val cx = (colX[i] + colX[i + 1]) / 2f
            canvas.drawText(COL_HEADERS[i], cx, textY, paints.thText)
        }
        return y + h
    }

    private fun measureRowHeight(cr: ComputedRow, colWidths: FloatArray, paints: Paints): Float {
        if (cr.row.isHeading) return 20f
        val lines = wrapText(cr.displayDescription, colWidths[1] - 8f, paints.cellText)
        val lineCount = maxOf(1, lines.size)
        return maxOf(18.5f, 8f + lineCount * 11f)
    }

    private fun drawHeadingRow(
        canvas: Canvas,
        y: Float,
        h: Float,
        heading: String,
        paints: Paints
    ): Float {
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.headingBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)
        canvas.drawText(
            heading.ifBlank { "Section" },
            MARGIN_X + TABLE_WIDTH / 2f,
            y + h / 2f + 3.2f,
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
        // Outer cell borders
        for (i in colWidths.indices) {
            canvas.drawRect(colX[i], y, colX[i + 1], y + h, paints.border)
        }

        val midY = y + h / 2f + 3f

        // S.No (shown once per item)
        cr.displaySNo?.let { sno ->
            paints.cellTextMono.textAlign = Paint.Align.CENTER
            canvas.drawText(sno.toString(), (colX[0] + colX[1]) / 2f, midY, paints.cellTextMono)
        }

        // Description (wrapped, shown once per item)
        if (cr.displayDescription.isNotBlank()) {
            val wrapped = wrapText(cr.displayDescription, colWidths[1] - 8f, paints.cellText)
            var ly = y + 12f
            if (wrapped.size == 1) ly = midY
            paints.cellText.textAlign = Paint.Align.LEFT
            for (line in wrapped) {
                canvas.drawText(line, colX[1] + 4f, ly, paints.cellText)
                ly += 11f
            }
        }

        // Size
        val sizeDisplay = cr.row.sizeText.ifBlank { "-" }
        paints.cellTextMono.textAlign = Paint.Align.CENTER
        val sizePaint = if (cr.isSizeInvalid) paints.cellError else paints.cellTextMono
        sizePaint.textAlign = Paint.Align.CENTER
        canvas.drawText(sizeDisplay, (colX[2] + colX[3]) / 2f, midY, sizePaint)

        // Qty
        paints.cellTextMono.textAlign = Paint.Align.CENTER
        canvas.drawText(
            SizeCalculator.formatDecimal(cr.row.qty, alwaysTwoDecimals = false),
            (colX[3] + colX[4]) / 2f,
            midY,
            paints.cellTextMono
        )

        // Area
        val areaStr = if (cr.isSizeInvalid) "ERR" else SizeCalculator.formatDecimal(cr.areaRounded, true)
        paints.cellTextMono.textAlign = Paint.Align.RIGHT
        canvas.drawText(areaStr, colX[5] - 4f, midY, if (cr.isSizeInvalid) paints.cellError else paints.cellTextMono)

        // Unit
        paints.cellText.textAlign = Paint.Align.CENTER
        canvas.drawText(cr.unit.label, (colX[5] + colX[6]) / 2f, midY, paints.cellText)

        // Rate
        val rateStr = cr.effectiveRate?.let { SizeCalculator.formatDecimal(it, true) } ?: "-"
        paints.cellTextMono.textAlign = Paint.Align.RIGHT
        canvas.drawText(rateStr, colX[7] - 4f, midY, paints.cellTextMono)

        // Amount
        val amtStr = SizeCalculator.formatDecimal(cr.amount, true)
        paints.cellTextMono.textAlign = Paint.Align.RIGHT
        canvas.drawText(amtStr, colX[8] - 4f, midY, paints.cellTextMono)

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
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.totalBg)
        canvas.drawRect(MARGIN_X, y, MARGIN_X + TABLE_WIDTH, y + h, paints.border)
        canvas.drawLine(colX[7], y, colX[7], y + h, paints.border)

        val midY = y + h / 2f + 3.5f
        paints.totalText.textAlign = Paint.Align.RIGHT
        canvas.drawText("TOTAL", colX[7] - 8f, midY, paints.totalText)
        canvas.drawText(
            SizeCalculator.formatDecimal(computed.totalAmount, true),
            colX[8] - 4f,
            midY,
            paints.totalText
        )
    }

    private fun drawFooter(canvas: Canvas, pageNumber: Int, paints: Paints) {
        canvas.drawText(
            "NK Wood Work  •  Page $pageNumber",
            PAGE_WIDTH / 2f,
            PAGE_HEIGHT - 18f,
            paints.footer
        )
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
