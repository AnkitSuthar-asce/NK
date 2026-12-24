package com.example.domain

import java.math.BigDecimal

data class ParsedOcrResult(
    val lines: List<OcrCandidateLine>,
    val noiseLines: List<String>
)

/**
 * Converts raw OCR text or typed PDF text lines into structured candidate rows
 * for user review. Filters obvious ruled-line symbol garbage into a separate
 * inspectable list so nothing is silently lost and no garbage floods the sheet.
 */
object OcrLineParser {

    // Matches leading serial number like "1.", "2)", or "12 Main gate" without ever eating dimensions like "159 x 6\""
    private val LEADING_SNO = Regex("""^\s*\d{1,3}\s*[.)]\s+|^\s*\d{1,3}\s+(?=[A-Za-z]{2,})""")

    // Matches trailing qty like "- 1", "- 2", "  3", "— 4"
    private val TRAILING_QTY = Regex("""(?:\s*[-–—:=]\s*|\s{2,})(\d+(?:\.\d+)?)\s*$""")

    private val FEET_INCH_ATOM = """(?:(\d+(?:\.\d+)?)\s*['’′](?:\s*(\d+(?:\.\d+)?)\s*["”″]?)?|(\d+(?:\.\d+)?)\s*["”″]?)"""

    // Matches dimensions in inches (quotes optional), feet'inch", mixed, or rft
    private val STRICT_SIZE_INLINE = Regex(
        """($FEET_INCH_ATOM\s*[xX×*]\s*$FEET_INCH_ATOM|\d+(?:\.\d+)?\s*(?:rft|r\.?\s*ft|lft))""",
        RegexOption.IGNORE_CASE
    )

    // Fallback loose dimension matcher
    private val LOOSE_SIZE_INLINE = Regex(
        """(\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?\s*[xX×*]\s*\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?)"""
    )

    private val ROOM_HEADING_KEYWORDS = listOf(
        "ground floor", "first floor", "second floor", "living room", "master room",
        "master bedroom", "daughter room", "daughter bedroom", "kids room", "guest room",
        "pooja room", "puja room", "kitchen", "kichen", "outdoor", "terrace",
        "balcony", "rework", "hall", "dining", "bedroom", "bathroom", "utility", "store room"
    )

    // Noise lines from notebook headers or PDF headers
    private val HEADER_NOISE_LINE = Regex(
        """^(date|page|page\s*\d+|s\.?\s*no|description|nk\s*wood\s*work|total\b.*|[_—\-=\s.]+)$""",
        RegexOption.IGNORE_CASE
    )

    fun parseLines(rawText: String, sourcePageLabel: String = ""): List<OcrCandidateLine> {
        return parseLinesDetailed(rawText, sourcePageLabel).lines
    }

