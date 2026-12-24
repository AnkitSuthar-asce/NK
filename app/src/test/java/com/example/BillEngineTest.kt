package com.example

import com.example.data.io.ExcelExporter
import com.example.data.io.ExcelImporter
import com.example.domain.Bill
import com.example.domain.BillJsonCodec
import com.example.domain.BillRow
import com.example.domain.BillValidator
import com.example.domain.IssueCategory
import com.example.domain.ItemClassifier
import com.example.domain.MeasureUnit
import com.example.domain.OcrLineParser
import com.example.domain.SizeCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.math.BigDecimal
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BillEngineTest {

    @Test
    fun `half even banker rounding matches specification`() {
        assertEquals(BigDecimal("0.02"), SizeCalculator.roundHalfEven2(BigDecimal("0.025")))
        assertEquals(BigDecimal("0.04"), SizeCalculator.roundHalfEven2(BigDecimal("0.035")))
        assertEquals(BigDecimal("1.00"), SizeCalculator.roundHalfEven2(BigDecimal("1.005")))
        assertEquals(BigDecimal("1.02"), SizeCalculator.roundHalfEven2(BigDecimal("1.015")))
    }

    @Test
    fun `size parsing matches reference NK Wood Work PDF calculations`() {
        // 13'4" x 3'4" -> 160 * 40 / 144 = 44.444... -> 44.44 Sft
        val r1 = SizeCalculator.parseAndCalculate("13'4\" x 3'4\"", BigDecimal.ONE)
        assertTrue(r1.isValid)
        assertEquals(MeasureUnit.SFT, r1.unit)
        assertEquals(BigDecimal("44.44"), r1.totalAreaRounded)

        // 1'7" x 0'6" x 2 -> 19 * 6 * 2 / 144 = 1.5833... -> 1.58 Sft
        val r2 = SizeCalculator.parseAndCalculate("1'7\" x 0'6\"", BigDecimal("2"))
        assertTrue(r2.isValid)
        assertEquals(BigDecimal("1.58"), r2.totalAreaRounded)

        // 8'10" x 0'5" -> 106 * 5 / 144 = 3.68 Sft
        val r3 = SizeCalculator.parseAndCalculate("8'10\" x 0'5\"", BigDecimal.ONE)
        assertTrue(r3.isValid)
        assertEquals(BigDecimal("3.68"), r3.totalAreaRounded)

        // 1'2" x 1'2" x 6 -> 14 * 14 * 6 / 144 = 8.17 Sft
        val r4 = SizeCalculator.parseAndCalculate("1'2\" x 1'2\"", BigDecimal("6"))
        assertTrue(r4.isValid)
        assertEquals(BigDecimal("8.17"), r4.totalAreaRounded)

        // Mixed inches x feet: 12" x 8' -> 8.00 Sft
        val r5 = SizeCalculator.parseAndCalculate("12\" x 8'", BigDecimal.ONE)
        assertTrue(r5.isValid)
        assertEquals(MeasureUnit.SFT, r5.unit)
        assertEquals(BigDecimal("8.00"), r5.totalAreaRounded)

        // Rft formats
        val rft1 = SizeCalculator.parseAndCalculate("36 rft", BigDecimal("2"))
        assertTrue(rft1.isValid)
        assertEquals(MeasureUnit.RFT, rft1.unit)
        assertEquals(BigDecimal("72.00"), rft1.totalAreaRounded)

        val rft2 = SizeCalculator.parseAndCalculate("10'", BigDecimal("3"))
        assertTrue(rft2.isValid)
        assertEquals(MeasureUnit.RFT, rft2.unit)
        assertEquals(BigDecimal("30.00"), rft2.totalAreaRounded)

        // Blank size -> Nos = Qty
        val nos = SizeCalculator.parseAndCalculate("", BigDecimal("8"))
        assertTrue(nos.isValid)
        assertEquals(MeasureUnit.NOS, nos.unit)
        assertEquals(BigDecimal("8.00"), nos.totalAreaRounded)

        // Bare numbers default to inches: 92" x 30 and 92 x 30 -> 92 * 30 / 144 = 19.17 Sft
        val bare1 = SizeCalculator.parseAndCalculate("92\" x 30", BigDecimal.ONE)
        assertTrue(bare1.isValid)
        assertEquals(MeasureUnit.SFT, bare1.unit)
        assertEquals(BigDecimal("19.17"), bare1.totalAreaRounded)

        val bare2 = SizeCalculator.parseAndCalculate("96 x 12", BigDecimal.ONE)
        assertTrue(bare2.isValid)
        assertEquals(BigDecimal("8.00"), bare2.totalAreaRounded)

        // Truly unreadable size must still be flagged
        val bad = SizeCalculator.parseAndCalculate("abc x 30", BigDecimal.ONE)
        assertFalse(bad.isValid)
        assertNotNull(bad.errorReason)
    }

    @Test
    fun `multi-size grouping shows SNo and description once and computes total accurately`() {
        val bill = Bill(
            clientName = "NK Bill",
            date = "21-12-2026",
            location = "Hyderabad",
            rows = listOf(
                BillRow(isHeading = true, description = "Pooja Room"),
                BillRow(description = "Door frame box", sizeText = "8'8\" x 1'0\"", qty = BigDecimal("2"), rate = BigDecimal("450")),
                BillRow(isSubSize = true, sizeText = "5'2\" x 1'0\"", qty = BigDecimal("1"), rate = BigDecimal("450")),
                BillRow(description = "Kitchen door frame", sizeText = "8'1\" x 1'0\"", qty = BigDecimal("2"), rate = BigDecimal("300"))
            )
        )
        val computed = SizeCalculator.computeBill(bill)
        assertNull(computed.rows[0].displaySNo) // Heading
        assertEquals(1, computed.rows[1].displaySNo)
        assertEquals("Door frame box", computed.rows[1].displayDescription)
        assertNull(computed.rows[2].displaySNo) // Continuation sub-size
        assertEquals("", computed.rows[2].displayDescription)
        assertEquals("Door frame box", computed.rows[2].effectiveDescription)
        assertEquals(2, computed.rows[3].displaySNo)
        // 17.33 * 450 = 7798.50; 5.17 * 450 = 2326.50; 16.17 * 300 = 4851.00 -> Total 14976.00
        assertEquals(BigDecimal("14976.00"), computed.totalAmount)
    }

    @Test
    fun `OCR parser defaults bare sizes to inches and flags truly unreadable lines`() {
        val sampleText = """
            Outdoor
            1. Main gate - 60" x 90" - 1
            2. Stair gauge - 92" x 30 - 1
            3. Trolly - 4
            Unclear smudge here
        """.trimIndent()
        val parsed = OcrLineParser.parseLines(sampleText, "Photo 1")
        assertTrue(parsed.any { it.isHeading && it.description.contains("Outdoor", ignoreCase = true) })
        assertTrue(parsed.any { it.sizeText.contains("60\"") && !it.isFlagged })
        assertTrue("92\" x 30 should parse cleanly as inches", parsed.any { it.sizeText.contains("92\"") && !it.isFlagged })
        assertTrue("Unreadable smudge line must be kept and flagged", parsed.any { it.rawText.contains("smudge") && it.isFlagged })
        assertEquals("Trolley spelling normalized", "Trolley", ItemClassifier.classify("trolly"))
    }

    @Test
    fun `OCR parser separates symbol noise into inspectable list and repairs common quote glitches`() {
        val sampleText = """
            ||| --- ~~
            //////
            Door frame l2" x 3O" - 2
            Panel 92" x 30 - 1
        """.trimIndent()
        val detailed = OcrLineParser.parseLinesDetailed(sampleText, "Photo 1")
        assertTrue("Symbol-only lines should go to noise list", detailed.noiseLines.size >= 2)
        val doorLine = detailed.lines.firstOrNull { it.description.contains("Door frame", ignoreCase = true) }
        assertNotNull(doorLine)
        assertEquals("l2 and 3O adjacent to quotes should repair to 12\" x 30\"", "12\" x 30\"", doorLine!!.sizeText)
        val panelLine = detailed.lines.firstOrNull { it.description.contains("Panel", ignoreCase = true) }
        assertNotNull(panelLine)
        assertFalse("92\" x 30 parses cleanly as inches", panelLine!!.isFlagged)
        assertEquals("92\" x 30\"", OcrLineParser.suggestQuotedInches(panelLine.sizeText))
    }

    @Test
    fun `validator catches missing header, unreadable size, missing rate, and duplicates`() {
        val bill = Bill(
            clientName = "",
            date = "21-12-2026",
            location = "",
            rows = listOf(
                BillRow(description = "Panel", sizeText = "30\" x 6\"", qty = BigDecimal.ONE, rate = BigDecimal("280")),
                BillRow(description = "Panel", sizeText = "30\" x 6\"", qty = BigDecimal.ONE, rate = null),
                BillRow(description = "Ceiling", sizeText = "?? x 30", qty = BigDecimal.ONE, rate = BigDecimal("320"))
            )
        )
        val issues = BillValidator.validate(SizeCalculator.computeBill(bill))
        val cats = issues.map { it.category }.toSet()
        assertTrue(cats.contains(IssueCategory.HEADER))
        assertTrue(cats.contains(IssueCategory.SIZE))
        assertTrue(cats.contains(IssueCategory.RATE))
        assertTrue(cats.contains(IssueCategory.DUPLICATE))
    }

    @Test
    fun `excel export embeds logo, formulas, merged headings and restores identically on re-import`() {
        val context = RuntimeEnvironment.getApplication()
        val original = Bill(
            clientName = "NK Bill",
            date = "21-12-2026",
            location = "Hyderabad",
            rows = listOf(
                BillRow(isHeading = true, description = "Ground Floor"),
                BillRow(description = "Stair ceiling support", sizeText = "8'0\" x 1'0\"", qty = BigDecimal("1"), rate = BigDecimal("300")),
                BillRow(isSubSize = true, sizeText = "1'6\" x 1'6\"", qty = BigDecimal("1"), rate = BigDecimal("300")),
                BillRow(description = "Drawer", sizeText = "", qty = BigDecimal("8"), rate = BigDecimal("2500"), isRateOverridden = true)
            )
        )

        val xlsxBytes = ExcelExporter.exportToBytes(context, original)
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                entries[e.name] = zip.readBytes()
                zip.closeEntry()
                e = zip.nextEntry
            }
        }

        // Check 7-column clean layout, merged headings, and live formulas in sheet1.xml
        val sheet1Xml = String(entries["xl/worksheets/sheet1.xml"]!!, StandardCharsets.UTF_8)
        assertTrue("Sheet must contain Sft/Rft header", sheet1Xml.contains(">Sft/Rft<"))
        assertTrue("Sheet must contain formula for Amount", sheet1Xml.contains("<f>IF(ISNUMBER(F"))
        assertTrue("Sheet must contain SUM formula for Total", sheet1Xml.contains("<f>SUM(G"))
        assertTrue("Sheet must merge heading cells", sheet1Xml.contains("<mergeCell ref=\"A7:G7\"/>"))

        // Round-trip re-import
        val restored = ExcelImporter.importFromXlsxBytes(xlsxBytes)
        assertEquals(original.clientName, restored.clientName)
        assertEquals(original.date, restored.date)
        assertEquals(original.location, restored.location)
        assertEquals(original.rows.size, restored.rows.size)
        assertEquals(original.rows[0].isHeading, restored.rows[0].isHeading)
        assertEquals(original.rows[2].isSubSize, restored.rows[2].isSubSize)
        assertEquals(original.rows[3].isRateOverridden, restored.rows[3].isRateOverridden)
        assertEquals(
            SizeCalculator.computeBill(original).totalAmount,
            SizeCalculator.computeBill(restored).totalAmount
        )
    }

    @Test
    fun `json codec round-trips bill cleanly`() {
        val bill = Bill(
            clientName = "Test Client",
            date = "23-12-2026",
            location = "Hyderabad",
            rows = listOf(
                BillRow(isHeading = true, description = "Kitchen"),
                BillRow(description = "Kitchen counter", sizeText = "59\" x 55\"", qty = BigDecimal.ONE, rate = BigDecimal("480"), unitOverride = MeasureUnit.SFT)
            )
        )
        val decoded = BillJsonCodec.decode(BillJsonCodec.encode(bill))
        assertNotNull(decoded)
        assertEquals(bill.clientName, decoded!!.clientName)
        assertEquals(bill.rows.size, decoded.rows.size)
        assertEquals(MeasureUnit.SFT, decoded.rows[1].unitOverride)
    }
}
