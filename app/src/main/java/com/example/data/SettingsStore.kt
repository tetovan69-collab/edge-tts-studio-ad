package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.MasteringLevel
import com.example.model.PacingStyle
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore by preferencesDataStore(name = "edge_tts_studio_prefs")

data class StudioPreferences(
    val mode: TtsMode = TtsMode.AUTO,
    val pacing: PacingStyle = PacingStyle.LECTURE,
    val enginePreference: TtsEnginePreference = TtsEnginePreference.EDGE_WITH_ANDROID_FALLBACK,
    val arabicVoice: String = "ar-EG-SalmaNeural",
    val englishVoice: String = "en-US-AriaNeural",
    val ratePercent: Int = 0,
    val concurrency: Int = 2,
    val maxRetries: Int = 3,
    val autoVoiceFallback: Boolean = true,
    val darkTheme: Boolean = true,
    val bgmVolumePercent: Int = 15,
    val bgmTrackName: String? = null,
    val bgmTrackPath: String? = null,
    val tipsBannerExpanded: Boolean = true,
    val autoTashkeelBeforeTts: Boolean = false,
    val autoSilenceRemoverEnabled: Boolean = false,
    val maxSilenceMs: Int = 300,
    val customSfxName: String? = null,
    val customSfxPath: String? = null,
    val studioMasteringEnabled: Boolean = true,
    val masteringLevel: MasteringLevel = MasteringLevel.STANDARD
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val MODE = stringPreferencesKey("mode")
        val PACING = stringPreferencesKey("pacing")
        val ENGINE = stringPreferencesKey("tts_engine")
        val AR_VOICE = stringPreferencesKey("ar_voice")
        val EN_VOICE = stringPreferencesKey("en_voice")
        val RATE_PERCENT = intPreferencesKey("rate_percent")
        val CONCURRENCY = intPreferencesKey("concurrency")
        val MAX_RETRIES = intPreferencesKey("max_retries")
        val AUTO_FALLBACK = booleanPreferencesKey("auto_voice_fallback")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val BGM_VOLUME_PERCENT = intPreferencesKey("bgm_volume_percent")
        val BGM_TRACK_NAME = stringPreferencesKey("bgm_track_name")
        val BGM_TRACK_PATH = stringPreferencesKey("bgm_track_path")
        val TIPS_BANNER_EXPANDED = booleanPreferencesKey("tips_banner_expanded")
        val AUTO_TASHKEEL_BEFORE_TTS = booleanPreferencesKey("auto_tashkeel_before_tts")
        val AUTO_SILENCE_REMOVER = booleanPreferencesKey("auto_silence_remover_enabled")
        val MAX_SILENCE_MS = intPreferencesKey("max_silence_ms")
        val CUSTOM_SFX_NAME = stringPreferencesKey("custom_sfx_name")
        val CUSTOM_SFX_PATH = stringPreferencesKey("custom_sfx_path")
        val STUDIO_MASTERING_ENABLED = booleanPreferencesKey("studio_mastering_enabled")
        val MASTERING_LEVEL = stringPreferencesKey("mastering_level")
    }

    val preferencesFlow: Flow<StudioPreferences> = context.studioDataStore.data.map { prefs ->
        val rawPath = prefs[Keys.BGM_TRACK_PATH]?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
        val rawCustomSfxPath = prefs[Keys.CUSTOM_SFX_PATH]?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
        StudioPreferences(
            mode = TtsMode.fromKey(prefs[Keys.MODE] ?: TtsMode.AUTO.key),
            pacing = PacingStyle.fromKey(prefs[Keys.PACING] ?: PacingStyle.LECTURE.key),
            enginePreference = TtsEnginePreference.fromKey(
                prefs[Keys.ENGINE] ?: TtsEnginePreference.EDGE_WITH_ANDROID_FALLBACK.key
            ),
            arabicVoice = prefs[Keys.AR_VOICE] ?: "ar-EG-SalmaNeural",
            englishVoice = prefs[Keys.EN_VOICE] ?: "en-US-AriaNeural",
            ratePercent = prefs[Keys.RATE_PERCENT] ?: 0,
            concurrency = (prefs[Keys.CONCURRENCY] ?: 2).coerceIn(1, 4),
            maxRetries = (prefs[Keys.MAX_RETRIES] ?: 3).coerceIn(2, 5),
            autoVoiceFallback = prefs[Keys.AUTO_FALLBACK] ?: true,
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            bgmVolumePercent = (prefs[Keys.BGM_VOLUME_PERCENT] ?: 15).coerceIn(0, 100),
            bgmTrackName = if (rawPath != null) prefs[Keys.BGM_TRACK_NAME] else null,
            bgmTrackPath = rawPath,
            tipsBannerExpanded = prefs[Keys.TIPS_BANNER_EXPANDED] ?: true,
            autoTashkeelBeforeTts = prefs[Keys.AUTO_TASHKEEL_BEFORE_TTS] ?: false,
            autoSilenceRemoverEnabled = prefs[Keys.AUTO_SILENCE_REMOVER] ?: false,
            maxSilenceMs = (prefs[Keys.MAX_SILENCE_MS] ?: 300).coerceIn(100, 600),
            customSfxName = if (rawCustomSfxPath != null) prefs[Keys.CUSTOM_SFX_NAME] else null,
            customSfxPath = rawCustomSfxPath,
            studioMasteringEnabled = prefs[Keys.STUDIO_MASTERING_ENABLED] ?: true,
            masteringLevel = MasteringLevel.fromKey(prefs[Keys.MASTERING_LEVEL] ?: MasteringLevel.STANDARD.key)
        )
    }

    suspend fun updatePreferences(transform: (StudioPreferences) -> StudioPreferences) {
        context.studioDataStore.edit { prefs ->
            val rawPath = prefs[Keys.BGM_TRACK_PATH]?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
            val rawCustomSfxPath = prefs[Keys.CUSTOM_SFX_PATH]?.takeIf { it.isNotBlank() && java.io.File(it).exists() }
            val current = StudioPreferences(
                mode = TtsMode.fromKey(prefs[Keys.MODE] ?: TtsMode.AUTO.key),
                pacing = PacingStyle.fromKey(prefs[Keys.PACING] ?: PacingStyle.LECTURE.key),
                enginePreference = TtsEnginePreference.fromKey(
                    prefs[Keys.ENGINE] ?: TtsEnginePreference.EDGE_WITH_ANDROID_FALLBACK.key
                ),
                arabicVoice = prefs[Keys.AR_VOICE] ?: "ar-EG-SalmaNeural",
                englishVoice = prefs[Keys.EN_VOICE] ?: "en-US-AriaNeural",
                ratePercent = prefs[Keys.RATE_PERCENT] ?: 0,
                concurrency = (prefs[Keys.CONCURRENCY] ?: 2).coerceIn(1, 4),
                maxRetries = (prefs[Keys.MAX_RETRIES] ?: 3).coerceIn(2, 5),
                autoVoiceFallback = prefs[Keys.AUTO_FALLBACK] ?: true,
                darkTheme = prefs[Keys.DARK_THEME] ?: true,
                bgmVolumePercent = (prefs[Keys.BGM_VOLUME_PERCENT] ?: 15).coerceIn(0, 100),
                bgmTrackName = if (rawPath != null) prefs[Keys.BGM_TRACK_NAME] else null,
                bgmTrackPath = rawPath,
                tipsBannerExpanded = prefs[Keys.TIPS_BANNER_EXPANDED] ?: true,
                autoTashkeelBeforeTts = prefs[Keys.AUTO_TASHKEEL_BEFORE_TTS] ?: false,
                autoSilenceRemoverEnabled = prefs[Keys.AUTO_SILENCE_REMOVER] ?: false,
                maxSilenceMs = (prefs[Keys.MAX_SILENCE_MS] ?: 300).coerceIn(100, 600),
                customSfxName = if (rawCustomSfxPath != null) prefs[Keys.CUSTOM_SFX_NAME] else null,
                customSfxPath = rawCustomSfxPath,
                studioMasteringEnabled = prefs[Keys.STUDIO_MASTERING_ENABLED] ?: true,
                masteringLevel = MasteringLevel.fromKey(prefs[Keys.MASTERING_LEVEL] ?: MasteringLevel.STANDARD.key)
            )
            val updated = transform(current)
            prefs[Keys.MODE] = updated.mode.key
            prefs[Keys.PACING] = updated.pacing.key
            prefs[Keys.ENGINE] = updated.enginePreference.key
            prefs[Keys.AR_VOICE] = updated.arabicVoice
            prefs[Keys.EN_VOICE] = updated.englishVoice
            prefs[Keys.RATE_PERCENT] = updated.ratePercent
            prefs[Keys.CONCURRENCY] = updated.concurrency
            prefs[Keys.MAX_RETRIES] = updated.maxRetries
            prefs[Keys.AUTO_FALLBACK] = updated.autoVoiceFallback
            prefs[Keys.DARK_THEME] = updated.darkTheme
            prefs[Keys.BGM_VOLUME_PERCENT] = updated.bgmVolumePercent.coerceIn(0, 100)
            if (updated.bgmTrackName.isNullOrBlank() || updated.bgmTrackPath.isNullOrBlank()) {
                prefs.remove(Keys.BGM_TRACK_NAME)
                prefs.remove(Keys.BGM_TRACK_PATH)
            } else {
                prefs[Keys.BGM_TRACK_NAME] = updated.bgmTrackName
                prefs[Keys.BGM_TRACK_PATH] = updated.bgmTrackPath
            }
            prefs[Keys.TIPS_BANNER_EXPANDED] = updated.tipsBannerExpanded
            prefs[Keys.AUTO_TASHKEEL_BEFORE_TTS] = updated.autoTashkeelBeforeTts
            prefs[Keys.AUTO_SILENCE_REMOVER] = updated.autoSilenceRemoverEnabled
            prefs[Keys.MAX_SILENCE_MS] = updated.maxSilenceMs.coerceIn(100, 600)
            if (updated.customSfxName.isNullOrBlank() || updated.customSfxPath.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_SFX_NAME)
                prefs.remove(Keys.CUSTOM_SFX_PATH)
            } else {
                prefs[Keys.CUSTOM_SFX_NAME] = updated.customSfxName
                prefs[Keys.CUSTOM_SFX_PATH] = updated.customSfxPath
            }
            prefs[Keys.STUDIO_MASTERING_ENABLED] = updated.studioMasteringEnabled
            prefs[Keys.MASTERING_LEVEL] = updated.masteringLevel.key
        }
    }
}
