package com.example.engine

import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface TashkeelEngine {
    suspend fun diacritizeChunk(chunk: String): String
}

internal suspend fun OkHttpClient.executeCancellable(request: Request): Triple<Int, String, String?> =
    suspendCancellableCoroutine { cont ->
        val call = newCall(request)
        cont.invokeOnCancellation {
            call.cancel()
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val bodyStr = try {
                        res.body?.string()
                    } catch (ioe: IOException) {
                        if (cont.isActive) {
                            cont.resumeWithException(ioe)
                        }
                        return
                    }
                    if (cont.isActive) {
                        cont.resume(Triple(res.code, res.message, bodyStr))
                    }
                }
            }
        })
    }

class GeminiTashkeelEngine(
    private val httpClient: OkHttpClient = defaultOkHttpClient,
    private val apiKeyProvider: () -> String = { BuildConfig.GEMINI_API_KEY },
    private val modelName: String = MODEL_NAME,
    private val baseUrl: String = GEMINI_API_BASE_URL
) : TashkeelEngine {

    companion object {
        private const val TAG = "GeminiTashkeelEngine"
        const val MODEL_NAME = "gemini-2.5-flash"
        const val GEMINI_API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        const val CONNECT_TIMEOUT_SECONDS = 60L
        const val READ_TIMEOUT_SECONDS = 90L
        const val WRITE_TIMEOUT_SECONDS = 60L
        const val CALL_TIMEOUT_SECONDS = 120L
        private const val COROUTINE_TIMEOUT_MS = 120_000L
        const val PLACEHOLDER_API_KEY = "GEMINI_API_KEY_DEFAULT_VALUE"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun isApiKeyConfigured(rawKey: String?): Boolean {
            val trimmed = rawKey?.trim().orEmpty()
            return trimmed.isNotEmpty() && trimmed != PLACEHOLDER_API_KEY
        }

        val defaultOkHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()
        }

        val SYSTEM_INSTRUCTIONS = """
            أنت محرك تشكيل عربي لغوي متخصص ودقيق للغاية. اتبع هذه القواعد الصارمة دون أي استثناء:
            1. ضع التشكيل الكامل والدقيق (الفتحة، الضمة، الكسرة، السكون، الشدة، والتنوين) على جميع الكلمات العربية بناءً على السياق النحوي والصرفي الصحيح لضمان نطق سليم.
            2. قاعدة صارمة: لا تغيّر أي كلمة، ولا تحذف أو تضف أي كلمة، ولا تضف أي مقدمة أو شرح أو تعليق؛ أعد النص الأصلي فقط مضافاً إليه التشكيل.
            3. اترك أي كلمات إنجليزية، أو مصطلحات طبية، أو أرقام، أو رموز، أو علامات ترقيم، أو فواصل أسطر كما هي تماماً دون أي تعديل.
        """.trimIndent()

        fun buildRequestJson(chunk: String): String {
            val payload = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().apply {
                        put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", SYSTEM_INSTRUCTIONS)
                            )
                        )
                    }
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put("role", "user")
                            put(
                                "parts",
                                JSONArray().put(
                                    JSONObject().put("text", chunk)
                                )
                            )
                        }
                    )
                )
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("temperature", 0.1)
                    }
                )
            }
            return payload.toString()
        }

        fun extractErrorDetail(rawBody: String?, httpCode: Int, httpMessage: String): String {
            val trimmed = rawBody?.trim().orEmpty()
            if (trimmed.isNotEmpty()) {
                try {
                    val root = JSONObject(trimmed)
                    val err = root.optJSONObject("error")
                    if (err != null) {
                        val msg = err.optString("message").trim()
                        val status = err.optString("status").trim()
                        val code = err.optInt("code", httpCode)
                        if (msg.isNotEmpty()) {
                            return if (status.isNotEmpty()) {
                                "HTTP $code ($status): $msg"
                            } else {
                                "HTTP $code: $msg"
                            }
                        }
                    }
                } catch (_: Exception) {
                    // Fall back to raw response body below
                }
                return "HTTP $httpCode ${httpMessage.ifBlank { "" }}: ${trimmed.take(300)}".trim()
            }
            return "HTTP $httpCode ${httpMessage.ifBlank { "Request failed" }}".trim()
        }

        fun extractGeneratedText(responseBody: String): String {
            val root = JSONObject(responseBody)
            val candidates = root.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                val promptFeedback = root.optJSONObject("promptFeedback")
                val blockReason = promptFeedback?.optString("blockReason").orEmpty()
                val reasonSuffix = if (blockReason.isNotBlank()) " (blockReason=$blockReason)" else ""
                throw IllegalStateException("لم يُرجع نموذج $MODEL_NAME أي نتائج$reasonSuffix.")
            }

            val firstCandidate = candidates.getJSONObject(0)
            val contentObj = firstCandidate.optJSONObject("content")
            val parts = contentObj?.optJSONArray("parts")
            val outputBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val partText = parts.optJSONObject(i)?.optString("text")
                    if (!partText.isNullOrEmpty()) {
                        outputBuilder.append(partText)
                    }
                }
            }
            val output = outputBuilder.toString()
            if (output.isBlank()) {
                val finishReason = firstCandidate.optString("finishReason")
                val suffix = if (finishReason.isNotBlank()) " (finishReason=$finishReason)" else ""
                throw IllegalStateException("أعاد نموذج $MODEL_NAME استجابة فارغة$suffix.")
            }
            return output
        }
    }

    override suspend fun diacritizeChunk(chunk: String): String {
        val apiKey = apiKeyProvider().trim()
        if (!isApiKeyConfigured(apiKey)) {
            throw IllegalStateException(
                "مفتاح Gemini API (GEMINI_API_KEY) غير مضبوط."
            )
        }

        val endpoint = "${baseUrl.trimEnd('/')}/$modelName:generateContent"
        val request = Request.Builder()
            .url(endpoint)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json; charset=utf-8")
            .post(buildRequestJson(chunk).toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return try {
            withTimeout(COROUTINE_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val (httpCode, httpMessage, bodyText) = httpClient.executeCancellable(request)
                    if (httpCode !in 200..299) {
                        val detail = extractErrorDetail(bodyText, httpCode, httpMessage)
                        Log.e(TAG, "Gemini Auto-Tashkeel HTTP error: $detail")
                        throw IllegalStateException(detail)
                    }
                    if (bodyText.isNullOrBlank()) {
                        throw IllegalStateException("أعاد خادم Gemini استجابة فارغة (HTTP $httpCode).")
                    }
                    extractGeneratedText(bodyText)
                }
            }
        } catch (e: TimeoutCancellationException) {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            Log.e(TAG, "Auto-Tashkeel coroutine timed out after ${COROUTINE_TIMEOUT_MS}ms: $detail", e)
            throw IllegalStateException("انتهت مهلة الاتصال بخدمة التشكيل ($detail)", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            Log.e(TAG, "Auto-Tashkeel socket timed out: $detail", e)
            throw IllegalStateException("انتهت مهلة القراءة/الاتصال (${e.javaClass.simpleName}: $detail)", e)
        } catch (e: IOException) {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            Log.e(TAG, "Auto-Tashkeel network error: ${e.javaClass.simpleName}: $detail", e)
            throw IllegalStateException("${e.javaClass.simpleName}: $detail", e)
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Gemini Auto-Tashkeel failed: ${e.message}", e)
            throw e
        } catch (e: Exception) {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            Log.e(TAG, "Gemini Auto-Tashkeel failed: ${e.javaClass.simpleName}: $detail", e)
            throw IllegalStateException("${e.javaClass.simpleName}: $detail", e)
        }
    }
}

