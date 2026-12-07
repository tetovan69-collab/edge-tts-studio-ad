package com.example.engine

import androidx.annotation.StringRes
import com.example.R
import java.util.Locale

enum class BuiltInSfxType(
    val id: String,
    val primaryTag: String,
    val englishTag: String,
    val aliases: Set<String>,
    val displayLabel: String,
    @StringRes val displayLabelRes: Int,
    val testTag: String,
    val rawResId: Int?
) {
    WHOOSH(
        id = "whoosh",
        primaryTag = "[انتقال]",
        englishTag = "[whoosh]",
        aliases = setOf("انتقال", "whoosh", "transition", "swoosh", "انتقالي"),
        displayLabel = "انتقال",
        displayLabelRes = R.string.sfx_label_whoosh,
        testTag = "sfx_chip_whoosh",
        rawResId = R.raw.sfx_whoosh
    ),
    DING(
        id = "ding",
        primaryTag = "[تنبيه]",
        englishTag = "[ding]",
        aliases = setOf("تنبيه", "ding", "bell", "alert", "notification", "جرس"),
        displayLabel = "تنبيه",
        displayLabelRes = R.string.sfx_label_ding,
        testTag = "sfx_chip_ding",
        rawResId = R.raw.sfx_ding
    ),
    CHIME(
        id = "chime",
        primaryTag = "[نجاح]",
        englishTag = "[chime]",
        aliases = setOf("نجاح", "chime", "success", "done", "finish"),
        displayLabel = "نجاح",
        displayLabelRes = R.string.sfx_label_chime,
        testTag = "sfx_chip_chime",
        rawResId = R.raw.sfx_chime
    ),
    PAUSE(
        id = "pause",
        primaryTag = "[فاصل]",
        englishTag = "[pause]",
        aliases = setOf("فاصل", "pause", "silence", "break", "وقفة", "صمت"),
        displayLabel = "فاصل 1.5ث",
        displayLabelRes = R.string.sfx_label_pause,
        testTag = "sfx_chip_pause",
        rawResId = R.raw.sfx_pause_1500ms
    ),
    CUSTOM(
        id = "custom",
        primaryTag = "[مؤثر_مخصص]",
        englishTag = "[custom_sfx]",
        aliases = setOf("مؤثر_مخصص", "مؤثر مخصص", "مؤثر", "custom_sfx", "custom sfx", "custom"),
        displayLabel = "مؤثر مخصص",
        displayLabelRes = R.string.sfx_label_custom,
        testTag = "sfx_chip_custom",
        rawResId = null
    );

    val isSilentPause: Boolean
        get() = this == PAUSE

    fun tagForLanguage(isArabic: Boolean): String = if (isArabic) primaryTag else englishTag
}

object SfxCatalog {

    val quickInsertPresets: List<BuiltInSfxType> = listOf(
        BuiltInSfxType.WHOOSH,
        BuiltInSfxType.DING,
        BuiltInSfxType.CHIME,
        BuiltInSfxType.PAUSE,
        BuiltInSfxType.CUSTOM
    )

    fun normalizeKey(rawTagOrInner: String): String {
        return rawTagOrInner
            .trim()
            .removePrefix("[")
            .removeSuffix("]")
            .trim()
            .lowercase(Locale.ROOT)
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ى', 'ي')
            .replace(Regex("""[\u064B-\u065F\u0670]"""), "")
            .replace(Regex("""\s+"""), " ")
    }

    fun resolveTag(rawTagOrInner: String): BuiltInSfxType {
        val key = normalizeKey(rawTagOrInner)
        if (key.isEmpty()) return BuiltInSfxType.DING
        val underscoreKey = key.replace(' ', '_')
        val spaceKey = key.replace('_', ' ')

        for (entry in BuiltInSfxType.entries) {
            if (key in entry.aliases || underscoreKey in entry.aliases || spaceKey in entry.aliases) {
                return entry
            }
        }
        return when {
            key.contains("pause") || key.contains("silence") || key.contains("فاصل") || key.contains("صمت") || key.contains("وقف") ->
                BuiltInSfxType.PAUSE
            key.contains("whoosh") || key.contains("انتقال") || key.contains("swoosh") ->
                BuiltInSfxType.WHOOSH
            key.contains("chime") || key.contains("نجاح") || key.contains("success") ->
                BuiltInSfxType.CHIME
            key.contains("مخصص") || key.contains("custom") ->
                BuiltInSfxType.CUSTOM
            else -> BuiltInSfxType.DING
        }
    }
}
