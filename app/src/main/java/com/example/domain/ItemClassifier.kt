package com.example.domain

import java.math.BigDecimal

object ItemClassifier {

    /**
     * Groups woodwork descriptions into clean rate categories for bulk pricing.
     * Checked from most-specific to most-general.
     */
    private val TYPE_RULES: List<Pair<Regex, String>> = listOf(
        Regex("""head\s*board.*panel""", RegexOption.IGNORE_CASE) to "Headboard Panelling",
        Regex("""mirror.*panel""", RegexOption.IGNORE_CASE) to "Mirror Panelling",
        Regex("""round.*panel.*cover""", RegexOption.IGNORE_CASE) to "Round Panelling (Cover)",
        Regex("""stair.*gauge.*panel""", RegexOption.IGNORE_CASE) to "Stair Gauge Panelling",
        Regex("""wall.*panel""", RegexOption.IGNORE_CASE) to "Wall Panelling",
        Regex("""round.*panel""", RegexOption.IGNORE_CASE) to "Round Panelling",
        Regex("""panel+ing""", RegexOption.IGNORE_CASE) to "Panelling",

        Regex("""door\s*frame\s*box""", RegexOption.IGNORE_CASE) to "Door Frame Box",
        Regex("""kitchen.*door\s*frame""", RegexOption.IGNORE_CASE) to "Door Frame",
        Regex("""door\s*frame""", RegexOption.IGNORE_CASE) to "Door Frame",
        Regex("""main\s*gate|men\s*gate""", RegexOption.IGNORE_CASE) to "Main Gate",
        Regex("""store\s*room\s*door|\bdoor\b""", RegexOption.IGNORE_CASE) to "Door",

        Regex("""round.*dummy\s*box""", RegexOption.IGNORE_CASE) to "Round Dummy Box",
        Regex("""panel.*dummy\s*box""", RegexOption.IGNORE_CASE) to "Panel Dummy Box",
        Regex("""dummy\s*box""", RegexOption.IGNORE_CASE) to "Dummy Box",
        Regex("""open\s*box""", RegexOption.IGNORE_CASE) to "Open Box",
        Regex("""tv\s*unit\s*box|t\.?\s*v\.?\s*unit""", RegexOption.IGNORE_CASE) to "TV Unit Box",
        Regex("""stair.*gauge.*box.*trol+ey|trol+ey""", RegexOption.IGNORE_CASE) to "Trolley",
        Regex("""tandem\s*box|tendom\s*box""", RegexOption.IGNORE_CASE) to "Tandem Box",
        Regex("""stair.*gauge.*box""", RegexOption.IGNORE_CASE) to "Stair Gauge Box",
        Regex("""crock?e?ry\s*unit""", RegexOption.IGNORE_CASE) to "Crockery Unit",
        Regex("""kitchen\s*counter""", RegexOption.IGNORE_CASE) to "Kitchen Counter",

        Regex("""round.*ceiling""", RegexOption.IGNORE_CASE) to "Round Ceiling",
        Regex("""ceiling\s*outdoor|outdoor\s*ceiling""", RegexOption.IGNORE_CASE) to "Ceiling Outdoor",
        Regex("""ceiling\s*support|ceiling.*soport""", RegexOption.IGNORE_CASE) to "Support",
        Regex("""ceiling""", RegexOption.IGNORE_CASE) to "Ceiling",

        Regex("""pelmet|polmet""", RegexOption.IGNORE_CASE) to "Pelmet",
        Regex("""drawer|drower""", RegexOption.IGNORE_CASE) to "Drawer",
        Regex("""round.*partition""", RegexOption.IGNORE_CASE) to "Round Partition",
        Regex("""partition""", RegexOption.IGNORE_CASE) to "Partition",
        Regex("""support|soport""", RegexOption.IGNORE_CASE) to "Support",
        Regex("""\bpanel\b""", RegexOption.IGNORE_CASE) to "Panel"
    )

