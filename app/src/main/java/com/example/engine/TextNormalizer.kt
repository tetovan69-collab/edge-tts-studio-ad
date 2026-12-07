package com.example.engine

import com.example.model.NormalizationLog
import com.example.model.TtsMode

object TextNormalizer {

    private val crlfRegex = Regex("""\r\n?""")
    private val invisibleCharsRegex = Regex("""[\u200B-\u200D\uFEFF\u00AD]""")
    private val trailingBackslashRegex = Regex("""\\\s*$""", RegexOption.MULTILINE)
    private val escapedMarkdownRegex = Regex("""\\([.*_#~`\\-])""")
    private val markdownLinkRegex = Regex("""\[([^\]]+)\]\([^)]+\)""")
    private val markdownHeaderRegex = Regex("""^[ \t]*#{1,6}[ \t]+""", RegexOption.MULTILINE)
    private val codeBlockRegex = Regex("""```(?:[a-zA-Z0-9_-]+)?\n([\s\S]*?)```""")
    private val inlineCodeRegex = Regex("""`([^`]+)`""")
    private val markdownEmphasisRegex = Regex("""[*_~]{1,3}([^*\n_~]+)[*_~]{1,3}""")
    private val horizontalRuleRegex = Regex("""^[ \t]*[-=_*~]{3,}[ \t]*$""", RegexOption.MULTILINE)
    private val tableDividerRegex = Regex("""^[ \t]*\|?[-:| ]+\|[ \t]*$""", RegexOption.MULTILINE)
    private val tableStartPipeRegex = Regex("""^[ \t]*\|[ \t]*""", RegexOption.MULTILINE)
    private val tableEndPipeRegex = Regex("""[ \t]*\|[ \t]*$""", RegexOption.MULTILINE)
    private val tableMidPipeRegex = Regex("""[ \t]*\|[ \t]*""")
    private val arrowRegex = Regex("""[ \t]*(?:→|->|-->|=>|⇒|➜|➔|↳)[ \t]*""")
    private val bulletPrefixRegex = Regex("""^[ \t]*(?:•|○|■|\*|-|\+)[ \t]+""", RegexOption.MULTILINE)
    private val unitSpacingRegex = Regex("""(\d+)\s*(mg|mcg|ml|kg|cm|mm|mmHg|bpm|mmol|mol|km|m|s|min|hr|h)\b""", RegexOption.IGNORE_CASE)
    private val multiSpaceRegex = Regex("""[ \t]+""")
    private val multiNewlineRegex = Regex("""\n{3,}""")

    fun normalize(rawText: String, mode: TtsMode): Pair<String, List<NormalizationLog>> {
        if (rawText.isBlank()) return "" to emptyList()

        val logs = mutableListOf<NormalizationLog>()
        var current = crlfRegex.replace(rawText, "\n")
        current = invisibleCharsRegex.replace(current, "")

        if (trailingBackslashRegex.containsMatchIn(current)) {
            current = trailingBackslashRegex.replace(current, "")
            logs += NormalizationLog(
                rule = "trailing_backslashes",
                desc = "Removed Markdown manual line-break backslashes"
            )
        }

        if (escapedMarkdownRegex.containsMatchIn(current)) {
            current = escapedMarkdownRegex.replace(current, "$1")
            logs += NormalizationLog(
                rule = "escaped_characters",
                desc = "Unescaped Markdown characters (e.g. 1\\. -> 1.)"
            )
        }

        if (markdownLinkRegex.containsMatchIn(current)) {
            current = markdownLinkRegex.replace(current, "$1")
            logs += NormalizationLog(
                rule = "markdown_links",
                desc = "Extracted readable label from Markdown links"
            )
        }

        if (markdownHeaderRegex.containsMatchIn(current)) {
            current = markdownHeaderRegex.replace(current, "")
            logs += NormalizationLog(
                rule = "markdown_headers",
                desc = "Cleaned Markdown header prefixes (#)"
            )
        }

        if (codeBlockRegex.containsMatchIn(current)) {
            current = codeBlockRegex.replace(current, "$1")
            logs += NormalizationLog(
                rule = "code_blocks",
                desc = "Unwrapped Markdown code blocks for speech"
            )
        }

        if (inlineCodeRegex.containsMatchIn(current)) {
            current = inlineCodeRegex.replace(current, "$1")
            logs += NormalizationLog(
                rule = "inline_code",
                desc = "Stripped backticks around inline terms"
            )
        }

        if (markdownEmphasisRegex.containsMatchIn(current)) {
            current = markdownEmphasisRegex.replace(current, "$1")
            logs += NormalizationLog(
                rule = "markdown_emphasis",
                desc = "Removed bold, italic, and strikethrough markers"
            )
        }

        if (horizontalRuleRegex.containsMatchIn(current)) {
            current = horizontalRuleRegex.replace(current, "\n")
            logs += NormalizationLog(
                rule = "horizontal_rules",
                desc = "Removed decorative horizontal divider lines"
            )
        }

        if (tableDividerRegex.containsMatchIn(current)) {
            current = tableDividerRegex.replace(current, "")
            logs += NormalizationLog(
                rule = "table_dividers",
                desc = "Removed Markdown table alignment rows"
            )
        }

        if (tableStartPipeRegex.containsMatchIn(current) || tableMidPipeRegex.containsMatchIn(current)) {
            current = tableStartPipeRegex.replace(current, "")
            current = tableEndPipeRegex.replace(current, "")
            current = tableMidPipeRegex.replace(current, ", ")
            logs += NormalizationLog(
                rule = "table_pipes",
                desc = "Converted Markdown table columns into spoken pauses"
            )
        }

        if (mode != TtsMode.STRUCTURED_MEDICAL) {
            if (arrowRegex.containsMatchIn(current)) {
                current = arrowRegex.replace(current, ", ")
                logs += NormalizationLog(
                    rule = "visual_arrows",
                    desc = "Converted visual arrows (→, ⇒, ->) into natural spoken pauses"
                )
            }
            if (bulletPrefixRegex.containsMatchIn(current)) {
                current = bulletPrefixRegex.replace(current, "")
                logs += NormalizationLog(
                    rule = "bullet_symbols",
                    desc = "Stripped bullet symbols while preserving list structure"
                )
            }
        }

        if (mode == TtsMode.STRUCTURED_MEDICAL) {
            val (medNormalized, medLogs) = MedicalNormalizer.normalizeMedicalUnitsAndFormulas(current)
            current = medNormalized
            logs += medLogs
        }

        current = unitSpacingRegex.replace(current, "$1 $2")
        current = current
            .replace('“', '"')
            .replace('”', '"')
            .replace('‘', '\'')
            .replace('’', '\'')

        current = multiSpaceRegex.replace(current, " ")
        current = multiNewlineRegex.replace(current, "\n\n")
        current = current.trim()

        return current to logs
    }
}
