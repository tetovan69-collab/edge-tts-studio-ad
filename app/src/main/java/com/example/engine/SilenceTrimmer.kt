package com.example.engine

import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SilenceTrimStats(
    val originalDurationMs: Long,
    val trimmedDurationMs: Long,
    val removedMs: Long
)

/**
 * Pure Kotlin PCM16 silence detector and trimmer.
 *
 * Analyzes audio energy in 10ms frames against a dBFS threshold (default -40 dB).
 * Trims silence runs exceeding [maxSilenceMs] while always preserving a safety
 * padding window ([paddingMs], default 50ms) around speech boundaries so consonant
 * onsets and trailing decays are never clipped.
 */
object SilenceTrimmer {

    const val DEFAULT_THRESHOLD_DB = -40.0
    const val DEFAULT_PADDING_MS = 50
    const val DEFAULT_WINDOW_MS = 10
    const val DEFAULT_MAX_SILENCE_MS = 300

    fun dbToAmplitude(thresholdDb: Double): Double {
        return 32767.0 * 10.0.pow(thresholdDb / 20.0)
    }

    fun trimFileSilences(
        inputFile: File,
        outputWavFile: File,
        maxSilenceMs: Int = DEFAULT_MAX_SILENCE_MS,
        thresholdDb: Double = DEFAULT_THRESHOLD_DB,
        paddingMs: Int = DEFAULT_PADDING_MS
    ): SilenceTrimStats {
        val pcm = AudioDecoder.decodeToPcm16(inputFile)
        val originalMs = ((pcm.frameCount.toDouble() / pcm.sampleRate.toDouble()) * 1000.0).toLong()
        val trimmed = trimLongSilences(
            pcm = pcm,
            maxSilenceMs = maxSilenceMs,
            thresholdDb = thresholdDb,
            paddingMs = paddingMs
        )
        AudioDecoder.writePcm16ToWav(trimmed, outputWavFile)
        val trimmedMs = ((trimmed.frameCount.toDouble() / trimmed.sampleRate.toDouble()) * 1000.0).toLong()
        return SilenceTrimStats(
            originalDurationMs = originalMs,
            trimmedDurationMs = trimmedMs,
            removedMs = (originalMs - trimmedMs).coerceAtLeast(0L)
        )
    }

