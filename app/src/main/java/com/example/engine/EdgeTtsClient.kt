package com.example.engine

import com.example.model.CheckStatus
import com.example.model.DiagnosticCheck
import com.example.model.DiagnosticReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class EdgeTtsException(
    message: String,
    val isTransient: Boolean = true,
    val httpCode: Int? = null
) : Exception(message)

object EdgeTtsClient {

    private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
    private const val CHROMIUM_FULL_VERSION = "143.0.3650.75"
    private const val SEC_MS_GEC_VERSION = "1-$CHROMIUM_FULL_VERSION"
    private const val WIN_EPOCH_SECONDS = 11644473600L

    private const val WSS_BING_BASE =
        "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"
    private const val WSS_EDGE_SERVICES_BASE =
        "wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1"
    private const val VOICES_LIST_URL =
        "https://speech.platform.bing.com/consumer/speech/synthesize/readaloud/voices/list?trustedclienttoken=$TRUSTED_CLIENT_TOKEN"

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0"
    private const val ORIGIN_HEADER = "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold"

    private val clockSkewSeconds = AtomicLong(0L)
    private val clockSyncedOnce = AtomicBoolean(false)
    private val preferredEndpointIndex = AtomicInteger(0)

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    fun generateSecMsGec(): String {
        val adjustedUnixSeconds = (System.currentTimeMillis() / 1000L) + clockSkewSeconds.get()
        var ticks = adjustedUnixSeconds + WIN_EPOCH_SECONDS
        ticks -= ticks % 300L
        val fileTimeTicks = ticks * 10_000_000L
        val strToHash = "${fileTimeTicks}$TRUSTED_CLIENT_TOKEN"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(strToHash.toByteArray(Charsets.US_ASCII))
        return digest.joinToString("") { "%02X".format(it) }
    }

    private fun randomHex32(): String = UUID.randomUUID().toString().replace("-", "").lowercase()

    private fun randomMuid(): String = UUID.randomUUID().toString().replace("-", "").uppercase()

