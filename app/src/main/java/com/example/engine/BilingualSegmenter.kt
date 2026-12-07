package com.example.engine

import com.example.model.CompletenessStats
import com.example.model.LineManifest
import com.example.model.NormalizationPreview
import com.example.model.PacingStyle
import com.example.model.SegmentLanguage
import com.example.model.TextSegment
import com.example.model.TtsMode

object BilingualSegmenter {

    private val arabicLettersRegex = Regex(
        """[\u0621-\u064A\u0671-\u06D3\u0660-\u0669\u06F0-\u06F9\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]"""
    )
    private val latinLettersRegex = Regex("""[a-zA-Z0-9]""")
    private val arrowRegex = Regex("""[ \t]*(?:→|->|-->|⇒|➜|➔|↳)[ \t]*""")
    private val bulletStartRegex = Regex("""^(?:→|->|-->|⇒|➜|➔|•|○|■|\*|-|\+)[ \t]+""")
    private val headingStartRegex = Regex("""^(?:[0-9]+\.|\b[A-Z0-9\s,\-()]+\b)(?:[ \t]*(?:→|->)[ \t]*)?""")
    private val tokenRegex = Regex("""(\s+|[^\s\w]+|[\w]+)""")
    private val sentenceDelimRegex = Regex("""([.!?؟؛\n]+(?:\s+|$))""")
    private val sfxBracketRegex = Regex("""\[([^\[\]\r\n]{1,48})\]""")

    private data class InlineSegmentPiece(
        val text: String,
        val sfxInnerTag: String? = null
    )

    private fun splitPreservingSfxTokens(input: String): List<InlineSegmentPiece> {
        if (input.isEmpty()) return emptyList()
        val pieces = mutableListOf<InlineSegmentPiece>()
        var lastIdx = 0
        for (match in sfxBracketRegex.findAll(input)) {
            if (match.range.first > lastIdx) {
                val before = input.substring(lastIdx, match.range.first)
                if (before.isNotBlank()) {
                    pieces += InlineSegmentPiece(text = before, sfxInnerTag = null)
                }
            }
            val inner = match.groupValues[1].trim()
            if (inner.isNotEmpty()) {
                pieces += InlineSegmentPiece(text = "[${inner}]", sfxInnerTag = inner)
            }
            lastIdx = match.range.last + 1
        }
        if (lastIdx < input.length) {
            val tail = input.substring(lastIdx)
            if (tail.isNotBlank()) {
                pieces += InlineSegmentPiece(text = tail, sfxInnerTag = null)
            }
        }
        return pieces
    }

    private fun buildSfxSegment(
        index: Int,
        rawBracketText: String,
        innerTag: String,
        lineNumber: Int?
    ): TextSegment {
        val resolved = SfxCatalog.resolveTag(innerTag)
        val cleanText = rawBracketText.trim()
        return TextSegment(
            index = index,
            text = cleanText,
            language = SegmentLanguage.EN,
            voice = "SFX · ${resolved.displayLabel}",
            wordCount = 0,
            charCount = cleanText.length,
            lineNumber = lineNumber,
            segmentType = TextSegment.TYPE_SFX,
            isSpeakable = false,
            skipReason = null,
            sfxTag = innerTag
        )
    }