    fun parseLinesDetailed(rawText: String, sourcePageLabel: String = ""): ParsedOcrResult {
        val result = mutableListOf<OcrCandidateLine>()
        val noise = mutableListOf<String>()
        val rawLines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var lastItemDesc = ""

        for (raw in rawLines) {
            if (HEADER_NOISE_LINE.matches(raw)) continue

            // Classify pure symbol/bleed-through garbage separately (inspectable in review UI!)
            if (isObviousOcrGarbage(raw)) {
                noise.add(raw)
                continue
            }

            // Repair mild common OCR token glitches (e.g. "»" -> "\"", "l2" before quote -> "12")
            val sanitized = repairCommonOcrGlitches(SizeCalculator.normalizeQuotes(raw))
            val cleanedLine = sanitized.replace(Regex("""^[|!_~`^.,;:\s]+"""), "").trim()

            // Check if it looks like a room/section heading
            val hasSizeLike = STRICT_SIZE_INLINE.containsMatchIn(cleanedLine) || LOOSE_SIZE_INLINE.containsMatchIn(cleanedLine)
            val withoutLeading = LEADING_SNO.replace(cleanedLine, "").trim()

            if (!hasSizeLike && isLikelyHeading(withoutLeading)) {
                val normalized = ItemClassifier.normalizeSpelling(withoutLeading)
                lastItemDesc = ""
                result.add(
                    OcrCandidateLine(
                        isHeading = true,
                        description = normalized,
                        rawText = raw,
                        sourcePageLabel = sourcePageLabel
                    )
                )
                continue
            }

            // Try to extract trailing qty
            var working = withoutLeading.removePrefix("-").removePrefix("–").removePrefix("•").trim()
            var qtyText = "1"
            var foundQty = false
            TRAILING_QTY.find(working)?.let { m ->
                qtyText = m.groupValues[1]
                working = working.substring(0, m.range.first).trim().trimEnd('-', '–', '—', ':').trim()
                foundQty = true
            }

            // Try strict size (now supports bare inches like "92 x 30" cleanly!)
            val strictMatch = STRICT_SIZE_INLINE.find(working)
            if (strictMatch != null) {
                val sizeStr = strictMatch.value.trim()
                val descPart = working.replaceRange(strictMatch.range, " ")
                    .replace(Regex("""\s*[-–—]+\s*"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                val normDesc = ItemClassifier.normalizeSpelling(descPart)
                val finalDesc = if (normDesc.isNotBlank()) {
                    lastItemDesc = normDesc
                    normDesc
                } else {
                    lastItemDesc
                }
                val parsed = SizeCalculator.parseAndCalculate(sizeStr, qtyText.toBigDecimalOrNull() ?: BigDecimal.ONE)

                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = false,
                        description = finalDesc,
                        sizeText = sizeStr,
                        qtyText = qtyText,
                        unit = parsed.unit,
                        rawText = raw,
                        isFlagged = !parsed.isValid || !foundQty || finalDesc.isBlank(),
                        flagReason = when {
                            !parsed.isValid -> parsed.errorReason
                            finalDesc.isBlank() -> "Missing item description — please fill"
                            !foundQty -> "Qty not detected — defaulted to 1, please verify"
                            else -> null
                        },
                        sourcePageLabel = sourcePageLabel
                    )
                )
                continue
            }

            // Fallback loose size (flagged if SizeCalculator still cannot parse it)
            val looseMatch = LOOSE_SIZE_INLINE.find(working)
            if (looseMatch != null) {
                val sizeStr = looseMatch.value.trim()
                val descPart = working.replaceRange(looseMatch.range, " ")
                    .replace(Regex("""\s*[-–—]+\s*"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                val normDesc = ItemClassifier.normalizeSpelling(descPart)
                val finalDesc = if (normDesc.isNotBlank()) {
                    lastItemDesc = normDesc
                    normDesc
                } else {
                    lastItemDesc
                }
                val parsed = SizeCalculator.parseAndCalculate(sizeStr, qtyText.toBigDecimalOrNull() ?: BigDecimal.ONE)
                val suggestion = if (!parsed.isValid) suggestQuotedInches(sizeStr) else null
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = false,
                        description = finalDesc,
                        sizeText = sizeStr,
                        qtyText = qtyText,
                        unit = parsed.unit,
                        rawText = raw,
                        isFlagged = !parsed.isValid || !foundQty || finalDesc.isBlank(),
                        flagReason = when {
                            suggestion != null -> "Check size — tap fix to use $suggestion"
                            !parsed.isValid -> parsed.errorReason
                            finalDesc.isBlank() -> "Missing item description — please fill"
                            !foundQty -> "Qty not detected — defaulted to 1, please verify"
                            else -> null
                        },
                        sourcePageLabel = sourcePageLabel
                    )
                )
                continue
            }

            // No size — could be a Nos item (e.g., "Drawer - 8", "Tandem box - 3") OR unreadable line!
            val normDesc = ItemClassifier.normalizeSpelling(working)
            if (foundQty && normDesc.isNotBlank() && normDesc.any { it.isLetter() }) {
                lastItemDesc = normDesc
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = false,
                        description = normDesc,
                        sizeText = "",
                        qtyText = qtyText,
                        unit = MeasureUnit.NOS,
                        rawText = raw,
                        isFlagged = false,
                        sourcePageLabel = sourcePageLabel
                    )
                )
            } else if (foundQty && normDesc.isBlank() && lastItemDesc.isNotBlank()) {
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = false,
                        description = lastItemDesc,
                        sizeText = "",
                        qtyText = qtyText,
                        unit = MeasureUnit.NOS,
                        rawText = raw,
                        isFlagged = false,
                        sourcePageLabel = sourcePageLabel
                    )
                )
            } else {
                val finalDesc = normDesc.ifBlank { lastItemDesc }
                // Never silently drop unreadable real-looking text — flag for review!
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = false,
                        description = finalDesc,
                        sizeText = "",
                        qtyText = qtyText,
                        unit = MeasureUnit.NOS,
                        rawText = raw,
                        isFlagged = true,
                        flagReason = if (finalDesc.isBlank()) {
                            "Missing item description and size — please fill"
                        } else {
                            "Could not confidently read size or quantity — please verify"
                        },
                        sourcePageLabel = sourcePageLabel
                    )
                )
            }
        }

        return ParsedOcrResult(lines = result, noiseLines = noise)
    }

    /**
     * Suggests adding missing inch quotes (e.g. "92\" x 30" -> "92\" x 30\"") for one-tap review fixes.
     * Never applied automatically without user confirmation.
     */
    fun suggestQuotedInches(looseSize: String): String? {
        val m = Regex("""^\s*(\d+(?:\.\d+)?)\s*['’′"”″]?\s*[xX×*]\s*(\d+(?:\.\d+)?)\s*['’′"”″]?\s*$""")
            .matchEntire(looseSize.trim()) ?: return null
        val a = m.groupValues[1]
        val b = m.groupValues[2]
        return "$a\" x $b\""
    }

    private fun isObviousOcrGarbage(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length <= 2) {
            return trimmed.none { it.isLetter() } && !trimmed.all { it.isDigit() }
        }
        val alnumCount = trimmed.count { it.isLetterOrDigit() }
        val nonSpaceCount = trimmed.count { !it.isWhitespace() }
        if (nonSpaceCount == 0) return true
        // Lines that are mostly random symbols from ruled lines or ink smudges
        val ratio = alnumCount.toFloat() / nonSpaceCount.toFloat()
        if (alnumCount == 0) return true
        if (nonSpaceCount >= 4 && ratio < 0.35f) return true
        // Repeated single symbol fragments like "llll", "----", "/////"
        if (trimmed.toSet().size <= 2 && !trimmed.all { it.isDigit() }) return true
        return false
    }

    /**
     * Fixes safe punctuation substitutions & obvious digit-quote OCR misreads without altering real words.
     */
    private fun repairCommonOcrGlitches(text: String): String {
        var s = text
            .replace('»', '"')
            .replace('«', '"')
            .replace('‟', '"')
            .replace('„', '"')
            .replace('`', '\'')
            .replace('´', '\'')
        // Fix "l2\"" or "I2\"" or "O\"" only when immediately adjacent to digits/x/quotes
        s = Regex("""\b[lI](\d{1,3})\s*(["'xX×*])""").replace(s) { m -> "1${m.groupValues[1]}${m.groupValues[2]}" }
        s = Regex("""(\d)[lI]\s*(["'xX×*])""").replace(s) { m -> "${m.groupValues[1]}1${m.groupValues[2]}" }
        s = Regex("""(\d)[oO]\s*(["'xX×*])""").replace(s) { m -> "${m.groupValues[1]}0${m.groupValues[2]}" }
        return s
    }

    private fun isLikelyHeading(text: String): Boolean {
        val lower = ItemClassifier.normalizeSpelling(text).lowercase()
        val itemSignals = listOf("counter", "door frame", "dor frame", "unit", "box", "drawer", "drower", "trolley", "trolly", "panel", "support", "soport", "pelmet", "gate", "ceiling", "partition")
        if (itemSignals.any { lower.contains(it) }) return false
        if (ROOM_HEADING_KEYWORDS.any { lower.contains(it) }) return true
        return false
    }
}
