package com.example

import com.example.data.io.ExcelExporter
import com.example.data.io.ExcelImporter
import com.example.domain.Bill
import com.example.domain.BillRow
import com.example.domain.ItemClassifier
import com.example.domain.MeasureUnit
import com.example.domain.OcrLineParser
import com.example.domain.SizeCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReferenceBillMatchTest {

    private data class ExpectedItem(
        val sNo: Int,
        val description: String,
        val rawPhotoSize: String,
        val expectedPdfSize: String,
        val qty: String,
        val expectedArea: String,
        val expectedUnit: MeasureUnit,
        val rate: String,
        val expectedAmount: String
    )

    private val expectedAll57 = listOf(
        // Ground Floor
        ExpectedItem(1, "Stair ceiling support", "96\" x 12\"", "8'0\" x 1'0\"", "1", "8.00", MeasureUnit.SFT, "300", "2400.00"),
        ExpectedItem(2, "Bathroom support", "18\" x 18\"", "1'6\" x 1'6\"", "1", "2.25", MeasureUnit.SFT, "300", "675.00"),
        // Ground Floor - Living room
        ExpectedItem(3, "TV unit box", "160\" x 40\"", "13'4\" x 3'4\"", "1", "44.44", MeasureUnit.SFT, "450", "19998.00"),
        ExpectedItem(4, "Drawer", "", "", "8", "8.00", MeasureUnit.NOS, "2500", "20000.00"),
        ExpectedItem(5, "Dummy box", "19\" x 6\"", "1'7\" x 0'6\"", "2", "1.58", MeasureUnit.SFT, "450", "711.00"),
        ExpectedItem(6, "Stair gauge paneling (cover)", "106\" x 5\"", "8'10\" x 0'5\"", "1", "3.68", MeasureUnit.SFT, "280", "1030.40"),
        ExpectedItem(7, "Stair gauge paneling (cover)", "158\" x 6\"", "13'2\" x 0'6\"", "1", "6.58", MeasureUnit.SFT, "280", "1842.40"),
        ExpectedItem(8, "Stair gauge paneling (cover)", "124\" x 5\"", "10'4\" x 0'5\"", "1", "4.31", MeasureUnit.SFT, "280", "1206.80"),
        ExpectedItem(9, "Stair gauge paneling (cover)", "159\" x 6\"", "13'3\" x 0'6\"", "1", "6.62", MeasureUnit.SFT, "280", "1853.60"),
        ExpectedItem(10, "Round dummy box", "14\" x 14\"", "1'2\" x 1'2\"", "6", "8.17", MeasureUnit.SFT, "450", "3676.50"),
        // Rework
        ExpectedItem(11, "Panel dummy box", "12\" x 62\"", "1'0\" x 5'2\"", "1", "5.17", MeasureUnit.SFT, "450", "2326.50"),
        ExpectedItem(12, "Panel", "30\" x 6\"", "2'6\" x 0'6\"", "1", "1.25", MeasureUnit.SFT, "280", "350.00"),
        ExpectedItem(13, "Panel dummy box", "9\" x 49\"", "0'9\" x 4'1\"", "1", "3.06", MeasureUnit.SFT, "450", "1377.00"),
        ExpectedItem(14, "Panel", "30\" x 6\"", "2'6\" x 0'6\"", "1", "1.25", MeasureUnit.SFT, "280", "350.00"),
        ExpectedItem(15, "Round dummy box", "", "", "2", "2.00", MeasureUnit.NOS, "450", "900.00"),
        ExpectedItem(16, "Kitchen counter", "59\" x 55\"", "4'11\" x 4'7\"", "1", "22.53", MeasureUnit.SFT, "480", "10814.40"),
        ExpectedItem(17, "Kitchen counter - Tandem box", "", "", "3", "3.00", MeasureUnit.NOS, "2500", "7500.00"),
        ExpectedItem(18, "Crockery unit", "54\" x 47\"", "4'6\" x 3'11\"", "1", "17.62", MeasureUnit.SFT, "450", "7929.00"),
        ExpectedItem(19, "Crockery unit", "54\" x 44\"", "4'6\" x 3'8\"", "1", "16.50", MeasureUnit.SFT, "450", "7425.00"),
        ExpectedItem(20, "Round dummy box", "16\" x 28\"", "1'4\" x 2'4\"", "2", "6.22", MeasureUnit.SFT, "450", "2799.00"),
        ExpectedItem(21, "Round dummy box", "13\" x 47\"", "1'1\" x 3'11\"", "2", "8.49", MeasureUnit.SFT, "450", "3820.50"),
        ExpectedItem(22, "Stair gauge box", "61\" x 45\"", "5'1\" x 3'9\"", "1", "19.06", MeasureUnit.SFT, "450", "8577.00"),
        ExpectedItem(23, "Stair gauge box", "92\" x 30\"", "7'8\" x 2'6\"", "1", "19.17", MeasureUnit.SFT, "450", "8626.50"),
        ExpectedItem(24, "Stair gauge box - Trolley", "", "", "4", "4.00", MeasureUnit.NOS, "2500", "10000.00"),
        // Outdoor
        ExpectedItem(25, "Main gate", "60\" x 90\"", "5'0\" x 7'6\"", "1", "37.50", MeasureUnit.SFT, "650", "24375.00"),
        ExpectedItem(26, "Door frame", "98\" x 16\"", "8'2\" x 1'4\"", "2", "21.78", MeasureUnit.SFT, "300", "6534.00"),
        ExpectedItem(27, "Door frame", "61\" x 17\"", "5'1\" x 1'5\"", "2", "14.40", MeasureUnit.SFT, "300", "4320.00"),
        ExpectedItem(28, "Paneling", "107\" x 77\"", "8'11\" x 6'5\"", "1", "57.22", MeasureUnit.SFT, "280", "16021.60"),
        ExpectedItem(29, "Paneling", "60\" x 9\"", "5'0\" x 0'9\"", "1", "3.75", MeasureUnit.SFT, "280", "1050.00"),
        ExpectedItem(30, "Round paneling", "64\" x 102\"", "5'4\" x 8'6\"", "1", "45.33", MeasureUnit.SFT, "300", "13599.00"),
        ExpectedItem(31, "Round paneling", "63\" x 111\"", "5'3\" x 9'3\"", "1", "48.56", MeasureUnit.SFT, "300", "14568.00"),
        ExpectedItem(32, "Round paneling", "74\" x 116\"", "6'2\" x 9'8\"", "1", "59.61", MeasureUnit.SFT, "300", "17883.00"),
        ExpectedItem(33, "Store room door", "29\" x 93\"", "2'5\" x 7'9\"", "1", "18.73", MeasureUnit.SFT, "350", "6555.50"),
        ExpectedItem(34, "Door frame", "96\" x 17\"", "8'0\" x 1'5\"", "2", "22.67", MeasureUnit.SFT, "300", "6801.00"),
        ExpectedItem(35, "Door frame", "30\" x 17\"", "2'6\" x 1'5\"", "1", "3.54", MeasureUnit.SFT, "300", "1062.00"),
        ExpectedItem(36, "Ceiling outdoor", "16'1\" x 43\"", "16'1\" x 3'7\"", "1", "57.63", MeasureUnit.SFT, "320", "18441.60"),
        ExpectedItem(37, "Ceiling outdoor", "53\" x 144\"", "4'5\" x 12'0\"", "1", "53.00", MeasureUnit.SFT, "320", "16960.00"),
        ExpectedItem(38, "Ceiling outdoor", "171\" x 157\"", "14'3\" x 13'1\"", "1", "186.44", MeasureUnit.SFT, "320", "59660.80"),
        ExpectedItem(39, "Round paneling (cover)", "123\" x 5\"", "10'3\" x 0'5\"", "1", "4.27", MeasureUnit.SFT, "300", "1281.00"),
        ExpectedItem(40, "Round paneling (cover)", "44\" x 63\"", "3'8\" x 5'3\"", "1", "19.25", MeasureUnit.SFT, "300", "5775.00"),
        ExpectedItem(41, "Round paneling (cover)", "37\" x 109\"", "3'1\" x 9'1\"", "1", "28.01", MeasureUnit.SFT, "300", "8403.00"),
        ExpectedItem(42, "Round paneling (cover)", "96\" x 17\"", "8'0\" x 1'5\"", "1", "11.33", MeasureUnit.SFT, "300", "3399.00"),
        // Daughter bedroom
        ExpectedItem(43, "Bathroom glass support", "12\" x 8'", "1'0\" x 8'0\"", "1", "8.00", MeasureUnit.SFT, "300", "2400.00"),
        ExpectedItem(44, "Bathroom glass support", "12\" x 37\"", "1'0\" x 3'1\"", "1", "3.08", MeasureUnit.SFT, "300", "924.00"),
        // Terrace Living Room
        ExpectedItem(45, "Round paneling", "101\" x 64\"", "8'5\" x 5'4\"", "1", "44.89", MeasureUnit.SFT, "300", "13467.00"),
        ExpectedItem(46, "Bathroom support", "18\" x 18\"", "1'6\" x 1'6\"", "1", "2.25", MeasureUnit.SFT, "300", "675.00"),
        ExpectedItem(47, "Bathroom support", "12\" x 77\"", "1'0\" x 6'5\"", "1", "6.42", MeasureUnit.SFT, "300", "1926.00"),
        // Master Bedroom
        ExpectedItem(48, "Round partition", "105\" x 96\"", "8'9\" x 8'0\"", "1", "70.00", MeasureUnit.SFT, "300", "21000.00"),
        ExpectedItem(49, "Bathroom support", "18\" x 18\"", "1'6\" x 1'6\"", "1", "2.25", MeasureUnit.SFT, "300", "675.00"),
        ExpectedItem(50, "Bathroom support", "12\" x 26\"", "1'0\" x 2'2\"", "1", "2.17", MeasureUnit.SFT, "300", "651.00"),
        // Daughter Bedroom
        ExpectedItem(51, "Paneling", "102\" x 42\"", "8'6\" x 3'6\"", "2", "59.50", MeasureUnit.SFT, "280", "16660.00"),
        ExpectedItem(52, "Support", "24\" x 24\"", "2'0\" x 2'0\"", "3", "12.00", MeasureUnit.SFT, "300", "3600.00"),
        ExpectedItem(53, "Pelmet", "12\" x 67\"", "1'0\" x 5'7\"", "1", "5.58", MeasureUnit.SFT, "280", "1562.40"),
        // Pooja Room
        ExpectedItem(54, "Door frame box", "104\" x 12\"", "8'8\" x 1'0\"", "2", "17.33", MeasureUnit.SFT, "450", "7798.50"),
        ExpectedItem(55, "Door frame box", "62\" x 12\"", "5'2\" x 1'0\"", "1", "5.17", MeasureUnit.SFT, "450", "2326.50"),
        // Kitchen
        ExpectedItem(56, "Kitchen door frame", "97\" x 12\"", "8'1\" x 1'0\"", "2", "16.17", MeasureUnit.SFT, "300", "4851.00"),
        ExpectedItem(57, "Kitchen door frame", "35\" x 12\"", "2'11\" x 1'0\"", "1", "2.92", MeasureUnit.SFT, "300", "876.00")
    )

    private fun buildFullReferenceBill(): Bill {
        val headingsAfter = mapOf(
            0 to "Ground Floor",
            2 to "Ground Floor - Living room",
            10 to "Rework",
            24 to "Outdoor",
            42 to "Daughter bedroom",
            44 to "Terrace Living Room",
            47 to "Master Bedroom",
            50 to "Daughter Bedroom",
            53 to "Pooja Room",
            55 to "Kitchen"
        )
        val rows = mutableListOf<BillRow>()
        expectedAll57.forEachIndexed { idx, item ->
            headingsAfter[idx]?.let { h -> rows.add(BillRow(isHeading = true, description = h)) }
            rows.add(
                BillRow(
                    description = item.description,
                    sizeText = item.rawPhotoSize,
                    qty = BigDecimal(item.qty),
                    rate = BigDecimal(item.rate)
                )
            )
        }
        return Bill(
            clientName = "NK Bill",
            date = "21-12-2026",
            location = "Hyderabad",
            rows = rows
        )
    }

    @Test
    fun `all 57 handwritten items match NK Wood Work PDF exactly including HALF_EVEN and total 432270_50`() {
        val bill = buildFullReferenceBill()
        val computed = SizeCalculator.computeBill(bill)

        val itemRows = computed.rows.filter { !it.row.isHeading }
        assertEquals("Expected 57 item rows", 57, itemRows.size)

        expectedAll57.forEachIndexed { i, exp ->
            val actual = itemRows[i]
            assertEquals("S.No mismatch for #${exp.sNo}", exp.sNo, actual.displaySNo)
            assertFalse("Size should be valid for #${exp.sNo} (${exp.rawPhotoSize})", actual.isSizeInvalid)
            assertEquals("Unit mismatch for #${exp.sNo}", exp.expectedUnit, actual.unit)
            assertEquals("Area HALF_EVEN mismatch for #${exp.sNo} (${exp.rawPhotoSize})", BigDecimal(exp.expectedArea), actual.areaRounded)
            assertEquals("Amount mismatch for #${exp.sNo}", BigDecimal(exp.expectedAmount), actual.amount)
            if (exp.rawPhotoSize.isNotBlank()) {
                assertEquals(
                    "ft'in\" conversion mismatch for #${exp.sNo}",
                    exp.expectedPdfSize,
                    SizeCalculator.convertSizeToFeetInches(exp.rawPhotoSize)
                )
            }
        }

        // Exact grand total from page 2 of NK_WoodWork_Bill_21_Dec_efd745d9.pdf
        assertEquals(BigDecimal("432270.50"), computed.totalAmount)
    }

    @Test
    fun `full 57-item bill Excel export and re-import restores exact total 432270_50`() {
        val context = RuntimeEnvironment.getApplication()
        val bill = buildFullReferenceBill()
        val xlsxBytes = ExcelExporter.exportToBytes(context, bill)
        val restored = ExcelImporter.importFromXlsxBytes(xlsxBytes)
        val computedRestored = SizeCalculator.computeBill(restored)

        assertEquals("NK Bill", restored.clientName)
        assertEquals("21-12-2026", restored.date)
        assertEquals("Hyderabad", restored.location)
        assertEquals(57, computedRestored.itemCount)
        assertEquals(10, restored.rows.count { it.isHeading })
        assertEquals(BigDecimal("432270.50"), computedRestored.totalAmount)
    }

    @Test
    fun `OCR line parser handles handwritten formats from all 5 pages including size-before-description and missing quotes`() {
        val simulatedNotebookTranscript = """
            Ground flor
            1. Stair ceiling soport - 96" x 12" - 1
            159 x 6" - 1
            1. 12" x 62" panel Dumy Box - 1
            30" x 6" panel - 1
            92" x 30 - 1
            Trolly - 4
            Outdoor
            1. Mengate - 60" x 90" - 1
            16'1" x 43" - 1
            12" x 8' - 1
            12" x 77 - 1
        """.trimIndent()

        val parsed = OcrLineParser.parseLinesDetailed(simulatedNotebookTranscript, "Test")
        assertTrue(parsed.lines.any { it.isHeading && it.description.contains("Ground Floor", ignoreCase = true) })
        assertTrue(parsed.lines.any { it.description.contains("Stair ceiling support", ignoreCase = true) && !it.isFlagged })
        assertTrue("Size before description parsed cleanly", parsed.lines.any { it.description.contains("panel dummy Box", ignoreCase = true) && it.sizeText == "12\" x 62\"" })
        assertTrue("159 x 6\" parses cleanly as inches", parsed.lines.any { it.sizeText == "159 x 6\"" && !it.isFlagged })
        assertTrue("92\" x 30 parses cleanly as inches", parsed.lines.any { it.sizeText == "92\" x 30" && !it.isFlagged })
        assertTrue("12\" x 77 parses cleanly as inches", parsed.lines.any { it.sizeText == "12\" x 77" && !it.isFlagged })
        assertTrue("Mixed 16'1\" x 43\" parsed cleanly", parsed.lines.any { it.sizeText == "16'1\" x 43\"" && !it.isFlagged })
        assertTrue("Mixed 12\" x 8' parsed cleanly", parsed.lines.any { it.sizeText == "12\" x 8'" && !it.isFlagged })
        assertEquals("Mengate -> Main Gate", "Main Gate", ItemClassifier.classify("Mengate"))
    }

    @Test
    fun `PDF and Excel formatting matches reference NK Wood Work bill layout`() {
        assertEquals("8.0", SizeCalculator.formatPdfDecimal(BigDecimal("8.00")))
        assertEquals("37.5", SizeCalculator.formatPdfDecimal(BigDecimal("37.50")))
        assertEquals("44.44", SizeCalculator.formatPdfDecimal(BigDecimal("44.44")))
        assertEquals("2.25", SizeCalculator.formatPdfDecimal(BigDecimal("2.25")))
        assertEquals("53.0", SizeCalculator.formatPdfDecimal(BigDecimal("53")))

        val bill = buildFullReferenceBill()
        val computed = SizeCalculator.computeBill(bill)
        val itemRows = computed.rows.filter { !it.row.isHeading }
        assertEquals("8'0\" x 1'0\"", com.example.data.io.PdfExporter.formatSizeForPdf(itemRows[0])) // 96" x 12"
        assertEquals("1", com.example.data.io.PdfExporter.formatSizeForPdf(itemRows[3])) // Drawer (Nos)

        // Inspect Excel sheet1.xml & styles.xml directly inside the generated .xlsx zip
        val xlsxBytes = ExcelExporter.exportToBytes(bill)
        val entries = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                entries[e.name] = String(zip.readBytes(), Charsets.UTF_8)
                zip.closeEntry()
                e = zip.nextEntry
            }
        }
        val sheet1 = entries["xl/worksheets/sheet1.xml"].orEmpty()
        val styles = entries["xl/styles.xml"].orEmpty()
        assertTrue("Excel header should contain Sft/Rft", sheet1.contains(">Sft/Rft<"))
        assertTrue("Excel Amount formula uses E*F", sheet1.contains("IF(ISNUMBER(F8),ROUND(E8*F8,2),0)"))
        assertTrue("Excel TOTAL formula sums column G", sheet1.contains("SUM(G7:G"))
        assertTrue("Excel styles include custom Sft unit format", styles.contains("Sft&quot;"))
        assertTrue("Excel styles include custom Nos unit format", styles.contains("Nos&quot;"))
        assertTrue("Excel uses #333333 charcoal header", styles.contains("FF333333"))
        assertTrue("Excel converts 96\" x 12\" to 8'0\" x 1'0\"", sheet1.contains("8&apos;0&quot; x 1&apos;0&quot;"))
    }
}