/**
 * Free open-source Arabic vocalization client calling Mishkal (tahadz.com/mishkal/ajaxGet)
 * with no API key required.
 */
class MishkalTashkeelEngine(
    private val httpClient: OkHttpClient = defaultOkHttpClient,
    private val endpointUrl: String = MISHKAL_ENDPOINT_URL
) : TashkeelEngine {

    companion object {
        private const val TAG = "MishkalTashkeelEngine"
        const val MISHKAL_ENDPOINT_URL = "https://tahadz.com/mishkal/ajaxGet"
        private const val MAX_SUBCHUNK_CHARS = 750
        private const val COROUTINE_TIMEOUT_MS = 45_000L

        val defaultOkHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .build()
        }

        fun extractResultFromJson(rawJson: String): String {
            val root = JSONObject(rawJson)
            val result = root.optString("result")
            if (result.isBlank()) {
                throw IllegalStateException("أعاد محرك مشكال نتيجة فارغة.")
            }
            return result
                .replace("&nbsp;", " ")
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }
    }

    override suspend fun diacritizeChunk(chunk: String): String {
        if (chunk.isBlank()) return chunk
        val subChunks = if (chunk.length <= MAX_SUBCHUNK_CHARS) {
            listOf(chunk)
        } else {
            ArabicTashkeelProcessor.splitIntoParagraphChunks(chunk, MAX_SUBCHUNK_CHARS)
        }

        val out = StringBuilder(chunk.length + 128)
        for (sub in subChunks) {
            if (!ArabicTashkeelProcessor.containsArabic(sub)) {
                out.append(sub)
            } else {
                out.append(requestSingle(sub))
            }
        }
        return out.toString()
    }

    private suspend fun requestSingle(subChunk: String): String {
        val url = endpointUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("action", "TashkeelText")
            ?.addQueryParameter("text", subChunk)
            ?.build()
            ?: throw IllegalStateException("Invalid Mishkal endpoint URL: $endpointUrl")

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .get()
            .build()

        return withTimeout(COROUTINE_TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                val (httpCode, httpMessage, bodyText) = httpClient.executeCancellable(request)
                if (httpCode !in 200..299) {
                    val msg = "Mishkal HTTP $httpCode ${httpMessage.ifBlank { "" }}".trim()
                    Log.w(TAG, msg)
                    throw IllegalStateException(msg)
                }
                if (bodyText.isNullOrBlank()) {
                    throw IllegalStateException("Mishkal returned empty body (HTTP $httpCode)")
                }
                extractResultFromJson(bodyText)
            }
        }
    }
}

