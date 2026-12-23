package com.example.domain

import java.math.BigDecimal

/**
 * Converts raw OCR text or typed PDF text lines into structured candidate rows
 * for user review. Never silently drops lines or guesses unreadable dimensions.
 */
object OcrLineParser {

    // Matches leading serial number like "1.", "2)", "12 ", "1. "
    private val LEADING_SNO = Regex("""^\s*\d{1,3}\s*[.)]?\s+""")

    // Matches trailing qty like "- 1", "- 2", "  3", "— 4"
    private val TRAILING_QTY = Regex("""(?:\s*[-–—:]\s*|\s{2,})(\d+(?:\.\d+)?)\s*$""")

    // Matches dimension inside text (strict or loose for flagging)
    private val STRICT_SIZE_INLINE = Regex(
        """(\d+(?:\.\d+)?\s*['’′](?:\s*\d+(?:\.\d+)?\s*["”″]?)?\s*[xX×*]\s*\d+(?:\.\d+)?\s*['’′](?:\s*\d+(?:\.\d+)?\s*["”″]?)?|\d+(?:\.\d+)?\s*["”″]\s*[xX×*]\s*\d+(?:\.\d+)?\s*["”″]|\d+(?:\.\d+)?\s*['’′]\s*[xX×*]\s*\d+(?:\.\d+)?\s*["”″]|\d+(?:\.\d+)?\s*["”″]\s*[xX×*]\s*\d+(?:\.\d+)?\s*['’′]|\d+(?:\.\d+)?\s*(?:rft|r\.?\s*ft|lft))""",
        RegexOption.IGNORE_CASE
    )

    // Loose dimension like "159 x 6\"" or "92\" x 30" or "12 x 77"
    private val LOOSE_SIZE_INLINE = Regex(
        """(\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?\s*[xX×*]\s*\d+(?:\.\d+)?['’′"”″]?(?:\s*\d+["”″]?)?)"""
    )

    private val ROOM_HEADING_KEYWORDS = listOf(
        "ground floor", "first floor", "second floor", "living room", "master room",
        "master bedroom", "daughter room", "daughter bedroom", "kids room", "guest room",
        "pooja room", "puja room", "kitchen", "kichen", "outdoor", "terrace",
        "balcony", "rework", "hall", "dining", "bedroom", "bathroom", "utility", "store room"
    )

    // Noise lines from notebook headers or PDF headers to skip softly
    private val NOISE_LINE = Regex(
        """^(date|page|page\s*\d+|s\.?\s*no|description|nk\s*wood\s*work|total\b.*|[_—\-=\s.]+)$""",
        RegexOption.IGNORE_CASE
    )

    fun parseLines(rawText: String, sourcePageLabel: String = ""): List<OcrCandidateLine> {
        val result = mutableListOf<OcrCandidateLine>()
        val rawLines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }

        for (raw in rawLines) {
            if (NOISE_LINE.matches(raw)) continue

            // Ignore standalone tiny punctuation or single digit page numbers
            if (raw.length <= 2 && raw.all { it.isDigit() || !it.isLetterOrDigit() }) continue

            val cleanedLine = SizeCalculator.normalizeQuotes(raw)

            // Check if it looks like a room/section heading (no size, no trailing qty pattern with dash)
            val hasSizeLike = STRICT_SIZE_INLINE.containsMatchIn(cleanedLine) || LOOSE_SIZE_INLINE.containsMatchIn(cleanedLine)
            val withoutLeading = LEADING_SNO.replace(cleanedLine, "").trim()

            if (!hasSizeLike && isLikelyHeading(withoutLeading)) {
                val normalized = ItemClassifier.normalizeSpelling(withoutLeading)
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

            // Try strict size first
            val strictMatch = STRICT_SIZE_INLINE.find(working)
            if (strictMatch != null) {
                val sizeStr = strictMatch.value.trim()
                val descPart = working.replaceRange(strictMatch.range, " ")
                    .replace(Regex("""\s*[-–—]+\s*"""), " ")
                    .trim()
                val normDesc = ItemClassifier.normalizeSpelling(descPart)
                val isSub = normDesc.isBlank()
                val parsed = SizeCalculator.parseAndCalculate(sizeStr, qtyText.toBigDecimalOrNull() ?: BigDecimal.ONE)

                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = isSub,
                        description = normDesc,
                        sizeText = sizeStr,
                        qtyText = qtyText,
                        unit = parsed.unit,
                        rawText = raw,
                        isFlagged = !parsed.isValid || !foundQty,
                        flagReason = when {
                            !parsed.isValid -> parsed.errorReason
                            !foundQty -> "Qty not detected — defaulted to 1, please verify"
                            else -> null
                        },
                        sourcePageLabel = sourcePageLabel
                    )
                )
                continue
            }

            // Try loose size (MISSING quotes -> ALWAYS FLAG so user reviews!)
            val looseMatch = LOOSE_SIZE_INLINE.find(working)
            if (looseMatch != null) {
                val sizeStr = looseMatch.value.trim()
                val descPart = working.replaceRange(looseMatch.range, " ")
                    .replace(Regex("""\s*[-–—]+\s*"""), " ")
                    .trim()
                val normDesc = ItemClassifier.normalizeSpelling(descPart)
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        isSubSize = normDesc.isBlank(),
                        description = normDesc,
                        sizeText = sizeStr,
                        qtyText = qtyText,
                        unit = MeasureUnit.SFT,
                        rawText = raw,
                        isFlagged = true,
                        flagReason = "Ambiguous size (check ' or \" marks): \"$sizeStr\"",
                        sourcePageLabel = sourcePageLabel
                    )
                )
                continue
            }

            // No size — could be a Nos item (e.g., "Drawer - 8", "Tandem box - 3") OR unreadable line!
            val normDesc = ItemClassifier.normalizeSpelling(working)
            if (foundQty && normDesc.isNotBlank() && normDesc.any { it.isLetter() }) {
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        description = normDesc,
                        sizeText = "",
                        qtyText = qtyText,
                        unit = MeasureUnit.NOS,
                        rawText = raw,
                        isFlagged = false,
                        sourcePageLabel = sourcePageLabel
                    )
                )
            } else {
                // Never drop unreadable lines — flag for review!
                result.add(
                    OcrCandidateLine(
                        isHeading = false,
                        description = normDesc,
                        sizeText = "",
                        qtyText = qtyText,
                        unit = MeasureUnit.NOS,
                        rawText = raw,
                        isFlagged = true,
                        flagReason = "Could not confidently read size or quantity — please verify",
                        sourcePageLabel = sourcePageLabel
                    )
                )
            }
        }

        return result
    }

    private fun isLikelyHeading(text: String): Boolean {
        val lower = text.lowercase()
        // If it says "kitchen counter" or "kitchen door frame", that's an item, not a heading
        val itemSignals = listOf("counter", "door frame", "dor frame", "unit", "box", "drawer", "drower", "trolley", "trolly", "panel", "support", "soport", "pelmet", "gate", "ceiling", "partition")
        if (itemSignals.any { lower.contains(it) }) return false
        if (ROOM_HEADING_KEYWORDS.any { lower.contains(it) }) return true
        return false
    }
}
