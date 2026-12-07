package com.example.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.model.SegmentLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class GoogleTranslateTtsClient(context: Context) {

    private val appContext = context.applicationContext

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    fun hasActiveInternet(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    suspend fun synthesizeToMp3File(
        text: String,
        language: SegmentLanguage,
        ratePercent: Int,
        outputFile: File
    ): Long = withContext(Dispatchers.IO) {
        if (!hasActiveInternet()) {
            error("Offline: skipping lightweight Cloud TTS tier")
        }

        val subChunks = splitForTranslateTts(text, maxChars = 200)
        if (subChunks.isEmpty()) {
            error("Empty text after Cloud TTS splitting")
        }

        val tl = if (language == SegmentLanguage.AR) "ar" else "en"
        val ttsSpeed = if (ratePercent <= -15) "0.8" else "1"
        val combinedAudio = ByteArrayOutputStream()

        for (piece in subChunks) {
            val audioBytes = fetchPieceBytes(piece = piece, targetLang = tl, ttsSpeed = ttsSpeed)
            combinedAudio.write(audioBytes)
        }

        val allBytes = combinedAudio.toByteArray()
        if (allBytes.size < 256) {
            error("Lightweight Cloud TTS returned insufficient audio (${allBytes.size} bytes)")
        }

        outputFile.parentFile?.mkdirs()
        val tempFile = File(outputFile.parentFile, "${outputFile.name}.gcloud.tmp")
        FileOutputStream(tempFile).use { fos ->
            fos.write(allBytes)
            fos.flush()
        }

        if (!Mp3Validator.isValidMp3File(tempFile, minBytes = 256L)) {
            tempFile.delete()
            error("Lightweight Cloud TTS returned invalid MP3 frames")
        }

        if (outputFile.exists()) outputFile.delete()
        if (!tempFile.renameTo(outputFile)) {
            tempFile.copyTo(outputFile, overwrite = true)
            tempFile.delete()
        }
        outputFile.length()
    }

    private fun fetchPieceBytes(piece: String, targetLang: String, ttsSpeed: String): ByteArray {
        val clientsToTry = listOf("tw-ob", "gtx")
        var lastErr: Exception? = null

        for (clientTag in clientsToTry) {
            try {
                val url = "https://translate.google.com/translate_tts".toHttpUrl()
                    .newBuilder()
                    .addQueryParameter("ie", "UTF-8")
                    .addQueryParameter("q", piece)
                    .addQueryParameter("tl", targetLang)
                    .addQueryParameter("client", clientTag)
                    .addQueryParameter("ttsspeed", ttsSpeed)
                    .build()

                val req = Request.Builder()
                    .url(url)
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Referer", "https://translate.google.com/")
                    .header("Accept", "audio/mpeg, audio/*;q=0.9, */*;q=0.8")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("Google Translate TTS HTTP ${resp.code}")
                    }
                    val contentType = resp.header("Content-Type").orEmpty().lowercase()
                    if (contentType.contains("text/html")) {
                        throw IllegalStateException("Google Translate TTS returned HTML instead of audio")
                    }
                    val bytes = resp.body?.bytes() ?: ByteArray(0)
                    if (bytes.size < 128) {
                        throw IllegalStateException("Google Translate TTS returned empty audio (${bytes.size} bytes)")
                    }
                    return bytes
                }
            } catch (e: Exception) {
                lastErr = e
            }
        }
        throw lastErr ?: IllegalStateException("Google Translate TTS request failed")
    }

    companion object {
        fun splitForTranslateTts(text: String, maxChars: Int = 200): List<String> {
            val cleaned = text.trim().replace(Regex("""\s+"""), " ")
            if (cleaned.isEmpty()) return emptyList()
            if (cleaned.length <= maxChars) return listOf(cleaned)

            val chunks = mutableListOf<String>()
            var remaining = cleaned

            while (remaining.isNotEmpty()) {
                if (remaining.length <= maxChars) {
                    chunks += remaining
                    break
                }

                val window = remaining.substring(0, maxChars)
                // Prefer sentence/clause boundary, then whitespace, then hard split
                val punctBreak = window.lastIndexOfAny(charArrayOf('.', '!', '?', '؟', '؛', ',', '،', ';', ':'))
                val spaceBreak = window.lastIndexOf(' ')

                val splitAt = when {
                    punctBreak >= maxChars / 3 -> punctBreak + 1
                    spaceBreak >= 1 -> spaceBreak
                    else -> maxChars
                }

                val head = remaining.substring(0, splitAt).trim()
                if (head.isNotEmpty()) {
                    chunks += head
                }
                remaining = remaining.substring(splitAt).trim()
            }
            return chunks
        }
    }
}