/**
 * 100% offline, free, built-in Arabic diacritizer using a lexical dictionary,
 * proclitic/enclitic prefix analysis (Al-Shamsiyya / Al-Qamariyya + و/ف/ب/ل/ك),
 * and common Arabic morphological templates (أوزان صرفية).
 */
class LocalArabicTashkeelEngine : TashkeelEngine {

    companion object {
        private val harakatRegex = Regex("""[\u064B-\u065F\u0670]""")
        private val arabicWordTokenRegex = Regex("""[\u0621-\u064A\u064B-\u065F\u0670]+""")

        private const val FATHA = "\u064E"
        private const val DAMMA = "\u064F"
        private const val KASRA = "\u0650"
        private const val SUKUN = "\u0652"
        private const val SHADDA = "\u0651"
        private const val FATHATAN = "\u064B"

        private val sunLetters = setOf(
            'ت', 'ث', 'د', 'ذ', 'ر', 'ز', 'س', 'ش', 'ص', 'ض', 'ط', 'ظ', 'ل', 'ن'
        )
        private val arabicConsonants = (
            "ءآأؤإئبتثجحخدذرزسشصضطظعغفقكلمنهوىي"
            ).toSet()

        // Core dictionary of unvocalized normalized keys -> vocalized Arabic words
        private val dictionary: Map<String, String> = mapOf(
            // Prepositions, particles, conjunctions, pronouns
            "في" to "فِي",
            "من" to "مِنْ",
            "إلى" to "إِلَى",
            "الى" to "إِلَى",
            "على" to "عَلَى",
            "عن" to "عَنْ",
            "مع" to "مَعَ",
            "بين" to "بَيْنَ",
            "حتى" to "حَتَّى",
            "منذ" to "مُنْذُ",
            "خلال" to "خِلَالَ",
            "حول" to "حَوْلَ",
            "ضد" to "ضِدَّ",
            "نحو" to "نَحْوَ",
            "دون" to "دُونَ",
            "فوق" to "فَوْقَ",
            "تحت" to "تَحْتَ",
            "أمام" to "أَمَامَ",
            "خلف" to "خَلْفَ",
            "بعد" to "بَعْدَ",
            "قبل" to "قَبْلَ",
            "عند" to "عِنْدَ",
            "لدى" to "لَدَى",
            "أجل" to "أَجْلِ",
            "أنا" to "أَنَا",
            "أنت" to "أَنْتَ",
            "أنتم" to "أَنْتُمْ",
            "نحن" to "نَحْنُ",
            "هو" to "هُوَ",
            "هي" to "هِيَ",
            "هم" to "هُمْ",
            "هن" to "هُنَّ",
            "هما" to "هُمَا",
            "هذا" to "هَذَا",
            "هذه" to "هَذِهِ",
            "ذلك" to "ذَلِكَ",
            "تلك" to "تِلْكَ",
            "هؤلاء" to "هَؤُلَاءِ",
            "أولئك" to "أُولَئِكَ",
            "الذي" to "الَّذِي",
            "التي" to "الَّتِي",
            "الذين" to "الَّذِينَ",
            "اللاتي" to "اللَّاتِي",
            "ما" to "مَا",
            "لا" to "لَا",
            "لم" to "لَمْ",
            "لن" to "لَنْ",
            "قد" to "قَدْ",
            "سوف" to "سَوْفَ",
            "إن" to "إِنَّ",
            "أن" to "أَنَّ",
            "كأن" to "كَأَنَّ",
            "لكن" to "لَكِنَّ",
            "لأن" to "لِأَنَّ",
            "حيث" to "حَيْثُ",
            "إذا" to "إِذَا",
            "اذ" to "إِذْ",
            "إذ" to "إِذْ",
            "كل" to "كُلُّ",
            "بعض" to "بَعْضُ",
            "جميع" to "جَمِيعُ",
            "غير" to "غَيْرُ",
            "سوى" to "سِوَى",
            "أو" to "أَوْ",
            "أم" to "أَمْ",
            "ثم" to "ثُمَّ",
            "بل" to "بَلْ",
            "كما" to "كَمَا",
            "كذلك" to "كَذَلِكَ",
            "أيضا" to "أَيْضًا",
            "أيضاً" to "أَيْضًا",
            "فقط" to "فَقَطْ",
            "جدا" to "جِدًّا",
            "جداً" to "جِدًّا",
            "معا" to "مَعًا",
            "معاً" to "مَعًا",
            "أكثر" to "أَكْثَرُ",
            "أقل" to "أَقَلُّ",
            "أول" to "أَوَّلُ",
            "ثاني" to "ثَانِي",
            "الآن" to "الْآنَ",
            "اليوم" to "الْيَوْمَ",
            "غدا" to "غَدًا",
            "أمس" to "أَمْسِ",
            "هنا" to "هُنَا",
            "هناك" to "هُنَاكَ",
            "كيف" to "كَيْفَ",
            "متى" to "مَتَى",
            "أين" to "أَيْنَ",
            "لماذا" to "لِمَاذَا",
            "ماذا" to "مَاذَا",
            "كم" to "كَمْ",
            "نعم" to "نَعَمْ",
            "كلا" to "كَلَّا",

            // Common greetings & expressions
            "الله" to "اللَّهُ",
            "اللهم" to "اللَّهُمَّ",
            "بسم" to "بِسْمِ",
            "الرحمن" to "الرَّحْمَنِ",
            "الرحيم" to "الرَّحِيمِ",
            "الحمد" to "الْحَمْدُ",
            "السلام" to "السَّلَامُ",
            "عليكم" to "عَلَيْكُمْ",
            "رحمة" to "رَحْمَةُ",
            "وبركاته" to "وَبَرَكَاتُهُ",
            "مرحبا" to "مَرْحَبًا",
            "أهلا" to "أَهْلًا",
            "بكم" to "بِكُمْ",
            "شكرا" to "شُكْرًا",
            "عفوا" to "عَفْوًا",

            // Common verbs & auxiliaries
            "كان" to "كَانَ",
            "كانت" to "كَانَتْ",
            "يكون" to "يَكُونُ",
            "تكون" to "تَكُونُ",
            "ليس" to "لَيْسَ",
            "ليست" to "لَيْسَتْ",
            "يوجد" to "يُوجَدُ",
            "توجد" to "تُوجَدُ",
            "يمكن" to "يُمْكِنُ",
            "يجب" to "يَجِبُ",
            "ينبغي" to "يَنْبَغِي",
            "يتم" to "يَتِمُّ",
            "تتم" to "تَتِمُّ",
            "يعمل" to "يَعْمَلُ",
            "تعمل" to "تَعْمَلُ",
            "يحدث" to "يَحْدُثُ",
            "تحدث" to "تَحْدُثُ",
            "يسبب" to "يُسَبِّبُ",
            "تسبب" to "تُسَبِّبُ",
            "يساعد" to "يُسَاعِدُ",
            "تساعد" to "تُسَاعِدُ",
            "يحتوي" to "يَحْتَوِي",
            "تحتوي" to "تَحْتَوِي",
            "يشير" to "يُشِيرُ",
            "تشير" to "تُشِيرُ",
            "يظهر" to "يَظْهَرُ",
            "تظهر" to "تَظْهَرُ",
            "يستخدم" to "يُسْتَخْدَمُ",
            "تستخدم" to "تُسْتَخْدَمُ",
            "قال" to "قَالَ",
            "يقول" to "يَقُولُ",
            "أصبح" to "أَصْبَحَ",
            "صار" to "صَارَ",
            "نبدأ" to "نَبْدَأُ",
            "نتحدث" to "نَتَحَدَّثُ",
            "يتعلم" to "يَتَعَلَّمُ",
            "تتعلم" to "تَتَعَلَّمُ",

            // Academic, TTS, and Medical vocabulary
            "الطب" to "الطِّبُّ",
            "طب" to "طِبُّ",
            "مريض" to "مَرِيضٌ",
            "علاج" to "عِلَاجٌ",
            "تشخيص" to "تَشْخِيصٌ",
            "أعراض" to "أَعْرَاضٌ",
            "مرض" to "مَرَضٌ",
            "جسم" to "جِسْمٌ",
            "قلب" to "قَلْبٌ",
            "دم" to "دَمٌ",
            "دواء" to "دَوَاءٌ",
            "أدوية" to "أَدْوِيَةٌ",
            "جرعة" to "جُرْعَةٌ",
            "حالة" to "حَالَةٌ",
            "فحص" to "فَحْصٌ",
            "تحليل" to "تَحْلِيلٌ",
            "نسبة" to "نِسْبَةٌ",
            "معدل" to "مُعَدَّلٌ",
            "طبيعي" to "طَبِيعِيٌّ",
            "طبيعية" to "طَبِيعِيَّةٌ",
            "ضغط" to "ضَغْطٌ",
            "سكري" to "سُكَّرِيٌّ",
            "التهاب" to "الْتِهَابٌ",
            "عدوى" to "عَدْوَى",
            "فصل" to "فَصْلٌ",
            "درس" to "دَرْسٌ",
            "محاضرة" to "مُحَاضَرَةٌ",
            "موضوع" to "مَوْضُوعٌ",
            "علم" to "عِلْمٌ",
            "نور" to "نُورٌ",
            "جهل" to "جَهْلٌ",
            "ظلام" to "ظَلَامٌ",
            "زمان" to "زَمَانٍ",
            "مكان" to "مَكَانٍ",
            "معرفة" to "مَعْرِفَةٌ",
            "كتاب" to "كِتَابٌ",
            "صفحة" to "صَفْحَةٌ",
            "نص" to "نَصٌّ",
            "صوت" to "صَوْتٌ",
            "لغة" to "لُغَةٌ",
            "عربية" to "عَرَبِيَّةٌ",
            "عربي" to "عَرَبِيٌّ",
            "عمل" to "عَمَلٌ",
            "نظام" to "نِظَامٌ",
            "برنامج" to "بَرْنَامَجٌ",
            "تطبيق" to "تَطْبِيقٌ",
            "شرح" to "شَرْحٌ",
            "مثال" to "مِثَالٌ",
            "نتيجة" to "نَتِيجَةٌ",
            "سبب" to "سَبَبٌ",
            "فرق" to "فَرْقٌ",
            "أهمية" to "أَهَمِّيَّةُ",
            "طريقة" to "طَرِيقَةُ",
            "خطوات" to "خُطُوَاتُ",
            "معلومات" to "مَعْلُومَاتٌ",
            "بيانات" to "بَيَانَاتٌ",
            "مستوى" to "مُسْتَوَى",
            "جهاز" to "جِهَازٌ",
            "تنفس" to "تَنَفُّسٌ",
            "وريد" to "وَرِيدٌ",
            "شريان" to "شِرْيَانٌ",
            "طالب" to "طَالِبٌ",
            "طلاب" to "طُلَّابٌ",
            "جامعة" to "جَامِعَةٌ",
            "كلية" to "كُلِّيَّةُ",
            "سؤال" to "سُؤَالٌ",
            "إجابة" to "إِجَابَةٌ",
            "قراءة" to "قِرَاءَةٌ",
            "استماع" to "اِسْتِمَاعٌ"
        )
    }

