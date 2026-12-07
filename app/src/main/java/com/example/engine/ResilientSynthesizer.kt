package com.example.engine

import android.content.Context
import com.example.model.ChunkLiveState
import com.example.model.ChunkProgressStatus
import com.example.model.JobProgress
import com.example.model.JobResult
import com.example.model.JobStage
import com.example.model.MasteringLevel
import com.example.model.PacingStyle
import com.example.model.SegmentLanguage
import com.example.model.SubtitleCue
import com.example.model.TextSegment
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class SynthesisTier(val label: String) {
    EDGE_NEURAL("Edge Neural"),
    CLOUD_TRANSLATE("Google Cloud TTS"),
    ANDROID_LOCAL("Android TTS"),
    PHONETIC_AR_TO_EN("Phonetic AR->EN (US)")
}

class ResilientSynthesizer(
    context: Context,
    private val jobsRootDir: File,
    private val androidTtsEngine: AndroidTtsEngine
) {
    private val appContext = context.applicationContext
    private val googleCloudTts = GoogleTranslateTtsClient(appContext)

    fun formatRateString(ratePercent: Int): String =
        if (ratePercent >= 0) "+$ratePercent%" else "$ratePercent%"

    suspend fun runJob(
        jobId: String,
        rawText: String,
        mode: TtsMode,
        pacing: PacingStyle,
        enginePreference: TtsEnginePreference,
        arabicVoice: String,
        englishVoice: String,
        ratePercent: Int,
        concurrency: Int,
        maxRetries: Int,
        autoVoiceFallback: Boolean,
        isResume: Boolean = false,
        bgmTrackPath: String? = null,
        bgmVolumePercent: Int = 15,
        autoSilenceRemoverEnabled: Boolean = false,
        maxSilenceMs: Int = SilenceTrimmer.DEFAULT_MAX_SILENCE_MS,
        customSfxPath: String? = null,
        masteringEnabled: Boolean = true,
        masteringLevel: MasteringLevel = MasteringLevel.STANDARD,
        onProgress: (JobProgress) -> Unit
    ): JobResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val jobDir = File(jobsRootDir, jobId).apply { mkdirs() }
        val chunksDir = File(jobDir, "chunks").apply { mkdirs() }
        File(jobDir, "source.txt").writeText(rawText)

        onProgress(
            JobProgress(
                stage = JobStage.NORMALIZING,
                label = if (isResume) "Auditing saved audio segments on disk..." else "Normalizing formatting & medical terminology...",
                elapsedSeconds = 0.0
            )
        )

        val preview = BilingualSegmenter.buildPreview(
            rawText = rawText,
            mode = mode,
            pacing = pacing,
            arVoice = arabicVoice,
            enVoice = englishVoice
        )
        val segments = preview.segments
        val playableSegments = segments.filter { it.isPlayableAudio }
        val speechSegments = playableSegments.filter { !it.isSfx }
        if (segments.isEmpty() || playableSegments.isEmpty()) {
            error("No speakable text or sound effect segments found after normalization.")
        }

        val rateStr = formatRateString(ratePercent)
        val chunkMap = ConcurrentHashMap<Int, ChunkLiveState>()
        val chunkTiers = ConcurrentHashMap<Int, SynthesisTier>()

        // Check existing preserved chunks when resuming (supports both valid MP3 and >1KB WAV)
        segments.forEach { seg ->
            val mp3File = chunkFileFor(chunksDir, seg, "mp3")
            val wavFile = chunkFileFor(chunksDir, seg, "wav")
            val existingValidFile = when {
                !seg.isPlayableAudio -> null
                seg.isSfx -> null // Always stage fresh SFX WAV so custom SFX updates take effect
                isResume && Mp3Validator.isValidMp3File(mp3File, 128L) -> mp3File
                isResume && wavFile.length() >= AndroidTtsEngine.MIN_VALID_WAV_BYTES &&
                    Mp3Validator.isValidWavFile(wavFile, 512L) -> wavFile
                else -> null
            }

            if (!isResume || seg.isSfx) {
                mp3File.delete()
                wavFile.delete()
            }

            if (seg.isSfx) {
                val sfxBytes = SfxAudioProcessor.prepareSfxWav(
                    context = appContext,
                    rawTagContent = seg.sfxTag,
                    customSfxPath = customSfxPath,
                    outputWavFile = wavFile
                )
                chunkMap[seg.index] = ChunkLiveState(
                    index = seg.index,
                    status = ChunkProgressStatus.DONE,
                    preview = seg.text,
                    voice = seg.voice,
                    language = "sfx",
                    bytes = sfxBytes
                )
            } else {
                val initialStatus = when {
                    !seg.isSpeakable -> ChunkProgressStatus.SKIPPED
                    existingValidFile != null -> ChunkProgressStatus.DONE
                    else -> ChunkProgressStatus.PENDING
                }
                chunkMap[seg.index] = ChunkLiveState(
                    index = seg.index,
                    status = initialStatus,
                    preview = seg.text.take(64) + if (seg.text.length > 64) "…" else "",
                    voice = seg.voice,
                    language = seg.language.code,
                    bytes = existingValidFile?.length() ?: 0L
                )
            }
        }

        fun emitSnapshot(stage: JobStage, label: String) {
            val all = chunkMap.values.sortedBy { it.index }
            val completedCount = all.count { it.status == ChunkProgressStatus.DONE }
            val skippedCount = all.count { it.status == ChunkProgressStatus.SKIPPED }
            val total = segments.size
            val resolved = completedCount + skippedCount
            val pct = if (total == 0) 0 else ((resolved * 100) / total).coerceIn(0, 99)
            val elapsed = (System.currentTimeMillis() - startMs) / 1000.0
            onProgress(
                JobProgress(
                    stage = stage,
                    label = label,
                    completed = completedCount,
                    skipped = skippedCount,
                    total = total,
                    percent = if (stage == JobStage.COMPLETED) 100 else pct,
                    elapsedSeconds = elapsed,
                    chunkStates = all,
                    completenessStats = preview.completenessStats
                )
            )
        }

        emitSnapshot(
            JobStage.SEGMENTING,
            "Prepared ${playableSegments.size} segments (${speechSegments.size} speech, ${playableSegments.size - speechSegments.size} SFX)"
        )

        val pendingSegments = speechSegments.filter { seg ->
            chunkMap[seg.index]?.status != ChunkProgressStatus.DONE
        }

        val completedCounter = AtomicInteger(
            chunkMap.values.count { it.status == ChunkProgressStatus.DONE }
        )

        if (pendingSegments.isNotEmpty()) {
            val semaphore = Semaphore(concurrency.coerceIn(1, 3))
            coroutineScope {
                pendingSegments.map { seg ->
                    async {
                        semaphore.withPermit {
                            val usedTier = synthesizeSegmentSelfHealing(
                                segment = seg,
                                chunksDir = chunksDir,
                                enginePreference = enginePreference,
                                rateStr = rateStr,
                                ratePercent = ratePercent,
                                onUpdate = { updated ->
                                    chunkMap[seg.index] = updated
                                    val doneNow = chunkMap.values.count { it.status == ChunkProgressStatus.DONE }
                                    emitSnapshot(
                                        JobStage.SYNTHESIZING,
                                        "Chunk ${seg.index + 1}/${segments.size} • ${updated.voice} ($doneNow/${playableSegments.size} ready)"
                                    )
                                }
                            )
                            chunkTiers[seg.index] = usedTier
                            completedCounter.incrementAndGet()
                        }
                    }
                }.awaitAll()
            }
        }

        // Strict verification: 100% of speakable + SFX chunks MUST have a valid audio file
        val mergeLabel = if (autoSilenceRemoverEnabled) {
            "إزالة الوقفات الصامتة وتنسيق توقيت المقاطع (${playableSegments.size})..."
        } else {
            "Verifying & merging ${playableSegments.size} audio segments..."
        }
        emitSnapshot(JobStage.MERGING, mergeLabel)
        val (dryFile, drySizeBytes, subtitleCues) = mergeResolvedSegments(
            jobDir = jobDir,
            chunksDir = chunksDir,
            speakableSegments = playableSegments,
            autoSilenceRemoverEnabled = autoSilenceRemoverEnabled,
            maxSilenceMs = maxSilenceMs
        )

        val bgmFile = bgmTrackPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
        val shouldMixBgm = bgmFile != null && bgmVolumePercent > 0
        var finalFile = dryFile
        var finalSizeBytes = drySizeBytes
        var mixedWithBgm = false

        if (shouldMixBgm && bgmFile != null) {
            emitSnapshot(
                JobStage.MERGING,
                "دمج موسيقى الخلفية ($bgmVolumePercent%) مع تلاشي احترافي في الختام..."
            )
            val mixedOut = File(jobDir, "mixed_output.wav")
            val mixedBytes = AudioMixer.mixSpeechWithBackgroundMusic(
                speechFile = dryFile,
                bgmFile = bgmFile,
                outputWavFile = mixedOut,
                bgmVolume = (bgmVolumePercent.coerceIn(0, 100)) / 100f
            )
            finalFile = mixedOut
            finalSizeBytes = mixedBytes
            mixedWithBgm = true
        }

        if (masteringEnabled) {
            emitSnapshot(
                JobStage.MERGING,
                "تحسين جودة الاستوديو (${masteringLevel.title}) وتوحيد الصوت (-1.0 dBFS)..."
            )
            val masteredOut = File(jobDir, "mastered_output.wav")
            val masteredBytes = AudioMasteringEngine.masterAudioFile(
                inputFile = finalFile,
                outputWavFile = masteredOut,
                level = masteringLevel
            )
            finalFile = masteredOut
            finalSizeBytes = masteredBytes
        }

        val durationSeconds = Mp3Validator.inspectMp3DurationSeconds(finalFile)
        val totalElapsed = kotlin.math.round(((System.currentTimeMillis() - startMs) / 1000.0) * 10.0) / 10.0

        val baseEngineSummary = summarizeEnginesUsed(chunkTiers.values.toList(), dryFile)
        val trimmedSuffix = if (autoSilenceRemoverEnabled) " · Trim ${maxSilenceMs}ms" else ""
        val bgmSuffix = if (mixedWithBgm) " + BGM ($bgmVolumePercent%)" else ""
        val masteringSuffix = if (masteringEnabled) " + Mastered (${masteringLevel.key})" else ""
        val engineSummary = "$baseEngineSummary$trimmedSuffix$bgmSuffix$masteringSuffix"
        val allFinal = chunkMap.values.sortedBy { it.index }
        onProgress(
            JobProgress(
                stage = JobStage.COMPLETED,
                label = "Completed 100% (${playableSegments.size}/${playableSegments.size} chunks) · $engineSummary",
                completed = playableSegments.size,
                skipped = allFinal.count { it.status == ChunkProgressStatus.SKIPPED },
                total = segments.size,
                percent = 100,
                elapsedSeconds = totalElapsed,
                chunkStates = allFinal,
                completenessStats = preview.completenessStats
            )
        )

        JobResult(
            jobId = jobId,
            outputPath = finalFile.absolutePath,
            dryOutputPath = dryFile.absolutePath,
            fileSizeBytes = finalSizeBytes,
            durationSeconds = durationSeconds,
            totalChunks = playableSegments.size,
            totalElapsedSeconds = totalElapsed,
            wordsProcessed = segments.sumOf { it.wordCount },
            charsProcessed = segments.sumOf { it.charCount },
            engineUsed = engineSummary,
            hasBackgroundMusicMix = mixedWithBgm,
            subtitleCues = subtitleCues
        )
    }

    /**
     * Strictly executes all 4 self-healing fallback tiers per segment in exact order:
     * 1. Edge TTS (updated headers + clock skew sync)
     * 2. Lightweight Cloud TTS (Google Translate TTS, <= 200 char split)
     * 3. Local Android TTS (prefers com.google.android.tts, 350ms language-switch delay, > 1KB WAV check)
     * 4. Arabic-to-English Phonetic Fallback (transliterates Arabic -> English phonetics, spoken with Locale.US)
     *
     * Never drops any segment or substitutes silence.
     */
    private suspend fun synthesizeSegmentSelfHealing(
        segment: TextSegment,
        chunksDir: File,
        enginePreference: TtsEnginePreference,
        rateStr: String,
        ratePercent: Int,
        onUpdate: (ChunkLiveState) -> Unit
    ): SynthesisTier {
        val mp3File = chunkFileFor(chunksDir, segment, "mp3")
        val wavFile = chunkFileFor(chunksDir, segment, "wav")
        val previewShort = segment.text.take(64) + if (segment.text.length > 64) "…" else ""

        // TIER 1: Edge TTS
        if (enginePreference != TtsEnginePreference.ANDROID_LOCAL) {
            onUpdate(
                ChunkLiveState(
                    index = segment.index,
                    status = ChunkProgressStatus.SYNTHESIZING,
                    preview = previewShort,
                    voice = "Tier 1 · ${segment.voice}",
                    language = segment.language.code,
                    attempt = 1
                )
            )
            try {
                wavFile.delete()
                mp3File.delete()
                val bytes = EdgeTtsClient.synthesizeToMp3File(
                    text = segment.text,
                    voice = segment.voice,
                    rateStr = rateStr,
                    outputFile = mp3File,
                    timeoutMs = 15_000L
                )
                if (Mp3Validator.isValidMp3File(mp3File, minBytes = 128L)) {
                    onUpdate(
                        ChunkLiveState(
                            index = segment.index,
                            status = ChunkProgressStatus.DONE,
                            preview = previewShort,
                            voice = segment.voice,
                            language = segment.language.code,
                            attempt = 1,
                            bytes = bytes
                        )
                    )
                    return SynthesisTier.EDGE_NEURAL
                }
            } catch (ce: CancellationException) {
                mp3File.delete()
                throw ce
            } catch (_: Exception) {
                mp3File.delete()
            }

            // TIER 2: Lightweight Cloud TTS (Google Translate TTS, max 200 chars/request)
            onUpdate(
                ChunkLiveState(
                    index = segment.index,
                    status = ChunkProgressStatus.RETRYING,
                    preview = previewShort,
                    voice = "Tier 2 · Cloud TTS (${segment.language.code.uppercase()})",
                    language = segment.language.code,
                    attempt = 2
                )
            )
            try {
                wavFile.delete()
                mp3File.delete()
                val bytes = googleCloudTts.synthesizeToMp3File(
                    text = segment.text,
                    language = segment.language,
                    ratePercent = ratePercent,
                    outputFile = mp3File
                )
                if (Mp3Validator.isValidMp3File(mp3File, minBytes = 256L)) {
                    onUpdate(
                        ChunkLiveState(
                            index = segment.index,
                            status = ChunkProgressStatus.DONE,
                            preview = previewShort,
                            voice = "Cloud TTS (${segment.language.code.uppercase()})",
                            language = segment.language.code,
                            attempt = 2,
                            bytes = bytes
                        )
                    )
                    return SynthesisTier.CLOUD_TRANSLATE
                }
            } catch (ce: CancellationException) {
                mp3File.delete()
                throw ce
            } catch (_: Exception) {
                mp3File.delete()
            }
        }

        // TIER 3: Local Android TextToSpeech (prefers com.google.android.tts, 350ms language-switch delay, >1KB WAV)
        onUpdate(
            ChunkLiveState(
                index = segment.index,
                status = ChunkProgressStatus.RETRYING,
                preview = previewShort,
                voice = "Tier 3 · Android TTS (${segment.language.code.uppercase()})",
                language = segment.language.code,
                attempt = 3
            )
        )
        try {
            mp3File.delete()
            wavFile.delete()
            val bytes = androidTtsEngine.synthesizeToWavFile(
                text = segment.text,
                language = segment.language,
                preferredVoiceId = segment.voice,
                ratePercent = ratePercent,
                outputFile = wavFile
            )
            if (bytes >= AndroidTtsEngine.MIN_VALID_WAV_BYTES && Mp3Validator.isValidWavFile(wavFile, 512L)) {
                onUpdate(
                    ChunkLiveState(
                        index = segment.index,
                        status = ChunkProgressStatus.DONE,
                        preview = previewShort,
                        voice = "Android TTS (${segment.language.code.uppercase()})",
                        language = segment.language.code,
                        attempt = 3,
                        bytes = bytes
                    )
                )
                return SynthesisTier.ANDROID_LOCAL
            }
        } catch (ce: CancellationException) {
            wavFile.delete()
            throw ce
        } catch (_: Exception) {
            wavFile.delete()
        }

        // TIER 4: Mandatory Last Resort (Arabic-to-English Phonetic Fallback on Locale.US)
        onUpdate(
            ChunkLiveState(
                index = segment.index,
                status = ChunkProgressStatus.RETRYING,
                preview = previewShort,
                voice = "Tier 4 · Phonetic AR->EN (US)",
                language = segment.language.code,
                attempt = 4
            )
        )
        mp3File.delete()
        wavFile.delete()

        val phoneticText = ArabicPhoneticTransliterator.transliterate(segment.text)
        val fallbackBytes = androidTtsEngine.synthesizePhoneticEnglishFallback(
            phoneticText = phoneticText,
            ratePercent = ratePercent,
            outputFile = wavFile
        )

        onUpdate(
            ChunkLiveState(
                index = segment.index,
                status = ChunkProgressStatus.DONE,
                preview = previewShort,
                voice = if (segment.language == SegmentLanguage.AR) "Phonetic AR->EN (US)" else "Android US Fallback",
                language = segment.language.code,
                attempt = 4,
                bytes = fallbackBytes
            )
        )
        return SynthesisTier.PHONETIC_AR_TO_EN
    }

    internal fun mergeResolvedSegments(
        jobDir: File,
        chunksDir: File,
        speakableSegments: List<TextSegment>,
        interChunkPauseMs: Long = 0L,
        autoSilenceRemoverEnabled: Boolean = false,
        maxSilenceMs: Int = SilenceTrimmer.DEFAULT_MAX_SILENCE_MS
    ): Triple<File, Long, List<SubtitleCue>> {
        val resolvedFiles = speakableSegments.map { seg ->
            val mp3 = chunkFileFor(chunksDir, seg, "mp3")
            val wav = chunkFileFor(chunksDir, seg, "wav")
            when {
                seg.isSfx && Mp3Validator.isValidWavFile(wav, 32L) -> Triple(seg, wav, true)
                !seg.isSfx && Mp3Validator.isValidMp3File(mp3, 128L) -> Triple(seg, mp3, false)
                !seg.isSfx && wav.length() >= AndroidTtsEngine.MIN_VALID_WAV_BYTES &&
                    Mp3Validator.isValidWavFile(wav, 512L) -> Triple(seg, wav, true)
                else -> error("Chunk #${seg.index + 1} missing valid audio after self-healing.")
            }
        }

        val anySfx = resolvedFiles.any { it.first.isSfx }

        // Order of operations:
        // 1. Trim long silences on pure speech chunks ONLY (never trim SFX or [pause] clips).
        // 2. Balance SFX loudness relative to median speech level.
        // 3. Measure exact durations and build SRT cues BEFORE any BGM mix.
        // 4. Merge into tts_dry.wav so BGM mixing runs afterward without cutting music.
        if (autoSilenceRemoverEnabled) {
            val safeMaxSilenceMs = maxSilenceMs.coerceIn(100, 1000)
            val effectivePauseMs = if (interChunkPauseMs > 0L) {
                minOf(interChunkPauseMs, safeMaxSilenceMs.toLong())
            } else {
                (safeMaxSilenceMs - (SilenceTrimmer.DEFAULT_PADDING_MS * 2)).toLong().coerceAtLeast(0L)
            }
            val tempTrimmed = mutableListOf<File>()
            try {
                val preparedWavs = resolvedFiles.mapIndexed { idx, (seg, file, _) ->
                    if (seg.isSfx) {
                        file
                    } else {
                        val trimmedFile = File(chunksDir, "trimmed_${idx}.wav")
                        SilenceTrimmer.trimFileSilences(
                            inputFile = file,
                            outputWavFile = trimmedFile,
                            maxSilenceMs = safeMaxSilenceMs,
                            thresholdDb = SilenceTrimmer.DEFAULT_THRESHOLD_DB,
                            paddingMs = SilenceTrimmer.DEFAULT_PADDING_MS
                        )
                        tempTrimmed += trimmedFile
                        trimmedFile
                    }
                }.toMutableList()

                if (anySfx) {
                    val speechWavs = resolvedFiles.mapIndexedNotNull { idx, (seg, _, _) ->
                        if (!seg.isSfx) preparedWavs[idx] else null
                    }
                    val targetSpeechRms = SfxAudioProcessor.measureSpeechRmsNormalized(speechWavs)
                    resolvedFiles.forEachIndexed { idx, (seg, _, _) ->
                        if (seg.isSfx && !SfxCatalog.resolveTag(seg.sfxTag.orEmpty()).isSilentPause) {
                            val balancedFile = File(chunksDir, "balanced_sfx_${idx}.wav")
                            SfxAudioProcessor.balanceSfxWavFile(preparedWavs[idx], balancedFile, targetSpeechRms)
                            tempTrimmed += balancedFile
                            preparedWavs[idx] = balancedFile
                        }
                    }
                }

                val timedInputs = resolvedFiles.mapIndexed { idx, (seg, _, _) ->
                    TimedChunkInput(
                        segmentIndex = seg.index,
                        text = seg.text,
                        durationMs = Mp3Validator.inspectWavDurationMs(preparedWavs[idx]),
                        isSfx = seg.isSfx
                    )
                }
                val cues = SubtitleGenerator.buildSubtitleCues(timedInputs, interChunkPauseMs = effectivePauseMs)
                val outWav = File(jobDir, "tts_dry.wav")
                File(jobDir, "tts_dry.mp3").delete()
                val bytes = Mp3Validator.mergeWavChunks(
                    chunkFiles = preparedWavs,
                    outputFile = outWav,
                    interChunkPauseMs = effectivePauseMs
                )
                return Triple(outWav, bytes, cues)
            } finally {
                tempTrimmed.forEach { it.delete() }
            }
        }

        val anyMp3 = resolvedFiles.any { !it.third }
        val anyWav = resolvedFiles.any { it.third }

        return if (anyMp3 && !anyWav && !anySfx) {
            val timedInputs = resolvedFiles.map { (seg, file, _) ->
                TimedChunkInput(
                    segmentIndex = seg.index,
                    text = seg.text,
                    durationMs = Mp3Validator.inspectAudioDurationMs(file),
                    isSfx = false
                )
            }
            val cues = SubtitleGenerator.buildSubtitleCues(timedInputs, interChunkPauseMs = 0L)
            val outMp3 = File(jobDir, "tts_dry.mp3")
            File(jobDir, "tts_dry.wav").delete()
            val bytes = Mp3Validator.mergeMp3Chunks(resolvedFiles.map { it.second }, outMp3)
            Triple(outMp3, bytes, cues)
        } else {
            // Either all WAV or heterogeneous mix (Edge/Cloud MP3 + Android WAV / SFX WAV)
            val tempDecoded = mutableListOf<File>()
            try {
                val wavInputs = resolvedFiles.mapIndexed { idx, (_, file, isWav) ->
                    if (isWav) {
                        file
                    } else {
                        val decoded = File(chunksDir, "decoded_${idx}.wav")
                        AudioDecoder.decodeAudioFileToWav(file, decoded)
                        tempDecoded += decoded
                        decoded
                    }
                }.toMutableList()

                if (anySfx) {
                    val speechWavs = resolvedFiles.mapIndexedNotNull { idx, (seg, _, _) ->
                        if (!seg.isSfx) wavInputs[idx] else null
                    }
                    val targetSpeechRms = SfxAudioProcessor.measureSpeechRmsNormalized(speechWavs)
                    resolvedFiles.forEachIndexed { idx, (seg, _, _) ->
                        if (seg.isSfx && !SfxCatalog.resolveTag(seg.sfxTag.orEmpty()).isSilentPause) {
                            val balancedFile = File(chunksDir, "balanced_sfx_${idx}.wav")
                            SfxAudioProcessor.balanceSfxWavFile(wavInputs[idx], balancedFile, targetSpeechRms)
                            tempDecoded += balancedFile
                            wavInputs[idx] = balancedFile
                        }
                    }
                }

                val timedInputs = resolvedFiles.mapIndexed { idx, (seg, _, _) ->
                    TimedChunkInput(
                        segmentIndex = seg.index,
                        text = seg.text,
                        durationMs = Mp3Validator.inspectWavDurationMs(wavInputs[idx]),
                        isSfx = seg.isSfx
                    )
                }
                val cues = SubtitleGenerator.buildSubtitleCues(timedInputs, interChunkPauseMs = interChunkPauseMs)
                val outWav = File(jobDir, "tts_dry.wav")
                File(jobDir, "tts_dry.mp3").delete()
                val bytes = Mp3Validator.mergeWavChunks(
                    chunkFiles = wavInputs,
                    outputFile = outWav,
                    interChunkPauseMs = interChunkPauseMs
                )
                Triple(outWav, bytes, cues)
            } finally {
                tempDecoded.forEach { it.delete() }
            }
        }
    }

    suspend fun mixExistingSpeechWithBgm(
        jobId: String,
        drySpeechPath: String,
        bgmTrackPath: String,
        bgmVolumePercent: Int,
        masteringEnabled: Boolean = true,
        masteringLevel: MasteringLevel = MasteringLevel.STANDARD
    ): Triple<File, Long, Double> = withContext(Dispatchers.IO) {
        val jobDir = File(jobsRootDir, jobId).apply { mkdirs() }
        val dryFile = File(drySpeechPath)
        val bgmFile = File(bgmTrackPath)
        val mixedOut = File(jobDir, "mixed_output.wav")
        val mixedBytes = AudioMixer.mixSpeechWithBackgroundMusic(
            speechFile = dryFile,
            bgmFile = bgmFile,
            outputWavFile = mixedOut,
            bgmVolume = (bgmVolumePercent.coerceIn(0, 100)) / 100f
        )
        val (finalOut, finalBytes) = if (masteringEnabled) {
            val masteredOut = File(jobDir, "mastered_output.wav")
            val masteredBytes = AudioMasteringEngine.masterAudioFile(
                inputFile = mixedOut,
                outputWavFile = masteredOut,
                level = masteringLevel
            )
            masteredOut to masteredBytes
        } else {
            mixedOut to mixedBytes
        }
        val duration = Mp3Validator.inspectMp3DurationSeconds(finalOut)
        Triple(finalOut, finalBytes, duration)
    }

    suspend fun masterExistingAudio(
        jobId: String,
        sourceAudioPath: String,
        level: MasteringLevel = MasteringLevel.STANDARD
    ): Triple<File, Long, Double> = withContext(Dispatchers.IO) {
        val jobDir = File(jobsRootDir, jobId).apply { mkdirs() }
        val srcFile = File(sourceAudioPath)
        val masteredOut = File(jobDir, "mastered_output.wav")
        val masteredBytes = AudioMasteringEngine.masterAudioFile(
            inputFile = srcFile,
            outputWavFile = masteredOut,
            level = level
        )
        val duration = Mp3Validator.inspectMp3DurationSeconds(masteredOut)
        Triple(masteredOut, masteredBytes, duration)
    }

    suspend fun retryMergeOnly(
        jobId: String,
        segments: List<TextSegment>,
        bgmTrackPath: String? = null,
        bgmVolumePercent: Int = 15,
        autoSilenceRemoverEnabled: Boolean = false,
        maxSilenceMs: Int = SilenceTrimmer.DEFAULT_MAX_SILENCE_MS,
        customSfxPath: String? = null,
        masteringEnabled: Boolean = true,
        masteringLevel: MasteringLevel = MasteringLevel.STANDARD
    ): JobResult =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val jobDir = File(jobsRootDir, jobId)
            val chunksDir = File(jobDir, "chunks")
            val playable = segments.filter { it.isPlayableAudio }
            require(playable.isNotEmpty()) { "No speakable segments to merge." }

            playable.filter { it.isSfx }.forEach { seg ->
                val wavFile = chunkFileFor(chunksDir, seg, "wav")
                SfxAudioProcessor.prepareSfxWav(
                    context = appContext,
                    rawTagContent = seg.sfxTag,
                    customSfxPath = customSfxPath,
                    outputWavFile = wavFile
                )
            }

            val (dryFile, dryBytes, subtitleCues) = mergeResolvedSegments(
                jobDir = jobDir,
                chunksDir = chunksDir,
                speakableSegments = playable,
                autoSilenceRemoverEnabled = autoSilenceRemoverEnabled,
                maxSilenceMs = maxSilenceMs
            )
            val bgmFile = bgmTrackPath?.takeIf { it.isNotBlank() }?.let { File(it) }?.takeIf { it.exists() }
            val shouldMixBgm = bgmFile != null && bgmVolumePercent > 0
            val (mixedOrDryFile, mixedOrDryBytes) = if (shouldMixBgm && bgmFile != null) {
                val mixedOut = File(jobDir, "mixed_output.wav")
                val mixedBytes = AudioMixer.mixSpeechWithBackgroundMusic(
                    speechFile = dryFile,
                    bgmFile = bgmFile,
                    outputWavFile = mixedOut,
                    bgmVolume = (bgmVolumePercent.coerceIn(0, 100)) / 100f
                )
                mixedOut to mixedBytes
            } else {
                dryFile to dryBytes
            }

            val (finalFile, sizeBytes) = if (masteringEnabled) {
                val masteredOut = File(jobDir, "mastered_output.wav")
                val masteredBytes = AudioMasteringEngine.masterAudioFile(
                    inputFile = mixedOrDryFile,
                    outputWavFile = masteredOut,
                    level = masteringLevel
                )
                masteredOut to masteredBytes
            } else {
                mixedOrDryFile to mixedOrDryBytes
            }

            val duration = Mp3Validator.inspectMp3DurationSeconds(finalFile)
            val elapsed = kotlin.math.round(((System.currentTimeMillis() - startMs) / 1000.0) * 10.0) / 10.0

            val baseEngine = if (dryFile.extension == "mp3") "Cloud Neural MP3" else "Self-Healing WAV Audio"
            val bgmSuffix = if (shouldMixBgm) " + BGM ($bgmVolumePercent%)" else ""
            val masterSuffix = if (masteringEnabled) " + Mastered (${masteringLevel.key})" else ""
            JobResult(
                jobId = jobId,
                outputPath = finalFile.absolutePath,
                dryOutputPath = dryFile.absolutePath,
                fileSizeBytes = sizeBytes,
                durationSeconds = duration,
                totalChunks = playable.size,
                totalElapsedSeconds = elapsed,
                wordsProcessed = segments.sumOf { it.wordCount },
                charsProcessed = segments.sumOf { it.charCount },
                engineUsed = "$baseEngine$bgmSuffix$masterSuffix",
                hasBackgroundMusicMix = shouldMixBgm,
                subtitleCues = subtitleCues
            )
        }

    private fun summarizeEnginesUsed(tiers: List<SynthesisTier>, outputFile: File): String {
        val distinct = tiers.distinct()
        if (distinct.isEmpty()) {
            return if (outputFile.extension == "mp3") "Edge / Cloud MP3" else "Android Self-Healing WAV"
        }
        return when {
            distinct.size == 1 -> distinct.first().label
            SynthesisTier.PHONETIC_AR_TO_EN in distinct -> "Self-Healing (+Phonetic AR->EN)"
            else -> distinct.joinToString(" + ") { it.label }
        }
    }

    private fun chunkFileFor(chunksDir: File, segment: TextSegment, ext: String): File {
        val padded = segment.index.toString().padStart(5, '0')
        val langTag = if (segment.isSfx) "sfx" else segment.language.code
        return File(chunksDir, "chunk_${padded}_${langTag}.$ext")
    }
}
