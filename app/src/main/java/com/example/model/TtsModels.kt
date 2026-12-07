package com.example.model

import androidx.annotation.StringRes
import com.example.R

enum class TtsMode(
    val key: String,
    val title: String,
    val subtitle: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int
) {
    AUTO("auto", "Auto Bilingual", "Smart AR/EN language switching", R.string.mode_auto_title, R.string.mode_auto_subtitle),
    STRUCTURED_MEDICAL("structured_medical", "Structured Medical", "Arrows, gauges, clinical notes & formulas", R.string.mode_medical_title, R.string.mode_medical_subtitle),
    ARABIC_ONLY("arabic_only", "Arabic Only", "Force Arabic neural voice for all lines", R.string.mode_ar_only_title, R.string.mode_ar_only_subtitle),
    ENGLISH_ONLY("english_only", "English Only", "Force English neural voice for all lines", R.string.mode_en_only_title, R.string.mode_en_only_subtitle);

    companion object {
        fun fromKey(key: String): TtsMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class PacingStyle(
    val key: String,
    val title: String,
    val subtitle: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int
) {
    LECTURE("lecture", "Lecture", "Smooth flowing clinical cadence", R.string.pacing_lecture_title, R.string.pacing_lecture_subtitle),
    STUDY("study", "Study", "Crisp pauses between terms", R.string.pacing_study_title, R.string.pacing_study_subtitle);

    companion object {
        fun fromKey(key: String): PacingStyle = entries.firstOrNull { it.key == key } ?: LECTURE
    }
}

enum class MasteringLevel(
    val key: String,
    val title: String,
    val subtitle: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val thresholdDb: Double,
    val ratio: Double,
    val attackMs: Double,
    val releaseMs: Double,
    val makeupGainDb: Double,
    val targetPeakDbfs: Double
) {
    STANDARD(
        key = "standard",
        title = "Standard",
        subtitle = "For books & lectures",
        titleRes = R.string.mastering_level_standard_title,
        subtitleRes = R.string.mastering_level_standard_subtitle,
        thresholdDb = -18.0,
        ratio = 3.0,
        attackMs = 10.0,
        releaseMs = 120.0,
        makeupGainDb = 2.0,
        targetPeakDbfs = -1.0
    ),
    PODCAST_BOOST(
        key = "podcast_boost",
        title = "Podcast Boost",
        subtitle = "For YouTube & TikTok",
        titleRes = R.string.mastering_level_podcast_title,
        subtitleRes = R.string.mastering_level_podcast_subtitle,
        thresholdDb = -22.0,
        ratio = 4.5,
        attackMs = 5.0,
        releaseMs = 85.0,
        makeupGainDb = 5.0,
        targetPeakDbfs = -1.0
    );

    companion object {
        fun fromKey(key: String): MasteringLevel =
            entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

enum class TextDirectionMode(val label: String) {
    AUTO("AUTO"),
    LTR("LTR"),
    RTL("RTL")
}

enum class TtsEnginePreference(
    val key: String,
    val title: String,
    val subtitle: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int
) {
    EDGE_WITH_ANDROID_FALLBACK(
        "auto_fallback",
        "Auto Self-Healing (4-Tier)",
        "Edge -> Cloud Translate -> Android TTS -> Phonetic AR-to-EN",
        R.string.engine_auto_fallback_title,
        R.string.engine_auto_fallback_subtitle
    ),
    EDGE_ONLY(
        "edge_only",
        "Cloud Priority + Self-Heal",
        "Prioritizes Edge & Cloud MP3, auto-heals to local TTS",
        R.string.engine_edge_only_title,
        R.string.engine_edge_only_subtitle
    ),
    ANDROID_LOCAL(
        "android_local",
        "Offline Local (TTS + Phonetic)",
        "Device Android TTS with Arabic-to-English phonetic fallback",
        R.string.engine_android_local_title,
        R.string.engine_android_local_subtitle
    );

    companion object {
        fun fromKey(key: String): TtsEnginePreference =
            entries.firstOrNull { it.key == key } ?: EDGE_WITH_ANDROID_FALLBACK
    }
}

data class VoiceOption(
    val id: String,
    val name: String,
    val gender: String,
    val region: String,
    val flag: String,
    val languageCode: String
)

object CatalogVoices {
    val arabicVoices = listOf(
        VoiceOption("ar-EG-SalmaNeural", "Salma (Egypt)", "Female", "Egypt · Standard & Fluent", "🇪🇬", "ar-EG"),
        VoiceOption("ar-EG-ShakirNeural", "Shakir (Egypt)", "Male", "Egypt · Standard", "🇪🇬", "ar-EG"),
        VoiceOption("ar-SA-HamedNeural", "Hamed (Saudi Arabia)", "Male", "Gulf · Modern Standard", "🇸🇦", "ar-SA"),
        VoiceOption("ar-SA-ZariyahNeural", "Zariyah (Saudi Arabia)", "Female", "Gulf · Modern Standard", "🇸🇦", "ar-SA"),
        VoiceOption("ar-AE-FatimaNeural", "Fatima (UAE)", "Female", "Emirati", "🇦🇪", "ar-AE"),
        VoiceOption("ar-AE-HamdanNeural", "Hamdan (UAE)", "Male", "Emirati", "🇦🇪", "ar-AE"),
        VoiceOption("ar-JO-SanaNeural", "Sana (Jordan)", "Female", "Levantine", "🇯🇴", "ar-JO"),
        VoiceOption("ar-JO-TaimNeural", "Taim (Jordan)", "Male", "Levantine", "🇯🇴", "ar-JO"),
        VoiceOption("ar-LB-LaylaNeural", "Layla (Lebanon)", "Female", "Levantine", "🇱🇧", "ar-LB"),
        VoiceOption("ar-MA-MounaNeural", "Mouna (Morocco)", "Female", "Maghrebi", "🇲🇦", "ar-MA")
    )

    val englishVoices = listOf(
        VoiceOption("en-US-AriaNeural", "Aria (US Standard)", "Female", "American · Natural", "🇺🇸", "en-US"),
        VoiceOption("en-US-GuyNeural", "Guy (US Expressive)", "Male", "American · Expressive", "🇺🇸", "en-US"),
        VoiceOption("en-US-JennyNeural", "Jenny (US Conversational)", "Female", "American · Warm", "🇺🇸", "en-US"),
        VoiceOption("en-US-ChristopherNeural", "Christopher (US Pro)", "Male", "American · Professional", "🇺🇸", "en-US"),
        VoiceOption("en-US-EricNeural", "Eric (US Narrative)", "Male", "American · Narrative", "🇺🇸", "en-US"),
        VoiceOption("en-GB-SoniaNeural", "Sonia (UK Oxford)", "Female", "British · BBC/Oxford", "🇬🇧", "en-GB"),
        VoiceOption("en-GB-RyanNeural", "Ryan (UK Academic)", "Male", "British · Academic", "🇬🇧", "en-GB"),
        VoiceOption("en-AU-NatashaNeural", "Natasha (Australia)", "Female", "Australian", "🇦🇺", "en-AU"),
        VoiceOption("en-CA-ClaraNeural", "Clara (Canada)", "Female", "Canadian", "🇨🇦", "en-CA")
    )

    val fallbackMap: Map<String, List<String>> = mapOf(
        "en-US-AriaNeural" to listOf("en-US-JennyNeural", "en-US-GuyNeural"),
        "en-US-GuyNeural" to listOf("en-US-AriaNeural", "en-US-ChristopherNeural"),
        "en-US-JennyNeural" to listOf("en-US-AriaNeural", "en-US-EricNeural"),
        "en-GB-SoniaNeural" to listOf("en-GB-RyanNeural", "en-US-AriaNeural"),
        "ar-EG-SalmaNeural" to listOf("ar-EG-ShakirNeural", "ar-SA-HamedNeural"),
        "ar-EG-ShakirNeural" to listOf("ar-EG-SalmaNeural", "ar-SA-HamedNeural"),
        "ar-SA-HamedNeural" to listOf("ar-SA-ZariyahNeural", "ar-EG-SalmaNeural"),
        "ar-SA-ZariyahNeural" to listOf("ar-SA-HamedNeural", "ar-EG-SalmaNeural"),
        "ar-AE-FatimaNeural" to listOf("ar-EG-SalmaNeural", "ar-SA-HamedNeural")
    )
}

enum class SegmentLanguage(val code: String) {
    AR("ar"),
    EN("en")
}

data class TextSegment(
    val index: Int,
    val text: String,
    val language: SegmentLanguage,
    val voice: String,
    val wordCount: Int,
    val charCount: Int,
    val lineNumber: Int? = null,
    val segmentType: String = "text",
    val isSpeakable: Boolean = true,
    val skipReason: String? = null,
    val sfxTag: String? = null
) {
    val isSfx: Boolean
        get() = segmentType == TYPE_SFX || sfxTag != null

    val isPlayableAudio: Boolean
        get() = isSpeakable || isSfx

    companion object {
        const val TYPE_SFX = "sfx"
    }
}

data class NormalizationLog(
    val rule: String,
    val desc: String
)

data class LineManifest(
    val lineNumber: Int,
    val rawText: String,
    val cleanedLine: String,
    val hasEnglish: Boolean,
    val hasArabic: Boolean,
    val isHeading: Boolean,
    val isBullet: Boolean,
    val segmentCount: Int
)

data class CompletenessStats(
    val totalSourceLines: Int,
    val meaningfulLines: Int,
    val processedLines: Int,
    val completenessPercentage: Double,
    val totalChunksGenerated: Int,
    val speakableChunksCount: Int,
    val skippedChunksCount: Int,
    val pacingStyle: PacingStyle
)

data class NormalizationPreview(
    val normalizedText: String,
    val logs: List<NormalizationLog>,
    val segments: List<TextSegment>,
    val completenessStats: CompletenessStats,
    val manifests: List<LineManifest>
)

enum class ChunkProgressStatus {
    PENDING,
    SYNTHESIZING,
    RETRYING,
    DONE,
    SKIPPED,
    FAILED
}

data class ChunkLiveState(
    val index: Int,
    val status: ChunkProgressStatus,
    val preview: String,
    val voice: String,
    val language: String,
    val attempt: Int = 0,
    val bytes: Long = 0L,
    val error: String? = null
)

enum class JobStage {
    IDLE,
    INITIALIZING,
    NORMALIZING,
    SEGMENTING,
    SYNTHESIZING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class JobProgress(
    val stage: JobStage = JobStage.IDLE,
    val label: String = "",
    val completed: Int = 0,
    val skipped: Int = 0,
    val total: Int = 0,
    val percent: Int = 0,
    val elapsedSeconds: Double = 0.0,
    val chunkStates: List<ChunkLiveState> = emptyList(),
    val completenessStats: CompletenessStats? = null,
    val errorMessage: String? = null,
    val canResume: Boolean = false,
    val canRetryMerge: Boolean = false,
    val needsTtsLanguageInstall: Boolean = false
)

data class SubtitleCue(
    val index: Int,
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class JobResult(
    val jobId: String,
    val outputPath: String,
    val dryOutputPath: String = outputPath,
    val fileSizeBytes: Long,
    val durationSeconds: Double,
    val totalChunks: Int,
    val totalElapsedSeconds: Double,
    val wordsProcessed: Int,
    val charsProcessed: Int,
    val engineUsed: String = "Microsoft Edge Neural",
    val hasBackgroundMusicMix: Boolean = false,
    val subtitleCues: List<SubtitleCue> = emptyList()
)

data class SavedJobRecord(
    val jobId: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val textPreview: String,
    val fullText: String,
    val mode: TtsMode,
    val pacing: PacingStyle,
    val arabicVoice: String,
    val englishVoice: String,
    val ratePercent: Int,
    val completedChunks: Int,
    val skippedChunks: Int,
    val totalChunks: Int,
    val outputPath: String?,
    val dryOutputPath: String? = outputPath,
    val fileSizeBytes: Long,
    val durationSeconds: Double,
    val canResume: Boolean,
    val canRetryMerge: Boolean,
    val errorMessage: String? = null,
    val engineUsed: String = "Microsoft Edge Neural",
    val hasBackgroundMusicMix: Boolean = false
)

enum class CheckStatus {
    PASS,
    WARN,
    FAIL
}

data class DiagnosticCheck(
    val name: String,
    val status: CheckStatus,
    val latencyMs: Long,
    val message: String
)

data class DiagnosticReport(
    val timestamp: Long,
    val protocolVersion: String,
    val checks: List<DiagnosticCheck>,
    val overallStatus: CheckStatus,
    val errorDetails: String? = null
)

data class PresetItem(
    val id: String,
    val title: String,
    val description: String,
    val mode: TtsMode,
    val content: String
)

object PresetsCatalog {
    val items = listOf(
        PresetItem(
            id = "iv-therapy-lecture",
            title = "IV Therapy & Pediatric Nursing Notes",
            description = "Structured medical notes with headings, arrows, catheter gauges, and clinical formulas",
            mode = TtsMode.STRUCTURED_MEDICAL,
            content = """IV Therapy → العلاج الوريدي
INDICATIONS OF INTRAVENOUS THERAPY → دواعي العلاج الوريدي
Indication 1 → الداعي 1
→ Replace Fluids, Electrolytes → تعويض السوائل والإلكتروليتات
→ Or Nutrition In Clients → أو التغذية في العملاء
→ Whose Illness Has Caused A Deficit → الذين تسبب مرضهم في نقص
→ of These Substances → في هذه المواد
Indication 2: Vascular Access for Medications → الداعي 2: إعطاء الأدوية وريدياً
→ Rapid absorption via IV push or continuous infusion → امتصاص سريع عبر الحقن الوريدي المباشر أو المحاليل المستمرة
→ Administration of TPN via PICC or CVAD lines → إعطاء التغذية الكاملة عبر القساطر الوريدية المركزية
ANATOMICAL SITES FOR PERIPHERAL VENIPUNCTURE → المواقع التشريحية للحقن الوريدي الطرفي
1. SCALP VEINS (Top Left) → 1. أوردة فروة الرأس (أعلى اليسار)
→ Superficial Temporal Vein → الوريد الصدغي السطحي
→ Frontal Vein → الوريد الجبهي
→ Posterior Auricular Vein → الوريد الأذني الخلفي
2. UPPER EXTREMITIES → 2. الأطراف العلوية
→ Cephalic Vein → الوريد الرأسي
→ Basilic Vein → الوريد الباسيلي
→ Median Cubital Vein → الوريد المرفقي الأوسط
CATHETER SIZES & FLOW RATES → مقاسات القساطر ومعدلات التدفق:
• 18G Green Catheter → 18 gauge for blood transfusions and surgical fluid resuscitation
• 20G Pink Catheter → 20 gauge for general hospital admissions
• 22G Blue Catheter → 22 gauge for pediatric and elderly patients with fragile veins
Clinical Hydration Formula → معادلة حساب حجم السوائل التعويضية:
100 mL/kg × 10 kg = 1000 mL
Flow rate calculation: 10–20 gtt/mL via micro-drip infusion set.
Key Nursing Consideration: Monitor catheter insertion site for signs of phlebitis or infiltration. يجب مراقبة موضع القسطرة باستمرار لمنع حدوث التهاب الأوردة أو ارتشاح المحلول."""
        ),
        PresetItem(
            id = "bilingual-medical",
            title = "Medical Lecture & Terminology",
            description = "Alternating English medical definitions with Arabic explanations and dosages",
            mode = TtsMode.STRUCTURED_MEDICAL,
            content = """CHAPTER 1 → INTRODUCTION TO EPIDEMIOLOGY
Incidence Rate → عدد الحالات الجديدة المسجلة في فترة زمنية محددة.
Prevalence Rate → نسبة انتشار المرض الإجمالية بين السكان.

Clinical Management of Essential Hypertension:
• Patient presentation: الصداع المستمر والشعور بالدوار، خاصة عند الاستيقاظ صباحاً.
• Initial drug therapy: The patient was prescribed Aspirin 100 mg daily بعد الإفطار، with Amlodipine 5 mg once daily.
• Blood pressure target: يجب الحفاظ على ضغط الدم أقل من 130/80 mmHg.

Diagnostic criteria:
1. Fasting blood sugar → مستوى السكر الصائم في الدم يجب ألا يتعدى 100 mg/dl.
2. Complete blood count (CBC) → فحص صورة الدم الكاملة للتأكد من خلو المريض من فقر الدم.
3. Electrocardiogram (ECG) → تخطيط كهربية القلب لاستبعاد تضخم البطين الأيسر.

Key Takeaway: Early detection of chronic vascular diseases saves lives. الوقاية خير من العلاج."""
        ),
        PresetItem(
            id = "bilingual-symbols",
            title = "Formatting Symbols & Arrows Test",
            description = "Markdown headers, arrows (→, =>), bullet points, tables, and formulas",
            mode = TtsMode.AUTO,
            content = """# SECTION 2: SYSTEM ARCHITECTURE
Data Ingestion → مرحلة استقبال البيانات
Transformation Stage ⇒ معالجة وتدقيق المدخلات
Delivery → تصدير الصوت بصيغة MP3 عالية الجودة

### Detailed Workflow:
* Input validation: التحقق من خلو النص من الأخطاء التنسيقية.
* Language segmentation: تقسيم الجمل إلى وحدات نطقية عربية وإنجليزية بدقة تامة.
* Neural Synthesis: توليد الموجات الصوتية باستخدام Microsoft Edge Neural Voices.

---
Terminology Comparison:
| English Term | Arabic Equivalent | Notes |
| Machine Learning | تعلم الآلة | Core AI branch |
| Natural Language Processing | معالجة اللغات الطبيعية | Speech and text analysis |

Formula: Efficiency = Output / Input × 100% (كفاءة الأداء تعتمد على سرعة المعالجة الموزعة)."""
        ),
        PresetItem(
            id = "long-chapter",
            title = "Long Multi-Paragraph Document",
            description = "Multi-paragraph bilingual lecture on AI & speech synthesis",
            mode = TtsMode.AUTO,
            content = """THE HISTORY OF ARTIFICIAL INTELLIGENCE AND SPEECH SYNTHESIS
تاريخ الذكاء الاصطناعي وتطور تقنيات توليد الصوت البشري

Paragraph 1: Early Beginnings and Phonetics
During the mid-twentieth century, researchers sought to replicate the human vocal tract using mechanical resonators and electrical filters. كان الهدف الأول هو محاكاة مخارج الحروف الطبيعية وحركة الأحبال الصوتية من خلال دوائر إلكترونية تحاكي الرنين الحلقي. The earliest systems produced robotic tones that lacked prosody and emotional cadence.

Paragraph 2: Deep Neural Networks and Modern Transformers
The breakthrough arrived with deep neural networks and attention-based acoustic architectures. أحدثت الشبكات العصبية العميقة ثورة حقيقية في فهم السياق اللغوي وتنغيم الصوت بدقة فائقة. Today, neural text-to-speech models can capture subtle linguistic nuances, regional accents, and proper syllable stress across both English and Arabic fluently.

Conclusion:
Speech technology continues to bridge cultural and linguistic divides across the globe. العلم نور والتقنية في خدمة الإنسانية."""
        ),
        PresetItem(
            id = "arabic-sample",
            title = "نص عربي أدبي وفكري",
            description = "اختبار دقة النطق العربي التام مع التشكيل ومخارج الحروف",
            mode = TtsMode.ARABIC_ONLY,
            content = """مقدمة في بلاغة القول وتناغم الحروف
إن اللغة العربية ليست مجرد وسيلة للتواصل، بل هي نسيج بديع من المعاني والأوزان والمشاعر. تتمايز فيها الكلمات بجرسها الموسيقي وتناغم مخارجها الصوتية من الحلق إلى الشفتين.
قال أحد الحكماء: "خير الكلام ما قل ودل، وجل عن الصنعة، وبرئ من التكلف". وحين يقترن جمال البيان بسلامة الأداء الصوتي العصبي الحديث، تتجلى روعة الفصحى في أبهى صورها لتصل إلى الآذان عذبة ندية."""
        )
    )
}