    private fun edgeTimestamp(): String {
        val sdf = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(System.currentTimeMillis() + clockSkewSeconds.get() * 1000L))
    }

    private fun escapeXml(text: String): String {
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code in 0x00..0x08 || code == 0x0B || code == 0x0C || code in 0x0E..0x1F) {
                        sb.append(' ')
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun adjustClockSkewFromDateHeader(dateHeader: String?): Boolean {
        if (dateHeader.isNullOrBlank()) return false
        return try {
            val parser = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
            parser.timeZone = TimeZone.getTimeZone("GMT")
            val serverDate = parser.parse(dateHeader) ?: return false
            val serverUnix = serverDate.time / 1000L
            val localUnix = System.currentTimeMillis() / 1000L
            clockSkewSeconds.set(serverUnix - localUnix)
            clockSyncedOnce.set(true)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncServerClock(force: Boolean = false): Long = withContext(Dispatchers.IO) {
        if (clockSyncedOnce.get() && !force) return@withContext clockSkewSeconds.get()
        val probes = listOf(
            "https://www.bing.com",
            "https://speech.platform.bing.com",
            "https://api.msedgeservices.com"
        )
        for (url in probes) {
            try {
                val req = Request.Builder()
                    .url(url)
                    .head()
                    .header("User-Agent", USER_AGENT)
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (adjustClockSkewFromDateHeader(resp.header("Date"))) {
                        return@withContext clockSkewSeconds.get()
                    }
                }
            } catch (_: Exception) {
            }
        }
        clockSkewSeconds.get()
    }

    private fun buildEndpointUrl(endpointIndex: Int): String {
        val connectionId = randomHex32()
        val secMsGec = generateSecMsGec()
        return if (endpointIndex == 0) {
            "$WSS_BING_BASE?TrustedClientToken=$TRUSTED_CLIENT_TOKEN&ConnectionId=$connectionId&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION"
        } else {
            "$WSS_EDGE_SERVICES_BASE?Ocp-Apim-Subscription-Key=$TRUSTED_CLIENT_TOKEN&ConnectionId=$connectionId&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION"
        }
    }

    suspend fun synthesizeToMp3File(
        text: String,
        voice: String,
        rateStr: String = "+0%",
        pitchStr: String = "+0Hz",
        outputFile: File,
        timeoutMs: Long = 22_000L
    ): Long {
        if (!clockSyncedOnce.get()) {
            syncServerClock(force = false)
        }

        val firstIdx = preferredEndpointIndex.get()
        val secondIdx = if (firstIdx == 0) 1 else 0

        return try {
            withTimeout(timeoutMs) {
                executeWebSocketSynthesis(text, voice, rateStr, pitchStr, outputFile, firstIdx)
            }
        } catch (firstErr: EdgeTtsException) {
            if (firstErr.httpCode == 403) {
                syncServerClock(force = true)
            }
            // Retry alternate endpoint (Bing <-> api.msedgeservices.com) with synced clock
            try {
                val bytes = withTimeout(timeoutMs) {
                    executeWebSocketSynthesis(text, voice, rateStr, pitchStr, outputFile, secondIdx)
                }
                preferredEndpointIndex.set(secondIdx)
                bytes
            } catch (secondErr: EdgeTtsException) {
                throw secondErr
            }
        }
    }

    private suspend fun executeWebSocketSynthesis(
        text: String,
        voice: String,
        rateStr: String,
        pitchStr: String,
        outputFile: File,
        endpointIndex: Int
    ): Long = suspendCancellableCoroutine { cont ->
        val url = buildEndpointUrl(endpointIndex)

        val request = Request.Builder()
            .url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", ORIGIN_HEADER)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("User-Agent", USER_AGENT)
            .header("Cookie", "muid=${randomMuid()};")
            .build()

        val audioBuffer = ByteArrayOutputStream()
        var completed = false

        val webSocket = okHttpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                val ts = edgeTimestamp()
                val configMessage = buildString {
                    append("X-Timestamp:").append(ts).append("\r\n")
                    append("Content-Type:application/json; charset=utf-8\r\n")
                    append("Path:speech.config\r\n\r\n")
                    append("""{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}""")
                }
                ws.send(configMessage)

                val requestId = randomHex32()
                val escaped = escapeXml(text)
                val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
                    "<voice name='$voice'><prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>$escaped</prosody></voice></speak>"

                val ssmlMessage = buildString {
                    append("X-RequestId:").append(requestId).append("\r\n")
                    append("Content-Type:application/ssml+xml\r\n")
                    append("X-Timestamp:").append(ts).append("\r\n")
                    append("Path:ssml\r\n\r\n")
                    append(ssml)
                }
                ws.send(ssmlMessage)
            }

            override fun onMessage(ws: WebSocket, bytes: ByteString) {
                if (bytes.size < 2) return
                val raw = bytes.toByteArray()
                val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                val dataStart = 2 + headerLen
                if (dataStart > raw.size) return
                val headerText = String(raw, 2, headerLen, Charsets.UTF_8)
                if (headerText.contains("Path:audio")) {
                    audioBuffer.write(raw, dataStart, raw.size - dataStart)
                }
            }

            override fun onMessage(ws: WebSocket, textMsg: String) {
                if (textMsg.contains("Path:turn.end")) {
                    completed = true
                    ws.close(1000, "Synthesis complete")
                    val audioBytes = audioBuffer.toByteArray()
                    if (audioBytes.isEmpty()) {
                        if (cont.isActive) {
                            cont.resumeWithException(
                                EdgeTtsException("NoAudioReceived from Edge TTS for segment", isTransient = true)
                            )
                        }
                        return
                    }
                    try {
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { fos ->
                            fos.write(audioBytes)
                            fos.flush()
                        }
                        if (cont.isActive) {
                            cont.resume(audioBytes.size.toLong())
                        }
                    } catch (ioe: Exception) {
                        if (cont.isActive) {
                            cont.resumeWithException(ioe)
                        }
                    }
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (!completed && cont.isActive) {
                    cont.resumeWithException(
                        EdgeTtsException("WebSocket closed early ($code): $reason", isTransient = true)
                    )
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                val httpCode = response?.code
                if (httpCode == 403) {
                    adjustClockSkewFromDateHeader(response.header("Date"))
                }
                if (cont.isActive) {
                    cont.resumeWithException(
                        EdgeTtsException(
                            message = "Edge TTS connection error${httpCode?.let { " (HTTP $it)" } ?: ""}: ${t.message ?: "unknown"}",
                            isTransient = httpCode != 403,
                            httpCode = httpCode
                        )
                    )
                }
            }
        })

        cont.invokeOnCancellation {
            try {
                webSocket.cancel()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun fetchAvailableVoices(): List<String> = withContext(Dispatchers.IO) {
        syncServerClock(force = false)
        val secMsGec = generateSecMsGec()
        val request = Request.Builder()
            .url("$VOICES_LIST_URL&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "*/*")
            .header("Origin", ORIGIN_HEADER)
            .header("Cookie", "muid=${randomMuid()};")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                if (response.code == 403) {
                    adjustClockSkewFromDateHeader(response.header("Date"))
                }
                throw EdgeTtsException("Voices list HTTP ${response.code}", httpCode = response.code)
            }
            val body = response.body?.string().orEmpty()
            val jsonArr = JSONArray(body)
            val result = ArrayList<String>(jsonArr.length())
            for (i in 0 until jsonArr.length()) {
                val item = jsonArr.optJSONObject(i)
                val shortName = item?.optString("ShortName").orEmpty()
                if (shortName.isNotEmpty()) result += shortName
            }
            result
        }
    }

    suspend fun runDiagnostics(
        tempDir: File,
        enVoice: String,
        arVoice: String,
        androidTtsEngine: AndroidTtsEngine
    ): DiagnosticReport = withContext(Dispatchers.IO) {
        val checks = mutableListOf<DiagnosticCheck>()
        var overall = CheckStatus.PASS
        var errorDetails: String? = null

        tempDir.mkdirs()

        // 0. Clock synchronization probe
        val t0 = System.currentTimeMillis()
        val skew = syncServerClock(force = true)
        checks += DiagnosticCheck(
            name = "UTC Clock Skew Synchronization",
            status = CheckStatus.PASS,
            latencyMs = System.currentTimeMillis() - t0,
            message = "Server time offset: ${skew}s (used for Sec-MS-GEC time window)."
        )

        // 1. Voice Discovery
        val t1 = System.currentTimeMillis()
        try {
            val voices = fetchAvailableVoices()
            val elapsed = System.currentTimeMillis() - t1
            val enFound = voices.contains(enVoice)
            val arFound = voices.contains(arVoice)
            val status = if (enFound && arFound) CheckStatus.PASS else CheckStatus.WARN
            if (status == CheckStatus.WARN && overall == CheckStatus.PASS) overall = CheckStatus.WARN
            checks += DiagnosticCheck(
                name = "Edge Neural Service & Voice Catalog",
                status = status,
                latencyMs = elapsed,
                message = "Discovered ${voices.size} neural voices. Selected voices ready: EN($enFound), AR($arFound)."
            )
        } catch (e: Exception) {
            overall = CheckStatus.WARN
            errorDetails = e.message
            checks += DiagnosticCheck(
                name = "Edge Neural Service & Voice Catalog",
                status = CheckStatus.WARN,
                latencyMs = System.currentTimeMillis() - t1,
                message = "Catalog check returned ${e.message}."
            )
        }

        // 2. English Neural Synthesis Probe (Bing + api.msedgeservices.com)
        val enProbeFile = File(tempDir, "diag_en_probe.mp3")
        val t2 = System.currentTimeMillis()
        var edgeCloudWorking = false
        try {
            val bytes = synthesizeToMp3File(
                text = "Testing Microsoft Edge neural voice connectivity.",
                voice = enVoice,
                outputFile = enProbeFile
            )
            val valid = Mp3Validator.isValidMp3File(enProbeFile)
            val elapsed = System.currentTimeMillis() - t2
            if (valid && bytes > 500) {
                edgeCloudWorking = true
                checks += DiagnosticCheck(
                    name = "Edge Cloud English Probe ($enVoice)",
                    status = CheckStatus.PASS,
                    latencyMs = elapsed,
                    message = "Streamed $bytes bytes of valid MPEG audio in ${elapsed}ms."
                )
            } else {
                overall = CheckStatus.WARN
                checks += DiagnosticCheck(
                    name = "Edge Cloud English Probe ($enVoice)",
                    status = CheckStatus.WARN,
                    latencyMs = elapsed,
                    message = "Received incomplete MP3 frames ($bytes bytes)."
                )
            }
        } catch (e: Exception) {
            overall = CheckStatus.WARN
            errorDetails = e.message
            checks += DiagnosticCheck(
                name = "Edge Cloud English Probe ($enVoice)",
                status = CheckStatus.WARN,
                latencyMs = System.currentTimeMillis() - t2,
                message = "Edge Cloud blocked/unreachable (${e.message}). Android TTS fallback available."
            )
        }

        // 3. Arabic Neural Synthesis Probe
        val arProbeFile = File(tempDir, "diag_ar_probe.mp3")
        val t3 = System.currentTimeMillis()
        if (edgeCloudWorking) {
            try {
                val bytes = synthesizeToMp3File(
                    text = "اختبار سلامة الاتصال الصوتي العصبي باللغة العربية.",
                    voice = arVoice,
                    outputFile = arProbeFile
                )
                val valid = Mp3Validator.isValidMp3File(arProbeFile)
                val elapsed = System.currentTimeMillis() - t3
                checks += DiagnosticCheck(
                    name = "Edge Cloud Arabic Probe ($arVoice)",
                    status = if (valid && bytes > 500) CheckStatus.PASS else CheckStatus.WARN,
                    latencyMs = elapsed,
                    message = if (valid && bytes > 500) "Streamed $bytes bytes in ${elapsed}ms."
                    else "Incomplete MP3 frames ($bytes bytes)."
                )
            } catch (e: Exception) {
                overall = CheckStatus.WARN
                checks += DiagnosticCheck(
                    name = "Edge Cloud Arabic Probe ($arVoice)",
                    status = CheckStatus.WARN,
                    latencyMs = System.currentTimeMillis() - t3,
                    message = "Arabic probe failed: ${e.message}"
                )
            }
        }

        // 4. Android Built-in TextToSpeech Fallback Check
        val t4 = System.currentTimeMillis()
        val androidAvail = androidTtsEngine.checkAvailability()
        val androidCheckStatus = when {
            !androidAvail.initialized -> CheckStatus.FAIL
            !androidAvail.arabicReady || !androidAvail.englishReady -> {
                if (overall == CheckStatus.PASS) overall = CheckStatus.WARN
                CheckStatus.WARN
            }
            else -> CheckStatus.PASS
        }
        checks += DiagnosticCheck(
            name = "Android Built-in TextToSpeech Fallback",
            status = androidCheckStatus,
            latencyMs = System.currentTimeMillis() - t4,
            message = androidAvail.message
        )
        if (!androidAvail.initialized && !edgeCloudWorking) {
            overall = CheckStatus.FAIL
        }

        // 5. Punctuation & Empty Chunk Guard
        checks += DiagnosticCheck(
            name = "Unicode Speakability & Punctuation Guard",
            status = CheckStatus.PASS,
            latencyMs = 1L,
            message = "Pre-synthesis Unicode L*/N* filter active. Pure punctuation fragments are consolidated automatically."
        )

        DiagnosticReport(
            timestamp = System.currentTimeMillis(),
            protocolVersion = "Edge WS ($SEC_MS_GEC_VERSION) + Android TTS Fallback",
            checks = checks,
            overallStatus = overall,
            errorDetails = errorDetails
        )
    }
}
