package com.example.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object SfxAudioProcessor {

    const val TARGET_SAMPLE_RATE = 24_000
    const val PAUSE_DURATION_MS = 1_500
    const val DEFAULT_SPEECH_RMS = 0.145
    const val SFX_RELATIVE_TO_SPEECH = 0.85
    const val MAX_PEAK_RATIO = 0.72
    const val MAX_CUSTOM_SFX_SECONDS = 12.0

    fun prepareSfxWav(
        context: Context,
        rawTagContent: String?,
        customSfxPath: String?,
        outputWavFile: File
    ): Long {
        val resolvedType = SfxCatalog.resolveTag(rawTagContent.orEmpty())
        outputWavFile.parentFile?.mkdirs()

        if (resolvedType == BuiltInSfxType.PAUSE) {
            if (tryCopyRawResourceWav(context, resolvedType.rawResId, outputWavFile)) {
                return outputWavFile.length()
            }
            val silence = generateSilencePcm(durationMs = PAUSE_DURATION_MS)
            return AudioDecoder.writePcm16ToWav(silence, outputWavFile)
        }

        if (resolvedType == BuiltInSfxType.CUSTOM) {
            val customFile = customSfxPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                ?.takeIf { it.exists() && it.length() > 64L }
            if (customFile != null) {
                val preparedCustom = runCatching {
                    val decoded = AudioDecoder.decodeToPcm16(customFile)
                    val mono24k = AudioMixer.alignBgmToTarget(
                        bgm = decoded,
                        targetRate = TARGET_SAMPLE_RATE,
                        targetChannels = 1
                    )
                    val maxFrames = (TARGET_SAMPLE_RATE * MAX_CUSTOM_SFX_SECONDS).toInt()
                    val capped = if (mono24k.frameCount > maxFrames) {
                        PcmAudio(
                            sampleRate = mono24k.sampleRate,
                            channels = 1,
                            samples = mono24k.samples.copyOf(maxFrames)
                        )
                    } else {
                        mono24k
                    }
                    val faded = applySoftEdgeFades(capped, fadeInMs = 10, fadeOutMs = 25)
                    val balanced = balanceSfxPcmToSpeechLevel(faded, DEFAULT_SPEECH_RMS)
                    AudioDecoder.writePcm16ToWav(balanced, outputWavFile)
                }.getOrNull()
                if (preparedCustom != null && Mp3Validator.isValidWavFile(outputWavFile)) {
                    return preparedCustom
                }
            }
            // Graceful fallback to gentle notification ding if custom audio hasn't been uploaded yet
            return prepareBuiltInTonalWav(context, BuiltInSfxType.DING, outputWavFile)
        }

        return prepareBuiltInTonalWav(context, resolvedType, outputWavFile)
    }

    private fun prepareBuiltInTonalWav(
        context: Context,
        type: BuiltInSfxType,
        outputWavFile: File
    ): Long {
        if (tryCopyRawResourceWav(context, type.rawResId, outputWavFile)) {
            return outputWavFile.length()
        }
        val fallbackPcm = generateFallbackSfxPcm(type)
        val balanced = balanceSfxPcmToSpeechLevel(fallbackPcm, DEFAULT_SPEECH_RMS)
        return AudioDecoder.writePcm16ToWav(balanced, outputWavFile)
    }

    private fun tryCopyRawResourceWav(
        context: Context,
        rawResId: Int?,
        outputWavFile: File
    ): Boolean {
        if (rawResId == null) return false
        return runCatching {
            context.resources.openRawResource(rawResId).use { input ->
                FileOutputStream(outputWavFile).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            Mp3Validator.isValidWavFile(outputWavFile, minPcmBytes = 32L)
        }.getOrDefault(false)
    }

    fun measureSpeechRmsNormalized(speechWavFiles: List<File>): Double {
        if (speechWavFiles.isEmpty()) return DEFAULT_SPEECH_RMS
        val measuredRmsValues = mutableListOf<Double>()
        for (file in speechWavFiles.take(8)) {
            val pcm = runCatching { AudioDecoder.parseWavToPcm16(file) }.getOrNull() ?: continue
            val rms = computeActiveRmsNormalized(pcm, activityThreshold = 0.015)
            if (rms > 0.01) {
                measuredRmsValues += rms
            }
        }
        if (measuredRmsValues.isEmpty()) return DEFAULT_SPEECH_RMS
        val sorted = measuredRmsValues.sorted()
        val median = sorted[sorted.size / 2]
        return median.coerceIn(0.09, 0.24)
    }

    fun balanceSfxWavFile(
        sfxWavFile: File,
        outputWavFile: File,
        targetSpeechRms: Double
    ) {
        val pcm = AudioDecoder.parseWavToPcm16(sfxWavFile)
        val balanced = balanceSfxPcmToSpeechLevel(
            sfxPcm = pcm,
            targetSpeechRms = targetSpeechRms
        )
        AudioDecoder.writePcm16ToWav(balanced, outputWavFile)
    }

    fun balanceSfxPcmToSpeechLevel(
        sfxPcm: PcmAudio,
        targetSpeechRms: Double = DEFAULT_SPEECH_RMS,
        relativeLevel: Double = SFX_RELATIVE_TO_SPEECH,
        maxPeakRatio: Double = MAX_PEAK_RATIO
    ): PcmAudio {
        if (sfxPcm.samples.isEmpty()) return sfxPcm
        val currentRms = computeActiveRmsNormalized(sfxPcm, activityThreshold = 0.008)
        if (currentRms < 1e-5) return sfxPcm

        var maxAbsSample = 0
        for (s in sfxPcm.samples) {
            val a = abs(s.toInt())
            if (a > maxAbsSample) maxAbsSample = a
        }
        if (maxAbsSample == 0) return sfxPcm

        val desiredRms = (targetSpeechRms.coerceIn(0.06, 0.28) * relativeLevel)
        var gain = (desiredRms / currentRms).coerceIn(0.05, 6.0)
        val peakCap = maxPeakRatio * 32767.0
        if (maxAbsSample * gain > peakCap) {
            gain = peakCap / maxAbsSample.toDouble()
        }

        if (abs(gain - 1.0) < 0.03) return sfxPcm

        val scaled = ShortArray(sfxPcm.samples.size)
        for (i in sfxPcm.samples.indices) {
            val v = (sfxPcm.samples[i].toDouble() * gain)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            scaled[i] = v.toShort()
        }
        return sfxPcm.copy(samples = scaled)
    }

    fun computeActiveRmsNormalized(pcm: PcmAudio, activityThreshold: Double = 0.012): Double {
        if (pcm.samples.isEmpty()) return 0.0
        val thresh = activityThreshold * 32767.0
        var activeSumSq = 0.0
        var activeCount = 0
        var totalSumSq = 0.0
        for (s in pcm.samples) {
            val v = s.toDouble()
            val sq = v * v
            totalSumSq += sq
            if (abs(v) >= thresh) {
                activeSumSq += sq
                activeCount++
            }
        }
        val rmsRaw = if (activeCount >= minOf(120, pcm.samples.size / 10).coerceAtLeast(1)) {
            sqrt(activeSumSq / activeCount)
        } else {
            sqrt(totalSumSq / pcm.samples.size)
        }
        return rmsRaw / 32767.0
    }

    fun applySoftEdgeFades(
        pcm: PcmAudio,
        fadeInMs: Int = 10,
        fadeOutMs: Int = 25
    ): PcmAudio {
        val frames = pcm.frameCount
        if (frames <= 4 || pcm.channels <= 0) return pcm
        val out = pcm.samples.copyOf()
        val fadeInFrames = minOf(frames / 3, (pcm.sampleRate * fadeInMs) / 1000)
        val fadeOutFrames = minOf(frames / 3, (pcm.sampleRate * fadeOutMs) / 1000)

        for (f in 0 until fadeInFrames) {
            val g = f.toFloat() / fadeInFrames.coerceAtLeast(1).toFloat()
            val base = f * pcm.channels
            for (c in 0 until pcm.channels) {
                out[base + c] = (out[base + c] * g).roundToInt().toShort()
            }
        }
        for (f in 0 until fadeOutFrames) {
            val g = (fadeOutFrames - 1 - f).toFloat() / fadeOutFrames.coerceAtLeast(1).toFloat()
            val frameIdx = frames - fadeOutFrames + f
            val base = frameIdx * pcm.channels
            for (c in 0 until pcm.channels) {
                out[base + c] = (out[base + c] * g).roundToInt().toShort()
            }
        }
        return pcm.copy(samples = out)
    }

    fun generateSilencePcm(
        sampleRate: Int = TARGET_SAMPLE_RATE,
        durationMs: Int = PAUSE_DURATION_MS
    ): PcmAudio {
        val count = ((sampleRate.toLong() * durationMs.toLong()) / 1000L).toInt().coerceAtLeast(1)
        return PcmAudio(sampleRate = sampleRate, channels = 1, samples = ShortArray(count))
    }

    fun generateFallbackSfxPcm(type: BuiltInSfxType): PcmAudio {
        val sr = TARGET_SAMPLE_RATE
        return when (type) {
            BuiltInSfxType.PAUSE -> generateSilencePcm(sr, PAUSE_DURATION_MS)
            BuiltInSfxType.WHOOSH -> {
                val n = (sr * 0.75).toInt()
                val out = ShortArray(n)
                var seed = 0x13579BDF
                var lp1 = 0.0
                var lp2 = 0.0
                var phase = 0.0
                for (i in 0 until n) {
                    seed = seed * 1664525 + 1013904223
                    val white = ((seed shr 16) and 0xFFFF) / 32768.0 - 1.0
                    val u = i.toDouble() / (n - 1).coerceAtLeast(1)
                    val env = sin(PI * u).pow(1.35)
                    val fc = 200.0 + 850.0 * sin(PI * u).pow(1.6)
                    val alpha = minOf(0.85, (2.0 * PI * fc) / (2.0 * PI * fc + sr))
                    lp1 += alpha * (white - lp1)
                    lp2 += alpha * (lp1 - lp2)
                    val freq = 160.0 + 260.0 * sin(PI * u)
                    phase += 2.0 * PI * freq / sr
                    val sample = env * (0.48 * lp2 + 0.22 * sin(phase)) * 0.6
                    out[i] = (sample * 32767.0).roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                PcmAudio(sr, 1, out)
            }
            BuiltInSfxType.CHIME -> {
                val dur = 0.95
                val n = (sr * dur).toInt()
                val out = ShortArray(n)
                val notes = listOf(
                    Triple(0.00, 659.25, 0.35),
                    Triple(0.11, 830.61, 0.35),
                    Triple(0.22, 987.77, 0.40),
                    Triple(0.33, 1318.51, 0.45)
                )
                for (i in 0 until n) {
                    val t = i.toDouble() / sr
                    val fadeOut = minOf(1.0, (dur - t) / 0.08)
                    var acc = 0.0
                    for ((onset, freq, weight) in notes) {
                        if (t >= onset) {
                            val dt = t - onset
                            val attack = minOf(1.0, dt / 0.008)
                            val decay = exp(-dt * 4.5)
                            acc += weight * attack * decay * (
                                0.78 * sin(2.0 * PI * freq * dt) +
                                    0.22 * sin(2.0 * PI * freq * 2.0 * dt) * exp(-dt * 6.0)
                                )
                        }
                    }
                    out[i] = (acc * fadeOut * 0.45 * 32767.0).roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                PcmAudio(sr, 1, out)
            }
            BuiltInSfxType.DING, BuiltInSfxType.CUSTOM -> {
                val dur = 0.70
                val n = (sr * dur).toInt()
                val out = ShortArray(n)
                for (i in 0 until n) {
                    val t = i.toDouble() / sr
                    val fadeIn = minOf(1.0, t / 0.008)
                    val fadeOut = minOf(1.0, (dur - t) / 0.06)
                    val sig = (
                        0.65 * sin(2.0 * PI * 880.0 * t) * exp(-t * 5.8) +
                            0.24 * sin(2.0 * PI * 1760.0 * t) * exp(-t * 11.0) +
                            0.11 * sin(2.0 * PI * 2637.02 * t) * exp(-t * 17.0)
                        )
                    out[i] = (0.38 * fadeIn * fadeOut * sig * 32767.0).roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                PcmAudio(sr, 1, out)
            }
        }
    }
}