    fun trimLongSilences(
        pcm: PcmAudio,
        maxSilenceMs: Int = DEFAULT_MAX_SILENCE_MS,
        thresholdDb: Double = DEFAULT_THRESHOLD_DB,
        paddingMs: Int = DEFAULT_PADDING_MS
    ): PcmAudio {
        val totalFrames = pcm.frameCount
        val channels = pcm.channels
        val sampleRate = pcm.sampleRate
        if (totalFrames <= 0 || channels <= 0 || sampleRate <= 0) return pcm

        val safeMaxSilenceMs = maxSilenceMs.coerceAtLeast(paddingMs * 2)
        val windowFrames = ((sampleRate * DEFAULT_WINDOW_MS.toLong()) / 1000L).toInt().coerceAtLeast(1)
        val paddingFrames = ((sampleRate * paddingMs.toLong()) / 1000L).toInt().coerceAtLeast(1)
        val maxSilenceFrames = ((sampleRate * safeMaxSilenceMs.toLong()) / 1000L).toInt().coerceAtLeast(paddingFrames * 2)
        val thresholdAmp = dbToAmplitude(thresholdDb)

        val numWindows = (totalFrames + windowFrames - 1) / windowFrames
        val isActiveWindow = BooleanArray(numWindows)
        var anyActive = false

        for (w in 0 until numWindows) {
            val startFrame = w * windowFrames
            val endFrame = minOf(totalFrames, startFrame + windowFrames)
            var sumSq = 0.0
            var count = 0
            for (frame in startFrame until endFrame) {
                val base = frame * channels
                for (ch in 0 until channels) {
                    val sample = pcm.samples[base + ch].toDouble()
                    sumSq += sample * sample
                    count++
                }
            }
            val rms = if (count > 0) sqrt(sumSq / count) else 0.0
            if (rms >= thresholdAmp) {
                isActiveWindow[w] = true
                anyActive = true
            }
        }

        if (!anyActive) {
            // Pure-silence fallback: cap duration cleanly without returning an empty file
            val keepFrames = minOf(totalFrames, maxSilenceFrames)
            if (keepFrames >= totalFrames) return pcm
            return PcmAudio(
                sampleRate = sampleRate,
                channels = channels,
                samples = pcm.samples.copyOfRange(0, keepFrames * channels)
            )
        }

        // Group contiguous active windows into speech frame intervals
        val speechIntervals = mutableListOf<IntRange>()
        var w = 0
        while (w < numWindows) {
            if (!isActiveWindow[w]) {
                w++
                continue
            }
            val startW = w
            while (w < numWindows && isActiveWindow[w]) {
                w++
            }
            val endW = w
            val startFrame = startW * windowFrames
            val endFrame = minOf(totalFrames, endW * windowFrames)
            speechIntervals += startFrame until endFrame
        }

        val keptIntervals = mutableListOf<IntRange>()

        // 1. Leading silence (keep up to paddingFrames before first speech onset)
        val firstSpeechStart = speechIntervals.first().first
        if (firstSpeechStart > 0) {
            val leadStart = maxOf(0, firstSpeechStart - paddingFrames)
            keptIntervals += leadStart until firstSpeechStart
        }

        // 2. Speech bursts + internal silence gaps
        for (i in speechIntervals.indices) {
            val current = speechIntervals[i]
            keptIntervals += current

            if (i < speechIntervals.lastIndex) {
                val next = speechIntervals[i + 1]
                val gapStart = current.last + 1
                val gapEnd = next.first
                val gapFrames = gapEnd - gapStart
                if (gapFrames <= 0) continue

                if (gapFrames <= maxSilenceFrames) {
                    keptIntervals += gapStart until gapEnd
                } else {
                    val headKeep = minOf(gapFrames, maxOf(paddingFrames, maxSilenceFrames / 2))
                    val remaining = gapFrames - headKeep
                    val tailKeep = minOf(remaining, maxOf(paddingFrames, maxSilenceFrames - headKeep))
                    if (headKeep > 0) {
                        keptIntervals += gapStart until (gapStart + headKeep)
                    }
                    if (tailKeep > 0) {
                        keptIntervals += (gapEnd - tailKeep) until gapEnd
                    }
                }
            }
        }

        // 3. Trailing silence (keep up to paddingFrames after final speech end)
        val lastSpeechEnd = speechIntervals.last().last + 1
        if (lastSpeechEnd < totalFrames) {
            val trailEnd = minOf(totalFrames, lastSpeechEnd + paddingFrames)
            keptIntervals += lastSpeechEnd until trailEnd
        }

        // Merge adjacent or overlapping intervals
        val mergedIntervals = mutableListOf<IntRange>()
        for (interval in keptIntervals) {
            if (interval.first > interval.last) continue
            if (mergedIntervals.isEmpty()) {
                mergedIntervals += interval
            } else {
                val prev = mergedIntervals.last()
                if (interval.first <= prev.last + 1) {
                    mergedIntervals[mergedIntervals.lastIndex] = prev.first..maxOf(prev.last, interval.last)
                } else {
                    mergedIntervals += interval
                }
            }
        }

        val outFrames = mergedIntervals.sumOf { (it.last - it.first + 1) }
        if (outFrames <= 0 || outFrames >= totalFrames) {
            return pcm
        }

        val outSamples = ShortArray(outFrames * channels)
        val seamFadeFrames = minOf((sampleRate * 4) / 1000, paddingFrames / 2).coerceAtLeast(1)
        var writeFrameCursor = 0

        mergedIntervals.forEachIndexed { idx, interval ->
            val segFrames = interval.last - interval.first + 1
            System.arraycopy(
                pcm.samples,
                interval.first * channels,
                outSamples,
                writeFrameCursor * channels,
                segFrames * channels
            )

            // Smooth tiny 4ms fade across cut seams to prevent zero-crossing clicks
            val hasCutBefore = idx > 0 && mergedIntervals[idx - 1].last + 1 < interval.first
            val hasCutAfter = idx < mergedIntervals.lastIndex && interval.last + 1 < mergedIntervals[idx + 1].first

            if (hasCutBefore) {
                val fadeLen = minOf(seamFadeFrames, segFrames)
                for (f in 0 until fadeLen) {
                    val gain = f.toFloat() / fadeLen.toFloat()
                    val base = (writeFrameCursor + f) * channels
                    for (ch in 0 until channels) {
                        outSamples[base + ch] = (outSamples[base + ch] * gain).roundToInt().toShort()
                    }
                }
            }
            if (hasCutAfter) {
                val fadeLen = minOf(seamFadeFrames, segFrames)
                for (f in 0 until fadeLen) {
                    val gain = (fadeLen - 1 - f).toFloat() / fadeLen.toFloat()
                    val base = (writeFrameCursor + segFrames - fadeLen + f) * channels
                    for (ch in 0 until channels) {
                        outSamples[base + ch] = (outSamples[base + ch] * gain).roundToInt().toShort()
                    }
                }
            }

            writeFrameCursor += segFrames
        }

        return PcmAudio(
            sampleRate = sampleRate,
            channels = channels,
            samples = outSamples
        )
    }
}