    override suspend fun diacritizeChunk(chunk: String): String {
        if (chunk.isBlank() || !ArabicTashkeelProcessor.containsArabic(chunk)) {
            return chunk
        }
        return arabicWordTokenRegex.replace(chunk) { match ->
            diacritizeWord(match.value)
        }
    }

    internal fun diacritizeWord(word: String): String {
        // Leave already diacritized words untouched
        if (harakatRegex.containsMatchIn(word)) {
            return word
        }
        dictionary[word]?.let { return it }

        // Handle leading proclitic conjunction/preposition: و ف ب ك ل
        if (word.length >= 3) {
            val first = word[0]
            val rest = word.substring(1)
            when (first) {
                'و', 'ف' -> {
                    val prefix = "$first$FATHA"
                    dictionary[rest]?.let { return prefix + it }
                    return prefix + diacritizeWord(rest)
                }
                'ب', 'ك' -> {
                    val prefix = if (first == 'ب') "ب$KASRA" else "ك$FATHA"
                    dictionary[rest]?.let { return prefix + it }
                    return prefix + diacritizeWord(rest)
                }
                'ل' -> {
                    // Handle لل + stem (representing لِ + الـ + stem)
                    if (word.startsWith("لل") && word.length >= 4) {
                        val stemAfterAl = word.substring(2)
                        val solar = stemAfterAl.firstOrNull() in sunLetters
                        val vocalizedStem = dictionary[stemAfterAl] ?: applyMorphologyAndPhonetics(stemAfterAl)
                        return if (solar) {
                            "ل${KASRA}ل${addLeadingShadda(vocalizedStem)}"
                        } else {
                            "ل${KASRA}ل$SUKUN$vocalizedStem"
                        }
                    }
                    dictionary[rest]?.let { return "ل$KASRA$it" }
                    if (rest.startsWith("ال") && rest.length >= 4) {
                        return "ل$KASRA" + diacritizeWord(rest)
                    }
                }
            }
        }

        // Handle definite article الـ
        if (word.startsWith("ال") && word.length >= 4) {
            val stem = word.substring(2)
            val isSolar = stem.firstOrNull() in sunLetters
            val vocalizedStem = dictionary[stem]?.let { trimFinalTanwinForDefinite(it) }
                ?: applyMorphologyAndPhonetics(stem)
            return if (isSolar) {
                "ال" + addLeadingShadda(vocalizedStem)
            } else {
                "ال$SUKUN" + vocalizedStem
            }
        }

        return applyMorphologyAndPhonetics(word)
    }

