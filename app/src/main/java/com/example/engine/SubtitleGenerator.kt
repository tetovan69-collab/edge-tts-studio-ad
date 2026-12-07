package com.example.engine

import com.example.model.SubtitleCue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class TimedChunkInput(
    val segmentIndex: Int,
    val text: String,
    val durationMs: Long,
    val isSfx: Boolean = false
)

object SubtitleGenerator {

    const val DEFAULT_MAX_LINE_CHARS = 80

    fun buildSubtitleCues(
        timedChunks: List<TimedChunkInput>,
        interChunkPauseMs: Long = 0L
    ): List<SubtitleCue> {
        if (timedChunks.isEmpty()) return emptyList()
        val pauseMs = interChunkPauseMs.coerceAtLeast(0L)
        val cues = ArrayList<SubtitleCue>(timedChunks.size)
        var cursorMs = 0L
        var cueNumber = 1

        timedChunks.forEach { chunk ->
            val duration = chunk.durationMs.coerceAtLeast(1L)
            val startMs = cursorMs
            val endMs = startMs + duration
            if (!chunk.isSfx && chunk.text.isNotBlank()) {
                cues += SubtitleCue(
                    index = cueNumber++,
                    text = chunk.text.trim(),
                    startMs = startMs,
                    endMs = endMs
                )
            }
            cursorMs = endMs + pauseMs
        }
        return cues
    }

    fun formatSrtTimestamp(timeMs: Long): String {
        val safeMs = timeMs.coerceAtLeast(0L)
        val hours = safeMs / 3_600_000L
        val minutes = (safeMs % 3_600_000L) / 60_000L
        val seconds = (safeMs % 60_000L) / 1_000L
        val millis = safeMs % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun wrapSubtitleLines(
        text: String,
        maxCharsPerLine: Int = DEFAULT_MAX_LINE_CHARS
    ): String {
        val limit = maxCharsPerLine.coerceAtLeast(20)
        val normalized = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (normalized.isEmpty()) return ""

        val outLines = mutableListOf<String>()
        for (rawLine in normalized.split('\n')) {
            val cleaned = rawLine.trim().replace(Regex("""\s+"""), " ")
            if (cleaned.isEmpty()) continue
            if (cleaned.length <= limit) {
                outLines += cleaned
                continue
            }

            val words = cleaned.split(' ')
            val lineBuilder = StringBuilder()
            for (word in words) {
                if (word.isEmpty()) continue
                if (lineBuilder.isEmpty()) {
                    if (word.length <= limit) {
                        lineBuilder.append(word)
                    } else {
                        var offset = 0
                        while (offset < word.length) {
                            val end = minOf(offset + limit, word.length)
                            val slice = word.substring(offset, end)
                            if (end < word.length) {
                                outLines += slice
                            } else {
                                lineBuilder.append(slice)
                            }
                            offset = end
                        }
                    }
                } else if (lineBuilder.length + 1 + word.length <= limit) {
                    lineBuilder.append(' ').append(word)
                } else {
                    outLines += lineBuilder.toString()
                    lineBuilder.clear()
                    if (word.length <= limit) {
                        lineBuilder.append(word)
                    } else {
                        var offset = 0
                        while (offset < word.length) {
                            val end = minOf(offset + limit, word.length)
                            val slice = word.substring(offset, end)
                            if (end < word.length) {
                                outLines += slice
                            } else {
                                lineBuilder.append(slice)
                            }
                            offset = end
                        }
                    }
                }
            }
            if (lineBuilder.isNotEmpty()) {
                outLines += lineBuilder.toString()
            }
        }
        return outLines.joinToString("\n")
    }

    fun toSrtContent(
        cues: List<SubtitleCue>,
        maxCharsPerLine: Int = DEFAULT_MAX_LINE_CHARS
    ): String {
        if (cues.isEmpty()) return ""
        return cues.mapIndexed { idx, cue ->
            val seq = idx + 1
            val startStr = formatSrtTimestamp(cue.startMs)
            val endStr = formatSrtTimestamp(cue.endMs.coerceAtLeast(cue.startMs + 1L))
            val body = wrapSubtitleLines(cue.text, maxCharsPerLine).ifBlank { cue.text.trim() }
            "$seq\n$startStr --> $endStr\n$body"
        }.joinToString(separator = "\n\n", postfix = "\n")
    }

    fun serializeCuesToJson(cues: List<SubtitleCue>): String {
        val arr = JSONArray()
        for (cue in cues) {
            arr.put(
                JSONObject().apply {
                    put("index", cue.index)
                    put("text", cue.text)
                    put("startMs", cue.startMs)
                    put("endMs", cue.endMs)
                }
            )
        }
        return arr.toString()
    }

    fun parseCuesFromJson(jsonText: String): List<SubtitleCue> {
        if (jsonText.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(jsonText)
            val list = ArrayList<SubtitleCue>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list += SubtitleCue(
                    index = obj.optInt("index", i + 1),
                    text = obj.optString("text", ""),
                    startMs = obj.optLong("startMs", 0L),
                    endMs = obj.optLong("endMs", 0L)
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
