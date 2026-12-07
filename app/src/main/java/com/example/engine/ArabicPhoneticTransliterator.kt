package com.example.engine

/**
 * Last-resort Arabic-to-English Phonetic Transliterator designed specifically for
 * English (Locale.US) TextToSpeech engines when both cloud TTS and local Arabic TTS are unavailable.
 *
 * Avoids IPA symbols or diacritics that cause English TTS engines to spell out letters,
 * preferring pronounceable English syllable combinations and smooth epenthetic vowels for
 * undiacritized Arabic consonant clusters.
 */
object ArabicPhoneticTransliterator {

    private val arabicBlockRegex = Regex("""[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]+""")
    private val diacritics = setOf(
        '\u064B', // Fathatan
        '\u064C', // Dammatan
        '\u064D', // Kasratan
        '\u064E', // Fatha
        '\u064F', // Damma
        '\u0650', // Kasra
        '\u0651', // Shadda
        '\u0652', // Sukun
        '\u0653', // Maddah above
        '\u0654', // Hamza above
        '\u0655', // Hamza below
        '\u0656', // Subscript alef
        '\u0670'  // Superscript alef
    )

    private val consonantMap = mapOf(
        'ب' to "b",
        'ت' to "t",
        'ث' to "th",
        'ج' to "j",
        'ح' to "h",
        'خ' to "kh",
        'د' to "d",
        'ذ' to "th",
        'ر' to "r",
        'ز' to "z",
        'س' to "s",
        'ش' to "sh",
        'ص' to "s",
        'ض' to "d",
        'ط' to "t",
        'ظ' to "z",
        'ع' to "a",
        'غ' to "gh",
        'ف' to "f",
        'ق' to "k",
        'ك' to "k",
        'ل' to "l",
        'م' to "m",
        'ن' to "n",
        'ه' to "h",
        'ء' to "a",
        'ئ' to "y",
        'ؤ' to "w",
        // Persian / extended letters occasionally appearing in medical loanwords
        'پ' to "p",
        'چ' to "ch",
        'ژ' to "zh",
        'گ' to "g",
        'ڤ' to "v"
    )

    fun transliterate(input: String): String {
        if (input.isBlank()) return "speech segment"

        val normalizedDigits = buildString(input.length) {
            for (ch in input) {
                when (ch) {
                    in '٠'..'٩' -> append('0' + (ch - '٠'))
                    in '۰'..'۹' -> append('0' + (ch - '۰'))
                    '،' -> append(", ")
                    '؛' -> append("; ")
                    '؟' -> append("? ")
                    else -> append(ch)
                }
            }
        }

        val replaced = arabicBlockRegex.replace(normalizedDigits) { match ->
            transliterateArabicWord(match.value)
        }

        // Collapse excess spaces and verify speakable Latin output remains
        val cleaned = replaced
            .replace(Regex("""\s+"""), " ")
            .trim()

        return if (cleaned.any { it.isLetterOrDigit() }) cleaned else "arabic text segment"
    }

