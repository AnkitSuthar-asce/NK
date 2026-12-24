package com.example.data.io

import android.content.Context
import android.net.Uri
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.BillRow
import com.example.domain.MeasureUnit
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/**
 * Pure-Kotlin Excel (.xlsx) and CSV importer.
 * 1) Checks hidden _NKWW_META sheet for 100% lossless restore of exported NK Wood Work files.
 * 2) Otherwise parses sheet1.xml (supporting sharedStrings, inlineStr, numeric values, formulas' cached values).
 * 3) Also supports simple CSV spreadsheets.
 */
object ExcelImporter {

    fun importFromUri(context: Context, uri: Uri): Bill {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open Excel file")
        val mime = context.contentResolver.getType(uri).orEmpty()
        return if (mime.contains("csv") || uri.toString().endsWith(".csv", ignoreCase = true)) {
            importCsv(String(bytes, StandardCharsets.UTF_8))
        } else {
            importFromXlsxBytes(bytes)
        }
    }

    fun importFromXlsxBytes(bytes: ByteArray): Bill {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    entries[entry.name] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()

        // 1. Check lossless _NKWW_META sheet first
        val metaSheetPath = findMetaSheetPath(entries)
        if (metaSheetPath != null && entries.containsKey(metaSheetPath)) {
            val metaRows = parseWorksheetRows(entries[metaSheetPath]!!, sharedStrings)
            val json = metaRows.sortedBy { it.first }.joinToString("") { it.second["A"].orEmpty() }
            BillJsonCodec.decode(json)?.let { return it }
        }

        // 2. General .xlsx table import
        val sheetBytes = entries["xl/worksheets/sheet1.xml"]
            ?: entries.entries.firstOrNull { it.key.startsWith("xl/worksheets/sheet") }?.value
            ?: error("No worksheet found inside Excel file")

        val rows = parseWorksheetRows(sheetBytes, sharedStrings).sortedBy { it.first }
        return convertTableRowsToBill(rows.map { it.second })
    }

