package com.example.engine

import java.io.File
import kotlin.math.roundToInt

/**
 * Pure Kotlin PCM16 Audio Mixing Engine backed by Android MediaExtractor + MediaCodec decoding.
 * - Adjusts background music gain by user volume percentage (e.g., 0.15f for 15%).
 * - Aligns sample rates & channels cleanly (including stereo-to-mono downmix).
 * - Automatically loops background music when shorter than speech, or trims to match speech duration.
 * - Applies a smooth 2-second linear fade-out on the background music at the end of the track.
 */
object AudioMixer {

    const val DEFAULT_FADE_OUT_SECONDS = 2.0

    fun mixSpeechWithBackgroundMusic(
        speechFile: File,
        bgmFile: File,
        outputWavFile: File,
        bgmVolume: Float,
        fadeOutSeconds: Double = DEFAULT_FADE_OUT_SECONDS
    ): Long {
        require(speechFile.exists() && speechFile.length() > 44L) {
            "Speech audio file is missing or empty"
        }
        require(bgmFile.exists() && bgmFile.length() > 44L) {
            "Background music file is missing or invalid"
        }

        val speechPcm = AudioDecoder.decodeToPcm16(speechFile)
        val bgmPcm = AudioDecoder.decodeToPcm16(bgmFile)
        val mixedPcm = mixPcm16(
            speech = speechPcm,
            bgm = bgmPcm,
            bgmVolume = bgmVolume,
            fadeOutSeconds = fadeOutSeconds
        )
        val bytes = AudioDecoder.writePcm16ToWav(mixedPcm, outputWavFile)
        if (!Mp3Validator.isValidWavFile(outputWavFile)) {
            outputWavFile.delete()
            error("Mixed audio failed WAV integrity check")
        }
        return bytes
    }

    fun mixPcm16(
        speech: PcmAudio,
        bgm: PcmAudio,
        bgmVolume: Float,
        fadeOutSeconds: Double = DEFAULT_FADE_OUT_SECONDS
    ): PcmAudio {
        val speechFrames = speech.frameCount
        if (speechFrames <= 0 || speech.channels <= 0) return speech

        val clampedVol = bgmVolume.coerceIn(0f, 1f)
        if (clampedVol <= 0f || bgm.frameCount <= 0 || bgm.channels <= 0) {
            return speech
        }

        val alignedBgm = alignBgmToTarget(
            bgm = bgm,
            targetRate = speech.sampleRate,
            targetChannels = speech.channels
        )
        val bgmFrames = alignedBgm.frameCount
        if (bgmFrames <= 0) return speech

        val channels = speech.channels
        val outSamples = ShortArray(speechFrames * channels)
        val fadeFrames = if (fadeOutSeconds <= 0.0) {
            0
        } else {
            minOf(speechFrames, (speech.sampleRate * fadeOutSeconds).roundToInt().coerceAtLeast(1))
        }
        val fadeStartFrame = speechFrames - fadeFrames

        for (frame in 0 until speechFrames) {
            val fadeFactor = if (fadeFrames > 0 && frame >= fadeStartFrame) {
                if (fadeFrames == 1) 0f
                else ((speechFrames - 1 - frame).toFloat() / (fadeFrames - 1).toFloat()).coerceIn(0f, 1f)
            } else {
                1f
            }

            val bgmGain = clampedVol * fadeFactor
            val bgmFrame = frame % bgmFrames

            val speechBase = frame * channels
            val bgmBase = bgmFrame * channels
            for (ch in 0 until channels) {
                val s = speech.samples[speechBase + ch].toInt()
                val m = alignedBgm.samples[bgmBase + ch].toInt()
                val mixed = (s + (m * bgmGain).roundToInt())
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outSamples[speechBase + ch] = mixed.toShort()
            }
        }

        return PcmAudio(
            sampleRate = speech.sampleRate,
            channels = channels,
            samples = outSamples
        )
    }

    fun alignBgmToTarget(
        bgm: PcmAudio,
        targetRate: Int,
        targetChannels: Int
    ): PcmAudio {
        val srcFrames = bgm.frameCount
        if (srcFrames <= 0 || bgm.channels <= 0) return bgm
        if (bgm.sampleRate == targetRate && bgm.channels == targetChannels) return bgm

        val ratio = targetRate.toDouble() / bgm.sampleRate.toDouble()
        val dstFrames = maxOf(1, (srcFrames * ratio).roundToInt())
        val out = ShortArray(dstFrames * targetChannels)

        for (i in 0 until dstFrames) {
            val srcPos = (i / ratio).coerceIn(0.0, (srcFrames - 1).toDouble())
            val idx0 = srcPos.toInt()
            val idx1 = minOf(idx0 + 1, srcFrames - 1)
            val frac = srcPos - idx0

            if (targetChannels == 1 && bgm.channels > 1) {
                var sum0 = 0
                var sum1 = 0
                for (c in 0 until bgm.channels) {
                    sum0 += bgm.samples[idx0 * bgm.channels + c].toInt()
                    sum1 += bgm.samples[idx1 * bgm.channels + c].toInt()
                }
                val avg0 = sum0.toDouble() / bgm.channels
                val avg1 = sum1.toDouble() / bgm.channels
                val interpolated = (avg0 + (avg1 - avg0) * frac)
                    .roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out[i] = interpolated.toShort()
            } else {
                for (ch in 0 until targetChannels) {
                    val srcCh = ch.coerceAtMost(bgm.channels - 1)
                    val s0 = bgm.samples[idx0 * bgm.channels + srcCh].toInt()
                    val s1 = bgm.samples[idx1 * bgm.channels + srcCh].toInt()
                    val interpolated = (s0 + (s1 - s0) * frac)
                        .roundToInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    out[i * targetChannels + ch] = interpolated.toShort()
                }
            }
        }

        return PcmAudio(
            sampleRate = targetRate,
            channels = targetChannels,
            samples = out
        )
    }
}