    private fun trimFinalTanwinForDefinite(stem: String): String {
        // Convert indefinite ending ٌ / ٍ / ً to ُ / ِ / َ when definite article ال is attached
        return when {
            stem.endsWith("\u064C") -> stem.dropLast(1) + DAMMA
            stem.endsWith("\u064D") -> stem.dropLast(1) + KASRA
            stem.endsWith("\u064B") -> stem.dropLast(1) + FATHA
            else -> stem
        }
    }

    private fun addLeadingShadda(vocalizedStem: String): String {
        if (vocalizedStem.isEmpty()) return vocalizedStem
        val firstChar = vocalizedStem[0]
        val rest = vocalizedStem.substring(1)
        return if (rest.startsWith(SHADDA)) {
            vocalizedStem
        } else {
            "$firstChar$SHADDA$rest"
        }
    }

    private fun applyMorphologyAndPhonetics(word: String): String {
        if (word.length < 2) return word

        // Template: تفعيل (5 chars: ت C1 C2 ي C3)
        if (word.length == 5 && word[0] == 'ت' && word[3] == 'ي' &&
            word[1] in arabicConsonants && word[2] in arabicConsonants && word[4] in arabicConsonants
        ) {
            return "ت$FATHA${word[1]}$SUKUN${word[2]}${KASRA}ي${word[4]}"
        }

        // Template: استفعال (7 chars: ا س ت C1 C2 ا C3)
        if (word.length == 7 && word.startsWith("است") && word[5] == 'ا' &&
            word[3] in arabicConsonants && word[4] in arabicConsonants && word[6] in arabicConsonants
        ) {
            return "ا${KASRA}س${SUKUN}ت$KASRA${word[3]}$SUKUN${word[4]}${FATHA}ا${word[6]}"
        }

        // Template: مفعول (5 chars: م C1 C2 و C3)
        if (word.length == 5 && word[0] == 'م' && word[3] == 'و' &&
            word[1] in arabicConsonants && word[2] in arabicConsonants && word[4] in arabicConsonants
        ) {
            return "م$FATHA${word[1]}$SUKUN${word[2]}${DAMMA}و${word[4]}"
        }

        // Template: فاعل (4 chars: C1 ا C2 C3)
        if (word.length == 4 && word[1] == 'ا' &&
            word[0] in arabicConsonants && word[2] in arabicConsonants && word[3] in arabicConsonants &&
            word[0] != 'ا' && word[0] != 'أ' && word[0] != 'إ'
        ) {
            return "${word[0]}${FATHA}ا${word[2]}$KASRA${word[3]}"
        }

        // Suffix/long-vowel phonetic rules for general unvocalized Arabic words
        val sb = StringBuilder(word.length * 2)
        for (i in word.indices) {
            val ch = word[i]
            val prev = word.getOrNull(i - 1)
            val next = word.getOrNull(i + 1)

            // Adjust vowel on preceding character when we encounter feminine ة or long ا or tanwin اً
            when {
                ch == 'ة' && i == word.lastIndex -> {
                    appendHarakaIfNeeded(sb, FATHA)
                    sb.append(ch)
                }
                ch == 'ى' && i == word.lastIndex -> {
                    appendHarakaIfNeeded(sb, FATHA)
                    sb.append(ch)
                }
                ch == 'ا' && i > 0 && prev != null && prev in arabicConsonants && prev != 'ا' -> {
                    if (i == word.lastIndex && sb.isNotEmpty() && word.length >= 3) {
                        // Neutral long alif
                        appendHarakaIfNeeded(sb, FATHA)
                    } else {
                        appendHarakaIfNeeded(sb, FATHA)
                    }
                    sb.append(ch)
                }
                ch == 'ي' && next == 'ة' && i == word.lastIndex - 1 -> {
                    // Nisba feminine ending -يّة -> ـيَّة
                    appendHarakaIfNeeded(sb, KASRA)
                    sb.append("ي$SHADDA")
                }
                i == 0 && (ch == 'أ' || ch == 'آ') -> {
                    sb.append(ch).append(FATHA)
                }
                i == 0 && ch == 'إ' -> {
                    sb.append(ch).append(KASRA)
                }
                else -> {
                    sb.append(ch)
                    // Gentle vowel cues on initial consonant of 3+ letter words when not followed by weak vowel
                    if (i == 0 && word.length >= 3 && ch in arabicConsonants && next != 'ا' && next != 'و' && next != 'ي') {
                        val cue = when (ch) {
                            'م' -> FATHA
                            'ت', 'ي', 'ن' -> FATHA
                            else -> FATHA
                        }
                        sb.append(cue)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun appendHarakaIfNeeded(sb: StringBuilder, haraka: String) {
        if (sb.isEmpty()) return
        val last = sb[sb.length - 1]
        if (last !in '\u064B'..'\u065F' && last != '\u0670') {
            sb.append(haraka)
        }
    }
}

/**
 * Smart zero-blocking router for Auto-Tashkeel:
 * - If GEMINI_API_KEY is explicitly configured and device is online -> uses Gemini 2.5 Flash.
 * - If GEMINI_API_KEY is absent/placeholder (default free mode) -> tries free Mishkal API when online,
 *   and seamlessly falls back to offline LocalArabicTashkeelEngine if Mishkal fails or device is offline.
 */
class SmartTashkeelEngine(
    private val geminiEngine: TashkeelEngine = GeminiTashkeelEngine(),
    private val mishkalEngine: TashkeelEngine = MishkalTashkeelEngine(),
    private val localEngine: TashkeelEngine = LocalArabicTashkeelEngine(),
    private val isOnlineProvider: () -> Boolean = { true },
    private val apiKeyProvider: () -> String = { BuildConfig.GEMINI_API_KEY }
) : TashkeelEngine {

    companion object {
        private const val TAG = "SmartTashkeelEngine"
    }

    override suspend fun diacritizeChunk(chunk: String): String {
        val online = isOnlineProvider()
        val hasGeminiKey = GeminiTashkeelEngine.isApiKeyConfigured(apiKeyProvider())

        if (hasGeminiKey && online) {
            return geminiEngine.diacritizeChunk(chunk)
        }

        if (online) {
            try {
                val result = mishkalEngine.diacritizeChunk(chunk)
                if (result.isNotBlank()) {
                    return result
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Mishkal unavailable (${e.message}), using local Arabic Tashkeel engine")
            }
        }

        return localEngine.diacritizeChunk(chunk)
    }
}

class ArabicTashkeelProcessor(
    private val engine: TashkeelEngine
) {
    companion object {
        const val DEFAULT_MAX_CHUNK_CHARS = 1500
        private val arabicLetterRegex = Regex(
            """[\u0621-\u064A\u0671-\u06D3\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]"""
        )

        fun containsArabic(text: String): Boolean = arabicLetterRegex.containsMatchIn(text)

        fun splitIntoParagraphChunks(
            rawText: String,
            maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS
        ): List<String> {
            if (rawText.isEmpty()) return emptyList()
            val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
            if (normalized.length <= maxChunkChars) return listOf(normalized)

            val paragraphsWithTrailingNewlines = splitKeepingNewlines(normalized)
            val result = mutableListOf<String>()
            val currentBuffer = StringBuilder()
            var bufferHasArabic: Boolean? = null

            for (paragraph in paragraphsWithTrailingNewlines) {
                val paraHasArabic = containsArabic(paragraph)
                if (paragraph.length > maxChunkChars) {
                    if (currentBuffer.isNotEmpty()) {
                        result += currentBuffer.toString()
                        currentBuffer.clear()
                        bufferHasArabic = null
                    }
                    result += splitOversizedParagraph(paragraph, maxChunkChars)
                } else if (
                    currentBuffer.isNotEmpty() &&
                    bufferHasArabic != paraHasArabic
                ) {
                    result += currentBuffer.toString()
                    currentBuffer.clear()
                    currentBuffer.append(paragraph)
                    bufferHasArabic = paraHasArabic
                } else if (currentBuffer.length + paragraph.length <= maxChunkChars) {
                    currentBuffer.append(paragraph)
                    bufferHasArabic = (bufferHasArabic == true) || paraHasArabic
                } else {
                    if (currentBuffer.isNotEmpty()) {
                        result += currentBuffer.toString()
                        currentBuffer.clear()
                    }
                    currentBuffer.append(paragraph)
                    bufferHasArabic = paraHasArabic
                }
            }

            if (currentBuffer.isNotEmpty()) {
                result += currentBuffer.toString()
            }
            return result
        }

        private fun splitKeepingNewlines(input: String): List<String> {
            val segments = mutableListOf<String>()
            var idx = 0
            while (idx < input.length) {
                val nlPos = input.indexOf('\n', idx)
                if (nlPos == -1) {
                    segments += input.substring(idx)
                    break
                } else {
                    var endOfNewlines = nlPos + 1
                    while (endOfNewlines < input.length && input[endOfNewlines] == '\n') {
                        endOfNewlines++
                    }
                    segments += input.substring(idx, endOfNewlines)
                    idx = endOfNewlines
                }
            }
            return segments
        }

        private fun splitOversizedParagraph(paragraph: String, maxChunkChars: Int): List<String> {
            val chunks = mutableListOf<String>()
            var start = 0
            while (start < paragraph.length) {
                val remaining = paragraph.length - start
                if (remaining <= maxChunkChars) {
                    chunks += paragraph.substring(start)
                    break
                }
                val limit = start + maxChunkChars
                var splitAt = -1
                for (i in limit - 1 downTo start + (maxChunkChars / 2)) {
                    val ch = paragraph[i]
                    if (ch == '.' || ch == '؟' || ch == '!' || ch == '؛' || ch == '،' || ch == ' ') {
                        splitAt = i + 1
                        break
                    }
                }
                if (splitAt <= start) {
                    splitAt = limit
                }
                chunks += paragraph.substring(start, splitAt)
                start = splitAt
            }
            return chunks
        }
    }

    suspend fun diacritizeText(
        rawText: String,
        maxChunkChars: Int = DEFAULT_MAX_CHUNK_CHARS,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): String {
        if (rawText.isBlank() || !containsArabic(rawText)) {
            return rawText
        }

        val chunks = splitIntoParagraphChunks(rawText, maxChunkChars)
        val arabicIndices = chunks.indices.filter { containsArabic(chunks[it]) }
        val totalToProcess = arabicIndices.size
        var completed = 0

        val outputBuilder = StringBuilder(rawText.length + 256)
        for (chunk in chunks) {
            if (!containsArabic(chunk)) {
                outputBuilder.append(chunk)
            } else {
                val leadingWs = chunk.takeWhile { it.isWhitespace() }
                val trailingWs = chunk.takeLastWhile { it.isWhitespace() }
                val core = chunk.trim()
                if (core.isEmpty()) {
                    outputBuilder.append(chunk)
                } else {
                    val diacritizedCore = engine.diacritizeChunk(core).trim()
                    outputBuilder.append(leadingWs).append(diacritizedCore).append(trailingWs)
                }
                completed++
                onProgress(completed, totalToProcess)
            }
        }
        return outputBuilder.toString()
    }
}
