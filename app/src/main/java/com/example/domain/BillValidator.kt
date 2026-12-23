package com.example.domain

import java.math.BigDecimal

object BillValidator {

    fun validate(computed: ComputedBill): List<CheckIssue> {
        val issues = mutableListOf<CheckIssue>()
        val bill = computed.bill

        if (bill.clientName.isBlank()) {
            issues.add(
                CheckIssue(
                    category = IssueCategory.HEADER,
                    severity = IssueSeverity.WARNING,
                    message = "Client name is blank."
                )
            )
        }
        if (bill.location.isBlank()) {
            issues.add(
                CheckIssue(
                    category = IssueCategory.HEADER,
                    severity = IssueSeverity.WARNING,
                    message = "Location is blank."
                )
            )
        }
        if (bill.date.isBlank()) {
            issues.add(
                CheckIssue(
                    category = IssueCategory.HEADER,
                    severity = IssueSeverity.WARNING,
                    message = "Bill date is blank."
                )
            )
        }

        val seenSignatures = mutableMapOf<String, Int>()
        for (cr in computed.rows) {
            if (cr.row.isHeading) continue
            val lineLabel = cr.displaySNo?.let { "#$it" } ?: "Sub-row"
            val desc = cr.effectiveDescription.ifBlank { "(No description)" }

            if (cr.row.isFlagged) {
                issues.add(
                    CheckIssue(
                        category = IssueCategory.OCR_REVIEW,
                        severity = IssueSeverity.WARNING,
                        message = "$lineLabel $desc: ${cr.row.flagReason ?: "Flagged for manual check"}",
                        rowId = cr.row.id
                    )
                )
            }

            if (cr.isSizeInvalid) {
                issues.add(
                    CheckIssue(
                        category = IssueCategory.SIZE,
                        severity = IssueSeverity.ERROR,
                        message = "$lineLabel $desc: ${cr.sizeError ?: "Unreadable size \"${cr.row.sizeText}\""}",
                        rowId = cr.row.id
                    )
                )
            }

            if (cr.effectiveRate == null || cr.effectiveRate <= BigDecimal.ZERO) {
                issues.add(
                    CheckIssue(
                        category = IssueCategory.RATE,
                        severity = IssueSeverity.WARNING,
                        message = "$lineLabel $desc (${cr.itemType} / ${cr.unit.label}) has no rate set.",
                        rowId = cr.row.id
                    )
                )
            }

            val sig = SizeCalculator.duplicateSignature(cr.effectiveDescription, cr.row.sizeText, cr.row.qty)
            if (cr.effectiveDescription.isNotBlank()) {
                val firstSeen = seenSignatures[sig]
                if (firstSeen != null) {
                    issues.add(
                        CheckIssue(
                            category = IssueCategory.DUPLICATE,
                            severity = IssueSeverity.WARNING,
                            message = "$lineLabel $desc (${cr.row.sizeText.ifBlank { "No size" }}, Qty ${cr.row.qty.stripTrailingZeros().toPlainString()}) looks similar to row #$firstSeen.",
                            rowId = cr.row.id
                        )
                    )
                } else {
                    seenSignatures[sig] = cr.displaySNo ?: (cr.index + 1)
                }
            }
        }

        return issues
    }
}
