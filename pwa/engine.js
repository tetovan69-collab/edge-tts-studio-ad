/**
 * Edge TTS Studio — Core Text Processing, Bilingual Segmentation, Auto-Tashkeel,
 * Medical Normalization, Subtitle Generation, DOCX Parser, and Catalogs.
 * Mirrors Android engine logic for 100% behavioral parity in the PWA.
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  }
  if (typeof window !== 'undefined') {
    window.StudioEngine = api;
  } else if (root) {
    root.StudioEngine = api;
  }
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const TtsMode = {
    AUTO: 'auto',
    STRUCTURED_MEDICAL: 'structured_medical',
    ARABIC_ONLY: 'arabic_only',
    ENGLISH_ONLY: 'english_only'
  };

  const PacingStyle = {
    LECTURE: 'lecture',
    STUDY: 'study'
  };

  const TextDirectionMode = {
    AUTO: 'AUTO',
    LTR: 'LTR',
    RTL: 'RTL'
  };

  const TtsEnginePreference = {
    AUTO_FALLBACK: 'auto_fallback',
    EDGE_ONLY: 'edge_only',
    LOCAL: 'android_local'
  };

  const MasteringLevel = {
    STANDARD: {
      key: 'standard',
      thresholdDb: -18.0,
      ratio: 3.0,
      attackMs: 10.0,
      releaseMs: 120.0,
      makeupGainDb: 2.0,
      targetPeakDbfs: -1.0
    },
    PODCAST_BOOST: {
      key: 'podcast_boost',
      thresholdDb: -22.0,
      ratio: 4.5,
      attackMs: 5.0,
      releaseMs: 85.0,
      makeupGainDb: 5.0,
      targetPeakDbfs: -1.0
    }
  };

  const CatalogVoices = {
    arabicVoices: [
      { id: 'ar-EG-SalmaNeural', name: 'Salma (Egypt)', gender: 'Female', region: 'Egypt · Standard & Fluent', flag: '🇪🇬', languageCode: 'ar-EG' },
      { id: 'ar-EG-ShakirNeural', name: 'Shakir (Egypt)', gender: 'Male', region: 'Egypt · Standard', flag: '🇪🇬', languageCode: 'ar-EG' },
      { id: 'ar-SA-HamedNeural', name: 'Hamed (Saudi Arabia)', gender: 'Male', region: 'Gulf · Modern Standard', flag: '🇸🇦', languageCode: 'ar-SA' },
      { id: 'ar-SA-ZariyahNeural', name: 'Zariyah (Saudi Arabia)', gender: 'Female', region: 'Gulf · Modern Standard', flag: '🇸🇦', languageCode: 'ar-SA' },
      { id: 'ar-AE-FatimaNeural', name: 'Fatima (UAE)', gender: 'Female', region: 'Emirati', flag: '🇦🇪', languageCode: 'ar-AE' },
      { id: 'ar-AE-HamdanNeural', name: 'Hamdan (UAE)', gender: 'Male', region: 'Emirati', flag: '🇦🇪', languageCode: 'ar-AE' },
      { id: 'ar-JO-SanaNeural', name: 'Sana (Jordan)', gender: 'Female', region: 'Levantine', flag: '🇯🇴', languageCode: 'ar-JO' },
      { id: 'ar-JO-TaimNeural', name: 'Taim (Jordan)', gender: 'Male', region: 'Levantine', flag: '🇯🇴', languageCode: 'ar-JO' },
      { id: 'ar-LB-LaylaNeural', name: 'Layla (Lebanon)', gender: 'Female', region: 'Levantine', flag: '🇱🇧', languageCode: 'ar-LB' },
      { id: 'ar-MA-MounaNeural', name: 'Mouna (Morocco)', gender: 'Female', region: 'Maghrebi', flag: '🇲🇦', languageCode: 'ar-MA' }
    ],
    englishVoices: [
      { id: 'en-US-AriaNeural', name: 'Aria (US Standard)', gender: 'Female', region: 'American · Natural', flag: '🇺🇸', languageCode: 'en-US' },
      { id: 'en-US-GuyNeural', name: 'Guy (US Expressive)', gender: 'Male', region: 'American · Expressive', flag: '🇺🇸', languageCode: 'en-US' },
      { id: 'en-US-JennyNeural', name: 'Jenny (US Conversational)', gender: 'Female', region: 'American · Warm', flag: '🇺🇸', languageCode: 'en-US' },
      { id: 'en-US-ChristopherNeural', name: 'Christopher (US Pro)', gender: 'Male', region: 'American · Professional', flag: '🇺🇸', languageCode: 'en-US' },
      { id: 'en-US-EricNeural', name: 'Eric (US Narrative)', gender: 'Male', region: 'American · Narrative', flag: '🇺🇸', languageCode: 'en-US' },
      { id: 'en-GB-SoniaNeural', name: 'Sonia (UK Oxford)', gender: 'Female', region: 'British · BBC/Oxford', flag: '🇬🇧', languageCode: 'en-GB' },
      { id: 'en-GB-RyanNeural', name: 'Ryan (UK Academic)', gender: 'Male', region: 'British · Academic', flag: '🇬🇧', languageCode: 'en-GB' },
      { id: 'en-AU-NatashaNeural', name: 'Natasha (Australia)', gender: 'Female', region: 'Australian', flag: '🇦🇺', languageCode: 'en-AU' },
      { id: 'en-CA-ClaraNeural', name: 'Clara (Canada)', gender: 'Female', region: 'Canadian', flag: '🇨🇦', languageCode: 'en-CA' }
    ],
    fallbackMap: {
      'en-US-AriaNeural': ['en-US-JennyNeural', 'en-US-GuyNeural'],
      'en-US-GuyNeural': ['en-US-AriaNeural', 'en-US-ChristopherNeural'],
      'en-US-JennyNeural': ['en-US-AriaNeural', 'en-US-EricNeural'],
      'en-GB-SoniaNeural': ['en-GB-RyanNeural', 'en-US-AriaNeural'],
      'ar-EG-SalmaNeural': ['ar-EG-ShakirNeural', 'ar-SA-HamedNeural'],
      'ar-EG-ShakirNeural': ['ar-EG-SalmaNeural', 'ar-SA-HamedNeural'],
      'ar-SA-HamedNeural': ['ar-SA-ZariyahNeural', 'ar-EG-SalmaNeural'],
      'ar-SA-ZariyahNeural': ['ar-SA-HamedNeural', 'ar-EG-SalmaNeural'],
      'ar-AE-FatimaNeural': ['ar-EG-SalmaNeural', 'ar-SA-HamedNeural']
    }
  };

  const StudioFolderColorOptions = [
    { hex: '#0891B2', labelEn: 'Medical Cyan', labelAr: 'سماوي طبي' },
    { hex: '#059669', labelEn: 'Emerald Green', labelAr: 'أخضر زمردي' },
    { hex: '#D97706', labelEn: 'Amber', labelAr: 'كهرماني' },
    { hex: '#7C3AED', labelEn: 'Purple', labelAr: 'بنفسجي' },
    { hex: '#DC2626', labelEn: 'Red', labelAr: 'أحمر' },
    { hex: '#2563EB', labelEn: 'Royal Blue', labelAr: 'أزرق ملكي' }
  ];

  const DEFAULT_MANUSCRIPT_TEXT = `Welcome to Text to Voice Online, your smart bilingual voice generator.
مرحباً بك في Text to Voice Online، حيث تتحول النصوص إلى أصوات بشرية طبيعية.
Artificial intelligence seamlessly switches between English and Arabic pronunciation.
يقوم الذكاء الاصطناعي بالتبديل التلقائي والسلس بين النطق الإنجليزي والعربي في نفس الجملة.
You can import PDF or Word files, add background music, and export high-quality audio.
يمكنك استيراد ملفات الوورد والبي دي إف، وإضافة موسيقى خلفية، وتصدير الصوت بجودة احترافية.
Try pressing the generate button now to hear the difference!
جرب الضغط على زر توليد الصوت الآن لتسمع الفرق بنفسك!`;

  const PresetsCatalog = [
    {
      id: 'bilingual-welcome-demo',
      title: 'Text to Voice Online — Bilingual Demo',
      titleAr: 'Text to Voice Online — عرض تجريبي ثنائي اللغة',
      description: 'Alternating English and Arabic sentences demonstrating instant bilingual AI switching',
      descriptionAr: 'أسطر متناوبة بالإنجليزية والعربية لاختبار النطق التلقائي ثنائي اللغة',
      mode: TtsMode.AUTO_BILINGUAL,
      content: DEFAULT_MANUSCRIPT_TEXT
    },
    {
      id: 'iv-therapy-lecture',
      title: 'IV Therapy & Pediatric Nursing Notes',
      titleAr: 'ملاحظات العلاج الوريدي وتمريض الأطفال',
      description: 'Structured medical notes with headings, arrows, catheter gauges, and clinical formulas',
      descriptionAr: 'ملاحظات طبية مهيكلة تتضمن عناوين وأسهم ومقاسات القساطر ومعادلات سريرية',
      mode: TtsMode.STRUCTURED_MEDICAL,
      content: `IV Therapy → العلاج الوريدي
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
Key Nursing Consideration: Monitor catheter insertion site for signs of phlebitis or infiltration. يجب مراقبة موضع القسطرة باستمرار لمنع حدوث التهاب الأوردة أو ارتشاح المحلول.`
    },
    {
      id: 'bilingual-medical',
      title: 'Medical Lecture & Terminology',
      titleAr: 'محاضرة ومصطلحات طبية ثنائية اللغة',
      description: 'Alternating English medical definitions with Arabic explanations and dosages',
      descriptionAr: 'تبديل تلقائي بين التعريفات الطبية الإنجليزية والشروح والجرعات العربية',
      mode: TtsMode.STRUCTURED_MEDICAL,
      content: `CHAPTER 1 → INTRODUCTION TO EPIDEMIOLOGY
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

Key Takeaway: Early detection of chronic vascular diseases saves lives. الوقاية خير من العلاج.`
    },
    {
      id: 'bilingual-symbols',
      title: 'Formatting Symbols & Arrows Test',
      titleAr: 'اختبار رموز التنسيق والأسهم والجداول',
      description: 'Markdown headers, arrows (→, =>), bullet points, tables, and formulas',
      descriptionAr: 'تنظيف العناوين والأسهم والقوائم النقطية والجداول والمعادلات تلقائياً',
      mode: TtsMode.AUTO,
      content: `# SECTION 2: SYSTEM ARCHITECTURE
Data Ingestion → مرحلة استقبال البيانات
Transformation Stage ⇒ معالجة وتدقيق المدخلات
Delivery → تصدير الصوت بصيغة WAV عالية الجودة

### Detailed Workflow:
* Input validation: التحقق من خلو النص من الأخطاء التنسيقية.
* Language segmentation: تقسيم الجمل إلى وحدات نطقية عربية وإنجليزية بدقة تامة.
* Neural Synthesis: توليد الموجات الصوتية باستخدام Microsoft Edge Neural Voices.

---
Terminology Comparison:
| English Term | Arabic Equivalent | Notes |
| Machine Learning | تعلم الآلة | Core AI branch |
| Natural Language Processing | معالجة اللغات الطبيعية | Speech and text analysis |

Formula: Efficiency = Output / Input × 100% (كفاءة الأداء تعتمد على سرعة المعالجة الموزعة).`
    },
    {
      id: 'long-chapter',
      title: 'Long Multi-Paragraph Document',
      titleAr: 'مستند متعدد الفقرات ثنائي اللغة',
      description: 'Multi-paragraph bilingual lecture on AI & speech synthesis',
      descriptionAr: 'محاضرة متعددة الفقرات حول الذكاء الاصطناعي وتوليد الصوت',
      mode: TtsMode.AUTO,
      content: `THE HISTORY OF ARTIFICIAL INTELLIGENCE AND SPEECH SYNTHESIS
تاريخ الذكاء الاصطناعي وتطور تقنيات توليد الصوت البشري

Paragraph 1: Early Beginnings and Phonetics
During the mid-twentieth century, researchers sought to replicate the human vocal tract using mechanical resonators and electrical filters. كان الهدف الأول هو محاكاة مخارج الحروف الطبيعية وحركة الأحبال الصوتية من خلال دوائر إلكترونية تحاكي الرنين الحلقي. The earliest systems produced robotic tones that lacked prosody and emotional cadence.

Paragraph 2: Deep Neural Networks and Modern Transformers
The breakthrough arrived with deep neural networks and attention-based acoustic architectures. أحدثت الشبكات العصبية العميقة ثورة حقيقية في فهم السياق اللغوي وتنغيم الصوت بدقة فائقة. Today, neural text-to-speech models can capture subtle linguistic nuances, regional accents, and proper syllable stress across both English and Arabic fluently.

Conclusion:
Speech technology continues to bridge cultural and linguistic divides across the globe. العلم نور والتقنية في خدمة الإنسانية.`
    },
    {
      id: 'arabic-sample',
      title: 'نص عربي أدبي وفكري',
      titleAr: 'نص عربي أدبي وفكري',
      description: 'Arabic literary prose ideal for Auto-Tashkeel & articulation checks',
      descriptionAr: 'اختبار دقة النطق العربي التام مع التشكيل ومخارج الحروف',
      mode: TtsMode.ARABIC_ONLY,
      content: `مقدمة في بلاغة القول وتناغم الحروف
إن اللغة العربية ليست مجرد وسيلة للتواصل، بل هي نسيج بديع من المعاني والأوزان والمشاعر. تتمايز فيها الكلمات بجرسها الموسيقي وتناغم مخارجها الصوتية من الحلق إلى الشفتين.
قال أحد الحكماء: "خير الكلام ما قل ودل، وجل عن الصنعة، وبرئ من التكلف". وحين يقترن جمال البيان بسلامة الأداء الصوتي العصبي الحديث، تتجلى روعة الفصحى في أبهى صورها لتصل إلى الآذان عذبة ندية.`
    }
  ];

  // -------------------- SFX Catalog --------------------
  const SfxTypes = {
    WHOOSH: {
      id: 'whoosh',
      primaryTag: '[انتقال]',
      englishTag: '[whoosh]',
      aliases: new Set(['انتقال', 'whoosh', 'transition', 'swoosh', 'انتقالي']),
      labelAr: 'انتقال',
      labelEn: 'Whoosh',
      isSilentPause: false
    },
    DING: {
      id: 'ding',
      primaryTag: '[تنبيه]',
      englishTag: '[ding]',
      aliases: new Set(['تنبيه', 'ding', 'bell', 'alert', 'notification', 'جرس']),
      labelAr: 'تنبيه',
      labelEn: 'Ding',
      isSilentPause: false
    },
    CHIME: {
      id: 'chime',
      primaryTag: '[نجاح]',
      englishTag: '[chime]',
      aliases: new Set(['نجاح', 'chime', 'success', 'done', 'finish']),
      labelAr: 'نجاح',
      labelEn: 'Chime',
      isSilentPause: false
    },
    PAUSE: {
      id: 'pause',
      primaryTag: '[فاصل]',
      englishTag: '[pause]',
      aliases: new Set(['فاصل', 'pause', 'silence', 'break', 'وقفة', 'صمت']),
      labelAr: 'فاصل 1.5ث',
      labelEn: 'Pause 1.5s',
      isSilentPause: true
    },
    CUSTOM: {
      id: 'custom',
      primaryTag: '[مؤثر_مخصص]',
      englishTag: '[custom_sfx]',
      aliases: new Set(['مؤثر_مخصص', 'مؤثر مخصص', 'مؤثر', 'custom_sfx', 'custom sfx', 'custom']),
      labelAr: 'مؤثر مخصص',
      labelEn: 'Custom SFX',
      isSilentPause: false
    }
  };

  const SfxCatalog = {
    quickInsertPresets: [
      SfxTypes.WHOOSH,
      SfxTypes.DING,
      SfxTypes.CHIME,
      SfxTypes.PAUSE,
      SfxTypes.CUSTOM
    ],
    normalizeKey(rawTagOrInner) {
      return String(rawTagOrInner || '')
        .trim()
        .replace(/^\[/, '')
        .replace(/\]$/, '')
        .trim()
        .toLowerCase()
        .replace(/أ|إ|آ/g, 'ا')
        .replace(/ى/g, 'ي')
        .replace(/[\u064B-\u065F\u0670]/g, '')
        .replace(/\s+/g, ' ');
    },
    resolveTag(rawTagOrInner) {
      const key = this.normalizeKey(rawTagOrInner);
      if (!key) return SfxTypes.DING;
      const underscoreKey = key.replace(/ /g, '_');
      const spaceKey = key.replace(/_/g, ' ');
      for (const entry of Object.values(SfxTypes)) {
        if (entry.aliases.has(key) || entry.aliases.has(underscoreKey) || entry.aliases.has(spaceKey)) {
          return entry;
        }
      }
      if (key.includes('pause') || key.includes('silence') || key.includes('فاصل') || key.includes('صمت') || key.includes('وقف')) {
        return SfxTypes.PAUSE;
      }
      if (key.includes('whoosh') || key.includes('انتقال') || key.includes('swoosh')) {
        return SfxTypes.WHOOSH;
      }
      if (key.includes('chime') || key.includes('نجاح') || key.includes('success')) {
        return SfxTypes.CHIME;
      }
      if (key.includes('مخصص') || key.includes('custom')) {
        return SfxTypes.CUSTOM;
      }
      return SfxTypes.DING;
    }
  };

  // -------------------- Medical Normalizer --------------------
  const medicalAcronyms = {
    IV: 'I V',
    IVT: 'I V T',
    IVP: 'I V push',
    PICC: 'P-I-C-C',
    CVAD: 'C-V-A-D',
    TPN: 'T-P-N',
    SVC: 'S-V-C',
    ABG: 'A-B-G',
    CBC: 'C-B-C',
    CNS: 'C-N-S',
    TBI: 'T-B-I',
    ECG: 'E-C-G',
    EKG: 'E-K-G',
    CVP: 'C-V-P',
    ICU: 'I-C-U',
    NICU: 'N-I-C-U',
    PICU: 'P-I-C-U',
    D5W: 'D 5 W',
    D10W: 'D 10 W',
    D5NS: 'D 5 normal saline',
    NS: 'normal saline',
    NaCl: 'sodium chloride',
    KCl: 'potassium chloride',
    BP: 'B-P',
    WBC: 'W-B-C',
    RBC: 'R-B-C',
    CSF: 'C-S-F',
    IM: 'I M',
    SC: 'subcutaneous',
    SubQ: 'subcutaneous',
    PRN: 'P-R-N',
    NPO: 'N-P-O'
  };

  const escapeRegex = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const acronymRules = Object.entries(medicalAcronyms).map(([acr, spoken]) => ({
    regex: new RegExp(`\\b${escapeRegex(acr)}\\b`, 'g'),
    spoken
  }));

  const MedicalNormalizer = {
    normalizeMedicalUnitsAndFormulas(text) {
      const logs = [];
      let current = text;

      const gaugeRegex = /\b(1[0-9]|2[0-8])\s*G\b/g;
      if (gaugeRegex.test(current)) {
        current = current.replace(gaugeRegex, '$1 gauge');
        logs.push({ rule: 'catheter_gauge', desc: 'Expanded needle/catheter gauge notation (e.g. 20G -> 20 gauge)' });
      }

      const rangeGttRegex = /\b(\d+(?:\.\d+)?)\s*(?:–|-)\s*(\d+(?:\.\d+)?)\s*gtt[s]?\/m[Ll]\b/g;
      if (rangeGttRegex.test(current)) {
        current = current.replace(rangeGttRegex, '$1 to $2 drops per milliliter');
        logs.push({ rule: 'drip_rate_range', desc: 'Expanded drip rate range (gtt/mL -> drops per milliliter)' });
      }

      const unitReplacements = [
        [/\bgtt[s]?\/m[Ll]\b/g, 'drops per milliliter'],
        [/\bgtt[s]?\/min\b/g, 'drops per minute'],
        [/\bm[Ll]\/hr\b|\bm[Ll]\/h\b/gi, 'milliliters per hour'],
        [/\bm[Ll]\/kg\b/gi, 'milliliters per kilogram'],
        [/\bmg\/d[Ll]\b/gi, 'milligrams per deciliter'],
        [/\bmEq\/[Ll]\b/gi, 'milliequivalents per liter'],
        [/\bmm\s*Hg\b|\bmmHg\b/gi, 'millimeters of mercury'],
        [/(\d+)\s*m[Ll]\b/g, '$1 milliliters'],
        [/(\d+)\s*(?:mcg|µg)\b/g, '$1 micrograms'],
        [/(\d+)\s*mg\b/g, '$1 milligrams'],
        [/(\d+)\s*kg\b/g, '$1 kilograms']
      ];

      let unitApplied = false;
      for (const [pattern, replacement] of unitReplacements) {
        if (pattern.test(current)) {
          pattern.lastIndex = 0;
          current = current.replace(pattern, replacement);
          unitApplied = true;
        }
      }
      if (unitApplied) {
        logs.push({ rule: 'medical_units', desc: 'Expanded clinical dosage & flow-rate units for clear pronunciation' });
      }

      const multRegex = /(\d+(?:\.\d+)?(?:\s+[a-zA-Z]+){0,4})\s*[×*]\s*(\d+(?:\.\d+)?(?:\s+[a-zA-Z]+){0,4})/g;
      if (multRegex.test(current)) {
        current = current.replace(multRegex, '$1 multiplied by $2');
        logs.push({ rule: 'math_multiplication', desc: 'Spoken multiplication sign in clinical formulas' });
      }

      const equalsRegex = /(\s+)=\s+(\d+)/g;
      if (equalsRegex.test(current)) {
        current = current.replace(equalsRegex, '$1equals $2');
        logs.push({ rule: 'math_equals', desc: 'Spoken equals sign in calculation' });
      }

      const rangeRegex = /\b(\d+)\s*[–—]\s*(\d+)\b/g;
      current = current.replace(rangeRegex, '$1 to $2');

      let acronymExpanded = false;
      for (const { regex, spoken } of acronymRules) {
        regex.lastIndex = 0;
        if (regex.test(current)) {
          regex.lastIndex = 0;
          current = current.replace(regex, spoken);
          acronymExpanded = true;
        }
      }
      if (acronymExpanded) {
        logs.push({ rule: 'medical_acronyms', desc: 'Spaced medical acronyms (IV, PICC, TPN, ECG, etc.) for crisp phonation' });
      }

      return { text: current, logs };
    }
  };

  // -------------------- Text Normalizer --------------------
  const TextNormalizer = {
    normalize(rawText, mode = TtsMode.AUTO) {
      if (!rawText || !rawText.trim()) return { normalizedText: '', logs: [] };
      const logs = [];
      let current = rawText.replace(/\r\n?/g, '\n').replace(/[\u200B-\u200D\uFEFF\u00AD]/g, '');

      const trailingBackslashRegex = /\\\s*$/gm;
      if (trailingBackslashRegex.test(current)) {
        current = current.replace(trailingBackslashRegex, '');
        logs.push({ rule: 'trailing_backslashes', desc: 'Removed Markdown manual line-break backslashes' });
      }

      const escapedMarkdownRegex = /\\([.*_#~`\\-])/g;
      if (escapedMarkdownRegex.test(current)) {
        current = current.replace(escapedMarkdownRegex, '$1');
        logs.push({ rule: 'escaped_characters', desc: 'Unescaped Markdown characters (e.g. 1\\. -> 1.)' });
      }

      const markdownLinkRegex = /\[([^\]]+)\]\([^)]+\)/g;
      if (markdownLinkRegex.test(current)) {
        current = current.replace(markdownLinkRegex, '$1');
        logs.push({ rule: 'markdown_links', desc: 'Extracted readable label from Markdown links' });
      }

      const markdownHeaderRegex = /^[ \t]*#{1,6}[ \t]+/gm;
      if (markdownHeaderRegex.test(current)) {
        current = current.replace(markdownHeaderRegex, '');
        logs.push({ rule: 'markdown_headers', desc: 'Cleaned Markdown header prefixes (#)' });
      }

      const codeBlockRegex = /```(?:[a-zA-Z0-9_-]+)?\n([\s\S]*?)```/g;
      if (codeBlockRegex.test(current)) {
        current = current.replace(codeBlockRegex, '$1');
        logs.push({ rule: 'code_blocks', desc: 'Unwrapped Markdown code blocks for speech' });
      }

      const inlineCodeRegex = /`([^`]+)`/g;
      if (inlineCodeRegex.test(current)) {
        current = current.replace(inlineCodeRegex, '$1');
        logs.push({ rule: 'inline_code', desc: 'Stripped backticks around inline terms' });
      }

      const markdownEmphasisRegex = /[*_~]{1,3}([^*\n_~]+)[*_~]{1,3}/g;
      if (markdownEmphasisRegex.test(current)) {
        current = current.replace(markdownEmphasisRegex, '$1');
        logs.push({ rule: 'markdown_emphasis', desc: 'Removed bold, italic, and strikethrough markers' });
      }

      const horizontalRuleRegex = /^[ \t]*[-=_*~]{3,}[ \t]*$/gm;
      if (horizontalRuleRegex.test(current)) {
        current = current.replace(horizontalRuleRegex, '\n');
        logs.push({ rule: 'horizontal_rules', desc: 'Removed decorative horizontal divider lines' });
      }

      const tableDividerRegex = /^[ \t]*\|?[-:| ]+\|[ \t]*$/gm;
      if (tableDividerRegex.test(current)) {
        current = current.replace(tableDividerRegex, '');
        logs.push({ rule: 'table_dividers', desc: 'Removed Markdown table alignment rows' });
      }

      const tableStartPipeRegex = /^[ \t]*\|[ \t]*/gm;
      const tableEndPipeRegex = /[ \t]*\|[ \t]*$/gm;
      const tableMidPipeRegex = /[ \t]*\|[ \t]*/g;
      if (tableStartPipeRegex.test(current) || tableMidPipeRegex.test(current)) {
        current = current
          .replace(/^[ \t]*\|[ \t]*/gm, '')
          .replace(/[ \t]*\|[ \t]*$/gm, '')
          .replace(/[ \t]*\|[ \t]*/g, ', ');
        logs.push({ rule: 'table_pipes', desc: 'Converted Markdown table columns into spoken pauses' });
      }

      if (mode !== TtsMode.STRUCTURED_MEDICAL) {
        const arrowRegex = /[ \t]*(?:→|->|-->|=>|⇒|➜|➔|↳)[ \t]*/g;
        if (arrowRegex.test(current)) {
          current = current.replace(arrowRegex, ', ');
          logs.push({ rule: 'visual_arrows', desc: 'Converted visual arrows (→, ⇒, ->) into natural spoken pauses' });
        }
        const bulletPrefixRegex = /^[ \t]*(?:•|○|■|\*|-|\+)[ \t]+/gm;
        if (bulletPrefixRegex.test(current)) {
          current = current.replace(bulletPrefixRegex, '');
          logs.push({ rule: 'bullet_symbols', desc: 'Stripped bullet symbols while preserving list structure' });
        }
      }

      if (mode === TtsMode.STRUCTURED_MEDICAL) {
        const med = MedicalNormalizer.normalizeMedicalUnitsAndFormulas(current);
        current = med.text;
        logs.push(...med.logs);
      }

      current = current
        .replace(/(\d+)\s*(mg|mcg|ml|kg|cm|mm|mmHg|bpm|mmol|mol|km|m|s|min|hr|h)\b/gi, '$1 $2')
        .replace(/[“”]/g, '"')
        .replace(/[‘’]/g, "'")
        .replace(/[ \t]+/g, ' ')
        .replace(/\n{3,}/g, '\n\n')
        .trim();

      return { normalizedText: current, logs };
    }
  };

  // -------------------- Bilingual Segmenter --------------------
  const arabicLettersRegex = /[\u0621-\u064A\u0671-\u06D3\u0660-\u0669\u06F0-\u06F9\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]/;
  const latinLettersRegex = /[a-zA-Z0-9]/;
  const arrowSplitRegex = /[ \t]*(?:→|->|-->|⇒|➜|➔|↳)[ \t]*/;
  const bulletStartRegex = /^(?:→|->|-->|⇒|➜|➔|•|○|■|\*|-|\+)[ \t]+/;
  const headingStartRegex = /^(?:[0-9]+\.|[A-Z0-9\s,\-()]+)(?:[ \t]*(?:→|->)[ \t]*)?/;
  const sfxBracketRegex = /\[([^\[\]\r\n]{1,48})\]/g;
  const speakableLetterOrDigitRegex = /[\p{L}\p{N}]/u;

  function isSpeakableText(text) {
    const trimmed = String(text || '').trim();
    if (!trimmed) return false;
    return speakableLetterOrDigitRegex.test(trimmed);
  }

  function splitPreservingSfxTokens(input) {
    if (!input) return [];
    const pieces = [];
    let lastIdx = 0;
    sfxBracketRegex.lastIndex = 0;
    let match;
    while ((match = sfxBracketRegex.exec(input)) !== null) {
      if (match.index > lastIdx) {
        const before = input.slice(lastIdx, match.index);
        if (before.trim()) pieces.push({ text: before, sfxInnerTag: null });
      }
      const inner = match[1].trim();
      if (inner) {
        pieces.push({ text: `[${inner}]`, sfxInnerTag: inner });
      }
      lastIdx = match.index + match[0].length;
    }
    if (lastIdx < input.length) {
      const tail = input.slice(lastIdx);
      if (tail.trim()) pieces.push({ text: tail, sfxInnerTag: null });
    }
    return pieces;
  }

  function buildSfxSegment(index, rawBracketText, innerTag, lineNumber) {
    const resolved = SfxCatalog.resolveTag(innerTag);
    const cleanText = rawBracketText.trim();
    return {
      index,
      text: cleanText,
      language: 'en',
      voice: `SFX · ${resolved.labelAr}`,
      sfxLabelEn: `SFX · ${resolved.labelEn}`,
      sfxId: resolved.id,
      wordCount: 0,
      charCount: cleanText.length,
      lineNumber,
      segmentType: 'sfx',
      isSpeakable: false,
      isSfx: true,
      isPlayableAudio: true,
      skipReason: null,
      sfxTag: innerTag
    };
  }

  function splitMixedSentence(sentence) {
    const trimmed = String(sentence || '').trim();
    if (!trimmed) return [];
    const hasAr = arabicLettersRegex.test(trimmed);
    const hasEn = latinLettersRegex.test(trimmed);
    if (hasAr && !hasEn) return [{ text: trimmed, lang: 'ar' }];
    if (hasEn && !hasAr) return [{ text: trimmed, lang: 'en' }];
    if (!hasAr && !hasEn) return [{ text: trimmed, lang: 'neutral' }];

    // Tokenize into spaces, non-word punctuation, or word runs (supporting Arabic/Unicode letters)
    const tokens = trimmed.match(/(\s+|[\p{L}\p{N}_]+|[^\s\p{L}\p{N}_]+)/gu) || [trimmed];
    const spans = [];
    let currentText = '';
    let currentLang = '';

    for (const token of tokens) {
      const tokenHasAr = arabicLettersRegex.test(token);
      const tokenHasEn = latinLettersRegex.test(token);
      const tokenLang = tokenHasAr ? 'ar' : tokenHasEn ? 'en' : 'neutral';
      if (tokenLang === 'neutral') {
        currentText += token;
      } else if (!currentLang) {
        currentLang = tokenLang;
        currentText += token;
      } else if (currentLang === tokenLang) {
        currentText += token;
      } else {
        const finalized = currentText.trim();
        if (finalized) spans.push({ text: finalized, lang: currentLang });
        currentText = token;
        currentLang = tokenLang;
      }
    }
    const tail = currentText.trim();
    if (tail) spans.push({ text: tail, lang: currentLang || 'en' });

    const consolidated = [];
    for (const { text: spanText, lang: spanLang } of spans) {
      if (!isSpeakableText(spanText)) {
        if (consolidated.length > 0) {
          const last = consolidated[consolidated.length - 1];
          last.text = `${last.text} ${spanText}`;
        } else {
          consolidated.push({ text: spanText, lang: spanLang });
        }
      } else if (consolidated.length > 0 && !isSpeakableText(consolidated[consolidated.length - 1].text)) {
        const prev = consolidated.pop();
        consolidated.push({ text: `${prev.text} ${spanText}`, lang: spanLang });
      } else {
        consolidated.push({ text: spanText, lang: spanLang });
      }
    }
    return consolidated;
  }

  function parseStructuredMedicalLine(rawLine, lineNumber) {
    const trimmed = rawLine.trim();
    if (!trimmed) {
      return {
        pieces: [],
        manifest: { lineNumber, rawText: rawLine, cleanedLine: '', hasEnglish: false, hasArabic: false, isHeading: false, isBullet: false, segmentCount: 0 }
      };
    }

    const isBullet = bulletStartRegex.test(trimmed) || trimmed.startsWith('→');
    const isHeading = headingStartRegex.test(trimmed) && !isBullet;
    const itemType = isHeading ? 'heading' : isBullet ? 'bullet' : 'subitem';

    const rawParts = trimmed.split(arrowSplitRegex).map((p) => p.trim()).filter(Boolean);
    const extracted = [];
    let pendingPunct = '';

    for (const part of rawParts) {
      const cleanPartText = part.replace(/^[•○■*\-+ ]+/, '').trim();
      if (!cleanPartText) continue;

      const inlinePieces = splitPreservingSfxTokens(cleanPartText);
      for (const piece of inlinePieces) {
        if (piece.sfxInnerTag != null) {
          if (pendingPunct.trim()) {
            if (extracted.length > 0 && extracted[extracted.length - 1].sfxTag == null) {
              const prev = extracted[extracted.length - 1];
              prev.text = `${prev.text} ${pendingPunct.trim()}`.trim();
            }
            pendingPunct = '';
          }
          extracted.push({ text: piece.text, langCode: 'sfx', itemType: 'sfx', sfxTag: piece.sfxInnerTag });
          continue;
        }

        const pieceText = piece.text.trim();
        if (!pieceText) continue;

        const partHasAr = arabicLettersRegex.test(pieceText);
        const partHasEn = latinLettersRegex.test(pieceText);

        if (!isSpeakableText(pieceText)) {
          if (extracted.length > 0 && extracted[extracted.length - 1].sfxTag == null) {
            const prev = extracted[extracted.length - 1];
            prev.text = prev.text.replace(/\.+$/, '') + pieceText;
          } else {
            pendingPunct += `${pieceText} `;
          }
          continue;
        }

        const withPunct = (pendingPunct + pieceText).trim();
        pendingPunct = '';

        const addTerminator = (s) => (/[.:؟!؛,]$/.test(s) ? s : `${s}.`);

        if (partHasAr && partHasEn) {
          const subSpans = splitMixedSentence(withPunct);
          for (const sub of subSpans) {
            let cleanSub = sub.text.trim();
            if (!isSpeakableText(cleanSub)) {
              if (extracted.length > 0 && extracted[extracted.length - 1].sfxTag == null) {
                const prev = extracted[extracted.length - 1];
                prev.text = prev.text.replace(/\.+$/, '') + cleanSub;
              }
              continue;
            }
            cleanSub = addTerminator(cleanSub);
            extracted.push({ text: cleanSub, langCode: sub.lang === 'ar' ? 'ar' : 'en', itemType, sfxTag: null });
          }
        } else {
          const lang = partHasAr ? 'ar' : 'en';
          extracted.push({ text: addTerminator(withPunct), langCode: lang, itemType, sfxTag: null });
        }
      }
    }

    return {
      pieces: extracted,
      manifest: {
        lineNumber,
        rawText: rawLine,
        cleanedLine: trimmed,
        hasEnglish: latinLettersRegex.test(trimmed),
        hasArabic: arabicLettersRegex.test(trimmed),
        isHeading,
        isBullet,
        segmentCount: extracted.length
      }
    };
  }

  function consolidateDanglingSegments(segments) {
    if (!segments || segments.length === 0) return [];
    const result = [];
    for (const seg of segments) {
      if (seg.isSfx) {
        result.push({ ...seg });
      } else if (!seg.isSpeakable) {
        if (result.length > 0 && !result[result.length - 1].isSfx && result[result.length - 1].isSpeakable) {
          const prev = result[result.length - 1];
          const mergedText = `${prev.text.replace(/\.+$/, '')} ${seg.text}`.trim();
          prev.text = mergedText;
          prev.charCount = mergedText.length;
          prev.wordCount = mergedText.split(/\s+/).filter(Boolean).length;
        } else {
          result.push({ ...seg });
        }
      } else if (result.length > 0 && !result[result.length - 1].isSfx && !result[result.length - 1].isSpeakable) {
        const punctSeg = result.pop();
        const mergedText = `${punctSeg.text} ${seg.text}`.trim();
        result.push({
          ...seg,
          text: mergedText,
          charCount: mergedText.length,
          wordCount: mergedText.split(/\s+/).filter(Boolean).length
        });
      } else {
        result.push({ ...seg });
      }
    }
    return result.map((seg, idx) => ({ ...seg, index: idx }));
  }

  function splitKeepingDelimiters(input, regex) {
    const result = [];
    let lastIndex = 0;
    regex.lastIndex = 0;
    let m;
    while ((m = regex.exec(input)) !== null) {
      if (m.index > lastIndex) result.push(input.slice(lastIndex, m.index));
      result.push(m[0]);
      lastIndex = m.index + m[0].length;
    }
    if (lastIndex < input.length) result.push(input.slice(lastIndex));
    return result;
  }

  const BilingualSegmenter = {
    isSpeakableText,
    splitMixedSentence,
    buildPreview(rawText, mode, pacing, arVoice, enVoice, maxChunkChars = 500) {
      const { normalizedText, logs } = TextNormalizer.normalize(rawText, mode);
      if (!normalizedText) {
        return {
          normalizedText: '',
          logs,
          segments: [],
          completenessStats: {
            totalSourceLines: 0,
            meaningfulLines: 0,
            processedLines: 0,
            completenessPercentage: 100.0,
            totalChunksGenerated: 0,
            speakableChunksCount: 0,
            skippedChunksCount: 0,
            sfxChunksCount: 0,
            pacingStyle: pacing
          },
          manifests: []
        };
      }

      if (mode === TtsMode.STRUCTURED_MEDICAL) {
        const rawLines = normalizedText.split('\n');
        const segments = [];
        const manifests = [];
        let meaningfulLines = 0;
        let processedLines = 0;

        rawLines.forEach((line, zeroIdx) => {
          if (!line.trim()) return;
          meaningfulLines++;
          const { pieces, manifest } = parseStructuredMedicalLine(line, zeroIdx + 1);
          if (pieces.length > 0) processedLines++;
          manifests.push(manifest);

          for (const piece of pieces) {
            if (piece.sfxTag != null) {
              segments.push(buildSfxSegment(segments.length, piece.text, piece.sfxTag, zeroIdx + 1));
              continue;
            }
            const spanText = piece.text;
            if (!spanText.trim()) continue;
            const speakable = isSpeakableText(spanText);
            const lang = piece.langCode === 'ar' ? 'ar' : 'en';
            const voice = lang === 'ar' ? arVoice : enVoice;
            segments.push({
              index: segments.length,
              text: spanText,
              language: lang,
              voice,
              wordCount: spanText.split(/\s+/).filter(Boolean).length,
              charCount: spanText.length,
              lineNumber: zeroIdx + 1,
              segmentType: piece.itemType,
              isSpeakable: speakable,
              isSfx: false,
              isPlayableAudio: speakable,
              skipReason: speakable ? null : 'non_speakable_punctuation',
              sfxTag: null
            });
          }
        });

        const consolidated = consolidateDanglingSegments(segments);
        const pct = meaningfulLines === 0 ? 100.0 : Math.floor((processedLines / meaningfulLines) * 1000) / 10;
        return {
          normalizedText,
          logs,
          segments: consolidated,
          completenessStats: {
            totalSourceLines: rawLines.length,
            meaningfulLines,
            processedLines,
            completenessPercentage: pct,
            totalChunksGenerated: consolidated.length,
            speakableChunksCount: consolidated.filter((s) => s.isSpeakable).length,
            skippedChunksCount: consolidated.filter((s) => !s.isSpeakable && !s.isSfx).length,
            sfxChunksCount: consolidated.filter((s) => s.isSfx).length,
            pacingStyle: pacing
          },
          manifests
        };
      }

      // General modes: auto, arabic_only, english_only
      const lines = normalizedText.split('\n').map((l) => l.trim()).filter(Boolean);
      const rawSpans = [];
      lines.forEach((line, lineIdx) => {
        const lineNum = lineIdx + 1;
        const inlinePieces = splitPreservingSfxTokens(line);
        for (const piece of inlinePieces) {
          if (piece.sfxInnerTag != null) {
            rawSpans.push({ text: piece.text, lang: 'sfx', lineNumber: lineNum, sfxTag: piece.sfxInnerTag });
          } else {
            const plain = piece.text.trim();
            if (!plain) continue;
            let langPieces;
            if (mode === TtsMode.ARABIC_ONLY) langPieces = [{ text: plain, lang: 'ar' }];
            else if (mode === TtsMode.ENGLISH_ONLY) langPieces = [{ text: plain, lang: 'en' }];
            else langPieces = splitMixedSentence(plain);
            for (const sp of langPieces) {
              rawSpans.push({ text: sp.text, lang: sp.lang, lineNumber: lineNum, sfxTag: null });
            }
          }
        }
      });

      const sentenceDelimRegex = /([.!?؟؛\n]+(?:\s+|$))/g;
      const sizedSpans = [];
      for (const span of rawSpans) {
        if (span.sfxTag != null) {
          sizedSpans.push(span);
          continue;
        }
        const clean = span.text.trim();
        if (clean.length > maxChunkChars) {
          const parts = splitKeepingDelimiters(clean, sentenceDelimRegex);
          let buf = '';
          for (const part of parts) {
            if (!part) continue;
            if (buf.length + part.length <= maxChunkChars) {
              buf += part;
            } else {
              if (buf.trim()) sizedSpans.push({ ...span, text: buf.trim() });
              buf = part;
            }
          }
          if (buf.trim()) sizedSpans.push({ ...span, text: buf.trim() });
        } else {
          sizedSpans.push({ ...span, text: clean });
        }
      }

      const segments = [];
      for (const span of sizedSpans) {
        if (span.sfxTag != null) {
          segments.push(buildSfxSegment(segments.length, span.text, span.sfxTag, span.lineNumber));
          continue;
        }
        const clean = span.text.trim();
        if (!clean) continue;
        const speakable = isSpeakableText(clean);
        const resolvedLang =
          mode === TtsMode.ARABIC_ONLY
            ? 'ar'
            : mode === TtsMode.ENGLISH_ONLY
              ? 'en'
              : span.lang === 'ar'
                ? 'ar'
                : 'en';
        const voice = resolvedLang === 'ar' ? arVoice : enVoice;
        segments.push({
          index: segments.length,
          text: clean,
          language: resolvedLang,
          voice,
          wordCount: clean.split(/\s+/).filter(Boolean).length,
          charCount: clean.length,
          lineNumber: span.lineNumber,
          segmentType: 'text',
          isSpeakable: speakable,
          isSfx: false,
          isPlayableAudio: speakable,
          skipReason: speakable ? null : 'non_speakable_punctuation',
          sfxTag: null
        });
      }

      const consolidated = consolidateDanglingSegments(segments);
      return {
        normalizedText,
        logs,
        segments: consolidated,
        completenessStats: {
          totalSourceLines: lines.length,
          meaningfulLines: lines.length,
          processedLines: lines.length,
          completenessPercentage: 100.0,
          totalChunksGenerated: consolidated.length,
          speakableChunksCount: consolidated.filter((s) => s.isSpeakable).length,
          skippedChunksCount: consolidated.filter((s) => !s.isSpeakable && !s.isSfx).length,
          sfxChunksCount: consolidated.filter((s) => s.isSfx).length,
          pacingStyle: pacing
        },
        manifests: []
      };
    }
  };

  // -------------------- Text Stats (matches Android TextStats) --------------------
  const WORDS_PER_PAGE = 265;
  const MAX_RECOMMENDED_PAGES = 15;

  function computeTextStats(text, directionMode = TextDirectionMode.AUTO, uiLang = 'en') {
    const str = String(text || '');
    const chars = str.length;
    const words = !str.trim() ? 0 : str.trim().split(/\s+/).length;
    const lines = str.length === 0 ? 0 : str.split('\n').length;
    const arMatches = str.match(/[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]/g);
    const enMatches = str.match(/[a-zA-Z]/g);
    const arCount = arMatches ? arMatches.length : 0;
    const enCount = enMatches ? enMatches.length : 0;
    const totalLetters = arCount + enCount;
    const estimatedPages = words <= 0 ? 0 : Math.ceil(words / WORDS_PER_PAGE);
    const exceedsRecommendedPages = estimatedPages > MAX_RECOMMENDED_PAGES;
    const recommendedStages = estimatedPages <= 0 ? 0 : Math.ceil(estimatedPages / MAX_RECOMMENDED_PAGES);

    let languageLabel;
    if (totalLetters === 0) {
      languageLabel = uiLang === 'ar' ? 'محايد' : 'Neutral';
    } else if (arCount > 0 && enCount > 0) {
      const arPct = Math.floor((arCount * 100) / totalLetters);
      const enPct = 100 - arPct;
      languageLabel = uiLang === 'ar'
        ? `ثنائي اللغة (${arPct}% عربي · ${enPct}% إنجليزي)`
        : `Bilingual (${arPct}% AR · ${enPct}% EN)`;
    } else if (arCount > 0) {
      languageLabel = uiLang === 'ar' ? 'عربي' : 'Arabic';
    } else {
      languageLabel = uiLang === 'ar' ? 'إنجليزي' : 'English';
    }

    const sample = str.trim().slice(0, 100);
    const isRtl =
      directionMode === TextDirectionMode.RTL
        ? true
        : directionMode === TextDirectionMode.LTR
          ? false
          : /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]/.test(sample);

    return {
      words,
      chars,
      lines,
      estimatedPages,
      exceedsRecommendedPages,
      recommendedStages,
      languageLabel,
      isRtl
    };
  }

  // -------------------- Arabic Tashkeel Engines (Local + Mishkal) --------------------
  const TASHKEEL_FATHA = '\u064E';
  const TASHKEEL_DAMMA = '\u064F';
  const TASHKEEL_KASRA = '\u0650';
  const TASHKEEL_SUKUN = '\u0652';
  const TASHKEEL_SHADDA = '\u0651';
  const sunLettersSet = new Set(['ت', 'ث', 'د', 'ذ', 'ر', 'ز', 'س', 'ش', 'ص', 'ض', 'ط', 'ظ', 'ل', 'ن']);
  const arabicConsonantsSet = new Set('ءآأؤإئبتثجحخدذرزسشصضطظعغفقكلمنهوىي'.split(''));

  const tashkeelDictionary = {
    في: 'فِي', من: 'مِنْ', إلى: 'إِلَى', الى: 'إِلَى', على: 'عَلَى', عن: 'عَنْ', مع: 'مَعَ',
    بين: 'بَيْنَ', حتى: 'حَتَّى', منذ: 'مُنْذُ', خلال: 'خِلَالَ', حول: 'حَوْلَ', ضد: 'ضِدَّ',
    نحو: 'نَحْوَ', دون: 'دُونَ', فوق: 'فَوْقَ', تحت: 'تَحْتَ', أمام: 'أَمَامَ', خلف: 'خَلْفَ',
    بعد: 'بَعْدَ', قبل: 'قَبْلَ', عند: 'عِنْدَ', لدى: 'لَدَى', أجل: 'أَجْلِ', أنا: 'أَنَا',
    أنت: 'أَنْتَ', أنتم: 'أَنْتُمْ', نحن: 'نَحْنُ', هو: 'هُوَ', هي: 'هِيَ', هم: 'هُمْ',
    هن: 'هُنَّ', هما: 'هُمَا', هذا: 'هَذَا', هذه: 'هَذِهِ', ذلك: 'ذَلِكَ', تلك: 'تِلْكَ',
    هؤلاء: 'هَؤُلَاءِ', أولئك: 'أُولَئِكَ', الذي: 'الَّذِي', التي: 'الَّتِي', الذين: 'الَّذِينَ',
    اللاتي: 'اللَّاتِي', ما: 'مَا', لا: 'لَا', لم: 'لَمْ', لن: 'لَنْ', قد: 'قَدْ',
    سوف: 'سَوْفَ', إن: 'إِنَّ', أن: 'أَنَّ', كأن: 'كَأَنَّ', لكن: 'لَكِنَّ', لأن: 'لِأَنَّ',
    حيث: 'حَيْثُ', إذا: 'إِذَا', اذ: 'إِذْ', إذ: 'إِذْ', كل: 'كُلُّ', بعض: 'بَعْضُ',
    جميع: 'جَمِيعُ', غير: 'غَيْرُ', سوى: 'سِوَى', أو: 'أَوْ', أم: 'أَمْ', ثم: 'ثُمَّ',
    بل: 'بَلْ', كما: 'كَمَا', كذلك: 'كَذَلِكَ', أيضا: 'أَيْضًا', أيضاً: 'أَيْضًا', فقط: 'فَقَطْ',
    جدا: 'جِدًّا', جداً: 'جِدًّا', معا: 'مَعًا', معاً: 'مَعًا', أكثر: 'أَكْثَرُ', أقل: 'أَقَلُّ',
    أول: 'أَوَّلُ', ثاني: 'ثَانِي', الآن: 'الْآنَ', اليوم: 'الْيَوْمَ', غدا: 'غَدًا', أمس: 'أَمْسِ',
    هنا: 'هُنَا', هناك: 'هُنَاكَ', كيف: 'كَيْفَ', متى: 'مَتَى', أين: 'أَيْنَ', لماذا: 'لِمَاذَا',
    ماذا: 'مَاذَا', كم: 'كَمْ', نعم: 'نَعَمْ', كلا: 'كَلَّا',
    الله: 'اللَّهُ', اللهم: 'اللَّهُمَّ', بسم: 'بِسْمِ', الرحمن: 'الرَّحْمَنِ', الرحيم: 'الرَّحِيمِ',
    الحمد: 'الْحَمْدُ', السلام: 'السَّلَامُ', عليكم: 'عَلَيْكُمْ', رحمة: 'رَحْمَةُ', وبركاته: 'وَبَرَكَاتُهُ',
    مرحبا: 'مَرْحَبًا', أهلا: 'أَهْلًا', بكم: 'بِكُمْ', شكرا: 'شُكْرًا', عفوا: 'عَفْوًا',
    كان: 'كَانَ', كانت: 'كَانَتْ', يكون: 'يَكُونُ', تكون: 'تَكُونُ', ليس: 'لَيْسَ', ليست: 'لَيْسَتْ',
    يوجد: 'يُوجَدُ', توجد: 'تُوجَدُ', يمكن: 'يُمْكِنُ', يجب: 'يَجِبُ', ينبغي: 'يَنْبَغِي',
    يتم: 'يَتِمُّ', تتم: 'تَتِمُّ', يعمل: 'يَعْمَلُ', تعمل: 'تَعْمَلُ', يحدث: 'يَحْدُثُ', تحدث: 'تَحْدُثُ',
    يسبب: 'يُسَبِّبُ', تسبب: 'تُسَبِّبُ', يساعد: 'يُسَاعِدُ', تساعد: 'تُسَاعِدُ',
    يحتوي: 'يَحْتَوِي', تحتوي: 'تَحْتَوِي', يشير: 'يُشِيرُ', تشير: 'تُشِيرُ',
    يظهر: 'يَظْهَرُ', تظهر: 'تَظْهَرُ', يستخدم: 'يُسْتَخْدَمُ', تستخدم: 'تُسْتَخْدَمُ',
    قال: 'قَالَ', يقول: 'يَقُولُ', أصبح: 'أَصْبَحَ', صار: 'صَارَ', نبدأ: 'نَبْدَأُ',
    نتحدث: 'نَتَحَدَّثُ', يتعلم: 'يَتَعَلَّمُ', تتعلم: 'تَتَعَلَّمُ',
    الطب: 'الطِّبُّ', طب: 'طِبُّ', مريض: 'مَرِيضٌ', علاج: 'عِلَاجٌ', تشخيص: 'تَشْخِيصٌ',
    أعراض: 'أَعْرَاضٌ', مرض: 'مَرَضٌ', جسم: 'جِسْمٌ', قلب: 'قَلْبٌ', دم: 'دَمٌ',
    دواء: 'دَوَاءٌ', أدوية: 'أَدْوِيَةٌ', جرعة: 'جُرْعَةٌ', حالة: 'حَالَةٌ', فحص: 'فَحْصٌ',
    تحليل: 'تَحْلِيلٌ', نسبة: 'نِسْبَةٌ', معدل: 'مُعَدَّلٌ', طبيعي: 'طَبِيعِيٌّ', طبيعية: 'طَبِيعِيَّةٌ',
    ضغط: 'ضَغْطٌ', سكري: 'سُكَّرِيٌّ', التهاب: 'الْتِهَابٌ', عدوى: 'عَدْوَى',
    فصل: 'فَصْلٌ', درس: 'دَرْسٌ', محاضرة: 'مُحَاضَرَةٌ', موضوع: 'مَوْضُوعٌ',
    علم: 'عِلْمٌ', نور: 'نُورٌ', جهل: 'جَهْلٌ', ظلام: 'ظَلَامٌ', زمان: 'زَمَانٍ', مكان: 'مَكَانٍ',
    معرفة: 'مَعْرِفَةٌ', كتاب: 'كِتَابٌ', صفحة: 'صَفْحَةٌ', نص: 'نَصٌّ', صوت: 'صَوْتٌ',
    لغة: 'لُغَةٌ', عربية: 'عَرَبِيَّةٌ', عربي: 'عَرَبِيٌّ', عمل: 'عَمَلٌ', نظام: 'نِظَامٌ',
    برنامج: 'بَرْنَامَجٌ', تطبيق: 'تَطْبِيقٌ', شرح: 'شَرْحٌ', مثال: 'مِثَالٌ', نتيجة: 'نَتِيجَةٌ',
    سبب: 'سَبَبٌ', فرق: 'فَرْقٌ', أهمية: 'أَهَمِّيَّةُ', طريقة: 'طَرِيقَةُ', خطوات: 'خُطُوَاتُ',
    معلومات: 'مَعْلُومَاتٌ', بيانات: 'بَيَانَاتٌ', مستوى: 'مُسْتَوَى', جهاز: 'جِهَازٌ', تنفس: 'تَنَفُّسٌ',
    وريد: 'وَرِيدٌ', شريان: 'شِرْيَانٌ', طالب: 'طَالِبٌ', طلاب: 'طُلَّابٌ',
    جامعة: 'جَامِعَةٌ', كلية: 'كُلِّيَّةُ', سؤال: 'سُؤَالٌ', إجابة: 'إِجَابَةٌ',
    قراءة: 'قِرَاءَةٌ', استماع: 'اِسْتِمَاعٌ'
  };

  function trimFinalTanwinForDefinite(stem) {
    if (stem.endsWith('\u064C')) return stem.slice(0, -1) + TASHKEEL_DAMMA;
    if (stem.endsWith('\u064D')) return stem.slice(0, -1) + TASHKEEL_KASRA;
    if (stem.endsWith('\u064B')) return stem.slice(0, -1) + TASHKEEL_FATHA;
    return stem;
  }

  function addLeadingShadda(vocalizedStem) {
    if (!vocalizedStem) return vocalizedStem;
    const firstChar = vocalizedStem[0];
    const rest = vocalizedStem.slice(1);
    return rest.startsWith(TASHKEEL_SHADDA) ? vocalizedStem : `${firstChar}${TASHKEEL_SHADDA}${rest}`;
  }

  function appendHarakaIfNeeded(outArr, haraka) {
    if (outArr.length === 0) return;
    const last = outArr[outArr.length - 1];
    if (!/[\u064B-\u065F\u0670]/.test(last)) {
      outArr.push(haraka);
    }
  }

  function applyMorphologyAndPhonetics(word) {
    if (word.length < 2) return word;
    if (word.length === 5 && word[0] === 'ت' && word[3] === 'ي' &&
      arabicConsonantsSet.has(word[1]) && arabicConsonantsSet.has(word[2]) && arabicConsonantsSet.has(word[4])) {
      return `ت${TASHKEEL_FATHA}${word[1]}${TASHKEEL_SUKUN}${word[2]}${TASHKEEL_KASRA}ي${word[4]}`;
    }
    if (word.length === 7 && word.startsWith('است') && word[5] === 'ا' &&
      arabicConsonantsSet.has(word[3]) && arabicConsonantsSet.has(word[4]) && arabicConsonantsSet.has(word[6])) {
      return `ا${TASHKEEL_KASRA}س${TASHKEEL_SUKUN}ت${TASHKEEL_KASRA}${word[3]}${TASHKEEL_SUKUN}${word[4]}${TASHKEEL_FATHA}ا${word[6]}`;
    }
    if (word.length === 5 && word[0] === 'م' && word[3] === 'و' &&
      arabicConsonantsSet.has(word[1]) && arabicConsonantsSet.has(word[2]) && arabicConsonantsSet.has(word[4])) {
      return `م${TASHKEEL_FATHA}${word[1]}${TASHKEEL_SUKUN}${word[2]}${TASHKEEL_DAMMA}و${word[4]}`;
    }
    if (word.length === 4 && word[1] === 'ا' &&
      arabicConsonantsSet.has(word[0]) && arabicConsonantsSet.has(word[2]) && arabicConsonantsSet.has(word[3]) &&
      word[0] !== 'ا' && word[0] !== 'أ' && word[0] !== 'إ') {
      return `${word[0]}${TASHKEEL_FATHA}ا${word[2]}${TASHKEEL_KASRA}${word[3]}`;
    }

    const out = [];
    for (let i = 0; i < word.length; i++) {
      const ch = word[i];
      const prev = i > 0 ? word[i - 1] : null;
      const next = i + 1 < word.length ? word[i + 1] : null;
      if ((ch === 'ة' || ch === 'ى') && i === word.length - 1) {
        appendHarakaIfNeeded(out, TASHKEEL_FATHA);
        out.push(ch);
      } else if (ch === 'ا' && i > 0 && prev && arabicConsonantsSet.has(prev) && prev !== 'ا') {
        appendHarakaIfNeeded(out, TASHKEEL_FATHA);
        out.push(ch);
      } else if (ch === 'ي' && next === 'ة' && i === word.length - 2) {
        appendHarakaIfNeeded(out, TASHKEEL_KASRA);
        out.push('ي', TASHKEEL_SHADDA);
      } else if (i === 0 && (ch === 'أ' || ch === 'آ')) {
        out.push(ch, TASHKEEL_FATHA);
      } else if (i === 0 && ch === 'إ') {
        out.push(ch, TASHKEEL_KASRA);
      } else {
        out.push(ch);
        if (i === 0 && word.length >= 3 && arabicConsonantsSet.has(ch) && next !== 'ا' && next !== 'و' && next !== 'ي') {
          out.push(TASHKEEL_FATHA);
        }
      }
    }
    return out.join('');
  }

  function diacritizeWordLocal(word) {
    if (/[\u064B-\u065F\u0670]/.test(word)) return word;
    if (tashkeelDictionary[word]) return tashkeelDictionary[word];

    if (word.length >= 3) {
      const first = word[0];
      const rest = word.slice(1);
      if (first === 'و' || first === 'ف') {
        const prefix = first + TASHKEEL_FATHA;
        return prefix + (tashkeelDictionary[rest] || diacritizeWordLocal(rest));
      }
      if (first === 'ب' || first === 'ك') {
        const prefix = first === 'ب' ? `ب${TASHKEEL_KASRA}` : `ك${TASHKEEL_FATHA}`;
        return prefix + (tashkeelDictionary[rest] || diacritizeWordLocal(rest));
      }
      if (first === 'ل') {
        if (word.startsWith('لل') && word.length >= 4) {
          const stemAfterAl = word.slice(2);
          const isSolar = sunLettersSet.has(stemAfterAl[0]);
          const vocalizedStem = tashkeelDictionary[stemAfterAl] || applyMorphologyAndPhonetics(stemAfterAl);
          return isSolar
            ? `ل${TASHKEEL_KASRA}ل${addLeadingShadda(vocalizedStem)}`
            : `ل${TASHKEEL_KASRA}ل${TASHKEEL_SUKUN}${vocalizedStem}`;
        }
        if (tashkeelDictionary[rest]) return `ل${TASHKEEL_KASRA}${tashkeelDictionary[rest]}`;
        if (rest.startsWith('ال') && rest.length >= 4) return `ل${TASHKEEL_KASRA}${diacritizeWordLocal(rest)}`;
      }
    }

    if (word.startsWith('ال') && word.length >= 4) {
      const stem = word.slice(2);
      const isSolar = sunLettersSet.has(stem[0]);
      const dictEntry = tashkeelDictionary[stem];
      const vocalizedStem = dictEntry ? trimFinalTanwinForDefinite(dictEntry) : applyMorphologyAndPhonetics(stem);
      return isSolar ? `ال${addLeadingShadda(vocalizedStem)}` : `ال${TASHKEEL_SUKUN}${vocalizedStem}`;
    }

    return applyMorphologyAndPhonetics(word);
  }

  const LocalArabicTashkeelEngine = {
    diacritizeWord: diacritizeWordLocal,
    diacritizeChunk(chunk) {
      if (!chunk || !ArabicTashkeelProcessor.containsArabic(chunk)) return chunk;
      return chunk.replace(/[\u0621-\u064A\u064B-\u065F\u0670]+/g, (w) => diacritizeWordLocal(w));
    }
  };

  function splitKeepingNewlines(input) {
    const segs = [];
    let idx = 0;
    while (idx < input.length) {
      const nlPos = input.indexOf('\n', idx);
      if (nlPos === -1) {
        segs.push(input.slice(idx));
        break;
      } else {
        let end = nlPos + 1;
        while (end < input.length && input[end] === '\n') end++;
        segs.push(input.slice(idx, end));
        idx = end;
      }
    }
    return segs;
  }

  function splitOversizedParagraph(paragraph, maxChunkChars) {
    const chunks = [];
    let start = 0;
    while (start < paragraph.length) {
      const remaining = paragraph.length - start;
      if (remaining <= maxChunkChars) {
        chunks.push(paragraph.slice(start));
        break;
      }
      const limit = start + maxChunkChars;
      let splitAt = -1;
      for (let i = limit - 1; i >= start + Math.floor(maxChunkChars / 2); i--) {
        const ch = paragraph[i];
        if (ch === '.' || ch === '؟' || ch === '!' || ch === '؛' || ch === '،' || ch === ' ') {
          splitAt = i + 1;
          break;
        }
      }
      if (splitAt <= start) splitAt = limit;
      chunks.push(paragraph.slice(start, splitAt));
      start = splitAt;
    }
    return chunks;
  }

  const ArabicTashkeelProcessor = {
    DEFAULT_MAX_CHUNK_CHARS: 1500,
    containsArabic(text) {
      return arabicLettersRegex.test(String(text || ''));
    },
    splitIntoParagraphChunks(rawText, maxChunkChars = 1500) {
      if (!rawText) return [];
      const normalized = rawText.replace(/\r\n/g, '\n').replace(/\r/g, '\n');
      if (normalized.length <= maxChunkChars) return [normalized];
      const paragraphs = splitKeepingNewlines(normalized);
      const result = [];
      let currentBuffer = '';
      let bufferHasArabic = null;

      for (const p of paragraphs) {
        const paraHasArabic = this.containsArabic(p);
        if (p.length > maxChunkChars) {
          if (currentBuffer) {
            result.push(currentBuffer);
            currentBuffer = '';
            bufferHasArabic = null;
          }
          result.push(...splitOversizedParagraph(p, maxChunkChars));
        } else if (currentBuffer && bufferHasArabic !== paraHasArabic) {
          result.push(currentBuffer);
          currentBuffer = p;
          bufferHasArabic = paraHasArabic;
        } else if (currentBuffer.length + p.length <= maxChunkChars) {
          currentBuffer += p;
          bufferHasArabic = bufferHasArabic === true || paraHasArabic;
        } else {
          if (currentBuffer) result.push(currentBuffer);
          currentBuffer = p;
          bufferHasArabic = paraHasArabic;
        }
      }
      if (currentBuffer) result.push(currentBuffer);
      return result;
    },
    async diacritizeWithSmartRouting(rawText, { isOnline = true, onProgress = () => {} } = {}) {
      if (!rawText || !rawText.trim() || !this.containsArabic(rawText)) return { text: rawText, engine: 'none' };
      const chunks = this.splitIntoParagraphChunks(rawText, this.DEFAULT_MAX_CHUNK_CHARS);
      const total = chunks.filter((c) => this.containsArabic(c)).length;
      let completed = 0;
      let usedMishkal = false;
      const out = [];

      for (const chunk of chunks) {
        if (!this.containsArabic(chunk)) {
          out.push(chunk);
          continue;
        }
        const leadMatch = chunk.match(/^\s*/);
        const trailMatch = chunk.match(/\s*$/);
        const leading = leadMatch ? leadMatch[0] : '';
        const trailing = trailMatch ? trailMatch[0] : '';
        const core = chunk.trim();
        if (!core) {
          out.push(chunk);
        } else {
          let resultCore = null;
          if (isOnline && typeof fetch === 'function') {
            try {
              const subChunks = core.length <= 750 ? [core] : this.splitIntoParagraphChunks(core, 750);
              const subOut = [];
              for (const sub of subChunks) {
                if (!this.containsArabic(sub)) {
                  subOut.push(sub);
                  continue;
                }
                const controller = typeof AbortController !== 'undefined' ? new AbortController() : null;
                const timer = controller ? setTimeout(() => controller.abort(), 12000) : null;
                try {
                  const url = `https://tahadz.com/mishkal/ajaxGet?action=TashkeelText&text=${encodeURIComponent(sub)}`;
                  const res = await fetch(url, {
                    headers: { Accept: 'application/json, text/javascript, */*; q=0.01' },
                    signal: controller ? controller.signal : undefined
                  });
                  if (timer) clearTimeout(timer);
                  if (!res.ok) throw new Error(`HTTP ${res.status}`);
                  const json = await res.json();
                  if (!json || !json.result) throw new Error('Empty Mishkal result');
                  const decoded = String(json.result)
                    .replace(/&nbsp;/g, ' ')
                    .replace(/&quot;/g, '"')
                    .replace(/&amp;/g, '&')
                    .replace(/&lt;/g, '<')
                    .replace(/&gt;/g, '>');
                  subOut.push(decoded);
                  usedMishkal = true;
                } catch (e) {
                  if (timer) clearTimeout(timer);
                  throw e;
                }
              }
              resultCore = subOut.join('').trim();
            } catch (_) {
              resultCore = LocalArabicTashkeelEngine.diacritizeChunk(core).trim();
            }
          } else {
            resultCore = LocalArabicTashkeelEngine.diacritizeChunk(core).trim();
          }
          out.push(leading + resultCore + trailing);
        }
        completed++;
        onProgress(completed, total);
      }

      return { text: out.join(''), engine: usedMishkal ? 'mishkal' : 'local' };
    }
  };

  // -------------------- Arabic Phonetic Transliterator --------------------
  const phoneticDiacritics = new Set([
    '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650',
    '\u0651', '\u0652', '\u0653', '\u0654', '\u0655', '\u0656', '\u0670'
  ]);
  const phoneticConsonantMap = {
    ب: 'b', ت: 't', ث: 'th', ج: 'j', ح: 'h', خ: 'kh', د: 'd', ذ: 'th',
    ر: 'r', ز: 'z', س: 's', ش: 'sh', ص: 's', ض: 'd', ط: 't', ظ: 'z',
    ع: 'a', غ: 'gh', ف: 'f', ق: 'k', ك: 'k', ل: 'l', م: 'm', ن: 'n',
    ه: 'h', ء: 'a', ئ: 'y', ؤ: 'w', پ: 'p', چ: 'ch', ژ: 'zh', گ: 'g', ڤ: 'v'
  };
  const explicitVowelFollowerSet = new Set([
    '\u064E', '\u064F', '\u0650', '\u064B', '\u064C', '\u064D', '\u0652',
    'ا', 'أ', 'إ', 'آ', 'و', 'ي', 'ى', 'ة'
  ]);

  function transliterateArabicWord(rawWord) {
    const word = rawWord.replace(/\u0640/g, '');
    if (!word) return '';
    const stripped = [...word].filter((c) => !phoneticDiacritics.has(c)).join('');
    if (/^\d+$/.test(stripped)) return stripped;

    let out = '';
    let idx = 0;
    const skipDiacritics = () => {
      while (idx < word.length && phoneticDiacritics.has(word[idx])) idx++;
    };
    if (word.startsWith('ال') && stripped.length > 2) {
      out += 'al ';
      idx = 2;
      skipDiacritics();
    } else if (word.startsWith('وال') && stripped.length > 3) {
      out += 'wal ';
      idx = 3;
      skipDiacritics();
    } else if (word.startsWith('بال') && stripped.length > 3) {
      out += 'bil ';
      idx = 3;
      skipDiacritics();
    } else if (word.startsWith('لل') && stripped.length > 2) {
      out += 'lil ';
      idx = 2;
      skipDiacritics();
    }

    let consonantRun = 0;
    let lastConsonant = '';
    while (idx < word.length) {
      const ch = word[idx];
      const next = idx + 1 < word.length ? word[idx + 1] : null;
      if (ch === '\u064E') { out += 'a'; consonantRun = 0; }
      else if (ch === '\u0650') { out += 'i'; consonantRun = 0; }
      else if (ch === '\u064F') { out += 'u'; consonantRun = 0; }
      else if (ch === '\u064B') { out += 'an'; consonantRun = 0; }
      else if (ch === '\u064D') { out += 'in'; consonantRun = 0; }
      else if (ch === '\u064C') { out += 'un'; consonantRun = 0; }
      else if (ch === '\u0652') { consonantRun = 0; }
      else if (ch === '\u0651') {
        if (lastConsonant && lastConsonant.length === 1) out += lastConsonant;
      } else if (phoneticDiacritics.has(ch)) {
        // skip
      } else if (ch === 'ا' || ch === 'أ' || ch === 'آ' || ch === '\u0671' || ch === 'ى') {
        out += 'a';
        consonantRun = 0;
        lastConsonant = '';
      } else if (ch === 'إ') {
        out += 'e';
        consonantRun = 0;
        lastConsonant = '';
      } else if (ch === 'ة') {
        out += 'ah';
        consonantRun = 0;
        lastConsonant = '';
      } else if (ch === 'و') {
        const isStart = idx === 0 || !out || out.endsWith(' ');
        if (isStart) out += 'wa';
        else if (next && (next === '\u064E' || next === '\u0650' || next === '\u064F' || next === 'ا')) out += 'w';
        else out += 'oo';
        consonantRun = 0;
        lastConsonant = '';
      } else if (ch === 'ي') {
        const isStart = idx === 0 || !out || out.endsWith(' ');
        if (isStart) out += 'ya';
        else if (next && (next === '\u064E' || next === '\u0650' || next === '\u064F' || next === 'ا' || next === 'ة')) out += 'y';
        else out += 'ee';
        consonantRun = 0;
        lastConsonant = '';
      } else if (phoneticConsonantMap[ch]) {
        const mapped = phoneticConsonantMap[ch];
        const hasVowelNext = next != null && explicitVowelFollowerSet.has(next);
        if (consonantRun >= 1 && mapped !== 'a') {
          out += 'a';
          consonantRun = 0;
        }
        out += mapped;
        if (mapped === 'a') {
          consonantRun = 0;
          lastConsonant = '';
        } else {
          consonantRun = hasVowelNext ? 0 : consonantRun + 1;
          lastConsonant = mapped;
        }
      } else if (ch >= '٠' && ch <= '٩') {
        out += String.fromCharCode(48 + (ch.charCodeAt(0) - '٠'.charCodeAt(0)));
        consonantRun = 0;
      } else if (ch >= '۰' && ch <= '۹') {
        out += String.fromCharCode(48 + (ch.charCodeAt(0) - '۰'.charCodeAt(0)));
        consonantRun = 0;
      }
      idx++;
    }
    const clean = out.replace(/([aiu])\1{2,}/g, '$1$1').trim();
    return clean || 'kalima';
  }

  const ArabicPhoneticTransliterator = {
    transliterate(input) {
      if (!input || !String(input).trim()) return 'speech segment';
      const normalizedDigits = [...String(input)].map((ch) => {
        if (ch >= '٠' && ch <= '٩') return String.fromCharCode(48 + (ch.charCodeAt(0) - '٠'.charCodeAt(0)));
        if (ch >= '۰' && ch <= '۹') return String.fromCharCode(48 + (ch.charCodeAt(0) - '۰'.charCodeAt(0)));
        if (ch === '،') return ', ';
        if (ch === '؛') return '; ';
        if (ch === '؟') return '? ';
        return ch;
      }).join('');

      const replaced = normalizedDigits.replace(
        /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]+/g,
        (w) => transliterateArabicWord(w)
      );
      const cleaned = replaced.replace(/\s+/g, ' ').trim();
      return /[a-zA-Z0-9]/.test(cleaned) ? cleaned : 'arabic text segment';
    }
  };

  // -------------------- Subtitle Generator (SRT) --------------------
  const SubtitleGenerator = {
    DEFAULT_MAX_LINE_CHARS: 80,
    buildSubtitleCues(timedChunks, interChunkPauseMs = 0) {
      if (!timedChunks || timedChunks.length === 0) return [];
      const pauseMs = Math.max(0, interChunkPauseMs || 0);
      const cues = [];
      let cursorMs = 0;
      let cueNumber = 1;
      for (const chunk of timedChunks) {
        const duration = Math.max(1, Math.round(chunk.durationMs || 0));
        const startMs = cursorMs;
        const endMs = startMs + duration;
        if (!chunk.isSfx && chunk.text && chunk.text.trim()) {
          cues.push({ index: cueNumber++, text: chunk.text.trim(), startMs, endMs });
        }
        cursorMs = endMs + pauseMs;
      }
      return cues;
    },
    formatSrtTimestamp(timeMs) {
      const safeMs = Math.max(0, Math.round(timeMs || 0));
      const hours = Math.floor(safeMs / 3600000);
      const minutes = Math.floor((safeMs % 3600000) / 60000);
      const seconds = Math.floor((safeMs % 60000) / 1000);
      const millis = safeMs % 1000;
      const p2 = (n) => String(n).padStart(2, '0');
      const p3 = (n) => String(n).padStart(3, '0');
      return `${p2(hours)}:${p2(minutes)}:${p2(seconds)},${p3(millis)}`;
    },
    wrapSubtitleLines(text, maxCharsPerLine = 80) {
      const limit = Math.max(20, maxCharsPerLine);
      const normalized = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim();
      if (!normalized) return '';
      const outLines = [];
      for (const rawLine of normalized.split('\n')) {
        const cleaned = rawLine.trim().replace(/\s+/g, ' ');
        if (!cleaned) continue;
        if (cleaned.length <= limit) {
          outLines.push(cleaned);
          continue;
        }
        const words = cleaned.split(' ');
        let lineBuilder = '';
        for (const word of words) {
          if (!word) continue;
          if (!lineBuilder) {
            if (word.length <= limit) {
              lineBuilder = word;
            } else {
              for (let off = 0; off < word.length; off += limit) {
                const slice = word.slice(off, off + limit);
                if (off + limit < word.length) outLines.push(slice);
                else lineBuilder = slice;
              }
            }
          } else if (lineBuilder.length + 1 + word.length <= limit) {
            lineBuilder += ` ${word}`;
          } else {
            outLines.push(lineBuilder);
            lineBuilder = '';
            if (word.length <= limit) {
              lineBuilder = word;
            } else {
              for (let off = 0; off < word.length; off += limit) {
                const slice = word.slice(off, off + limit);
                if (off + limit < word.length) outLines.push(slice);
                else lineBuilder = slice;
              }
            }
          }
        }
        if (lineBuilder) outLines.push(lineBuilder);
      }
      return outLines.join('\n');
    },
    toSrtContent(cues, maxCharsPerLine = 80) {
      if (!cues || cues.length === 0) return '';
      return (
        cues
          .map((cue, idx) => {
            const seq = idx + 1;
            const startStr = this.formatSrtTimestamp(cue.startMs);
            const endStr = this.formatSrtTimestamp(Math.max(cue.startMs + 1, cue.endMs));
            const body = this.wrapSubtitleLines(cue.text, maxCharsPerLine) || String(cue.text || '').trim();
            return `${seq}\n${startStr} --> ${endStr}\n${body}`;
          })
          .join('\n\n') + '\n'
      );
    }
  };

  // -------------------- Pure-JS DOCX Extractor (ZIP + XML) --------------------
  function cleanExtractedText(rawText) {
    if (!rawText || !rawText.trim()) return '';
    const unicodeNormalized = rawText
      .replace(/^\uFEFF/, '')
      .replace(/\r\n/g, '\n')
      .replace(/\r/g, '\n')
      .normalize('NFKC');
    const cleanedLines = unicodeNormalized
      .split('\n')
      .map((l) => l.replace(/\u00A0/g, ' ').replace(/[ \t\u200B]+/g, ' ').trim());

    let out = '';
    let prevBlank = false;
    let hasContent = false;
    for (const line of cleanedLines) {
      if (!line) {
        if (hasContent) prevBlank = true;
      } else {
        if (hasContent) out += prevBlank ? '\n\n' : '\n';
        out += line;
        hasContent = true;
        prevBlank = false;
      }
    }
    return out;
  }

  function parseWordXmlRegexFallback(xmlString) {
    const stripped = xmlString
      .replace(/<w:delText\b[^>]*>[\s\S]*?<\/w:delText>/gi, '')
      .replace(/<w:(?:br|cr)\b[^>]*\/?>/gi, '\n')
      .replace(/<w:tab\b[^>]*\/?>/gi, ' ')
      .replace(/<\/w:(?:p|tr)>/gi, '\n')
      .replace(/<\/w:tc>/gi, ' ')
      .replace(/<[^>]+>/g, '');
    return cleanExtractedText(
      stripped
        .replace(/&amp;/g, '&')
        .replace(/&lt;/g, '<')
        .replace(/&gt;/g, '>')
        .replace(/&quot;/g, '"')
        .replace(/&apos;/g, "'")
    );
  }

  function parseWordXmlString(xmlString) {
    // Handles <w:t>, <w:delText>, <w:tab/>, <w:br/>, <w:cr/>, <w:tc>, <w:p>, <w:tr>
    if (typeof DOMParser !== 'undefined') {
      try {
        const doc = new DOMParser().parseFromString(xmlString, 'application/xml');
        const hasParserError =
          !doc ||
          !doc.documentElement ||
          doc.documentElement.localName === 'parsererror' ||
          doc.getElementsByTagName('parsererror').length > 0;
        if (!hasParserError) {
          const parts = [];
          const walk = (node, inDeleted) => {
            if (!node) return;
            const local = node.localName || (node.nodeName ? node.nodeName.split(':').pop() : '');
            if (node.nodeType === 1) {
              const nextDeleted = inDeleted || local === 'delText';
              if (local === 'tab') {
                parts.push(' ');
                return;
              }
              if (local === 'br' || local === 'cr') {
                parts.push('\n');
                return;
              }
              if (local === 't' && !nextDeleted) {
                parts.push(node.textContent || '');
                return;
              }
              for (let i = 0; i < node.childNodes.length; i++) {
                walk(node.childNodes[i], nextDeleted);
              }
              if (local === 'tc') {
                const last = parts[parts.length - 1] || '';
                if (last && !/\s$/.test(last)) parts.push(' ');
              } else if (local === 'p' || local === 'tr') {
                const last = parts[parts.length - 1] || '';
                if (parts.length > 0 && !last.endsWith('\n')) parts.push('\n');
              }
            }
          };
          walk(doc.documentElement, false);
          return cleanExtractedText(parts.join(''));
        }
      } catch (_e) {
        // Fall through to regex parser
      }
    }
    return parseWordXmlRegexFallback(xmlString);
  }

  async function extractDocxFromBuffer(arrayBuffer) {
    if (!arrayBuffer || arrayBuffer.byteLength < 22) {
      throw new Error('Invalid DOCX file (too small).');
    }
    const bytes = new Uint8Array(arrayBuffer);
    const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);

    // Find End of Central Directory (0x06054b50)
    let eocdOffset = -1;
    const minScan = Math.max(0, bytes.length - 65557);
    for (let i = bytes.length - 22; i >= minScan; i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        eocdOffset = i;
        break;
      }
    }
    if (eocdOffset === -1) throw new Error('Invalid DOCX archive (missing EOCD).');

    const cdSize = view.getUint32(eocdOffset + 12, true);
    const cdOffset = view.getUint32(eocdOffset + 16, true);
    if (cdOffset + 46 > bytes.length) {
      throw new Error('Corrupt DOCX archive (invalid central directory offset).');
    }
    const cdEnd = Math.min(bytes.length, cdOffset + cdSize);
    const decoder = new TextDecoder('utf-8');
    let ptr = cdOffset;

    while (ptr + 46 <= cdEnd) {
      if (view.getUint32(ptr, true) !== 0x02014b50) break;
      const flags = view.getUint16(ptr + 8, true);
      const method = view.getUint16(ptr + 10, true);
      let compSize = view.getUint32(ptr + 20, true);
      let uncompSize = view.getUint32(ptr + 24, true);
      const nameLen = view.getUint16(ptr + 28, true);
      const extraLen = view.getUint16(ptr + 30, true);
      const commentLen = view.getUint16(ptr + 32, true);
      let localHeaderOffset = view.getUint32(ptr + 42, true);

      if (ptr + 46 + nameLen > bytes.length) break;
      const fileName = decoder.decode(bytes.subarray(ptr + 46, ptr + 46 + nameLen)).replace(/\\/g, '/');

      if (fileName.toLowerCase() === 'word/document.xml') {
        if ((flags & 0x1) !== 0) {
          throw new Error('Encrypted DOCX files are not supported.');
        }
        // Zip64 extended info fallback if 0xFFFFFFFF sentinels are used
        if (compSize === 0xffffffff || uncompSize === 0xffffffff || localHeaderOffset === 0xffffffff) {
          let exPtr = ptr + 46 + nameLen;
          const exEnd = Math.min(bytes.length, exPtr + extraLen);
          while (exPtr + 4 <= exEnd) {
            const headerId = view.getUint16(exPtr, true);
            const dataSize = view.getUint16(exPtr + 2, true);
            if (headerId === 0x0001) {
              let fieldPtr = exPtr + 4;
              if (uncompSize === 0xffffffff && fieldPtr + 8 <= exPtr + 4 + dataSize) {
                uncompSize = Number(view.getBigUint64(fieldPtr, true));
                fieldPtr += 8;
              }
              if (compSize === 0xffffffff && fieldPtr + 8 <= exPtr + 4 + dataSize) {
                compSize = Number(view.getBigUint64(fieldPtr, true));
                fieldPtr += 8;
              }
              if (localHeaderOffset === 0xffffffff && fieldPtr + 8 <= exPtr + 4 + dataSize) {
                localHeaderOffset = Number(view.getBigUint64(fieldPtr, true));
              }
              break;
            }
            exPtr += 4 + dataSize;
          }
        }

        if (localHeaderOffset + 30 > bytes.length || view.getUint32(localHeaderOffset, true) !== 0x04034b50) {
          throw new Error('Corrupt DOCX local file header.');
        }
        const lNameLen = view.getUint16(localHeaderOffset + 26, true);
        const lExtraLen = view.getUint16(localHeaderOffset + 28, true);
        const dataStart = localHeaderOffset + 30 + lNameLen + lExtraLen;
        if (dataStart < 0 || dataStart + compSize > bytes.length) {
          throw new Error('Corrupt DOCX entry bounds.');
        }
        const compressedSlice = bytes.subarray(dataStart, dataStart + compSize);

        let xmlBytes;
        if (method === 0) {
          xmlBytes = compressedSlice;
        } else if (method === 8) {
          if (typeof DecompressionStream === 'undefined') {
            throw new Error('Browser does not support DecompressionStream for DOCX.');
          }
          const ds = new DecompressionStream('deflate-raw');
          const writer = ds.writable.getWriter();
          await writer.write(compressedSlice);
          await writer.close();
          const decompressedBuf = await new Response(ds.readable).arrayBuffer();
          xmlBytes = new Uint8Array(decompressedBuf);
        } else {
          throw new Error(`Unsupported ZIP compression method (${method}) in DOCX.`);
        }
        const xmlText = decoder.decode(xmlBytes);
        return parseWordXmlString(xmlText);
      }

      ptr += 46 + nameLen + extraLen + commentLen;
    }

    throw new Error('Could not find word/document.xml inside DOCX.');
  }

  // -------------------- Pure-JS Offline PDF Fallback Extractor --------------------
  function decodePdfLiteralString(raw) {
    let out = '';
    for (let i = 0; i < raw.length; i++) {
      const ch = raw[i];
      if (ch === '\\' && i + 1 < raw.length) {
        const next = raw[i + 1];
        if (next === 'n') { out += '\n'; i++; }
        else if (next === 'r') { out += '\r'; i++; }
        else if (next === 't') { out += '\t'; i++; }
        else if (next === 'b') { out += '\b'; i++; }
        else if (next === 'f') { out += '\f'; i++; }
        else if (next === '(' || next === ')' || next === '\\') { out += next; i++; }
        else if (/[0-7]/.test(next)) {
          const octMatch = raw.slice(i + 1, i + 4).match(/^[0-7]{1,3}/);
          if (octMatch) {
            out += String.fromCharCode(parseInt(octMatch[0], 8));
            i += octMatch[0].length;
          }
        } else if (next === '\r' || next === '\n') {
          i++;
        } else {
          out += next;
          i++;
        }
      } else {
        out += ch;
      }
    }
    return out;
  }

  function decodePdfHexString(hex) {
    const clean = hex.replace(/\s+/g, '');
    if (clean.length < 2) return '';
    if (/^feff/i.test(clean)) {
      let out = '';
      for (let i = 4; i + 3 < clean.length; i += 4) {
        out += String.fromCharCode(parseInt(clean.slice(i, i + 4), 16));
      }
      return out;
    }
    let out = '';
    for (let i = 0; i + 1 < clean.length; i += 2) {
      const code = parseInt(clean.slice(i, i + 2), 16);
      if (code >= 32 && code !== 127) out += String.fromCharCode(code);
    }
    return out;
  }

  function extractTextOperatorsFromPdfStream(streamText) {
    const chunks = [];
    const btBlocks = streamText.match(/BT[\s\S]*?ET/g) || [];
    for (const block of btBlocks) {
      let lineBuf = '';
      const opRegex = /(\((?:\\.|[^\\()])*\)|<[0-9a-fA-F\s]+>|\[(?:\\.|[^\[\]])*\])\s*(?:Tj|TJ|'|")/g;
      let m;
      while ((m = opRegex.exec(block)) !== null) {
        const operand = m[1];
        if (operand.startsWith('(')) {
          lineBuf += decodePdfLiteralString(operand.slice(1, -1));
        } else if (operand.startsWith('<')) {
          lineBuf += decodePdfHexString(operand.slice(1, -1));
        } else if (operand.startsWith('[')) {
          const innerRegex = /(\((?:\\.|[^\\()])*\)|<[0-9a-fA-F\s]+>)/g;
          let im;
          while ((im = innerRegex.exec(operand)) !== null) {
            const part = im[1];
            if (part.startsWith('(')) lineBuf += decodePdfLiteralString(part.slice(1, -1));
            else if (part.startsWith('<')) lineBuf += decodePdfHexString(part.slice(1, -1));
          }
        }
      }
      if (lineBuf.trim()) chunks.push(lineBuf.trim());
    }
    return chunks.join('\n');
  }

  async function extractPdfTextFallback(arrayBuffer) {
    if (!arrayBuffer || arrayBuffer.byteLength === 0) return '';
    const bytes = new Uint8Array(arrayBuffer);
    const latinDecoder = new TextDecoder('latin1');
    const rawStr = latinDecoder.decode(bytes);
    if (/\/Encrypt\b/.test(rawStr)) {
      throw new Error('ENCRYPTED_PDF');
    }

    const collected = [];
    let searchPos = 0;
    while (searchPos < rawStr.length) {
      const streamIdx = rawStr.indexOf('stream', searchPos);
      if (streamIdx === -1) break;
      const dictStart = Math.max(0, streamIdx - 320);
      const dictSnippet = rawStr.slice(dictStart, streamIdx);
      let dataStart = streamIdx + 6;
      if (rawStr[dataStart] === '\r' && rawStr[dataStart + 1] === '\n') dataStart += 2;
      else if (rawStr[dataStart] === '\n' || rawStr[dataStart] === '\r') dataStart += 1;

      const endIdx = rawStr.indexOf('endstream', dataStart);
      if (endIdx === -1) break;

      let dataEnd = endIdx;
      if (dataEnd > dataStart && rawStr[dataEnd - 1] === '\n') dataEnd--;
      if (dataEnd > dataStart && rawStr[dataEnd - 1] === '\r') dataEnd--;

      const isFlate = /\/FlateDecode\b/.test(dictSnippet);
      const slice = bytes.subarray(dataStart, dataEnd);
      let decodedText = '';

      if (!isFlate) {
        decodedText = rawStr.slice(dataStart, dataEnd);
      } else if (typeof DecompressionStream !== 'undefined' && slice.length > 2 && slice.length < 4 * 1024 * 1024) {
        for (const fmt of ['deflate', 'deflate-raw']) {
          try {
            const ds = new DecompressionStream(fmt);
            const writer = ds.writable.getWriter();
            await writer.write(slice);
            await writer.close();
            const buf = await new Response(ds.readable).arrayBuffer();
            decodedText = latinDecoder.decode(new Uint8Array(buf));
            break;
          } catch (_e) {
            // Try next format
          }
        }
      }

      if (decodedText && decodedText.includes('BT')) {
        const txt = extractTextOperatorsFromPdfStream(decodedText);
        if (txt) collected.push(txt);
      }
      searchPos = endIdx + 9;
    }

    return cleanExtractedText(collected.join('\n\n'));
  }

  return {
    TtsMode,
    PacingStyle,
    TextDirectionMode,
    TtsEnginePreference,
    MasteringLevel,
    CatalogVoices,
    StudioFolderColorOptions,
    DEFAULT_MANUSCRIPT_TEXT,
    PresetsCatalog,
    SfxTypes,
    SfxCatalog,
    MedicalNormalizer,
    TextNormalizer,
    BilingualSegmenter,
    WORDS_PER_PAGE,
    MAX_RECOMMENDED_PAGES,
    computeTextStats,
    LocalArabicTashkeelEngine,
    ArabicTashkeelProcessor,
    ArabicPhoneticTransliterator,
    SubtitleGenerator,
    cleanExtractedText,
    extractDocxFromBuffer,
    parseWordXmlString,
    extractPdfTextFallback
  };
});
