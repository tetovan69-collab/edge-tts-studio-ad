package com.example.engine

import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToLong

object Mp3Validator {

    fun isValidMp3File(file: File, minBytes: Long = 128L): Boolean {
        if (!file.exists() || !file.isFile) return false
        val size = file.length()
        if (size < minBytes) return false

        return try {
            val readLen = minOf(size.toInt(), 4096)
            val header = ByteArray(readLen)
            FileInputStream(file).use { fis ->
                val actualRead = fis.read(header)
                if (actualRead < 10) return false
                // 1. Check ID3v2 header
                if (header[0] == 'I'.code.toByte() &&
                    header[1] == 'D'.code.toByte() &&
                    header[2] == '3'.code.toByte() &&
                    (header[3].toInt() and 0xFF) < 0xFF
                ) {
                    return true
                }
                // 2. Check MPEG audio frame sync word (11 consecutive 1 bits + valid layer != 00)
                for (i in 0 until actualRead - 1) {
                    val b0 = header[i].toInt() and 0xFF
                    if (b0 == 0xFF) {
                        val b1 = header[i + 1].toInt() and 0xFF
                        if ((b1 and 0xE0) == 0xE0) {
                            val layerBits = (b1 shr 1) and 0x03
                            if (layerBits != 0) return true
                        }
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isValidWavFile(file: File, minPcmBytes: Long = 32L): Boolean {
        if (!file.exists() || !file.isFile) return false
        val len = file.length()
        if (len < 44L + minPcmBytes) return false
        return try {
            val bytes = FileInputStream(file).use { fis ->
                val cap = minOf(len.toInt(), 8192)
                val buf = ByteArray(cap)
                val read = fis.read(buf)
                if (read < 44) return false
                buf.copyOf(read)
            }
            if (bytes[0] != 'R'.code.toByte() ||
                bytes[1] != 'I'.code.toByte() ||
                bytes[2] != 'F'.code.toByte() ||
                bytes[3] != 'F'.code.toByte() ||
                bytes[8] != 'W'.code.toByte() ||
                bytes[9] != 'A'.code.toByte() ||
                bytes[10] != 'V'.code.toByte() ||
                bytes[11] != 'E'.code.toByte()
            ) {
                return false
            }
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            var pos = 12
            while (pos + 8 <= bytes.size) {
                val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                val chunkSize = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                if (chunkId == "data") {
                    val remainingBytes = len - (pos + 8)
                    return chunkSize >= minPcmBytes && remainingBytes >= minPcmBytes
                }
                val nextPos = pos + 8 + chunkSize + (chunkSize % 2L)
                if (nextPos <= pos || nextPos > Int.MAX_VALUE) break
                pos = nextPos.toInt()
            }
            len > 44L + minPcmBytes
        } catch (_: Exception) {
            false
        }
    }

    fun mergeMp3Chunks(chunkFiles: List<File>, outputFile: File): Long {
        require(chunkFiles.isNotEmpty()) { "Cannot merge empty chunk list" }
        outputFile.parentFile?.mkdirs()

        val tempOut = File(outputFile.parentFile, "${outputFile.name}.tmp_${System.currentTimeMillis()}")
        FileOutputStream(tempOut).use { fos ->
            val buffer = ByteArray(16 * 1024)
            for (chunk in chunkFiles) {
                FileInputStream(chunk).use { fis ->
                    while (true) {
                        val read = fis.read(buffer)
                        if (read <= 0) break
                        fos.write(buffer, 0, read)
                    }
                }
            }
            fos.flush()
        }

        if (!isValidMp3File(tempOut)) {
            tempOut.delete()
            error("Merged MP3 failed header/frame integrity validation")
        }
        if (outputFile.exists()) outputFile.delete()
        if (!tempOut.renameTo(outputFile)) {
            tempOut.copyTo(outputFile, overwrite = true)
            tempOut.delete()
        }
        return outputFile.length()
    }

    private data class ParsedWav(
        val channels: Int,
        val sampleRate: Int,
        val bitsPerSample: Int,
        val pcmData: ByteArray
    )

    fun mergeWavChunks(
        chunkFiles: List<File>,
        outputFile: File,
        interChunkPauseMs: Long = 0L
    ): Long {
        require(chunkFiles.isNotEmpty()) { "Cannot merge empty WAV chunk list" }
        outputFile.parentFile?.mkdirs()

        val parsedList = chunkFiles.map { parseWavFile(it) }
        val targetRate = parsedList.first().sampleRate
        val targetChannels = parsedList.first().channels
        val targetBits = parsedList.first().bitsPerSample
        val frameBytes = targetChannels * (targetBits / 8)
        val pauseBytes = if (interChunkPauseMs > 0L) {
            val pauseFrames = ((targetRate * interChunkPauseMs) / 1000L).toInt()
            ByteArray(pauseFrames * frameBytes)
        } else {
            null
        }

        val mergedPcm = ByteArrayOutputStream()
        parsedList.forEachIndexed { idx, wav ->
            val normalizedPcm = if (wav.sampleRate == targetRate &&
                wav.channels == targetChannels &&
                wav.bitsPerSample == targetBits
            ) {
                wav.pcmData
            } else {
                resamplePcm16(wav, targetRate, targetChannels)
            }
            mergedPcm.write(normalizedPcm)
            if (pauseBytes != null && idx < parsedList.lastIndex) {
                mergedPcm.write(pauseBytes)
            }
        }
        val pcmBytes = mergedPcm.toByteArray()
        val dataSize = pcmBytes.size
        val byteRate = targetRate * targetChannels * (targetBits / 8)
        val blockAlign = targetChannels * (targetBits / 8)

        val tempOut = File(outputFile.parentFile, "${outputFile.name}.tmp_${System.currentTimeMillis()}")
        FileOutputStream(tempOut).use { fos ->
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(36 + dataSize)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(1.toShort()) // PCM
                putShort(targetChannels.toShort())
                putInt(targetRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(targetBits.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(dataSize)
            }
            fos.write(header.array())
            fos.write(pcmBytes)
            fos.flush()
        }

        if (!isValidWavFile(tempOut)) {
            tempOut.delete()
            error("Merged WAV failed RIFF header validation")
        }
        if (outputFile.exists()) outputFile.delete()
        if (!tempOut.renameTo(outputFile)) {
            tempOut.copyTo(outputFile, overwrite = true)
            tempOut.delete()
        }
        return outputFile.length()
    }

    private fun parseWavFile(file: File): ParsedWav {
        val bytes = file.readBytes()
        require(bytes.size >= 44) { "WAV file too small: ${file.name}" }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        var channels = 1
        var sampleRate = 22050
        var bitsPerSample = 16
        var pcmData = ByteArray(0)

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = buf.getInt(pos + 4).coerceAtLeast(0)
            val dataStart = pos + 8
            val dataEnd = minOf(bytes.size, dataStart + chunkSize)

            when (chunkId) {
                "fmt " -> {
                    if (dataStart + 16 <= bytes.size) {
                        channels = buf.getShort(dataStart + 2).toInt() and 0xFFFF
                        sampleRate = buf.getInt(dataStart + 4)
                        bitsPerSample = buf.getShort(dataStart + 14).toInt() and 0xFFFF
                    }
                }
                "data" -> {
                    pcmData = bytes.copyOfRange(dataStart, dataEnd)
                }
            }
            pos = dataStart + chunkSize + (chunkSize % 2)
        }
        return ParsedWav(channels.coerceAtLeast(1), sampleRate.coerceAtLeast(8000), bitsPerSample.coerceAtLeast(8), pcmData)
    }

    private fun resamplePcm16(
        src: ParsedWav,
        targetRate: Int,
        targetChannels: Int
    ): ByteArray {
        if (src.bitsPerSample != 16 || src.pcmData.isEmpty()) return src.pcmData
        val srcFrameBytes = src.channels * 2
        val srcFrames = src.pcmData.size / srcFrameBytes
        if (srcFrames <= 1) return src.pcmData

        val srcBuf = ByteBuffer.wrap(src.pcmData).order(ByteOrder.LITTLE_ENDIAN)
        val ratio = targetRate.toDouble() / src.sampleRate.toDouble()
        val dstFrames = maxOf(1, (srcFrames * ratio).toInt())
        val outBuf = ByteBuffer.allocate(dstFrames * targetChannels * 2).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until dstFrames) {
            val srcPos = (i / ratio).coerceIn(0.0, (srcFrames - 1).toDouble())
            val idx0 = srcPos.toInt()
            val idx1 = minOf(idx0 + 1, srcFrames - 1)
            val frac = srcPos - idx0

            for (ch in 0 until targetChannels) {
                val srcCh = ch.coerceAtMost(src.channels - 1)
                val s0 = srcBuf.getShort((idx0 * src.channels + srcCh) * 2).toInt()
                val s1 = srcBuf.getShort((idx1 * src.channels + srcCh) * 2).toInt()
                val sample = (s0 + (s1 - s0) * frac).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outBuf.putShort(sample.toShort())
            }
        }
        return outBuf.array()
    }

    fun inspectWavDurationMs(wavFile: File): Long {
        if (!wavFile.exists() || !wavFile.isFile) return 0L
        return runCatching {
            val wav = parseWavFile(wavFile)
            val bytesPerSample = (wav.bitsPerSample / 8).coerceAtLeast(1)
            val byteRate = wav.sampleRate.toDouble() * wav.channels * bytesPerSample
            if (byteRate <= 0.0) return@runCatching 0L
            ((wav.pcmData.size.toDouble() / byteRate) * 1000.0).roundToLong().coerceAtLeast(1L)
        }.getOrDefault(0L)
    }

    fun inspectAudioDurationMs(audioFile: File): Long {
        if (!audioFile.exists() || !audioFile.isFile) return 0L
        if (audioFile.extension.equals("wav", ignoreCase = true) || isValidWavFile(audioFile, 16L)) {
            val wavMs = inspectWavDurationMs(audioFile)
            if (wavMs > 0L) return wavMs
        }

        val retriever = MediaMetadataRetriever()
        val retrieverMs = try {
            retriever.setDataSource(audioFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        if (retrieverMs > 0L) return retrieverMs

        val mpegMs = inspectMpegDurationMs(audioFile)
        if (mpegMs > 0L) return mpegMs

        return (audioFile.length() / 6.0).roundToLong().coerceAtLeast(250L)
    }

    fun inspectMpegDurationMs(mp3File: File): Long {
        if (!mp3File.exists() || mp3File.length() < 4L) return 0L
        return runCatching {
            val bytes = mp3File.readBytes()
            var offset = 0
            // Skip ID3v2 tag if present
            if (bytes.size >= 10 &&
                bytes[0] == 'I'.code.toByte() &&
                bytes[1] == 'D'.code.toByte() &&
                bytes[2] == '3'.code.toByte()
            ) {
                val tagSize = ((bytes[6].toInt() and 0x7F) shl 21) or
                    ((bytes[7].toInt() and 0x7F) shl 14) or
                    ((bytes[8].toInt() and 0x7F) shl 7) or
                    (bytes[9].toInt() and 0x7F)
                offset = 10 + tagSize
            }

            val mpeg1Bitrates = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
            val mpeg2Bitrates = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
            val mpeg1Rates = intArrayOf(44100, 48000, 32000, 0)
            val mpeg2Rates = intArrayOf(22050, 24000, 16000, 0)
            val mpeg25Rates = intArrayOf(11025, 12000, 8000, 0)

            var totalMs = 0.0
            while (offset + 4 <= bytes.size) {
                val b0 = bytes[offset].toInt() and 0xFF
                val b1 = bytes[offset + 1].toInt() and 0xFF
                if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) {
                    val versionBits = (b1 shr 3) and 0x03
                    val layerBits = (b1 shr 1) and 0x03
                    val b2 = bytes[offset + 2].toInt() and 0xFF
                    val bitrateIdx = (b2 shr 4) and 0x0F
                    val sampleIdx = (b2 shr 2) and 0x03
                    val padding = (b2 shr 1) and 0x01

                    if (versionBits != 1 && layerBits == 1 && bitrateIdx in 1..14 && sampleIdx in 0..2) {
                        val isMpeg1 = versionBits == 3
                        val bitrate = (if (isMpeg1) mpeg1Bitrates[bitrateIdx] else mpeg2Bitrates[bitrateIdx]) * 1000
                        val sampleRate = when (versionBits) {
                            3 -> mpeg1Rates[sampleIdx]
                            2 -> mpeg2Rates[sampleIdx]
                            else -> mpeg25Rates[sampleIdx]
                        }
                        if (bitrate > 0 && sampleRate > 0) {
                            val samplesPerFrame = if (isMpeg1) 1152 else 576
                            val frameLen = ((samplesPerFrame / 8) * bitrate) / sampleRate + padding
                            if (frameLen >= 4) {
                                totalMs += (samplesPerFrame.toDouble() / sampleRate.toDouble()) * 1000.0
                                offset += frameLen
                                continue
                            }
                        }
                    }
                }
                offset++
            }
            totalMs.roundToLong()
        }.getOrDefault(0L)
    }

    fun inspectMp3DurationSeconds(audioFile: File): Double {
        if (!audioFile.exists()) return 0.0
        val ms = inspectAudioDurationMs(audioFile)
        return if (ms > 0L) {
            kotlin.math.round((ms / 1000.0) * 100.0) / 100.0
        } else {
            maxOf(1.0, kotlin.math.round((audioFile.length() / 6000.0) * 10.0) / 10.0)
        }
    }
}
