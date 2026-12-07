package com.example.engine

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class PcmAudio(
    val sampleRate: Int,
    val channels: Int,
    val samples: ShortArray
) {
    val frameCount: Int
        get() = if (channels <= 0) 0 else samples.size / channels

    val durationSeconds: Double
        get() = if (sampleRate <= 0 || channels <= 0) 0.0 else frameCount.toDouble() / sampleRate.toDouble()
}

/**
 * Decodes compressed audio files (MP3, AAC, M4A, OGG, FLAC, WAV) into raw PCM16
 * using Android MediaExtractor + MediaCodec or RIFF WAV parsing so multi-engine chunks
 * and background music tracks can be cleanly merged and mixed.
 */
object AudioDecoder {

    fun decodeToPcm16(inputFile: File): PcmAudio {
        if (Mp3Validator.isValidWavFile(inputFile)) {
            return parseWavToPcm16(inputFile)
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(inputFile.absolutePath)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            require(audioTrackIndex >= 0 && inputFormat != null) {
                "No audio track found in ${inputFile.name}"
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 24000
            var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val pcmOut = ByteArrayOutputStream()
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val timeoutUs = 10_000L
            val deadlineMs = System.currentTimeMillis() + 60_000L

            while (!outputDone) {
                if (System.currentTimeMillis() > deadlineMs) {
                    error("Audio decode timed out for ${inputFile.name}")
                }
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(timeoutUs)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                sampleSize,
                                extractor.sampleTime,
                                0
                            )
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, timeoutUs)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val pcmBytes = pcmOut.toByteArray()
            require(pcmBytes.size >= 2) { "Decoded PCM output was empty for ${inputFile.name}" }
            val sampleCount = pcmBytes.size / 2
            val shorts = ShortArray(sampleCount)
            ByteBuffer.wrap(pcmBytes, 0, sampleCount * 2)
                .order(ByteOrder.LITTLE_ENDIAN)
                .asShortBuffer()
                .get(shorts)

            return PcmAudio(
                sampleRate = sampleRate.coerceAtLeast(8000),
                channels = channelCount.coerceAtLeast(1),
                samples = shorts
            )
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    fun decodeAudioFileToWav(inputFile: File, outputWavFile: File): Long {
        if (Mp3Validator.isValidWavFile(inputFile)) {
            inputFile.copyTo(outputWavFile, overwrite = true)
            return outputWavFile.length()
        }
        val pcm = decodeToPcm16(inputFile)
        return writePcm16ToWav(pcm, outputWavFile)
    }

    fun writePcm16ToWav(pcm: PcmAudio, outputWavFile: File): Long {
        outputWavFile.parentFile?.mkdirs()
        val dataSize = pcm.samples.size * 2
        val byteRate = pcm.sampleRate * pcm.channels * 2
        val blockAlign = pcm.channels * 2

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(pcm.channels.toShort())
            putInt(pcm.sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(16.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }.array()

        val pcmBytes = ByteArray(dataSize)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm.samples)

        val tempOut = File(outputWavFile.parentFile, "${outputWavFile.name}.tmp_${System.currentTimeMillis()}")
        FileOutputStream(tempOut).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
            fos.flush()
        }
        if (outputWavFile.exists()) outputWavFile.delete()
        if (!tempOut.renameTo(outputWavFile)) {
            tempOut.copyTo(outputWavFile, overwrite = true)
            tempOut.delete()
        }
        return outputWavFile.length()
    }

    fun parseWavToPcm16(wavFile: File): PcmAudio {
        val bytes = wavFile.readBytes()
        require(bytes.size >= 44) { "WAV file too small: ${wavFile.name}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var channels = 1
        var sampleRate = 24000
        var bitsPerSample = 16
        var pcmOffset = 44
        var pcmSize = (bytes.size - 44).coerceAtLeast(0)

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4).coerceAtLeast(0)
            val dataStart = pos + 8
            val dataEnd = minOf(bytes.size, dataStart + chunkSize)

            when (chunkId) {
                "fmt " -> {
                    if (dataStart + 16 <= bytes.size) {
                        channels = (buf.getShort(dataStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                        sampleRate = buf.getInt(dataStart + 4).coerceAtLeast(8000)
                        bitsPerSample = buf.getShort(dataStart + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    pcmOffset = dataStart
                    pcmSize = (dataEnd - dataStart).coerceAtLeast(0)
                }
            }
            val step = dataStart + chunkSize + (chunkSize % 2)
            if (step <= pos) break
            pos = step
        }

        require(bitsPerSample == 16 && pcmSize >= 2) {
            "Unsupported WAV format ($bitsPerSample-bit) or empty PCM data in ${wavFile.name}"
        }
        val sampleCount = pcmSize / 2
        val shorts = ShortArray(sampleCount)
        ByteBuffer.wrap(bytes, pcmOffset, sampleCount * 2)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(shorts)

        return PcmAudio(sampleRate = sampleRate, channels = channels, samples = shorts)
    }
}

