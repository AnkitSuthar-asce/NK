package com.example.domain

import java.math.BigDecimal
import java.util.UUID

enum class MeasureUnit(val label: String) {
    SFT("Sft"),
    RFT("Rft"),
    NOS("Nos");

    companion object {
        fun fromString(raw: String?): MeasureUnit {
            return when (raw?.trim()?.lowercase()) {
                "sft", "sqft", "sq.ft", "sq ft" -> SFT
                "rft", "lft", "r.ft", "run ft" -> RFT
                "nos", "no", "pcs", "pc", "ea", "unit", "units", "count" -> NOS
                else -> SFT
            }
        }
    }
}

data class Bill(
    val id: String = UUID.randomUUID().toString(),
    val clientName: String = "",
    val date: String = "",
    val location: String = "",
    val rows: List<BillRow> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class BillRow(
    val id: String = UUID.randomUUID().toString(),
    val isHeading: Boolean = false,
    val description: String = "",
    val sizeText: String = "",
    val qty: BigDecimal = BigDecimal.ONE,
    val unitOverride: MeasureUnit? = null,
    val rate: BigDecimal? = null,
    val isRateOverridden: Boolean = false,
    /** If true, this row is an additional size for the immediately preceding item row. */
    val isSubSize: Boolean = false,
    /** Optional raw source note from OCR/import for traceability. */
    val rawSourceLine: String? = null,
    /** Flagged when OCR or import could not confidently read this row. */
    val isFlagged: Boolean = false,
    val flagReason: String? = null
)

data class BillSummary(
    val id: String,
    val clientName: String,
    val date: String,
    val location: String,
    val itemCount: Int,
    val totalAmount: BigDecimal,
    val updatedAt: Long
)

data class SizeParseResult(
    val isValid: Boolean,
    val unit: MeasureUnit,
    val areaPerUnit: BigDecimal,
    val totalAreaRounded: BigDecimal,
    val errorReason: String? = null,
    val normalizedFeetInches: String? = null,
    val isWarningOnly: Boolean = false
)

data class ComputedRow(
    val row: BillRow,
    val index: Int,
    /** Null for headings and sub-size continuation rows. */
    val displaySNo: Int?,
    /** Effective description (inherits parent item's description for sub-size rows). */
    val effectiveDescription: String,
    /** Empty for headings and sub-size continuation rows so Description shows once. */
    val displayDescription: String,
    val itemType: String,
    val unit: MeasureUnit,
    val areaRounded: BigDecimal,
    val isSizeInvalid: Boolean,
    val sizeError: String?,
    val effectiveRate: BigDecimal?,
    val amount: BigDecimal,
    val isDuplicateHint: Boolean
)

data class ComputedBill(
    val bill: Bill,
    val rows: List<ComputedRow>,
    val totalAmount: BigDecimal,
    val totalSft: BigDecimal,
    val totalRft: BigDecimal,
    val totalNos: BigDecimal,
    val itemCount: Int,
    val flaggedCount: Int,
    val missingRateCount: Int
)

data class RateGroup(
    val itemType: String,
    val unit: MeasureUnit,
    val lineCount: Int,
    val overriddenCount: Int,
    val currentRate: BigDecimal?,
    val sampleDescriptions: List<String>
) {
    val key: String get() = "${itemType.lowercase()}|${unit.name}"
}

enum class IssueSeverity {
    ERROR,
    WARNING
}

enum class IssueCategory(val title: String) {
    HEADER("Missing Header Details"),
    SIZE("Unreadable Sizes"),
    RATE("Missing Rates"),
    DUPLICATE("Possible Duplicates"),
    OCR_REVIEW("Flagged OCR Lines")
}

data class CheckIssue(
    val id: String = UUID.randomUUID().toString(),
    val category: IssueCategory,
    val severity: IssueSeverity,
    val message: String,
    val rowId: String? = null
)

data class OcrCandidateLine(
    val id: String = UUID.randomUUID().toString(),
    val included: Boolean = true,
    val isHeading: Boolean = false,
    val isSubSize: Boolean = false,
    val description: String = "",
    val sizeText: String = "",
    val qtyText: String = "1",
    val unit: MeasureUnit? = null,
    val rateText: String = "",
    val rawText: String = "",
    val isFlagged: Boolean = false,
    val flagReason: String? = null,
    val sourcePageLabel: String = ""
)
