package com.example.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.SegmentLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MissingTtsLanguageException(
    val language: SegmentLanguage,
    val availabilityCode: Int,
    message: String
) : IllegalStateException(message)

data class AndroidTtsAvailability(
    val initialized: Boolean,
    val englishReady: Boolean,
    val arabicReady: Boolean,
    val isGoogleEngineActive: Boolean,
    val totalVoices: Int,
    val enginePackage: String?,
    val message: String
)

class AndroidTtsEngine(context: Context) {

    companion object {
        const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
        const val GOOGLE_TTS_LABEL = "Speech Services by Google"
        const val LANGUAGE_SWITCH_DELAY_MS = 350L
        const val MIN_VALID_WAV_BYTES = 1025L // Strictly > 1 KB
    }

    private val appContext = context.applicationContext
    private val initMutex = Mutex()
    private val synthMutex = Mutex()
    private val pendingUtterances = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    @Volatile
    private var ttsInstance: TextToSpeech? = null

    @Volatile
    private var activeEnginePackage: String? = null

    @Volatile
    private var lastSynthesizedLangCode: String? = null

    private fun isPackageTtsEngineAvailable(packageName: String): Boolean {
        return try {
            val intent = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE).setPackage(packageName)
            val pm = appContext.packageManager
            val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
            services.isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun createAndInitEngine(preferredEnginePackage: String?): Pair<TextToSpeech, String?>? =
        withContext(Dispatchers.Main) {
            val initDeferred = CompletableDeferred<Int>()
            var created: TextToSpeech? = null
            try {
                created = if (preferredEnginePackage != null) {
                    TextToSpeech(appContext, { status ->
                        if (!initDeferred.isCompleted) initDeferred.complete(status)
                    }, preferredEnginePackage)
                } else {
                    TextToSpeech(appContext) { status ->
                        if (!initDeferred.isCompleted) initDeferred.complete(status)
                    }
                }

                val status = withTimeout(10_000L) { initDeferred.await() }
                if (status != TextToSpeech.SUCCESS) {
                    runCatching { created.shutdown() }
                    return@withContext null
                }

                attachUtteranceListener(created)
                val resolvedPkg = preferredEnginePackage ?: runCatching { created.defaultEngine }.getOrNull()
                created to resolvedPkg
            } catch (_: Exception) {
                runCatching { created?.shutdown() }
                null
            }
        }

    private fun attachUtteranceListener(tts: TextToSpeech) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { id ->
                    pendingUtterances.remove(id)?.complete(Unit)
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { id ->
                    pendingUtterances.remove(id)?.completeExceptionally(
                        IllegalStateException("Android TextToSpeech synthesis error")
                    )
                }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { id ->
                    pendingUtterances.remove(id)?.completeExceptionally(
                        IllegalStateException("Android TextToSpeech failed (code $errorCode)")
                    )
                }
            }
        })
    }

    private suspend fun ensureInitialized(): TextToSpeech = initMutex.withLock {
        ttsInstance?.let { return@withLock it }

        var initialized: Pair<TextToSpeech, String?>? = null
        if (isPackageTtsEngineAvailable(GOOGLE_TTS_PACKAGE)) {
            initialized = createAndInitEngine(GOOGLE_TTS_PACKAGE)
        }
        if (initialized == null) {
            initialized = createAndInitEngine(GOOGLE_TTS_PACKAGE)
        }
        if (initialized == null) {
            initialized = createAndInitEngine(preferredEnginePackage = null)
        }

        val (tts, pkg) = initialized
            ?: error("Unable to initialize Android TextToSpeech engine.")

        ttsInstance = tts
        activeEnginePackage = pkg
        tts
    }

    private fun activeEngineDisplayName(): String = when (activeEnginePackage) {
        GOOGLE_TTS_PACKAGE -> GOOGLE_TTS_LABEL
        null, "" -> "Android Default TTS"
        else -> activeEnginePackage ?: "Android TTS"
    }

    private fun candidateLocales(language: SegmentLanguage, preferredVoiceId: String): List<Locale> {
        if (language == SegmentLanguage.AR) {
            val preferred = when {
                preferredVoiceId.startsWith("ar-EG") -> Locale("ar", "EG")
                preferredVoiceId.startsWith("ar-SA") -> Locale("ar", "SA")
                preferredVoiceId.startsWith("ar-AE") -> Locale("ar", "AE")
                preferredVoiceId.startsWith("ar-JO") -> Locale("ar", "JO")
                preferredVoiceId.startsWith("ar-LB") -> Locale("ar", "LB")
                preferredVoiceId.startsWith("ar-MA") -> Locale("ar", "MA")
                else -> Locale("ar")
            }
            return listOf(preferred, Locale("ar", "EG"), Locale("ar", "SA"), Locale("ar")).distinct()
        }

        val preferred = when {
            preferredVoiceId.startsWith("en-GB") -> Locale.UK
            preferredVoiceId.startsWith("en-AU") -> Locale("en", "AU")
            preferredVoiceId.startsWith("en-CA") -> Locale.CANADA
            else -> Locale.US
        }
        return listOf(preferred, Locale.US, Locale.UK, Locale.ENGLISH).distinct()
    }

    private fun findBestVoiceForLocale(tts: TextToSpeech, targetLocale: Locale): Voice? {
        val voices = runCatching { tts.voices }.getOrNull() ?: return null
        val installed = voices.filter { voice ->
            voice.locale.language.equals(targetLocale.language, ignoreCase = true) &&
                !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }
        if (installed.isEmpty()) return null

        val exactCountry = installed.filter {
            it.locale.country.equals(targetLocale.country, ignoreCase = true)
        }
        val pool = exactCountry.ifEmpty { installed }
        return pool.firstOrNull { !it.isNetworkConnectionRequired } ?: pool.firstOrNull()
    }

    private fun resolveSupportedLocale(
        tts: TextToSpeech,
        language: SegmentLanguage,
        preferredVoiceId: String
    ): Pair<Locale?, Int> {
        var bestStatus = TextToSpeech.LANG_NOT_SUPPORTED
        for (candidate in candidateLocales(language, preferredVoiceId)) {
            val availability = runCatching { tts.isLanguageAvailable(candidate) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                return candidate to availability
            }
            if (availability == TextToSpeech.LANG_MISSING_DATA) {
                bestStatus = TextToSpeech.LANG_MISSING_DATA
            }
        }

        val fallbackVoice = findBestVoiceForLocale(
            tts,
            if (language == SegmentLanguage.AR) Locale("ar") else Locale.US
        )
        if (fallbackVoice != null) {
            val availability = runCatching { tts.isLanguageAvailable(fallbackVoice.locale) }
                .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
            if (availability >= TextToSpeech.LANG_AVAILABLE) {
                return fallbackVoice.locale to availability
            }
        }

        return null to bestStatus
    }

    suspend fun synthesizeToWavFile(
        text: String,
        language: SegmentLanguage,
        preferredVoiceId: String,
        ratePercent: Int,
        outputFile: File,
        timeoutMs: Long = 35_000L
    ): Long = synthMutex.withLock {
        val tts = ensureInitialized()
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val rateFloat = (1.0f + (ratePercent / 100f)).coerceIn(0.45f, 2.2f)
        val targetLangCode = language.code
        val switchedLanguage = lastSynthesizedLangCode != null && lastSynthesizedLangCode != targetLangCode

        withContext(Dispatchers.Main) {
            val (resolvedLocale, availStatus) = resolveSupportedLocale(tts, language, preferredVoiceId)
            if (resolvedLocale == null) {
                throw MissingTtsLanguageException(
                    language = language,
                    availabilityCode = availStatus,
                    message = "Language $targetLangCode unavailable in ${activeEngineDisplayName()} ($availStatus)"
                )
            }

            val setStatus = tts.setLanguage(resolvedLocale)
            if (setStatus == TextToSpeech.LANG_MISSING_DATA || setStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
                throw MissingTtsLanguageException(
                    language = language,
                    availabilityCode = setStatus,
                    message = "setLanguage failed for $targetLangCode ($setStatus)"
                )
            }

            findBestVoiceForLocale(tts, resolvedLocale)?.let { chosenVoice ->
                runCatching { tts.voice = chosenVoice }
            }
            tts.setSpeechRate(rateFloat)
        }

        // Enforce 350ms settle window when switching between Arabic and English so the TTS engine binds the new language cleanly
        if (switchedLanguage) {
            delay(LANGUAGE_SWITCH_DELAY_MS)
        }

        val length = executeSynthesizeAndValidate(tts, text, outputFile, timeoutMs)
        lastSynthesizedLangCode = targetLangCode
        length
    }

    /**
     * Tier 4 Last-Resort Fallback: speaks transliterated phonetic English text using Locale.US
     * (or best available English/system locale), guaranteeing an audible WAV > 1KB.
     */
    suspend fun synthesizePhoneticEnglishFallback(
        phoneticText: String,
        ratePercent: Int,
        outputFile: File,
        timeoutMs: Long = 35_000L
    ): Long = synthMutex.withLock {
        val tts = ensureInitialized()
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) outputFile.delete()

        val rateFloat = (1.0f + (ratePercent / 100f)).coerceIn(0.45f, 2.2f)
        val switchedLanguage = lastSynthesizedLangCode != null && lastSynthesizedLangCode != "en"

        withContext(Dispatchers.Main) {
            val candidateLocales = listOf(
                Locale.US,
                Locale.UK,
                Locale.ENGLISH,
                Locale.getDefault()
            )
            var configured = false
            for (loc in candidateLocales) {
                val res = runCatching { tts.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (res >= TextToSpeech.LANG_AVAILABLE) {
                    findBestVoiceForLocale(tts, loc)?.let { v -> runCatching { tts.voice = v } }
                    configured = true
                    break
                }
            }
            if (!configured) {
                // Force Locale.US regardless as final fallback
                runCatching { tts.setLanguage(Locale.US) }
            }
            tts.setSpeechRate(rateFloat)
        }

        if (switchedLanguage) {
            delay(LANGUAGE_SWITCH_DELAY_MS)
        }

        val cleanSpeakable = phoneticText.ifBlank { "segment" }
        val length = executeSynthesizeAndValidate(tts, cleanSpeakable, outputFile, timeoutMs)
        lastSynthesizedLangCode = "en"
        length
    }

    private suspend fun executeSynthesizeAndValidate(
        tts: TextToSpeech,
        text: String,
        outputFile: File,
        timeoutMs: Long
    ): Long {
        val utteranceId = "tts_${UUID.randomUUID()}"
        val doneDeferred = CompletableDeferred<Unit>()
        pendingUtterances[utteranceId] = doneDeferred

        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }

        val enqueueResult = withContext(Dispatchers.Main) {
            tts.synthesizeToFile(text, params, outputFile, utteranceId)
        }
        if (enqueueResult != TextToSpeech.SUCCESS) {
            pendingUtterances.remove(utteranceId)
            error("${activeEngineDisplayName()} synthesizeToFile rejected ($enqueueResult)")
        }

        try {
            withTimeout(timeoutMs) {
                doneDeferred.await()
            }
        } catch (t: Throwable) {
            pendingUtterances.remove(utteranceId)
            runCatching { tts.stop() }
            throw t
        }

        // Brief flush window right after onDone + strict > 1 KB (1024 bytes) WAV payload check
        if (!isAudibleWavOver1Kb(outputFile)) {
            repeat(10) {
                delay(30L)
                if (isAudibleWavOver1Kb(outputFile)) return@repeat
            }
        }

        if (!isAudibleWavOver1Kb(outputFile)) {
            val actualSize = outputFile.length()
            outputFile.delete()
            error("Android TTS produced empty or <1KB WAV file ($actualSize bytes)")
        }
        return outputFile.length()
    }

    private fun isAudibleWavOver1Kb(file: File): Boolean {
        return file.exists() &&
            file.length() >= MIN_VALID_WAV_BYTES &&
            Mp3Validator.isValidWavFile(file, minPcmBytes = 512L)
    }

    suspend fun checkAvailability(): AndroidTtsAvailability = synthMutex.withLock {
        try {
            val tts = ensureInitialized()
            withContext(Dispatchers.Main) {
                val (enLocale, enStatus) = resolveSupportedLocale(tts, SegmentLanguage.EN, "en-US")
                val (arLocale, arStatus) = resolveSupportedLocale(tts, SegmentLanguage.AR, "ar")
                val voicesCount = runCatching { tts.voices?.size ?: 0 }.getOrDefault(0)
                val enReady = enLocale != null
                val arReady = arLocale != null
                val pkg = activeEnginePackage
                val isGoogle = pkg == GOOGLE_TTS_PACKAGE
                val statusMsg = buildString {
                    append("${activeEngineDisplayName()} (${pkg ?: "system"}) · $voicesCount voices.")
                    append(" EN=${if (enReady) "Ready" else "Missing($enStatus)"}")
                    append(", AR=${if (arReady) "Ready" else "Missing($arStatus) — Phonetic AR->EN fallback active"}.")
                }
                AndroidTtsAvailability(
                    initialized = true,
                    englishReady = enReady,
                    arabicReady = arReady,
                    isGoogleEngineActive = isGoogle,
                    totalVoices = voicesCount,
                    enginePackage = pkg,
                    message = statusMsg
                )
            }
        } catch (e: Exception) {
            AndroidTtsAvailability(
                initialized = false,
                englishReady = false,
                arabicReady = false,
                isGoogleEngineActive = false,
                totalVoices = 0,
                enginePackage = null,
                message = "Android TTS unavailable: ${e.message}"
            )
        }
    }

    fun createInstallOrSettingsIntents(): List<Intent> {
        val installIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isPackageTtsEngineAvailable(GOOGLE_TTS_PACKAGE)) {
                setPackage(GOOGLE_TTS_PACKAGE)
            }
        }
        val installGenericIntent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val ttsSettingsIntent = Intent("com.android.settings.TTS_SETTINGS").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val systemSettingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return listOf(installIntent, installGenericIntent, ttsSettingsIntent, systemSettingsIntent)
    }

    fun shutdown() {
        pendingUtterances.values.forEach { it.cancel() }
        pendingUtterances.clear()
        try {
            ttsInstance?.stop()
            ttsInstance?.shutdown()
        } catch (_: Exception) {
        }
        ttsInstance = null
        activeEnginePackage = null
        lastSynthesizedLangCode = null
    }
}
