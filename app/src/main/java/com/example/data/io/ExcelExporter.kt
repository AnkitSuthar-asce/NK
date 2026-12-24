package com.example.data.io

import android.content.Context
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.MeasureUnit
import com.example.domain.SizeCalculator
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin OpenXML (.xlsx) Excel exporter matching the clean NK Wood Work reference bill:
 * - Centered bold "NK WOOD WORK" title + Client Name, Date, Location
 * - 7-column dark charcoal table header (#333333):
 *   S.No | Description | Size | Qty | Sft/Rft | Rate | Amount
 * - Merged bold centered room heading rows on pure white background
 * - Multi-size items display S.No & Description once
 * - Sizes normalized to feet'inch" x feet'inch" for 2D measurements
 * - Numeric Sft/Rft cells with custom Excel unit formats ("0.0# Sft" / "0.0# Rft" / "0.0# Nos")
 *   so values look like "8.0 Sft" / "44.44 Sft" / "8.0 Nos" while staying REAL numbers for formulas
 * - LIVE Excel formulas for Amount (=IF(ISNUMBER(F{r}),ROUND(E{r}*F{r},2),0)) and TOTAL (=SUM(G{s}:G{e}))
 * - Hidden _NKWW_META sheet for 100% lossless round-trip re-import
 */
object ExcelExporter {

    const val META_SHEET_NAME = "_NKWW_META"

    fun exportToBytes(context: Context, bill: Bill): ByteArray = exportToBytes(bill)

    fun exportToBytes(bill: Bill): ByteArray {
        val computed = SizeCalculator.computeBill(bill)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putText("[Content_Types].xml", contentTypesXml())
            zip.putText("_rels/.rels", rootRelsXml())
            zip.putText("xl/workbook.xml", workbookXml())
            zip.putText("xl/_rels/workbook.xml.rels", workbookRelsXml())
            zip.putText("xl/styles.xml", stylesXml())
            zip.putText("xl/worksheets/sheet1.xml", sheet1Xml(computed))
            zip.putText("xl/worksheets/sheet2.xml", metaSheetXml(BillJsonCodec.encode(bill)))
        }
        return baos.toByteArray()
    }

    private fun ZipOutputStream.putText(path: String, xml: String) {
        putNextEntry(ZipEntry(path))
        write(xml.toByteArray(StandardCharsets.UTF_8))
        closeEntry()
    }

    private fun esc(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun contentTypesXml(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        append("</Types>")
    }

    private fun rootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun workbookXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<sheets>""" +
            """<sheet name="NK Wood Work Bill" sheetId="1" r:id="rId1"/>""" +
            """<sheet name="$META_SHEET_NAME" sheetId="2" state="hidden" r:id="rId2"/>""" +
            """</sheets>""" +
            """</workbook>"""

    private fun workbookRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
            """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>""" +
            """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
            """</Relationships>"""

    /**
     * Cell style indices (cellXfs):
     * 0  = default
     * 1  = Title (Bold 18pt centered, black)
     * 2  = Header label (Bold 10pt left, black)
     * 3  = Header value (10pt left, black)
     * 4  = Table header (White bold on #333333, centered, black border)
     * 5  = Room heading (Bold centered on white, black border)
     * 6  = Data text left (black border)
     * 7  = Data text center (black border)
     * 8  = Data number 0.00 center (Rate / Amount, black border)
     * 9  = Qty number 0.0# center (black border)
     * 10 = Area Sft number 0.0#" Sft" center (black border)
     * 11 = Area Rft number 0.0#" Rft" center (black border)
     * 12 = Area Nos number 0.0#" Nos" center (black border)
     * 13 = Total label outer row (Bold centered on white, top/bottom/left border)
     * 14 = Total value 0.00 (Bold centered on white, top/bottom/right border)
     * 15 = Total blank lead cell (white, top/bottom/left border)
     */
    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="5">
    <numFmt numFmtId="164" formatCode="0.00"/>
    <numFmt numFmtId="165" formatCode="0.0#"/>
    <numFmt numFmtId="166" formatCode="0.0#&quot; Sft&quot;"/>
    <numFmt numFmtId="167" formatCode="0.0#&quot; Rft&quot;"/>
    <numFmt numFmtId="168" formatCode="0.0#&quot; Nos&quot;"/>
  </numFmts>
  <fonts count="5">
    <font><sz val="10"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="18"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FF000000"/><name val="Arial"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF333333"/></patternFill></fill>
  </fills>
  <borders count="5">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF000000"/></left>
      <right style="thin"><color rgb="FF000000"/></right>
      <top style="thin"><color rgb="FF000000"/></top>
      <bottom style="thin"><color rgb="FF000000"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left style="thin"><color rgb="FF000000"/></left>
      <right/>
      <top style="thin"><color rgb="FF000000"/></top>
      <bottom style="thin"><color rgb="FF000000"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left/>
      <right/>
      <top style="thin"><color rgb="FF000000"/></top>
      <bottom style="thin"><color rgb="FF000000"/></bottom>
      <diagonal/>
    </border>
    <border>
      <left/>
      <right style="thin"><color rgb="FF000000"/></right>
      <top style="thin"><color rgb="FF000000"/></top>
      <bottom style="thin"><color rgb="FF000000"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="16">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="3" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="166" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="167" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="168" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="164" fontId="4" fillId="0" borderId="4" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="2" xfId="0" applyBorder="1"/>
  </cellXfs>
</styleSheet>"""

    private fun sheet1Xml(computed: com.example.domain.ComputedBill): String {
        val merges = mutableListOf<String>()
        val xml = StringBuilder()
        xml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        xml.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        xml.append("""<cols>""")
        xml.append("""<col min="1" max="1" width="7.5" customWidth="1"/>""")
        xml.append("""<col min="2" max="2" width="32" customWidth="1"/>""")
        xml.append("""<col min="3" max="3" width="16" customWidth="1"/>""")
        xml.append("""<col min="4" max="4" width="8.5" customWidth="1"/>""")
        xml.append("""<col min="5" max="5" width="14" customWidth="1"/>""")
        xml.append("""<col min="6" max="6" width="12" customWidth="1"/>""")
        xml.append("""<col min="7" max="7" width="14.5" customWidth="1"/>""")
        xml.append("""</cols>""")
        xml.append("""<sheetData>""")

        // Row 1: Title "NK WOOD WORK"
        xml.append("""<row r="1" ht="34" customHeight="1">""")
        xml.append(strCell("A1", "NK WOOD WORK", 1))
        for (c in 'B'..'G') xml.append(emptyCell("${c}1", 1))
        xml.append("""</row>""")
        merges.add("A1:G1")

        // Rows 2-4: Client Name, Date, Location
        xml.append("""<row r="2" ht="17" customHeight="1">""")
        xml.append(strCell("A2", "Client Name:", 2))
        xml.append(emptyCell("B2", 2))
        xml.append(strCell("C2", computed.bill.clientName, 3))
        xml.append("""</row>""")
        merges.add("A2:B2")
        merges.add("C2:G2")

        xml.append("""<row r="3" ht="17" customHeight="1">""")
        xml.append(strCell("A3", "Date:", 2))
        xml.append(emptyCell("B3", 2))
        xml.append(strCell("C3", computed.bill.date, 3))
        xml.append("""</row>""")
        merges.add("A3:B3")
        merges.add("C3:G3")

        xml.append("""<row r="4" ht="17" customHeight="1">""")
        xml.append(strCell("A4", "Location:", 2))
        xml.append(emptyCell("B4", 2))
        xml.append(strCell("C4", computed.bill.location, 3))
        xml.append("""</row>""")
        merges.add("A4:B4")
        merges.add("C4:G4")

        // Row 5: spacer
        xml.append("""<row r="5" ht="7" customHeight="1"/>""")

        // Row 6: Table Header (7 columns matching PDF)
        val headers = listOf("S.No", "Description", "Size", "Qty", "Sft/Rft", "Rate", "Amount")
        xml.append("""<row r="6" ht="21" customHeight="1">""")
        headers.forEachIndexed { idx, h ->
            val col = ('A' + idx)
            xml.append(strCell("${col}6", h, 4))
        }
        xml.append("""</row>""")

        val firstDataRow = 7
        var r = firstDataRow

        for (cr in computed.rows) {
            if (cr.row.isHeading) {
                xml.append("""<row r="$r" ht="19" customHeight="1">""")
                xml.append(strCell("A$r", cr.row.description, 5))
                for (c in 'B'..'G') xml.append(emptyCell("$c$r", 5))
                xml.append("""</row>""")
                merges.add("A$r:G$r")
            } else {
                xml.append("""<row r="$r" ht="19" customHeight="1">""")
                if (cr.displaySNo != null) {
                    xml.append(numCell("A$r", cr.displaySNo.toString(), 7))
                } else {
                    xml.append(emptyCell("A$r", 7))
                }
                xml.append(strCell("B$r", cr.displayDescription, 6))
                xml.append(strCell("C$r", PdfExporter.formatSizeForPdf(cr), 6))
                xml.append(numCell("D$r", cr.row.qty.toPlainString(), 9))

                val areaStyle = when (cr.unit) {
                    MeasureUnit.SFT -> 10
                    MeasureUnit.RFT -> 11
                    MeasureUnit.NOS -> 12
                }
                xml.append(numCell("E$r", SizeCalculator.roundHalfEven2(cr.areaRounded).toPlainString(), areaStyle))

                if (cr.effectiveRate != null) {
                    xml.append(numCell("F$r", cr.effectiveRate.toPlainString(), 8))
                } else {
                    xml.append(emptyCell("F$r", 8))
                }

                // Live Excel formula: Amount = ROUND(E{r}*F{r}, 2) with cached calculated value
                val cachedAmt = SizeCalculator.roundHalfEven2(cr.amount).toPlainString()
                xml.append(formulaCell("G$r", "IF(ISNUMBER(F$r),ROUND(E$r*F$r,2),0)", cachedAmt, 8))
                xml.append("""</row>""")
            }
            r += 1
        }

        val lastDataRow = (r - 1).coerceAtLeast(firstDataRow)
        val totalFormula = if (computed.rows.isEmpty()) "0" else "SUM(G$firstDataRow:G$lastDataRow)"

        // Clean white TOTAL row matching PDF (outer border, bold TOTAL in col F, bold SUM in col G)
        xml.append("""<row r="$r" ht="21" customHeight="1">""")
        xml.append(emptyCell("A$r", 15))
        for (c in 'B'..'E') xml.append(emptyCell("$c$r", 13))
        xml.append(strCell("F$r", "TOTAL", 13))
        xml.append(formulaCell("G$r", totalFormula, computed.totalAmount.toPlainString(), 14))
        xml.append("""</row>""")

        xml.append("""</sheetData>""")

        if (merges.isNotEmpty()) {
            xml.append("""<mergeCells count="${merges.size}">""")
            for (m in merges) xml.append("""<mergeCell ref="$m"/>""")
            xml.append("""</mergeCells>""")
        }

        xml.append("""</worksheet>""")
        return xml.toString()
    }

    /**
     * Hidden metadata sheet storing lossless JSON split into <=25000 char chunks (Excel cell limit is 32767).
     */
    private fun metaSheetXml(json: String): String {
        val chunks = json.chunked(25000)
        return buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            chunks.forEachIndexed { idx, chunk ->
                val r = idx + 1
                append("""<row r="$r">${strCell("A$r", chunk, 0)}</row>""")
            }
            append("""</sheetData></worksheet>""")
        }
    }

    private fun strCell(ref: String, value: String, style: Int): String =
        """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${esc(value)}</t></is></c>"""

    private fun emptyCell(ref: String, style: Int): String =
        """<c r="$ref" s="$style"/>"""

    private fun numCell(ref: String, value: String, style: Int): String =
        """<c r="$ref" s="$style"><v>$value</v></c>"""

    private fun formulaCell(ref: String, formula: String, cachedValue: String, style: Int): String =
        """<c r="$ref" s="$style"><f>$formula</f><v>$cachedValue</v></c>"""
}
