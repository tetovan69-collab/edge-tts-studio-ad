package com.example

import com.example.engine.BilingualSegmenter
import com.example.engine.EdgeTtsClient
import com.example.engine.TextNormalizer
import com.example.model.PacingStyle
import com.example.model.SegmentLanguage
import com.example.model.TtsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.engine.Mp3Validator
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempDirectory

class BilingualEngineTest {

    @Test
    fun `medical normalizer expands gauges, units, and formulas`() {
        val input = "20G Pink Catheter: 100 mL/kg × 10 kg = 1000 mL at 10–20 gtt/mL via IV"
        val (normalized, logs) = TextNormalizer.normalize(input, TtsMode.STRUCTURED_MEDICAL)
        assertTrue(normalized.contains("20 gauge"))
        assertTrue(normalized.contains("milliliters per kilogram"))
        assertTrue(normalized.contains("multiplied by"))
        assertTrue(normalized.contains("equals 1000"))
        assertTrue(normalized.contains("10 to 20 drops per milliliter"))
        assertTrue(normalized.contains("I V"))
        assertTrue(logs.isNotEmpty())
    }

    @Test
    fun `bilingual segmenter splits mixed arabic and english accurately`() {
        val preview = BilingualSegmenter.buildPreview(
            rawText = "IV Therapy → العلاج الوريدي\n• 22G Blue Catheter → قسطرة زرقاء",
            mode = TtsMode.STRUCTURED_MEDICAL,
            pacing = PacingStyle.LECTURE,
            arVoice = "ar-EG-SalmaNeural",
            enVoice = "en-US-AriaNeural"
        )
        assertTrue(preview.segments.any { it.language == SegmentLanguage.EN && it.voice == "en-US-AriaNeural" })
        assertTrue(preview.segments.any { it.language == SegmentLanguage.AR && it.voice == "ar-EG-SalmaNeural" })
        assertEquals(100.0, preview.completenessStats.completenessPercentage, 0.01)
    }

    @Test
    fun `punctuation-only fragments are non-speakable`() {
        assertFalse(BilingualSegmenter.isSpeakableText("... ،؛؟ →"))
        assertTrue(BilingualSegmenter.isSpeakableText("مرحبا"))
        assertTrue(BilingualSegmenter.isSpeakableText("100 mg"))
    }

    @Test
    fun `sec ms gec token generates 64-char uppercase sha256 hex`() {
        val token = EdgeTtsClient.generateSecMsGec()
        assertEquals(64, token.length)
        assertTrue(token.all { it in '0'..'9' || it in 'A'..'F' })
    }