    private fun findMetaSheetPath(entries: Map<String, ByteArray>): String? {
        val workbookBytes = entries["xl/workbook.xml"] ?: return null
        val relsBytes = entries["xl/_rels/workbook.xml.rels"] ?: return null
        var metaRid: String? = null

        val parser = createParser(workbookBytes)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                val name = parser.getAttributeValue(null, "name")
                if (name == ExcelExporter.META_SHEET_NAME) {
                    metaRid = parser.getAttributeValue(null, "r:id")
                        ?: parser.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                    break
                }
            }
            event = parser.next()
        }
        if (metaRid == null) return null

        val relParser = createParser(relsBytes)
        var relEvent = relParser.eventType
        while (relEvent != XmlPullParser.END_DOCUMENT) {
            if (relEvent == XmlPullParser.START_TAG && relParser.name == "Relationship") {
                val id = relParser.getAttributeValue(null, "Id")
                if (id == metaRid) {
                    val target = relParser.getAttributeValue(null, "Target")?.trimStart('/') ?: return null
                    return if (target.startsWith("xl/")) target else "xl/$target"
                }
            }
            relEvent = relParser.next()
        }
        return null
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val result = mutableListOf<String>()
        val parser = createParser(xmlBytes)
        var insideSi = false
        var insideT = false
        val current = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "si" -> {
                        insideSi = true
                        current.setLength(0)
                    }
                    "t" -> if (insideSi) insideT = true
                }
                XmlPullParser.TEXT -> if (insideSi && insideT) {
                    current.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "t" -> insideT = false
                    "si" -> {
                        insideSi = false
                        result.add(current.toString())
                    }
                }
            }
            event = parser.next()
        }
        return result
    }

    /** Returns list of (rowNumber, map of colLetters -> textValue). */
    private fun parseWorksheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<Pair<Int, Map<String, String>>> {
        val rows = mutableListOf<Pair<Int, Map<String, String>>>()
        val parser = createParser(xmlBytes)
        var currentRowNum = -1
        var currentRowMap = linkedMapOf<String, String>()
        var currentCol = ""
        var currentType = ""
        var insideV = false
        var insideT = false
        val cellText = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        currentRowNum = parser.getAttributeValue(null, "r")?.toIntOrNull() ?: (rows.size + 1)
                        currentRowMap = linkedMapOf()
                    }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r").orEmpty()
                        currentCol = ref.takeWhile { it.isLetter() }
                        currentType = parser.getAttributeValue(null, "t").orEmpty()
                        cellText.setLength(0)
                    }
                    "v" -> insideV = true
                    "t" -> insideT = true
                }
                XmlPullParser.TEXT -> if (insideV || insideT) {
                    cellText.append(parser.text)
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> insideV = false
                    "t" -> insideT = false
                    "c" -> {
                        val raw = cellText.toString()
                        val value = if (currentType == "s") {
                            val idx = raw.toIntOrNull()
                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                        } else {
                            raw
                        }
                        if (currentCol.isNotEmpty() && value.isNotEmpty()) {
                            currentRowMap[currentCol] = value.trim()
                        }
                    }
                    "row" -> if (currentRowMap.isNotEmpty()) {
                        rows.add(currentRowNum to currentRowMap)
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun convertTableRowsToBill(rows: List<Map<String, String>>): Bill {
        var clientName = ""
        var date = ""
        var location = ""
        var headerRowIdx = -1
        var colDesc = "B"
        var colSize = "C"
        var colQty = "D"
        var colUnit = "F"
        var colRate = "G"
        var hasCombinedAreaUnitCol = false

        for ((idx, map) in rows.withIndex()) {
            val vals = map.values.map { it.lowercase() }
            val joined = map.entries.joinToString(" ") { it.value }
            if (joined.contains("client name", ignoreCase = true)) {
                clientName = map.entries.firstOrNull { it.key != "A" && !it.value.contains("client", true) }?.value.orEmpty()
                continue
            }
            if (joined.startsWith("date", ignoreCase = true) && headerRowIdx < 0) {
                date = map.entries.firstOrNull { it.key != "A" && !it.value.contains("date", true) }?.value.orEmpty()
                continue
            }
            if (joined.contains("location", ignoreCase = true) && headerRowIdx < 0) {
                location = map.entries.firstOrNull { it.key != "A" && !it.value.contains("location", true) }?.value.orEmpty()
                continue
            }
            if (vals.any { it.contains("description") } && vals.any { it.contains("size") || it.contains("qty") }) {
                headerRowIdx = idx
                map.forEach { (col, text) ->
                    val l = text.lowercase()
                    when {
                        l.contains("description") -> colDesc = col
                        l.contains("size") -> colSize = col
                        l.contains("qty") -> colQty = col
                        l.contains("sft/rft") -> hasCombinedAreaUnitCol = true
                        l.contains("unit") -> colUnit = col
                        l.contains("rate") -> colRate = col
                    }
                }
                if (hasCombinedAreaUnitCol && map.values.none { it.equals("unit", ignoreCase = true) }) {
                    colUnit = ""
                    if (colRate == "G" && map["F"]?.contains("rate", ignoreCase = true) == true) colRate = "F"
                }
                break
            }
        }

        val startIdx = if (headerRowIdx >= 0) headerRowIdx + 1 else 0
        val billRows = mutableListOf<BillRow>()
        for (idx in startIdx until rows.size) {
            val map = rows[idx]
            val values = map.values.filter { it.isNotBlank() }
            if (values.isEmpty()) continue
            if (values.any { it.equals("TOTAL", ignoreCase = true) }) break

            val colA = map["A"].orEmpty()
            val desc = map[colDesc].orEmpty()
            val size = map[colSize].orEmpty()
            val qtyStr = map[colQty].orEmpty()
            val unitStr = map[colUnit].orEmpty()
            val rateStr = map[colRate].orEmpty()

            // Single filled cell in column A without description/size -> room heading
            if (values.size == 1 && colA.isNotBlank() && size.isBlank() && qtyStr.isBlank()) {
                billRows.add(BillRow(isHeading = true, description = colA))
            } else {
                val isSub = colA.isBlank() && desc.isBlank() && size.isNotBlank()
                billRows.add(
                    BillRow(
                        isHeading = false,
                        isSubSize = isSub,
                        description = desc,
                        sizeText = size,
                        qty = qtyStr.toBigDecimalOrNull() ?: BigDecimal.ONE,
                        unitOverride = if (unitStr.isNotBlank()) MeasureUnit.fromString(unitStr) else null,
                        rate = rateStr.toBigDecimalOrNull()
                    )
                )
            }
        }

        return Bill(
            clientName = clientName,
            date = date,
            location = location,
            rows = billRows
        )
    }

    private fun importCsv(csvText: String): Bill {
        val tableRows = mutableListOf<Map<String, String>>()
        for (line in csvText.lines()) {
            if (line.isBlank()) continue
            val cols = parseCsvLine(line)
            val map = linkedMapOf<String, String>()
            cols.forEachIndexed { idx, value ->
                if (value.isNotBlank() && idx < 26) {
                    map[('A' + idx).toString()] = value.trim()
                }
            }
            if (map.isNotEmpty()) tableRows.add(map)
        }
        return convertTableRowsToBill(tableRows)
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> {
                    result.add(cur.toString())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
        }
        result.add(cur.toString())
        return result
    }

    private fun createParser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(ByteArrayInputStream(bytes), "UTF-8")
        return parser
    }
}