    private fun transliterateArabicWord(rawWord: String): String {
        val word = rawWord.filter { it != '\u0640' } // strip tatweel (kashida)
        if (word.isEmpty()) return ""

        val stripped = word.filterNot { it in diacritics }
        if (stripped.all { it.isDigit() }) return stripped

        val out = StringBuilder()
        var idx = 0

        // Handle leading "ال" ("the") naturally as "al " unless standalone "ال"
        if (word.startsWith("ال") && stripped.length > 2) {
            out.append("al ")
            idx = 2
            while (idx < word.length && word[idx] in diacritics) {
                idx++
            }
        } else if (word.startsWith("وال") && stripped.length > 3) {
            out.append("wal ")
            idx = 3
            while (idx < word.length && word[idx] in diacritics) {
                idx++
            }
        } else if (word.startsWith("بال") && stripped.length > 3) {
            out.append("bil ")
            idx = 3
            while (idx < word.length && word[idx] in diacritics) {
                idx++
            }
        } else if (word.startsWith("لل") && stripped.length > 2) {
            out.append("lil ")
            idx = 2
            while (idx < word.length && word[idx] in diacritics) {
                idx++
            }
        }

        var consonantRun = 0
        var lastConsonant = ""

        while (idx < word.length) {
            val ch = word[idx]
            val next = word.getOrNull(idx + 1)

            when (ch) {
                // Diacritic marks
                '\u064E' -> { // Fatha
                    out.append("a")
                    consonantRun = 0
                }
                '\u0650' -> { // Kasra
                    out.append("i")
                    consonantRun = 0
                }
                '\u064F' -> { // Damma
                    out.append("u")
                    consonantRun = 0
                }
                '\u064B' -> { // Tanwin fath
                    out.append("an")
                    consonantRun = 0
                }
                '\u064D' -> { // Tanwin kasr
                    out.append("in")
                    consonantRun = 0
                }
                '\u064C' -> { // Tanwin damm
                    out.append("un")
                    consonantRun = 0
                }
                '\u0652' -> { // Sukun
                    consonantRun = 0
                }
                '\u0651' -> { // Shadda
                    if (lastConsonant.isNotEmpty() && lastConsonant.length == 1) {
                        out.append(lastConsonant)
                    }
                }
                in diacritics -> Unit

                // Vowels & Semivowels
                'ا', 'أ', 'آ', '\u0671' -> {
                    out.append("a")
                    consonantRun = 0
                    lastConsonant = ""
                }
                'إ' -> {
                    out.append("e")
                    consonantRun = 0
                    lastConsonant = ""
                }
                'ى' -> {
                    out.append("a")
                    consonantRun = 0
                    lastConsonant = ""
                }
                'ة' -> {
                    if (consonantRun > 0) out.append("ah") else out.append("ah")
                    consonantRun = 0
                    lastConsonant = ""
                }
                'و' -> {
                    val isWordStart = (idx == 0) || (out.isEmpty()) || (out.lastOrNull() == ' ')
                    if (isWordStart) {
                        out.append("wa")
                    } else if (next != null && next in setOf('\u064E', '\u0650', '\u064F', 'ا')) {
                        out.append("w")
                    } else {
                        out.append("oo")
                    }
                    consonantRun = 0
                    lastConsonant = ""
                }
                'ي' -> {
                    val isWordStart = (idx == 0) || (out.isEmpty()) || (out.lastOrNull() == ' ')
                    if (isWordStart) {
                        out.append("ya")
                    } else if (next != null && next in setOf('\u064E', '\u0650', '\u064F', 'ا', 'ة')) {
                        out.append("y")
                    } else {
                        out.append("ee")
                    }
                    consonantRun = 0
                    lastConsonant = ""
                }

                // Consonants
                else -> {
                    val mapped = consonantMap[ch]
                    if (mapped != null) {
                        val hasExplicitVowelNext = next != null && next in setOf(
                            '\u064E', '\u064F', '\u0650', '\u064B', '\u064C', '\u064D',
                            '\u0652', 'ا', 'أ', 'إ', 'آ', 'و', 'ي', 'ى', 'ة'
                        )
                        if (consonantRun >= 1 && mapped != "a") {
                            out.append("a")
                            consonantRun = 0
                        }
                        out.append(mapped)
                        if (mapped == "a") {
                            consonantRun = 0
                            lastConsonant = ""
                        } else {
                            consonantRun = if (hasExplicitVowelNext) 0 else consonantRun + 1
                            lastConsonant = mapped
                        }
                    } else if (ch in '٠'..'٩') {
                        out.append('0' + (ch - '٠'))
                        consonantRun = 0
                    } else if (ch in '۰'..'۹') {
                        out.append('0' + (ch - '۰'))
                        consonantRun = 0
                    }
                }
            }
            idx++
        }

        val rawResult = out.toString()
            .replace(Regex("""([aiu])\1{2,}"""), "$1$1")
            .trim()
        return rawResult.ifEmpty { "kalima" }
    }
}