    @Test
    fun `wav merger combines chunks including mismatched sample rates`() {
        val dir = createTempDirectory("wav_test_").toFile()
        try {
            val chunk1 = File(dir, "chunk1.wav")
            val chunk2 = File(dir, "chunk2.wav")
            val merged = File(dir, "merged.wav")

            writeTestWav(chunk1, sampleRate = 24000, channels = 1, sampleCount = 2400)
            writeTestWav(chunk2, sampleRate = 16000, channels = 1, sampleCount = 1600)
            val emptyHeaderOnly = File(dir, "empty.wav")
            writeTestWav(emptyHeaderOnly, sampleRate = 22050, channels = 1, sampleCount = 0)

            assertFalse(Mp3Validator.isValidWavFile(emptyHeaderOnly))
            assertTrue(Mp3Validator.isValidWavFile(chunk1))
            assertTrue(Mp3Validator.isValidWavFile(chunk2))

            val mergedSize = Mp3Validator.mergeWavChunks(listOf(chunk1, chunk2), merged)
            assertTrue(Mp3Validator.isValidWavFile(merged))
            // 2400 samples (4800B) + resampled 1600@16kHz -> ~2400@24kHz (4800B) + 44B RIFF header = ~9644B
            assertEquals(44L + 4800L + 4800L, mergedSize)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `arabic phonetic transliterator produces pronounceable latin text for locale US`() {
        val sample = "العلاج الوريدي ١٠٠ مل عبر قسطرة طبية"
        val phonetic = com.example.engine.ArabicPhoneticTransliterator.transliterate(sample)
        assertTrue(phonetic.isNotBlank())
        assertTrue(phonetic.all { it.code < 128 }) // pure ASCII speakable by Locale.US
        assertTrue(phonetic.contains("100"))
        assertTrue(phonetic.contains("al "))
    }

    @Test
    fun `google translate splitter caps every chunk at 200 characters cleanly`() {
        val longText = List(45) { "Medical catheterization protocol sentence number $it." }.joinToString(" ")
        val chunks = com.example.engine.GoogleTranslateTtsClient.splitForTranslateTts(longText, maxChars = 200)
        assertTrue(chunks.size >= 8)
        assertTrue(chunks.all { it.isNotEmpty() && it.length <= 200 })
        // Verify zero dropped words
        val reconstructedWords = chunks.joinToString(" ").split(Regex("""\s+""")).size
        val originalWords = longText.split(Regex("""\s+""")).size
        assertEquals(originalWords, reconstructedWords)
    }

    @Test
    fun `filename normalizer appends extension automatically and sanitizes invalid chars`() {
        assertEquals(
            "lecture_notes.mp3",
            com.example.data.JobRepository.normalizeAudioFileName("lecture_notes", "fallback", ".mp3")
        )
        assertEquals(
            "lecture_notes.mp3",
            com.example.data.JobRepository.normalizeAudioFileName("lecture_notes.mp3", "fallback", ".mp3")
        )
        assertEquals(
            "unit_1_notes.mp3",
            com.example.data.JobRepository.normalizeAudioFileName("unit/1:notes", "fallback", ".mp3")
        )
        assertEquals(
            "fallback.wav",
            com.example.data.JobRepository.normalizeAudioFileName("   ", "fallback", ".wav")
        )
    }

    @Test
    fun `audio mixer loops shorter bgm, scales to 15 percent, and fades out over last 2 seconds`() {
        val sampleRate = 100
        val speechSamples = ShortArray(400) { 1000 } // 4.0 seconds @ 100 Hz
        val bgmSamples = ShortArray(50) { 10000 } // 0.5 seconds (must loop 8x)

        val speech = com.example.engine.PcmAudio(sampleRate = sampleRate, channels = 1, samples = speechSamples)
        val bgm = com.example.engine.PcmAudio(sampleRate = sampleRate, channels = 1, samples = bgmSamples)

        val mixed = com.example.engine.AudioMixer.mixPcm16(
            speech = speech,
            bgm = bgm,
            bgmVolume = 0.15f,
            fadeOutSeconds = 2.0
        )

        assertEquals(400, mixed.frameCount)
        assertEquals(sampleRate, mixed.sampleRate)
        // Before last 2 seconds (frame 0..199): speech 1000 + (10000 * 0.15 = 1500) = 2500
        assertEquals(2500, mixed.samples[0].toInt())
        assertEquals(2500, mixed.samples[120].toInt()) // verifies looped region
        // Halfway through 2-second fade (around frame 300): strictly softer than 2500 and louder than 1000
        val midFade = mixed.samples[300].toInt()
        assertTrue("Expected mid-fade sample ($midFade) in (1000, 2500)", midFade in 1001 until 2500)
        // Final frame (399): faded down to pure speech (1000)
        assertEquals(1000, mixed.samples[399].toInt())
    }

    @Test
    fun `audio mixer trims longer bgm and downmixes stereo to match mono speech`() {
        val speech = com.example.engine.PcmAudio(
            sampleRate = 100,
            channels = 1,
            samples = ShortArray(300) { 0 } // 3.0s
        )
        val stereoBgm = com.example.engine.PcmAudio(
            sampleRate = 200,
            channels = 2,
            samples = ShortArray(1000 * 2) { idx -> if (idx % 2 == 0) 4000 else 6000 } // avg = 5000, 5.0s
        )

        val mixed = com.example.engine.AudioMixer.mixPcm16(
            speech = speech,
            bgm = stereoBgm,
            bgmVolume = 0.20f,
            fadeOutSeconds = 2.0
        )

        // Trimmed to exact speech length (300 frames = 3.0s)
        assertEquals(300, mixed.frameCount)
        assertEquals(1, mixed.channels)
        // At start (before 2s fade): avg(4000, 6000) * 0.20 = 1000
        assertEquals(1000, mixed.samples[10].toInt())
        // Final frame reaches 0
        assertEquals(0, mixed.samples[299].toInt())
    }

    @Test
    fun `document text extractor extracts utf8 txt and cleans repeated blank lines`() {
        val raw = "\uFEFFFirst line: IV Therapy\r\n\r\n\r\n\r\nالسطر الثاني   :   العلاج الوريدي\r\n\r\n\r\n"
        val extracted = com.example.engine.DocumentTextExtractor.extractTxt(
            java.io.ByteArrayInputStream(raw.toByteArray(Charsets.UTF_8))
        )
        val cleaned = com.example.engine.DocumentTextExtractor.cleanExtractedText(extracted)
        assertEquals(
            "First line: IV Therapy\n\nالسطر الثاني : العلاج الوريدي",
            cleaned
        )
    }

    @Test
    fun `document text extractor extracts bilingual paragraphs from docx zip stream`() {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:r><w:t>Lecture 1:</w:t></w:r>
                  <w:r><w:tab/></w:r>
                  <w:r><w:t>محاضرة طبية</w:t></w:r>
                  <w:r><w:delText>removed</w:delText></w:r>
                </w:p>
                <w:p><w:r><w:t>   </w:t></w:r></w:p>
                <w:p><w:r><w:t>   </w:t></w:r></w:p>
                <w:p>
                  <w:r><w:t>Line A</w:t><w:br/><w:t>السطر ب</w:t></w:r>
                </w:p>
              </w:body>
            </w:document>
        """.trimIndent()

        val baos = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("[Content_Types].xml"))
            zos.write("<Types/>".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(java.util.zip.ZipEntry("word/document.xml"))
            zos.write(documentXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val raw = com.example.engine.DocumentTextExtractor.extractDocx(
            java.io.ByteArrayInputStream(baos.toByteArray())
        )
        val cleaned = com.example.engine.DocumentTextExtractor.cleanExtractedText(raw)
        assertFalse(cleaned.contains("removed"))
        assertEquals(
            "Lecture 1: محاضرة طبية\n\nLine A\nالسطر ب",
            cleaned
        )
    }

    @Test
    fun `document text extractor detects txt, pdf, and docx mime types and extensions`() {
        assertEquals(
            com.example.engine.SupportedDocumentType.TXT,
            com.example.engine.DocumentTextExtractor.detectDocumentType("text/plain", "notes.txt")
        )
        assertEquals(
            com.example.engine.SupportedDocumentType.PDF,
            com.example.engine.DocumentTextExtractor.detectDocumentType("application/pdf", "book.pdf")
        )
        assertEquals(
            com.example.engine.SupportedDocumentType.DOCX,
            com.example.engine.DocumentTextExtractor.detectDocumentType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "lecture.docx"
            )
        )
        assertEquals(
            com.example.engine.SupportedDocumentType.DOCX,
            com.example.engine.DocumentTextExtractor.detectDocumentType("application/octet-stream", "lecture.docx")
        )
    }

    private fun writeTestWav(file: File, sampleRate: Int, channels: Int, sampleCount: Int) {
        val pcmBytes = ByteArray(sampleCount * channels * 2) { idx -> (idx % 127).toByte() }
        val byteRate = sampleRate * channels * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmBytes.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * 2).toShort())
            putShort(16.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmBytes.size)
        }.array()
        FileOutputStream(file).use {
            it.write(header)
            it.write(pcmBytes)
        }
    }

    @Test
    fun `sfx catalog resolves arabic, english, hamza variants, and custom aliases`() {
        assertEquals(com.example.engine.BuiltInSfxType.WHOOSH, com.example.engine.SfxCatalog.resolveTag("[انتقال]"))
        assertEquals(com.example.engine.BuiltInSfxType.WHOOSH, com.example.engine.SfxCatalog.resolveTag("[whoosh]"))
        assertEquals(com.example.engine.BuiltInSfxType.DING, com.example.engine.SfxCatalog.resolveTag("[تنبيه]"))
        assertEquals(com.example.engine.BuiltInSfxType.DING, com.example.engine.SfxCatalog.resolveTag("[ding]"))
        assertEquals(com.example.engine.BuiltInSfxType.CHIME, com.example.engine.SfxCatalog.resolveTag("[نجاح]"))
        assertEquals(com.example.engine.BuiltInSfxType.CHIME, com.example.engine.SfxCatalog.resolveTag("[chime]"))
        assertEquals(com.example.engine.BuiltInSfxType.PAUSE, com.example.engine.SfxCatalog.resolveTag("[فاصل]"))
        assertEquals(com.example.engine.BuiltInSfxType.PAUSE, com.example.engine.SfxCatalog.resolveTag("[pause]"))
        assertEquals(com.example.engine.BuiltInSfxType.CUSTOM, com.example.engine.SfxCatalog.resolveTag("[مؤثر_مخصص]"))
        assertEquals(com.example.engine.BuiltInSfxType.CUSTOM, com.example.engine.SfxCatalog.resolveTag("[custom_sfx]"))
        // Unknown non-custom bracket fallback defaults to clean notification ding
        assertEquals(com.example.engine.BuiltInSfxType.DING, com.example.engine.SfxCatalog.resolveTag("[effect_unknown_marker]"))
    }

    @Test
    fun `bilingual segmenter classifies bracketed sfx tokens inline without marking as tts speakable`() {
        val mixedText = "المقدمة الطبية [انتقال] Acute Kidney Injury [تنبيه] العلاج الفوري [فاصل] Great job [نجاح]"
        val autoPreview = BilingualSegmenter.buildPreview(
            rawText = mixedText,
            mode = TtsMode.AUTO,
            pacing = PacingStyle.LECTURE,
            arVoice = "ar-EG-SalmaNeural",
            enVoice = "en-US-AriaNeural"
        )
        val sfxSegments = autoPreview.segments.filter { it.isSfx }
        assertEquals(4, sfxSegments.size)
        assertEquals(listOf("[انتقال]", "[تنبيه]", "[فاصل]", "[نجاح]"), sfxSegments.map { it.text })
        assertEquals(listOf("انتقال", "تنبيه", "فاصل", "نجاح"), sfxSegments.map { it.sfxTag })
        assertTrue(sfxSegments.all { !it.isSpeakable && it.isPlayableAudio && it.segmentType == com.example.model.TextSegment.TYPE_SFX })
        assertEquals(0, autoPreview.completenessStats.skippedChunksCount)
        assertEquals(100.0, autoPreview.completenessStats.completenessPercentage, 0.01)

        // Ensure TTS chunks do NOT contain the bracket tags
        val ttsChunks = autoPreview.segments.filter { it.isSpeakable }
        assertTrue(ttsChunks.none { it.text.contains("[انتقال]") || it.text.contains("[تنبيه]") || it.text.contains("[فاصل]") || it.text.contains("[نجاح]") })
        assertTrue(ttsChunks.any { it.language == SegmentLanguage.AR && it.text.contains("المقدمة الطبية") })
        assertTrue(ttsChunks.any { it.language == SegmentLanguage.EN && it.text.contains("Acute Kidney Injury") })

        // Verify structured medical mode preserves SFX tags too
        val medicalPreview = BilingualSegmenter.buildPreview(
            rawText = "IV Therapy [whoosh] → العلاج الوريدي [pause] Done [chime]",
            mode = TtsMode.STRUCTURED_MEDICAL,
            pacing = PacingStyle.LECTURE,
            arVoice = "ar-EG-SalmaNeural",
            enVoice = "en-US-AriaNeural"
        )
        val medicalSfx = medicalPreview.segments.filter { it.isSfx }
        assertEquals(listOf("[whoosh]", "[pause]", "[chime]"), medicalSfx.map { it.text })
        assertEquals(listOf("whoosh", "pause", "chime"), medicalSfx.map { it.sfxTag })
    }

    @Test
    fun `sfx audio processor balances loud and quiet sfx relative to speech and creates exact 1500ms silence`() {
        val silence = com.example.engine.SfxAudioProcessor.generateSilencePcm(sampleRate = 24000, durationMs = 1500)
        assertEquals(36000, silence.frameCount)
        assertTrue(silence.samples.all { it == 0.toShort() })

        // Very loud full-scale sine wave should be attenuated to balanced level
        val loudSamples = ShortArray(4800) { i ->
            (kotlin.math.sin(2.0 * Math.PI * 880.0 * i / 24000.0) * 32000.0).toInt().toShort()
        }
        val balancedLoud = com.example.engine.SfxAudioProcessor.balanceSfxPcmToSpeechLevel(
            sfxPcm = com.example.engine.PcmAudio(24000, 1, loudSamples),
            targetSpeechRms = 0.145
        )
        val balancedLoudRms = com.example.engine.SfxAudioProcessor.computeActiveRmsNormalized(balancedLoud)
        assertTrue("Expected attenuated RMS ($balancedLoudRms) near 0.123", balancedLoudRms in 0.09..0.16)

        // Quiet wave should be boosted modestly toward speech level
        val quietSamples = ShortArray(4800) { i ->
            (kotlin.math.sin(2.0 * Math.PI * 880.0 * i / 24000.0) * 1200.0).toInt().toShort()
        }
        val balancedQuiet = com.example.engine.SfxAudioProcessor.balanceSfxPcmToSpeechLevel(
            sfxPcm = com.example.engine.PcmAudio(24000, 1, quietSamples),
            targetSpeechRms = 0.145
        )
        val balancedQuietRms = com.example.engine.SfxAudioProcessor.computeActiveRmsNormalized(balancedQuiet)
        assertTrue("Expected boosted RMS ($balancedQuietRms) near 0.123", balancedQuietRms in 0.09..0.16)
    }

    @Test
    fun `audio mastering engine compresses dynamic gap, normalizes peaks to -1 dBFS, and boosts podcast loudness`() {
        val sampleRate = 24000
        val partSamples = sampleRate / 2 // 0.5s each
        val mixedRaw = ShortArray(partSamples * 2)
        // Part 1: Quiet passage (amplitude 3,000), Part 2: Loud passage (amplitude 26,000)
        for (i in 0 until partSamples) {
            mixedRaw[i] = (kotlin.math.sin(2.0 * Math.PI * 440.0 * i / sampleRate) * 3000.0).toInt().toShort()
            mixedRaw[partSamples + i] = (kotlin.math.sin(2.0 * Math.PI * 440.0 * i / sampleRate) * 26000.0).toInt().toShort()
        }
        val inputPcm = com.example.engine.PcmAudio(sampleRate = sampleRate, channels = 1, samples = mixedRaw)

        val rawQuietRms = rmsOfRange(inputPcm.samples, 2000, partSamples)
        val rawLoudRms = rmsOfRange(inputPcm.samples, partSamples + 2000, mixedRaw.size)
        val rawDynamicRatio = rawLoudRms / rawQuietRms

        val standard = com.example.engine.AudioMasteringEngine.masterPcm16(
            pcm = inputPcm,
            level = com.example.model.MasteringLevel.STANDARD
        )
        val stdPeak = standard.samples.maxOf { kotlin.math.abs(it.toInt()) }
        // -1.0 dBFS is 0.89125 * 32767 ≈ 29203
        assertTrue("Standard peak ($stdPeak) should be normalized cleanly near -1.0 dBFS (~29203)", stdPeak in 28000..29800)

        val stdQuietRms = rmsOfRange(standard.samples, 2000, partSamples)
        val stdLoudRms = rmsOfRange(standard.samples, partSamples + 2000, mixedRaw.size)
        val stdDynamicRatio = stdLoudRms / stdQuietRms
        assertTrue(
            "Dynamic gap should shrink after compression (raw ratio=$rawDynamicRatio vs mastered=$stdDynamicRatio)",
            stdDynamicRatio < rawDynamicRatio * 0.72
        )

        val podcast = com.example.engine.AudioMasteringEngine.masterPcm16(
            pcm = inputPcm,
            level = com.example.model.MasteringLevel.PODCAST_BOOST
        )
        val podPeak = podcast.samples.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Podcast Boost peak ($podPeak) must stay <= 29800 without clipping", podPeak in 28000..29800)

        val stdOverallRms = rmsOfRange(standard.samples, 0, standard.samples.size)
        val podOverallRms = rmsOfRange(podcast.samples, 0, podcast.samples.size)
        assertTrue(
            "Podcast Boost overall loudness ($podOverallRms) should exceed Standard ($stdOverallRms)",
            podOverallRms > stdOverallRms * 1.05
        )
    }

    @Test
    fun `audio mastering engine preserves silence and prevents 16-bit clipping on hot transients`() {
        val silence = com.example.engine.PcmAudio(24000, 1, ShortArray(4800) { 0 })
        val masteredSilence = com.example.engine.AudioMasteringEngine.masterPcm16(
            silence,
            com.example.model.MasteringLevel.PODCAST_BOOST
        )
        assertTrue(masteredSilence.samples.all { it == 0.toShort() })

        // Full-scale hot signal
        val hotSamples = ShortArray(4800) { i ->
            if (i % 2 == 0) 32767 else -32768
        }
        val masteredHot = com.example.engine.AudioMasteringEngine.masterPcm16(
            com.example.engine.PcmAudio(24000, 1, hotSamples),
            com.example.model.MasteringLevel.PODCAST_BOOST
        )
        val maxAbs = masteredHot.samples.maxOf { kotlin.math.abs(it.toInt()) }
        assertTrue("Mastered hot signal maxAbs=$maxAbs must remain strictly safe inside PCM16 bounds", maxAbs in 27000..32767)
    }

    private fun rmsOfRange(samples: ShortArray, start: Int, end: Int): Double {
        var sumSq = 0.0
        var n = 0
        for (i in start until end) {
            val v = samples[i].toDouble()
            sumSq += v * v
            n++
        }
        return kotlin.math.sqrt(sumSq / n.coerceAtLeast(1))
    }
}


