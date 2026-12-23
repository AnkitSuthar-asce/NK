package com.example.data.io

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.R
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.SizeCalculator
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Pure-Kotlin OpenXML (.xlsx) Excel exporter with zero bloat and zero paid APIs.
 * - Embeds NK Wood Work logo image in header (xl/media/logo.png + drawing1.xml)
 * - Merged bold centered title & room heading rows
 * - Multi-size items display S.No & Description once
 * - LIVE Excel formulas for Amount (=ROUND(E{r}*G{r},2)) and TOTAL (=SUM(H{s}:H{e}))
 * - Hidden _NKWW_META sheet for 100% lossless round-trip re-import
 */
object ExcelExporter {

    const val META_SHEET_NAME = "_NKWW_META"

    fun exportToBytes(context: Context, bill: Bill): ByteArray {
        val computed = SizeCalculator.computeBill(bill)
        val logoPngBytes = loadLogoPng(context)

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putText("[Content_Types].xml", contentTypesXml(hasLogo = logoPngBytes != null))
            zip.putText("_rels/.rels", rootRelsXml())
            zip.putText("xl/workbook.xml", workbookXml())
            zip.putText("xl/_rels/workbook.xml.rels", workbookRelsXml())
            zip.putText("xl/styles.xml", stylesXml())
            zip.putText("xl/worksheets/sheet1.xml", sheet1Xml(computed, hasLogo = logoPngBytes != null))
            zip.putText("xl/worksheets/sheet2.xml", metaSheetXml(BillJsonCodec.encode(bill)))

            if (logoPngBytes != null) {
                zip.putText("xl/worksheets/_rels/sheet1.xml.rels", sheet1RelsXml())
                zip.putText("xl/drawings/drawing1.xml", drawingXml())
                zip.putText("xl/drawings/_rels/drawing1.xml.rels", drawingRelsXml())
                zip.putNextEntry(ZipEntry("xl/media/logo.png"))
                zip.write(logoPngBytes)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun loadLogoPng(context: Context): ByteArray? {
        return runCatching {
            val bmp = BitmapFactory.decodeResource(context.resources, R.drawable.nk_launcher_fg_1798019934950)
                ?: return null
            val scaled = Bitmap.createScaledBitmap(bmp, 140, 140, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
            if (scaled != bmp) scaled.recycle()
            bmp.recycle()
            out.toByteArray()
        }.getOrNull()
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

    private fun contentTypesXml(hasLogo: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (hasLogo) {
            append("""<Default Extension="png" ContentType="image/png"/>""")
        }
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        if (hasLogo) {
            append("""<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
        }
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

    private fun sheet1RelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>""" +
            """</Relationships>"""

    private fun drawingRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/logo.png"/>""" +
            """</Relationships>"""

    private fun drawingXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
            """<xdr:oneCellAnchor>""" +
            """<xdr:from><xdr:col>0</xdr:col><xdr:colOff>60000</xdr:colOff><xdr:row>0</xdr:row><xdr:rowOff>40000</xdr:rowOff></xdr:from>""" +
            """<xdr:ext cx="460000" cy="460000"/>""" +
            """<xdr:pic>""" +
            """<xdr:nvPicPr><xdr:cNvPr id="2" name="NKLogo"/><xdr:cNvPicPr/></xdr:nvPicPr>""" +
            """<xdr:blipFill><a:blip r:embed="rId1"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>""" +
            """<xdr:spPr><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr>""" +
            """</xdr:pic>""" +
            """<xdr:clientData/>""" +
            """</xdr:oneCellAnchor>""" +
            """</xdr:wsDr>"""

    /**
     * Cell style indices (cellXfs):
     * 0 = default
     * 1 = Title (Bold 16pt centered)
     * 2 = Header label (Bold 10pt left)
     * 3 = Header value (10pt left)
     * 4 = Table header (White bold on #2C2622, centered, bordered)
     * 5 = Room heading (Bold centered on #F1EBE2, bordered)
     * 6 = Data text left (bordered)
     * 7 = Data text center (bordered)
     * 8 = Data number 0.00 right (bordered)
     * 9 = Total label (Bold right on #EBE2D5, bordered)
     * 10 = Total value 0.00 (Bold right on #EBE2D5, bordered)
     */
    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <numFmts count="1">
    <numFmt numFmtId="164" formatCode="0.00"/>
  </numFmts>
  <fonts count="5">
    <font><sz val="10"/><name val="Calibri"/></font>
    <font><b/><sz val="16"/><color rgb="FF1E1915"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FF1E1915"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FF1E1915"/><name val="Calibri"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF2C2622"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF1EBE2"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFEBE2D5"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF4D423A"/></left>
      <right style="thin"><color rgb="FF4D423A"/></right>
      <top style="thin"><color rgb="FF4D423A"/></top>
      <bottom style="thin"><color rgb="FF4D423A"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="11">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>
    <xf numFmtId="0" fontId="3" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
    <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
    <xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun sheet1Xml(computed: com.example.domain.ComputedBill, hasLogo: Boolean): String {
        val merges = mutableListOf<String>()
        val xml = StringBuilder()
        xml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        xml.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        xml.append("""<cols>""")
        xml.append("""<col min="1" max="1" width="8" customWidth="1"/>""")
        xml.append("""<col min="2" max="2" width="32" customWidth="1"/>""")
        xml.append("""<col min="3" max="3" width="16" customWidth="1"/>""")
        xml.append("""<col min="4" max="4" width="9" customWidth="1"/>""")
        xml.append("""<col min="5" max="5" width="12" customWidth="1"/>""")
        xml.append("""<col min="6" max="6" width="8" customWidth="1"/>""")
        xml.append("""<col min="7" max="7" width="12" customWidth="1"/>""")
        xml.append("""<col min="8" max="8" width="15" customWidth="1"/>""")
        xml.append("""</cols>""")
        xml.append("""<sheetData>""")

        // Row 1: Title
        xml.append("""<row r="1" ht="38" customHeight="1">""")
        xml.append(strCell("A1", "NK WOOD WORK", 1))
        for (c in 'B'..'H') xml.append(emptyCell("${c}1", 1))
        xml.append("""</row>""")
        merges.add("A1:H1")

        // Rows 2-4: Header details
        xml.append("""<row r="2" ht="18" customHeight="1">""")
        xml.append(strCell("A2", "Client Name:", 2))
        xml.append(emptyCell("B2", 2))
        xml.append(strCell("C2", computed.bill.clientName, 3))
        xml.append("""</row>""")
        merges.add("A2:B2")
        merges.add("C2:H2")

        xml.append("""<row r="3" ht="18" customHeight="1">""")
        xml.append(strCell("A3", "Date:", 2))
        xml.append(emptyCell("B3", 2))
        xml.append(strCell("C3", computed.bill.date, 3))
        xml.append("""</row>""")
        merges.add("A3:B3")
        merges.add("C3:H3")

        xml.append("""<row r="4" ht="18" customHeight="1">""")
        xml.append(strCell("A4", "Location:", 2))
        xml.append(emptyCell("B4", 2))
        xml.append(strCell("C4", computed.bill.location, 3))
        xml.append("""</row>""")
        merges.add("A4:B4")
        merges.add("C4:H4")

        // Row 5: spacer
        xml.append("""<row r="5" ht="8" customHeight="1"/>""")

        // Row 6: Table Header
        val headers = listOf("S.No", "Description", "Size", "Qty", "Area", "Unit", "Rate", "Amount")
        xml.append("""<row r="6" ht="22" customHeight="1">""")
        headers.forEachIndexed { idx, h ->
            val col = ('A' + idx)
            xml.append(strCell("${col}6", h, 4))
        }
        xml.append("""</row>""")

        val firstDataRow = 7
        var r = firstDataRow

        for (cr in computed.rows) {
            if (cr.row.isHeading) {
                xml.append("""<row r="$r" ht="20" customHeight="1">""")
                xml.append(strCell("A$r", cr.row.description, 5))
                for (c in 'B'..'H') xml.append(emptyCell("$c$r", 5))
                xml.append("""</row>""")
                merges.add("A$r:H$r")
            } else {
                xml.append("""<row r="$r" ht="19" customHeight="1">""")
                if (cr.displaySNo != null) {
                    xml.append(numCell("A$r", cr.displaySNo.toString(), 7))
                } else {
                    xml.append(emptyCell("A$r", 7))
                }
                xml.append(strCell("B$r", cr.displayDescription, 6))
                xml.append(strCell("C$r", cr.row.sizeText, 7))
                xml.append(numCell("D$r", cr.row.qty.toPlainString(), 8))
                xml.append(numCell("E$r", SizeCalculator.roundHalfEven2(cr.areaRounded).toPlainString(), 8))
                xml.append(strCell("F$r", cr.unit.label, 7))
                if (cr.effectiveRate != null) {
                    xml.append(numCell("G$r", cr.effectiveRate.toPlainString(), 8))
                } else {
                    xml.append(emptyCell("G$r", 8))
                }
                // Live Excel formula for Amount = ROUND(E{r}*G{r}, 2) with cached calculated value
                val cachedAmt = SizeCalculator.roundHalfEven2(cr.amount).toPlainString()
                xml.append(formulaCell("H$r", "IF(ISNUMBER(G$r),ROUND(E$r*G$r,2),0)", cachedAmt, 8))
                xml.append("""</row>""")
            }
            r += 1
        }

        val lastDataRow = (r - 1).coerceAtLeast(firstDataRow)
        val totalFormula = if (computed.rows.isEmpty()) "0" else "SUM(H$firstDataRow:H$lastDataRow)"

        // Total row
        xml.append("""<row r="$r" ht="23" customHeight="1">""")
        for (c in 'A'..'F') xml.append(emptyCell("$c$r", 9))
        xml.append(strCell("G$r", "TOTAL", 9))
        merges.add("A$r:G$r")
        xml.append(formulaCell("H$r", totalFormula, computed.totalAmount.toPlainString(), 10))
        xml.append("""</row>""")

        xml.append("""</sheetData>""")

        if (merges.isNotEmpty()) {
            xml.append("""<mergeCells count="${merges.size}">""")
            for (m in merges) xml.append("""<mergeCell ref="$m"/>""")
            xml.append("""</mergeCells>""")
        }

        if (hasLogo) {
            xml.append("""<drawing r:id="rId1"/>""")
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
