package com.example.engine

import com.example.model.NormalizationLog

object MedicalNormalizer {

    private val medicalAcronyms: Map<String, String> = mapOf(
        "IV" to "I V",
        "IVT" to "I V T",
        "IVP" to "I V push",
        "PICC" to "P-I-C-C",
        "CVAD" to "C-V-A-D",
        "TPN" to "T-P-N",
        "SVC" to "S-V-C",
        "ABG" to "A-B-G",
        "CBC" to "C-B-C",
        "CNS" to "C-N-S",
        "TBI" to "T-B-I",
        "ECG" to "E-C-G",
        "EKG" to "E-K-G",
        "CVP" to "C-V-P",
        "ICU" to "I-C-U",
        "NICU" to "N-I-C-U",
        "PICU" to "P-I-C-U",
        "D5W" to "D 5 W",
        "D10W" to "D 10 W",
        "D5NS" to "D 5 normal saline",
        "NS" to "normal saline",
        "NaCl" to "sodium chloride",
        "KCl" to "potassium chloride",
        "BP" to "B-P",
        "WBC" to "W-B-C",
        "RBC" to "R-B-C",
        "CSF" to "C-S-F",
        "IM" to "I M",
        "SC" to "subcutaneous",
        "SubQ" to "subcutaneous",
        "PRN" to "P-R-N",
        "NPO" to "N-P-O"
    )

    private val gaugeRegex = Regex("""\b(1[0-9]|2[0-8])\s*G\b""")
    private val rangeGttRegex = Regex("""\b(\d+(?:\.\d+)?)\s*(?:–|-)\s*(\d+(?:\.\d+)?)\s*gtt[s]?/m[Ll]\b""")
    private val unitReplacements: List<Pair<Regex, String>> = listOf(
        Regex("""\bgtt[s]?/m[Ll]\b""") to "drops per milliliter",
        Regex("""\bgtt[s]?/min\b""") to "drops per minute",
        Regex("""\bm[Ll]/hr\b|\bm[Ll]/h\b""", RegexOption.IGNORE_CASE) to "milliliters per hour",
        Regex("""\bm[Ll]/kg\b""", RegexOption.IGNORE_CASE) to "milliliters per kilogram",
        Regex("""\bmg/d[Ll]\b""", RegexOption.IGNORE_CASE) to "milligrams per deciliter",
        Regex("""\bmEq/[Ll]\b""", RegexOption.IGNORE_CASE) to "milliequivalents per liter",
        Regex("""\bmm\s*Hg\b|\bmmHg\b""", RegexOption.IGNORE_CASE) to "millimeters of mercury",
        Regex("""(\d+)\s*m[Ll]\b""") to "$1 milliliters",
        Regex("""(\d+)\s*(?:mcg|µg)\b""") to "$1 micrograms",
        Regex("""(\d+)\s*mg\b""") to "$1 milligrams",
        Regex("""(\d+)\s*kg\b""") to "$1 kilograms"
    )
    private val multRegex = Regex("""(\d+(?:\.\d+)?(?:\s+[a-zA-Z]+){0,4})\s*[×*]\s*(\d+(?:\.\d+)?(?:\s+[a-zA-Z]+){0,4})""")
    private val equalsRegex = Regex("""(\s+)=\s+(\d+)""")
    private val rangeRegex = Regex("""\b(\d+)\s*[–—]\s*(\d+)\b""")

    private val acronymRegexes: List<Pair<Regex, String>> = medicalAcronyms.map { (acronym, spoken) ->
        Regex("""\b${Regex.escape(acronym)}\b""") to spoken
    }

    fun normalizeMedicalUnitsAndFormulas(text: String): Pair<String, List<NormalizationLog>> {
        val logs = mutableListOf<NormalizationLog>()
        var current = text

        if (gaugeRegex.containsMatchIn(current)) {
            current = gaugeRegex.replace(current, "$1 gauge")
            logs += NormalizationLog(
                rule = "catheter_gauge",
                desc = "Expanded needle/catheter gauge notation (e.g. 20G -> 20 gauge)"
            )
        }

        if (rangeGttRegex.containsMatchIn(current)) {
            current = rangeGttRegex.replace(current, "$1 to $2 drops per milliliter")
            logs += NormalizationLog(
                rule = "drip_rate_range",
                desc = "Expanded drip rate range (gtt/mL -> drops per milliliter)"
            )
        }

        var unitApplied = false
        for ((pattern, replacement) in unitReplacements) {
            if (pattern.containsMatchIn(current)) {
                current = pattern.replace(current, replacement)
                unitApplied = true
            }
        }
        if (unitApplied) {
            logs += NormalizationLog(
                rule = "medical_units",
                desc = "Expanded clinical dosage & flow-rate units for clear pronunciation"
            )
        }

        if (multRegex.containsMatchIn(current)) {
            current = multRegex.replace(current, "$1 multiplied by $2")
            logs += NormalizationLog(
                rule = "math_multiplication",
                desc = "Spoken multiplication sign in clinical formulas"
            )
        }

        if (equalsRegex.containsMatchIn(current)) {
            current = equalsRegex.replace(current, "$1equals $2")
            logs += NormalizationLog(
                rule = "math_equals",
                desc = "Spoken equals sign in calculation"
            )
        }

        if (rangeRegex.containsMatchIn(current)) {
            current = rangeRegex.replace(current, "$1 to $2")
        }

        var acronymExpanded = false
        for ((pattern, spoken) in acronymRegexes) {
            if (pattern.containsMatchIn(current)) {
                current = pattern.replace(current, spoken)
                acronymExpanded = true
            }
        }
        if (acronymExpanded) {
            logs += NormalizationLog(
                rule = "medical_acronyms",
                desc = "Spaced medical acronyms (IV, PICC, TPN, ECG, etc.) for crisp phonation"
            )
        }

        return current to logs
    }
}