    fun isSpeakableText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        var index = 0
        while (index < trimmed.length) {
            val codePoint = trimmed.codePointAt(index)
            val type = Character.getType(codePoint)
            val isLetterOrDigit = type == Character.UPPERCASE_LETTER.toInt() ||
                type == Character.LOWERCASE_LETTER.toInt() ||
                type == Character.TITLECASE_LETTER.toInt() ||
                type == Character.MODIFIER_LETTER.toInt() ||
                type == Character.OTHER_LETTER.toInt() ||
                type == Character.DECIMAL_DIGIT_NUMBER.toInt() ||
                type == Character.LETTER_NUMBER.toInt() ||
                type == Character.OTHER_NUMBER.toInt()
            if (isLetterOrDigit) return true
            index += Character.charCount(codePoint)
        }
        return false
    }

    fun splitMixedSentence(sentence: String): List<Pair<String, String>> {
        val trimmed = sentence.trim()
        if (trimmed.isEmpty()) return emptyList()

        val hasAr = arabicLettersRegex.containsMatchIn(trimmed)
        val hasEn = latinLettersRegex.containsMatchIn(trimmed)

        if (hasAr && !hasEn) return listOf(trimmed to "ar")
        if (hasEn && !hasAr) return listOf(trimmed to "en")
        if (!hasAr && !hasEn) return listOf(trimmed to "neutral")

        val tokens = tokenRegex.findAll(trimmed).map { it.value }.toList()
        val spans = mutableListOf<Pair<String, String>>()
        val currentText = StringBuilder()
        var currentLang = ""

        for (token in tokens) {
            val tokenHasAr = arabicLettersRegex.containsMatchIn(token)
            val tokenHasEn = latinLettersRegex.containsMatchIn(token)
            val tokenLang = when {
                tokenHasAr -> "ar"
                tokenHasEn -> "en"
                else -> "neutral"
            }

            if (tokenLang == "neutral") {
                currentText.append(token)
            } else if (currentLang.isEmpty()) {
                currentLang = tokenLang
                currentText.append(token)
            } else if (currentLang == tokenLang) {
                currentText.append(token)
            } else {
                val finalized = currentText.toString().trim()
                if (finalized.isNotEmpty()) {
                    spans += finalized to currentLang
                }
                currentText.clear()
                currentText.append(token)
                currentLang = tokenLang
            }
        }

        val tail = currentText.toString().trim()
        if (tail.isNotEmpty()) {
            spans += tail to (currentLang.ifEmpty { "en" })
        }

        val consolidated = mutableListOf<Pair<String, String>>()
        for ((spanText, spanLang) in spans) {
            if (!isSpeakableText(spanText)) {
                if (consolidated.isNotEmpty()) {
                    val (prevText, prevLang) = consolidated.last()
                    consolidated[consolidated.lastIndex] = "$prevText $spanText" to prevLang
                } else {
                    consolidated += spanText to spanLang
                }
            } else {
                if (consolidated.isNotEmpty() && !isSpeakableText(consolidated.last().first)) {
                    val (prevPunct, _) = consolidated.removeAt(consolidated.lastIndex)
                    consolidated += "$prevPunct $spanText" to spanLang
                } else {
                    consolidated += spanText to spanLang
                }
            }
        }
        return consolidated
    }

    private data class MedicalExtractedPiece(
        val text: String,
        val langCode: String,
        val itemType: String,
        val sfxTag: String? = null
    )

    private fun parseStructuredMedicalLine(
        rawLine: String,
        lineNumber: Int
    ): Pair<List<MedicalExtractedPiece>, LineManifest> {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            return emptyList<MedicalExtractedPiece>() to LineManifest(
                lineNumber = lineNumber,
                rawText = rawLine,
                cleanedLine = "",
                hasEnglish = false,
                hasArabic = false,
                isHeading = false,
                isBullet = false,
                segmentCount = 0
            )
        }

        val isBullet = bulletStartRegex.containsMatchIn(trimmed) || trimmed.startsWith("→")
        val isHeading = headingStartRegex.containsMatchIn(trimmed) && !isBullet
        val itemType = when {
            isHeading -> "heading"
            isBullet -> "bullet"
            else -> "subitem"
        }

        val rawParts = arrowRegex.split(trimmed).map { it.trim() }.filter { it.isNotEmpty() }
        val extracted = mutableListOf<MedicalExtractedPiece>()
        var pendingPunct = ""

        for (part in rawParts) {
            val cleanPartText = part.trimStart('•', '○', '■', '*', '-', '+', ' ').trim()
            if (cleanPartText.isEmpty()) continue

            val inlinePieces = splitPreservingSfxTokens(cleanPartText)
            for (piece in inlinePieces) {
                if (piece.sfxInnerTag != null) {
                    if (pendingPunct.isNotBlank()) {
                        if (extracted.isNotEmpty() && extracted.last().sfxTag == null) {
                            val prev = extracted.last()
                            extracted[extracted.lastIndex] = prev.copy(
                                text = (prev.text + " " + pendingPunct.trim()).trim()
                            )
                        }
                        pendingPunct = ""
                    }
                    extracted += MedicalExtractedPiece(
                        text = piece.text,
                        langCode = "sfx",
                        itemType = TextSegment.TYPE_SFX,
                        sfxTag = piece.sfxInnerTag
                    )
                    continue
                }

                val pieceText = piece.text.trim()
                if (pieceText.isEmpty()) continue

                val partHasAr = arabicLettersRegex.containsMatchIn(pieceText)
                val partHasEn = latinLettersRegex.containsMatchIn(pieceText)

                if (!isSpeakableText(pieceText)) {
                    if (extracted.isNotEmpty() && extracted.last().sfxTag == null) {
                        val prev = extracted.last()
                        extracted[extracted.lastIndex] = prev.copy(
                            text = prev.text.trimEnd('.') + pieceText
                        )
                    } else {
                        pendingPunct += "$pieceText "
                    }
                    continue
                }

                val withPunct = (pendingPunct + pieceText).trim()
                pendingPunct = ""

                if (partHasAr && partHasEn) {
                    val subSpans = splitMixedSentence(withPunct)
                    for ((subText, subLang) in subSpans) {
                        var cleanSub = subText.trim()
                        if (!isSpeakableText(cleanSub)) {
                            if (extracted.isNotEmpty() && extracted.last().sfxTag == null) {
                                val prev = extracted.last()
                                extracted[extracted.lastIndex] = prev.copy(
                                    text = prev.text.trimEnd('.') + cleanSub
                                )
                            }
                            continue
                        }
                        if (!cleanSub.endsWith('.') && !cleanSub.endsWith(':') && !cleanSub.endsWith('؟') &&
                            !cleanSub.endsWith('!') && !cleanSub.endsWith('؛') && !cleanSub.endsWith(',')
                        ) {
                            cleanSub += "."
                        }
                        extracted += MedicalExtractedPiece(
                            text = cleanSub,
                            langCode = if (subLang == "ar") "ar" else "en",
                            itemType = itemType
                        )
                    }
                } else {
                    val lang = if (partHasAr) "ar" else "en"
                    var finalPart = withPunct
                    if (!finalPart.endsWith('.') && !finalPart.endsWith(':') && !finalPart.endsWith('؟') &&
                        !finalPart.endsWith('!') && !finalPart.endsWith('؛') && !finalPart.endsWith(',')
                    ) {
                        finalPart += "."
                    }
                    extracted += MedicalExtractedPiece(
                        text = finalPart,
                        langCode = lang,
                        itemType = itemType
                    )
                }
            }
        }

        val manifest = LineManifest(
            lineNumber = lineNumber,
            rawText = rawLine,
            cleanedLine = trimmed,
            hasEnglish = latinLettersRegex.containsMatchIn(trimmed),
            hasArabic = arabicLettersRegex.containsMatchIn(trimmed),
            isHeading = isHeading,
            isBullet = isBullet,
            segmentCount = extracted.size
        )

        return extracted to manifest
    }

    private fun consolidateDanglingSegments(segments: List<TextSegment>): List<TextSegment> {
        if (segments.isEmpty()) return emptyList()
        val result = mutableListOf<TextSegment>()

        for (seg in segments) {
            if (seg.isSfx) {
                result += seg
            } else if (!seg.isSpeakable) {
                if (result.isNotEmpty() && !result.last().isSfx && result.last().isSpeakable) {
                    val prev = result.last()
                    val mergedText = (prev.text.trimEnd('.') + " " + seg.text).trim()
                    result[result.lastIndex] = prev.copy(
                        text = mergedText,
                        charCount = mergedText.length,
                        wordCount = mergedText.split(Regex("""\s+""")).count { it.isNotEmpty() }
                    )
                } else {
                    result += seg
                }
            } else {
                if (result.isNotEmpty() && !result.last().isSfx && !result.last().isSpeakable) {
                    val punctSeg = result.removeAt(result.lastIndex)
                    val mergedText = (punctSeg.text + " " + seg.text).trim()
                    result += seg.copy(
                        text = mergedText,
                        charCount = mergedText.length,
                        wordCount = mergedText.split(Regex("""\s+""")).count { it.isNotEmpty() }
                    )
                } else {
                    result += seg
                }
            }
        }

        return result.mapIndexed { idx, segment -> segment.copy(index = idx) }
    }

    fun buildPreview(
        rawText: String,
        mode: TtsMode,
        pacing: PacingStyle,
        arVoice: String,
        enVoice: String,
        maxChunkChars: Int = 500
    ): NormalizationPreview {
        val (normalizedText, logs) = TextNormalizer.normalize(rawText, mode)
        if (normalizedText.isBlank()) {
            return NormalizationPreview(
                normalizedText = "",
                logs = logs,
                segments = emptyList(),
                completenessStats = CompletenessStats(0, 0, 0, 100.0, 0, 0, 0, pacing),
                manifests = emptyList()
            )
        }

        if (mode == TtsMode.STRUCTURED_MEDICAL) {
            val rawLines = normalizedText.split('\n')
            val segments = mutableListOf<TextSegment>()
            val manifests = mutableListOf<LineManifest>()
            var meaningfulLines = 0
            var processedLines = 0

            rawLines.forEachIndexed { zeroIdx, line ->
                if (line.isBlank()) return@forEachIndexed
                meaningfulLines++
                val (lineSpans, manifest) = parseStructuredMedicalLine(line, zeroIdx + 1)
                if (lineSpans.isNotEmpty()) processedLines++
                manifests += manifest

                for (piece in lineSpans) {
                    if (piece.sfxTag != null) {
                        segments += buildSfxSegment(
                            index = segments.size,
                            rawBracketText = piece.text,
                            innerTag = piece.sfxTag,
                            lineNumber = zeroIdx + 1
                        )
                        continue
                    }
                    val spanText = piece.text
                    if (spanText.isBlank()) continue
                    val speakable = isSpeakableText(spanText)
                    val lang = if (piece.langCode == "ar") SegmentLanguage.AR else SegmentLanguage.EN
                    val voice = if (lang == SegmentLanguage.AR) arVoice else enVoice
                    segments += TextSegment(
                        index = segments.size,
                        text = spanText,
                        language = lang,
                        voice = voice,
                        wordCount = spanText.split(Regex("""\s+""")).count { it.isNotEmpty() },
                        charCount = spanText.length,
                        lineNumber = zeroIdx + 1,
                        segmentType = piece.itemType,
                        isSpeakable = speakable,
                        skipReason = if (speakable) null else "non_speakable_punctuation"
                    )
                }
            }

            val consolidated = consolidateDanglingSegments(segments)
            val pct = if (meaningfulLines == 0) 100.0 else ((processedLines.toDouble() / meaningfulLines) * 1000.0).toInt() / 10.0
            val stats = CompletenessStats(
                totalSourceLines = rawLines.size,
                meaningfulLines = meaningfulLines,
                processedLines = processedLines,
                completenessPercentage = pct,
                totalChunksGenerated = consolidated.size,
                speakableChunksCount = consolidated.count { it.isSpeakable },
                skippedChunksCount = consolidated.count { !it.isSpeakable && !it.isSfx },
                pacingStyle = pacing
            )

            return NormalizationPreview(
                normalizedText = normalizedText,
                logs = logs,
                segments = consolidated,
                completenessStats = stats,
                manifests = manifests
            )
        }

        // General modes: AUTO, ARABIC_ONLY, ENGLISH_ONLY
        val lines = normalizedText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        data class GeneralSpan(val text: String, val lang: String, val lineNumber: Int, val sfxTag: String? = null)
        val rawSpans = mutableListOf<GeneralSpan>()

        lines.forEachIndexed { lineIdx, line ->
            val lineNum = lineIdx + 1
            val inlinePieces = splitPreservingSfxTokens(line)
            for (piece in inlinePieces) {
                if (piece.sfxInnerTag != null) {
                    rawSpans += GeneralSpan(
                        text = piece.text,
                        lang = "sfx",
                        lineNumber = lineNum,
                        sfxTag = piece.sfxInnerTag
                    )
                } else {
                    val plain = piece.text.trim()
                    if (plain.isEmpty()) continue
                    val langPieces = when (mode) {
                        TtsMode.ARABIC_ONLY -> listOf(plain to "ar")
                        TtsMode.ENGLISH_ONLY -> listOf(plain to "en")
                        else -> splitMixedSentence(plain)
                    }
                    langPieces.forEach { (spanTxt, langCode) ->
                        rawSpans += GeneralSpan(
                            text = spanTxt,
                            lang = langCode,
                            lineNumber = lineNum,
                            sfxTag = null
                        )
                    }
                }
            }
        }

        val sizedSpans = mutableListOf<GeneralSpan>()
        for (span in rawSpans) {
            if (span.sfxTag != null) {
                sizedSpans += span
                continue
            }
            val clean = span.text.trim()
            if (clean.length > maxChunkChars) {
                val parts = splitKeepingDelimiters(clean, sentenceDelimRegex)
                val buffer = StringBuilder()
                for (part in parts) {
                    if (part.isEmpty()) continue
                    if (buffer.length + part.length <= maxChunkChars) {
                        buffer.append(part)
                    } else {
                        val bStr = buffer.toString().trim()
                        if (bStr.isNotEmpty()) sizedSpans += span.copy(text = bStr)
                        buffer.clear()
                        buffer.append(part)
                    }
                }
                val tail = buffer.toString().trim()
                if (tail.isNotEmpty()) sizedSpans += span.copy(text = tail)
            } else {
                sizedSpans += span.copy(text = clean)
            }
        }

        val segments = mutableListOf<TextSegment>()
        for (span in sizedSpans) {
            if (span.sfxTag != null) {
                segments += buildSfxSegment(
                    index = segments.size,
                    rawBracketText = span.text,
                    innerTag = span.sfxTag,
                    lineNumber = span.lineNumber
                )
                continue
            }
            val clean = span.text.trim()
            if (clean.isEmpty()) continue
            val speakable = isSpeakableText(clean)
            val resolvedLang = when (mode) {
                TtsMode.ARABIC_ONLY -> SegmentLanguage.AR
                TtsMode.ENGLISH_ONLY -> SegmentLanguage.EN
                else -> if (span.lang == "ar") SegmentLanguage.AR else SegmentLanguage.EN
            }
            val voice = if (resolvedLang == SegmentLanguage.AR) arVoice else enVoice
            segments += TextSegment(
                index = segments.size,
                text = clean,
                language = resolvedLang,
                voice = voice,
                wordCount = clean.split(Regex("""\s+""")).count { it.isNotEmpty() },
                charCount = clean.length,
                lineNumber = span.lineNumber,
                isSpeakable = speakable,
                skipReason = if (speakable) null else "non_speakable_punctuation"
            )
        }

        val consolidated = consolidateDanglingSegments(segments)
        val stats = CompletenessStats(
            totalSourceLines = lines.size,
            meaningfulLines = lines.size,
            processedLines = lines.size,
            completenessPercentage = 100.0,
            totalChunksGenerated = consolidated.size,
            speakableChunksCount = consolidated.count { it.isSpeakable },
            skippedChunksCount = consolidated.count { !it.isSpeakable && !it.isSfx },
            pacingStyle = pacing
        )

        return NormalizationPreview(
            normalizedText = normalizedText,
            logs = logs,
            segments = consolidated,
            completenessStats = stats,
            manifests = emptyList()
        )
    }

    private fun splitKeepingDelimiters(input: String, regex: Regex): List<String> {
        val result = mutableListOf<String>()
        var lastIndex = 0
        for (match in regex.findAll(input)) {
            if (match.range.first > lastIndex) {
                result += input.substring(lastIndex, match.range.first)
            }
            result += match.value
            lastIndex = match.range.last + 1
        }
        if (lastIndex < input.length) {
            result += input.substring(lastIndex)
        }
        return result
    }
}