    fun classify(description: String): String {
        val cleaned = normalizeSpelling(description).trim()
        if (cleaned.isEmpty()) return "Uncategorized"
        for ((regex, label) in TYPE_RULES) {
            if (regex.containsMatchIn(cleaned)) return label
        }
        // Fallback: Title-cased trimmed description (strip parenthetical suffixes if any)
        val base = cleaned.replace(Regex("""\([^)]*\)"""), "").trim().ifEmpty { cleaned }
        return base.split(Regex("\\s+")).joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.titlecase() }
        }
    }

    /**
     * Builds rate groups keyed by (itemType, unit) for the Rates screen.
     */
    fun buildRateGroups(computedBill: ComputedBill): List<RateGroup> {
        val grouped = linkedMapOf<String, MutableList<ComputedRow>>()
        for (cr in computedBill.rows) {
            if (cr.row.isHeading) continue
            val key = "${cr.itemType.lowercase()}|${cr.unit.name}"
            grouped.getOrPut(key) { mutableListOf() }.add(cr)
        }

        return grouped.values.map { list ->
            val first = list.first()
            val nonOverriddenRates = list.filter { !it.row.isRateOverridden && it.row.rate != null }
                .mapNotNull { it.row.rate }
            val commonRate: BigDecimal? = nonOverriddenRates.groupingBy { it }
                .eachCount()
                .maxByOrNull { it.value }?.key
                ?: list.firstNotNullOfOrNull { it.row.rate }

            RateGroup(
                itemType = first.itemType,
                unit = first.unit,
                lineCount = list.size,
                overriddenCount = list.count { it.row.isRateOverridden },
                currentRate = commonRate,
                sampleDescriptions = list.map { it.effectiveDescription }.filter { it.isNotBlank() }.distinct().take(3)
            )
        }.sortedWith(compareBy({ it.unit.ordinal }, { it.itemType }))
    }

    /**
     * Fixes common handwritten notebook OCR misspellings while keeping meaning identical.
     */
    fun normalizeSpelling(input: String): String {
        var text = input.trim()
        val replacements = listOf(
            Regex("""\bkichen\b""", RegexOption.IGNORE_CASE) to "Kitchen",
            Regex("""\bsoport\b|\bsuport\b""", RegexOption.IGNORE_CASE) to "support",
            Regex("""\bdomy\b|\bdumy\b""", RegexOption.IGNORE_CASE) to "dummy",
            Regex("""\bdor\b""", RegexOption.IGNORE_CASE) to "door",
            Regex("""\bmengate\b|\bmen\s+gate\b""", RegexOption.IGNORE_CASE) to "Main gate",
            Regex("""\bcrocry\b""", RegexOption.IGNORE_CASE) to "Crockery",
            Regex("""\btendom\b""", RegexOption.IGNORE_CASE) to "Tandem",
            Regex("""\btrolly\b""", RegexOption.IGNORE_CASE) to "Trolley",
            Regex("""\bdrower\b""", RegexOption.IGNORE_CASE) to "Drawer",
            Regex("""\bflor\b""", RegexOption.IGNORE_CASE) to "Floor",
            Regex("""\bdaughtor\b""", RegexOption.IGNORE_CASE) to "Daughter",
            Regex("""\bpolmet\b""", RegexOption.IGNORE_CASE) to "Pelmet",
            Regex("""\bto\.?\s*v\.?\s*unit\b""", RegexOption.IGNORE_CASE) to "TV unit"
        )
        for ((regex, replacement) in replacements) {
            text = regex.replace(text, replacement)
        }
        return text
    }

    /**
     * Suggests common NK Wood Work room headings.
     */
    val COMMON_HEADINGS = listOf(
        "Ground Floor",
        "Ground Floor - Living room",
        "Pooja Room",
        "Kitchen",
        "Master Bedroom",
        "Daughter Bedroom",
        "Terrace Living Room",
        "Outdoor",
        "Rework",
        "Store Room"
    )
}
