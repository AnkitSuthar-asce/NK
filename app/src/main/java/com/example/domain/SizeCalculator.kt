package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode

object SizeCalculator {

    private val ONE_FORTY_FOUR = BigDecimal(144)
    private val TWELVE = BigDecimal(12)

    // Matches "12.5 rft", "36rft", "36 r.ft", "36 lft"
    private val RFT_REGEX = Regex(
        """^\s*(\d+(?:\.\d+)?)\s*(?:rft|r\.?\s*ft|lft|run\.?\s*ft|running\s*feet?)\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Matches feet'inch" (when ' present), inch", or a bare number (defaults to inches)
    private val FEET_INCH_ATOM = """(?:(\d+(?:\.\d+)?)\s*['’′](?:\s*(\d+(?:\.\d+)?)\s*["”″]?)?|(\d+(?:\.\d+)?)\s*["”″]?)"""

    // Full 2D size: atom x atom (x, X, ×, *)
    private val TWO_D_REGEX = Regex(
        """^\s*$FEET_INCH_ATOM\s*[xX×*]\s*$FEET_INCH_ATOM\s*$"""
    )

    // Single length in feet or feet-inches (e.g., 10', 10'6", 12' 3")
    private val SINGLE_FEET_REGEX = Regex(
        """^\s*(\d+(?:\.\d+)?)\s*['’′](?:\s*(\d+(?:\.\d+)?)\s*["”″]?)?\s*$"""
    )

    // Explicit "nos" count text inside size field (optional)
    private val NOS_REGEX = Regex(
        """^\s*(?:nos\.?|pcs\.?|count|—|-)\s*$""",
        RegexOption.IGNORE_CASE
    )

    /**
     * Rounds a BigDecimal to 2 decimal places using banker's rounding (HALF_EVEN).
     */
    fun roundHalfEven2(value: BigDecimal): BigDecimal {
        return value.setScale(2, RoundingMode.HALF_EVEN)
    }

    /**
     * Formats BigDecimal neatly for UI/PDF/Excel (e.g. 2 decimals, stripping only for whole if requested).
     */
    fun formatDecimal(value: BigDecimal, alwaysTwoDecimals: Boolean = true): String {
        val scaled = roundHalfEven2(value)
        return if (alwaysTwoDecimals) {
            scaled.toPlainString()
        } else {
            scaled.stripTrailingZeros().let {
                if (it.scale() < 0) it.setScale(0).toPlainString() else it.toPlainString()
            }
        }
    }

    /**
     * Formats a rounded number like the NK Wood Work reference PDF:
     * keeps at least 1 decimal place (8.0, 37.5, 53.0) and at most 2 (2.25, 44.44).
     */
    fun formatPdfDecimal(value: BigDecimal): String {
        val scaled = roundHalfEven2(value)
        val stripped = scaled.stripTrailingZeros()
        return if (stripped.scale() < 1) {
            stripped.setScale(1, RoundingMode.UNNECESSARY).toPlainString()
        } else {
            stripped.toPlainString()
        }
    }

    /**
     * Parses a size string + qty into unit, area, and rounded area (HALF_EVEN).
     * Never silently guesses ambiguous bare numbers without quotes — flags them invalid!
     */
    fun parseAndCalculate(
        rawSize: String,
        qty: BigDecimal,
        unitOverride: MeasureUnit? = null
    ): SizeParseResult {
        val cleaned = normalizeQuotes(rawSize).trim()

        if (qty < BigDecimal.ZERO) {
            return SizeParseResult(
                isValid = false,
                unit = unitOverride ?: MeasureUnit.NOS,
                areaPerUnit = BigDecimal.ZERO,
                totalAreaRounded = BigDecimal.ZERO,
                errorReason = "Quantity cannot be negative"
            )
        }

        // Blank size or explicit "Nos" -> Nos = Qty
        if (cleaned.isEmpty() || NOS_REGEX.matches(cleaned)) {
            val effectiveUnit = unitOverride ?: MeasureUnit.NOS
            val rounded = roundHalfEven2(qty)
            return SizeParseResult(
                isValid = true,
                unit = effectiveUnit,
                areaPerUnit = BigDecimal.ONE,
                totalAreaRounded = rounded
            )
        }

        // "36 rft"
        RFT_REGEX.matchEntire(cleaned)?.let { match ->
            val lenFeet = match.groupValues[1].toBigDecimalOrNull() ?: return invalid(
                unitOverride ?: MeasureUnit.RFT,
                "Could not read running feet value: \"$rawSize\""
            )
            val total = roundHalfEven2(lenFeet.multiply(qty))
            return SizeParseResult(
                isValid = true,
                unit = unitOverride ?: MeasureUnit.RFT,
                areaPerUnit = lenFeet,
                totalAreaRounded = total
            )
        }

        // 2D measurement: inch" x inch", feet'inch" x feet'inch", or mixed
        TWO_D_REGEX.matchEntire(cleaned)?.let { match ->
            val widthInches = extractInches(
                feetStr = match.groupValues[1],
                inchWithFeetStr = match.groupValues[2],
                pureInchStr = match.groupValues[3]
            ) ?: return invalid(unitOverride ?: MeasureUnit.SFT, "Could not read width in \"$rawSize\"")

            val heightInches = extractInches(
                feetStr = match.groupValues[4],
                inchWithFeetStr = match.groupValues[5],
                pureInchStr = match.groupValues[6]
            ) ?: return invalid(unitOverride ?: MeasureUnit.SFT, "Could not read height in \"$rawSize\"")

            if (widthInches <= BigDecimal.ZERO || heightInches <= BigDecimal.ZERO) {
                return invalid(unitOverride ?: MeasureUnit.SFT, "Size must be greater than zero")
            }

            val areaPerUnit = widthInches.multiply(heightInches)
                .divide(ONE_FORTY_FOUR, 10, RoundingMode.HALF_EVEN)
            val exactTotal = widthInches.multiply(heightInches)
                .multiply(qty)
                .divide(ONE_FORTY_FOUR, 10, RoundingMode.HALF_EVEN)
            val roundedTotal = roundHalfEven2(exactTotal)

            val normText = "${formatInchesAsFeetInches(widthInches)} x ${formatInchesAsFeetInches(heightInches)}"

            return SizeParseResult(
                isValid = true,
                unit = unitOverride ?: MeasureUnit.SFT,
                areaPerUnit = areaPerUnit,
                totalAreaRounded = roundedTotal,
                normalizedFeetInches = normText
            )
        }

        // Single length in feet such as 10' or 10'6" -> Rft = length in feet x Qty
        SINGLE_FEET_REGEX.matchEntire(cleaned)?.let { match ->
            val feet = match.groupValues[1].toBigDecimalOrNull() ?: return invalid(
                unitOverride ?: MeasureUnit.RFT,
                "Could not read length: \"$rawSize\""
            )
            val inches = if (match.groupValues[2].isNotBlank()) {
                match.groupValues[2].toBigDecimalOrNull() ?: BigDecimal.ZERO
            } else {
                BigDecimal.ZERO
            }
            val lengthFeet = feet.add(inches.divide(TWELVE, 10, RoundingMode.HALF_EVEN))
            val total = roundHalfEven2(lengthFeet.multiply(qty))
            return SizeParseResult(
                isValid = true,
                unit = unitOverride ?: MeasureUnit.RFT,
                areaPerUnit = lengthFeet,
                totalAreaRounded = total
            )
        }

        // Unreadable size
        val hint = "Enter size in inches (e.g. 96 x 12), or leave blank for Nos. Could not read: \"$rawSize\""
        return invalid(unitOverride ?: MeasureUnit.SFT, hint)
    }

    /**
     * Converts inches (e.g. 96, 160, 19) to architectural feet'inch" (e.g. 8'0", 13'4", 1'7").
     */
    fun formatInchesAsFeetInches(totalInches: BigDecimal): String {
        val rounded = totalInches.setScale(2, RoundingMode.HALF_EVEN)
        val wholeInches = rounded.toBigInteger().toLong()
        val fraction = rounded.subtract(BigDecimal.valueOf(wholeInches))
        val feet = wholeInches / 12
        val remInches = wholeInches % 12
        val inchPart = if (fraction.compareTo(BigDecimal.ZERO) == 0) {
            remInches.toString()
        } else {
            BigDecimal.valueOf(remInches).add(fraction).stripTrailingZeros().toPlainString()
        }
        return "${feet}'${inchPart}\""
    }

    /**
     * Attempts to convert a valid 2D size string to feet'inch" x feet'inch" format.
     * Returns original string if not a valid 2D size.
     */
    fun convertSizeToFeetInches(rawSize: String): String {
        val res = parseAndCalculate(rawSize, BigDecimal.ONE)
        return res.normalizedFeetInches ?: rawSize
    }

    /**
     * Computes all derived values for a bill (S.No grouping, area HALF_EVEN, amount, totals, duplicate hints).
     */
    fun computeBill(bill: Bill): ComputedBill {
        var currentSNo = 0
        var lastItemDescription = ""
        val seenKeys = mutableMapOf<String, Int>()
        val tempEntries = mutableListOf<ComputedRow>()

        // Pre-pass to detect duplicates across item rows
        val duplicateKeys = mutableSetOf<String>()
        var tempDesc = ""
        for (row in bill.rows) {
            if (row.isHeading) {
                tempDesc = ""
                continue
            }
            val effDesc = if (row.isSubSize && row.description.isBlank()) tempDesc else row.description
            if (!row.isSubSize || row.description.isNotBlank()) tempDesc = effDesc
            val key = duplicateSignature(effDesc, row.sizeText, row.qty)
            if (effDesc.isNotBlank()) {
                val count = (seenKeys[key] ?: 0) + 1
                seenKeys[key] = count
                if (count > 1) duplicateKeys.add(key)
            }
        }

        var totalAmount = BigDecimal.ZERO
        var totalSft = BigDecimal.ZERO
        var totalRft = BigDecimal.ZERO
        var totalNos = BigDecimal.ZERO
        var itemCount = 0
        var flaggedCount = 0
        var missingRateCount = 0

        bill.rows.forEachIndexed { idx, row ->
            if (row.isHeading) {
                lastItemDescription = ""
                tempEntries.add(
                    ComputedRow(
                        row = row,
                        index = idx,
                        displaySNo = null,
                        effectiveDescription = row.description,
                        displayDescription = row.description,
                        itemType = "",
                        unit = MeasureUnit.SFT,
                        areaRounded = BigDecimal.ZERO,
                        isSizeInvalid = false,
                        sizeError = null,
                        effectiveRate = null,
                        amount = BigDecimal.ZERO,
                        isDuplicateHint = false
                    )
                )
            } else {
                val isContinuation = row.isSubSize && currentSNo > 0
                val displaySNo: Int?
                val effectiveDesc: String
                val displayDesc: String

                if (isContinuation) {
                    displaySNo = null
                    effectiveDesc = row.description.ifBlank { lastItemDescription }
                    displayDesc = ""
                } else {
                    currentSNo += 1
                    displaySNo = currentSNo
                    effectiveDesc = row.description
                    displayDesc = row.description
                    lastItemDescription = row.description
                }

                itemCount += 1
                val parsed = parseAndCalculate(row.sizeText, row.qty, row.unitOverride)
                val areaRounded = if (parsed.isValid) parsed.totalAreaRounded else BigDecimal.ZERO
                val effectiveRate = row.rate
                val amount = if (parsed.isValid && effectiveRate != null && effectiveRate >= BigDecimal.ZERO) {
                    roundHalfEven2(areaRounded.multiply(effectiveRate))
                } else {
                    BigDecimal.ZERO
                }

                if (parsed.isValid) {
                    when (parsed.unit) {
                        MeasureUnit.SFT -> totalSft = totalSft.add(areaRounded)
                        MeasureUnit.RFT -> totalRft = totalRft.add(areaRounded)
                        MeasureUnit.NOS -> totalNos = totalNos.add(areaRounded)
                    }
                }
                totalAmount = totalAmount.add(amount)

                if (row.isFlagged || !parsed.isValid) flaggedCount += 1
                if (effectiveRate == null || effectiveRate <= BigDecimal.ZERO) missingRateCount += 1

                val sig = duplicateSignature(effectiveDesc, row.sizeText, row.qty)
                val isDup = effectiveDesc.isNotBlank() && duplicateKeys.contains(sig)

                tempEntries.add(
                    ComputedRow(
                        row = row,
                        index = idx,
                        displaySNo = displaySNo,
                        effectiveDescription = effectiveDesc,
                        displayDescription = displayDesc,
                        itemType = ItemClassifier.classify(effectiveDesc),
                        unit = parsed.unit,
                        areaRounded = areaRounded,
                        isSizeInvalid = !parsed.isValid,
                        sizeError = parsed.errorReason,
                        effectiveRate = effectiveRate,
                        amount = amount,
                        isDuplicateHint = isDup
                    )
                )
            }
        }

        return ComputedBill(
            bill = bill,
            rows = tempEntries,
            totalAmount = roundHalfEven2(totalAmount),
            totalSft = roundHalfEven2(totalSft),
            totalRft = roundHalfEven2(totalRft),
            totalNos = roundHalfEven2(totalNos),
            itemCount = itemCount,
            flaggedCount = flaggedCount,
            missingRateCount = missingRateCount
        )
    }

    fun duplicateSignature(description: String, sizeText: String, qty: BigDecimal): String {
        val normDesc = description.trim().lowercase().replace(Regex("\\s+"), " ")
        val normSize = normalizeQuotes(sizeText).trim().lowercase().replace(Regex("\\s+"), "")
        val normQty = qty.stripTrailingZeros().toPlainString()
        return "$normDesc|$normSize|$normQty"
    }

    fun normalizeQuotes(raw: String): String {
        return raw
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('′', '\'')
            .replace('“', '"')
            .replace('”', '"')
            .replace('″', '"')
            .replace("''", "\"")
            .replace('×', 'x')
    }

    private fun extractInches(feetStr: String, inchWithFeetStr: String, pureInchStr: String): BigDecimal? {
        return when {
            feetStr.isNotBlank() -> {
                val ft = feetStr.toBigDecimalOrNull() ?: return null
                val inch = if (inchWithFeetStr.isNotBlank()) {
                    inchWithFeetStr.toBigDecimalOrNull() ?: return null
                } else {
                    BigDecimal.ZERO
                }
                ft.multiply(TWELVE).add(inch)
            }
            pureInchStr.isNotBlank() -> pureInchStr.toBigDecimalOrNull()
            else -> null
        }
    }

    private fun invalid(unit: MeasureUnit, reason: String) = SizeParseResult(
        isValid = false,
        unit = unit,
        areaPerUnit = BigDecimal.ZERO,
        totalAreaRounded = BigDecimal.ZERO,
        errorReason = reason
    )
}
