package com.example.engine

import com.example.model.MasteringLevel
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Pure Kotlin Studio Audio Mastering & Normalization DSP Engine.
 *
 * Applies a sequential broadcast-grade mastering chain directly on PCM samples:
 * 1. Dynamic Range Compressor (smooth soft-knee envelope compression; Standard: -18 dB, 3:1;
 *    Podcast Boost: -22 dB, 4.5:1) to even out volume differences across Arabic/English voices, SFX, and BGM.
 * 2. Peak Normalization to -1.0 dBFS (~89.1% of 16-bit full scale) across the entire track.
 * 3. Soft/Hard Limiter ensuring every sample remains strictly within 16-bit PCM [-32768, 32767]
 *    with zero digital clipping.
 */
object AudioMasteringEngine {

    const val FULL_SCALE_16BIT = 32768.0
    const val MAX_NORMALIZATION_GAIN = 24.0
    const val DEFAULT_KNEE_WIDTH_DB = 6.0

    fun masterAudioFile(
        inputFile: File,
        outputWavFile: File,
        level: MasteringLevel = MasteringLevel.STANDARD
    ): Long {
        require(inputFile.exists() && inputFile.length() > 44L) {
            "Audio file for mastering is missing or empty: ${inputFile.name}"
        }
        val rawPcm = AudioDecoder.decodeToPcm16(inputFile)
        val masteredPcm = masterPcm16(rawPcm, level)
        val bytes = AudioDecoder.writePcm16ToWav(masteredPcm, outputWavFile)
        if (!Mp3Validator.isValidWavFile(outputWavFile, minPcmBytes = 32L)) {
            outputWavFile.delete()
            error("Mastered audio failed WAV integrity check")
        }
        return bytes
    }

    fun masterPcm16(
        pcm: PcmAudio,
        level: MasteringLevel = MasteringLevel.STANDARD
    ): PcmAudio {
        if (pcm.samples.isEmpty() || pcm.sampleRate <= 0 || pcm.channels <= 0) {
            return pcm
        }

        // Convert 16-bit PCM shorts to normalized double buffer [-1.0, 1.0)
        val work = DoubleArray(pcm.samples.size) { idx ->
            pcm.samples[idx].toDouble() / FULL_SCALE_16BIT
        }

        // 1. Dynamic Compressor
        val compressed = applyDynamicCompressor(
            samples = work,
            sampleRate = pcm.sampleRate,
            channels = pcm.channels,
            level = level
        )

        // Optional subtle harmonic saturation on Podcast Boost for dense social/YouTube presence
        if (level == MasteringLevel.PODCAST_BOOST) {
            for (i in compressed.indices) {
                compressed[i] = tanh(compressed[i] * 1.15)
            }
        }

        // 2. Peak Normalization to -1.0 dBFS (~89.1% max amplitude)
        val normalized = applyPeakNormalization(
            samples = compressed,
            targetPeakDbfs = level.targetPeakDbfs
        )

        // 3. Soft/Hard Limiter + safe 16-bit PCM quantization [-32768..32767]
        val limitedShorts = applyLimiterAndQuantize(
            samples = normalized,
            ceilingDbfs = level.targetPeakDbfs
        )

        return PcmAudio(
            sampleRate = pcm.sampleRate,
            channels = pcm.channels,
            samples = limitedShorts
        )
    }

    internal fun applyDynamicCompressor(
        samples: DoubleArray,
        sampleRate: Int,
        channels: Int,
        level: MasteringLevel,
        kneeWidthDb: Double = DEFAULT_KNEE_WIDTH_DB
    ): DoubleArray {
        if (samples.isEmpty()) return samples
        val frameCount = samples.size / channels
        if (frameCount <= 0) return samples

        val attackCoeff = exp(-1.0 / (sampleRate * (level.attackMs / 1000.0)).coerceAtLeast(1.0))
        val releaseCoeff = exp(-1.0 / (sampleRate * (level.releaseMs / 1000.0)).coerceAtLeast(1.0))
        val thresholdDb = level.thresholdDb
        val ratio = level.ratio.coerceAtLeast(1.0)
        val halfKnee = kneeWidthDb / 2.0
        val slope = (1.0 / ratio) - 1.0
        val out = DoubleArray(samples.size)

        var envelope = 0.0
        for (frame in 0 until frameCount) {
            val base = frame * channels
            var framePeak = 0.0
            for (ch in 0 until channels) {
                val a = abs(samples[base + ch])
                if (a > framePeak) framePeak = a
            }

            envelope = if (framePeak > envelope) {
                attackCoeff * envelope + (1.0 - attackCoeff) * framePeak
            } else {
                releaseCoeff * envelope + (1.0 - releaseCoeff) * framePeak
            }

            val envDb = 20.0 * log10(envelope.coerceAtLeast(1e-6))
            val overshoot = envDb - thresholdDb
            val gainReductionDb = when {
                overshoot <= -halfKnee -> 0.0
                overshoot >= halfKnee -> slope * overshoot
                else -> {
                    val x = overshoot + halfKnee
                    slope * (x * x) / (2.0 * kneeWidthDb)
                }
            }

            val totalGain = 10.0.pow((gainReductionDb + level.makeupGainDb) / 20.0)
            for (ch in 0 until channels) {
                out[base + ch] = samples[base + ch] * totalGain
            }
        }
        return out
    }

    internal fun applyPeakNormalization(
        samples: DoubleArray,
        targetPeakDbfs: Double = -1.0
    ): DoubleArray {
        if (samples.isEmpty()) return samples
        var maxPeak = 0.0
        for (s in samples) {
            val a = abs(s)
            if (a > maxPeak) maxPeak = a
        }
        // Leave digital silence untouched so quiet gaps don't amplify quantization floor
        if (maxPeak < 1e-5) return samples.copyOf()

        val targetLinear = 10.0.pow(targetPeakDbfs / 20.0).coerceIn(0.1, 0.995)
        val gainFactor = (targetLinear / maxPeak).coerceAtMost(MAX_NORMALIZATION_GAIN)
        return DoubleArray(samples.size) { idx -> samples[idx] * gainFactor }
    }

    internal fun applyLimiterAndQuantize(
        samples: DoubleArray,
        ceilingDbfs: Double = -1.0
    ): ShortArray {
        if (samples.isEmpty()) return ShortArray(0)
        val softCeiling = 10.0.pow(ceilingDbfs / 20.0).coerceIn(0.5, 0.98)
        val headroom = (1.0 - softCeiling).coerceAtLeast(0.02)
        val out = ShortArray(samples.size)

        for (i in samples.indices) {
            val x = samples[i]
            val absX = abs(x)
            val shaped = if (absX <= softCeiling) {
                x
            } else {
                val excess = (absX - softCeiling) / headroom
                val limitedMag = softCeiling + headroom * tanh(excess)
                if (x >= 0.0) limitedMag else -limitedMag
            }
            val scaled = (shaped * Short.MAX_VALUE.toDouble())
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = scaled.toShort()
        }
        return out
    }
}
