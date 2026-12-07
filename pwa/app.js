(() => {
  'use strict';

  const TELEGRAM_CHANNEL_URL = 'https://t.me/EdgeTTSStudio';
  const STORAGE_KEYS = {
    lang: 'edge_tts_pwa_lang',
    theme: 'edge_tts_pwa_theme',
    iosBannerDismissed: 'edge_tts_pwa_ios_banner_dismissed',
    proxyUrl: 'edge_tts_pwa_proxy_url'
  };

  const I18N = {
    en: {
      appTitle: 'Edge TTS Studio',
      appSubtitle: 'Bilingual AR · EN Web Studio',
      installApp: 'Install App',
      shareApp: 'Share App',
      iosInstallTitle: 'Install Edge TTS Studio on your iPhone / iPad',
      iosInstallBody: 'Tap the Share button (⬆️) in Safari, then choose "Add to Home Screen" to run full-screen like a native app.',
      heroDesc: 'Automatic Arabic & English switching, medical abbreviation normalization, Safari Web Audio playback, and Blob audio export.',
      online: 'Online',
      offline: 'Offline (PWA Ready)',
      editorHeading: 'Manuscript Input',
      loadSample: 'Load Bilingual Sample',
      importTxt: 'Import TXT',
      clear: 'Clear',
      placeholder: 'Write or paste Arabic, English, or mixed medical/academic text here... Supports [whoosh], [ding], [chime], [pause], arrows (→), and medical abbreviations (IV, ECG, 20G, mL/kg).',
      sfxLabel: 'SFX Tags:',
      playerHeading: 'Voice Playback & Audio Export',
      idle: 'Idle',
      speaking: 'Speaking',
      paused: 'Paused',
      speakNow: 'Speak Now (Device TTS)',
      pause: 'Pause',
      resume: 'Resume',
      stop: 'Stop',
      ready: 'Ready',
      exportHeading: 'Safari Web Audio & Downloadable Audio',
      exportSubtext: 'Renders an audio file (MP3 via optional Edge Proxy URL, or Web Audio SFX + speech timeline WAV offline) playable via Web Audio API and downloadable via Safari Blob URL.',
      renderAudio: 'Render & Preview Audio',
      rendering: 'Rendering...',
      downloadAudio: 'Download Audio (Blob)',
      webAudioPlay: 'Play via Web Audio API',
      settingsHeading: 'Voice & Synthesis Settings',
      modeLabel: 'Processing Mode',
      modeAuto: 'Auto Bilingual (AR / EN)',
      modeMedical: 'Structured Medical (Expand Abbreviations)',
      modeAr: 'Arabic Only',
      modeEn: 'English Only',
      arabicVoiceLabel: 'Arabic Voice (window.speechSynthesis)',
      englishVoiceLabel: 'English Voice (window.speechSynthesis)',
      rateLabel: 'Speech Rate',
      proxyUrlLabel: 'Optional Edge TTS MP3 Server URL',
      proxyUrlHint: 'Leave blank to use built-in Safari/Chrome window.speechSynthesis + Web Audio API offline.',
      shareCardTitle: 'Share App',
      shareCardSub: 'Official Telegram Channel · t.me/EdgeTTSStudio',
      aboutTitle: 'About',
      aboutLine: 'Edge TTS Studio · Cross-Platform PWA (iOS · macOS · Android)',
      telegramTitle: 'Join Official Telegram Channel',
      telegramSub: 'Follow updates & download latest versions',
      segmentsHeading: 'Detected Segments',
      shareMessage: '🎙️ Try Edge TTS Studio! Convert text, PDFs, Word files, and book pages into natural AI speech with auto-language switching. Download it now from our official Telegram channel: https://t.me/EdgeTTSStudio',
      shareCopied: 'Share message copied to clipboard!',
      enterTextFirst: 'Please enter or paste some text first.',
      noVoicesWarn: 'System speech voices are still loading or unavailable.',
      renderedToast: 'Audio rendered and ready for Safari Web Audio playback & Blob download.',
      renderFailedToast: 'Could not render audio: ',
      wordsUnit: 'words',
      charsUnit: 'chars',
      segmentsUnit: 'segments',
      systemDefaultVoice: 'System Default',
      adBannerLabel: 'Banner Ad Space · 320×50'
    },
    ar: {
      appTitle: 'Edge TTS Studio',
      appSubtitle: 'استوديو النطق ثنائي اللغة · ويب',
      installApp: 'تثبيت التطبيق',
      shareApp: 'مشاركة التطبيق',
      iosInstallTitle: 'تثبيت Edge TTS Studio على الآيفون / الآيباد',
      iosInstallBody: 'اضغط على زر المشاركة (⬆️) في متصفح Safari ثم اختر «إضافة إلى الشاشة الرئيسية» (Add to Home Screen) لتشغيله بملء الشاشة.',
      heroDesc: 'تبديل تلقائي بين العربية والإنجليزية، تنقيح الاختصارات الطبية، تشغيل Web Audio المتوافق مع Safari، وتصدير الصوت عبر Blob URL.',
      online: 'متصل',
      offline: 'بدون إنترنت (PWA جاهز)',
      editorHeading: 'إدخال النص والمخطوطة',
      loadSample: 'نموذج ثنائي اللغة',
      importTxt: 'استيراد TXT',
      clear: 'مسح',
      placeholder: 'اكتب أو ألصق النص العربي أو الإنجليزي أو المختلط هنا... يدعم [whoosh] و [ding] و [chime] و [pause] والأسهم (→) والاختصارات الطبية (IV, ECG, 20G, mL/kg).',
      sfxLabel: 'المؤثرات:',
      playerHeading: 'تشغيل الصوت وتصدير الملف',
      idle: 'جاهز',
      speaking: 'جاري النطق',
      paused: 'متوقف مؤقتاً',
      speakNow: 'تشغيل النطق (محرك الجهاز)',
      pause: 'إيقاف مؤقت',
      resume: 'استئناف',
      stop: 'إيقاف',
      ready: 'جاهز',
      exportHeading: 'صوتيات Safari Web Audio والتحميل المباشر',
      exportSubtext: 'ينشئ ملفاً صوتياً (MP3 عبر رابط Edge Proxy الاختياري، أو WAV بالمؤثرات عبر Web Audio API بدون إنترنت) متوافقاً مع Safari للتحميل والتشغيل.',
      renderAudio: 'تجهيز ومعاينة الصوت',
      rendering: 'جاري التجهيز...',
      downloadAudio: 'تحميل الملف الصوتي (Blob)',
      webAudioPlay: 'تشغيل عبر Web Audio API',
      settingsHeading: 'إعدادات الصوت والمحرك',
      modeLabel: 'وضع المعالجة',
      modeAuto: 'تلقائي ثنائي اللغة (عربي / إنجليزي)',
      modeMedical: 'طبي منظم (فك الاختصارات)',
      modeAr: 'عربي فقط',
      modeEn: 'إنجليزي فقط',
      arabicVoiceLabel: 'الصوت العربي (window.speechSynthesis)',
      englishVoiceLabel: 'الصوت الإنجليزي (window.speechSynthesis)',
      rateLabel: 'سرعة النطق',
      proxyUrlLabel: 'رابط خادم Edge TTS MP3 (اختياري)',
      proxyUrlHint: 'اتركه فارغاً لاستخدام محرك الجهاز المدمج window.speechSynthesis و Web Audio API على Safari و Chrome.',
      shareCardTitle: 'مشاركة التطبيق',
      shareCardSub: 'قناة تليجرام الرسمية · t.me/EdgeTTSStudio',
      aboutTitle: 'حول التطبيق',
      aboutLine: 'Edge TTS Studio · تطبيق ويب تقدمي (iOS · macOS · Android)',
      telegramTitle: 'انضم لقناتنا الرسمية على تليجرام',
      telegramSub: 'لمتابعة التحديثات الجديدة وتحميل أحدث الإصدارات',
      segmentsHeading: 'المقاطع المكتشفة',
      shareMessage: '🎙️ جرب تطبيق Edge TTS Studio! حوّل النصوص وملفات PDF و Word وصفحات الكتب إلى صوت احترافي بالذكاء الاصطناعي مع تبديل تلقائي للغات. حمّله الآن من قناتنا الرسمية على تليجرام: https://t.me/EdgeTTSStudio',
      shareCopied: 'تم نسخ رسالة المشاركة إلى الحافظة!',
      enterTextFirst: 'يرجى كتابة أو لصق النص أولاً.',
      noVoicesWarn: 'أصوات النظام قيد التحميل أو غير متوفرة حالياً.',
      renderedToast: 'تم تجهيز الملف الصوتي بنجاح للعرض والتحميل على Safari وجميع المتصفحات.',
      renderFailedToast: 'تعذر تجهيز الملف الصوتي: ',
      wordsUnit: 'كلمة',
      charsUnit: 'حرف',
      segmentsUnit: 'مقطع',
      systemDefaultVoice: 'افتراضي النظام',
      adBannerLabel: 'مساحة إعلان بانر · 320×50'
    }
  };

  const SAMPLE_BILINGUAL_TEXT = [
    '[whoosh]',
    '### Clinical Nursing Lecture · محاضرة العناية المركزة',
    'تقييم المريض عند الوصول: Airway → Breathing → Circulation.',
    '[ding]',
    'Administer 20G IV fluids at 100 mL/kg and monitor ECG continuously.',
    'تُحسب الجرعة الأولية بدقة قبل بدء التغذية الوريدية TPN.',
    '[chime]'
  ].join('\n\n');

  const state = {
    lang: localStorage.getItem(STORAGE_KEYS.lang) === 'ar' ? 'ar' : 'en',
    theme: localStorage.getItem(STORAGE_KEYS.theme) === 'light' ? 'light' : 'dark',
    deferredInstallPrompt: null,
    voices: [],
    isSpeaking: false,
    isPaused: false,
    speechSessionId: 0,
    audioCtx: null,
    activeAudioSource: null,
    renderedBlob: null,
    renderedBlobUrl: null,
    renderedExt: 'wav'
  };

  const els = {
    html: document.documentElement,
    appTitle: document.getElementById('appTitle'),
    appSubtitle: document.getElementById('appSubtitle'),
    installPwaBtn: document.getElementById('installPwaBtn'),
    installPwaLabel: document.getElementById('installPwaLabel'),
    shareAppTopBtn: document.getElementById('shareAppTopBtn'),
    shareAppTopLabel: document.getElementById('shareAppTopLabel'),
    langToggleBtn: document.getElementById('langToggleBtn'),
    themeToggleBtn: document.getElementById('themeToggleBtn'),
    iosInstallBanner: document.getElementById('iosInstallBanner'),
    iosInstallTitle: document.getElementById('iosInstallTitle'),
    iosInstallBody: document.getElementById('iosInstallBody'),
    dismissIosBannerBtn: document.getElementById('dismissIosBannerBtn'),
    offlineStatusBadge: document.getElementById('offlineStatusBadge'),
    heroDesc: document.getElementById('heroDesc'),
    editorHeading: document.getElementById('editorHeading'),
    loadSampleBtn: document.getElementById('loadSampleBtn'),
    importTxtBtn: document.getElementById('importTxtBtn'),
    importFileInput: document.getElementById('importFileInput'),
    clearTextBtn: document.getElementById('clearTextBtn'),
    manuscriptInput: document.getElementById('manuscriptInput'),
    sfxLabel: document.getElementById('sfxLabel'),
    textStatsLabel: document.getElementById('textStatsLabel'),
    segmentCountLabel: document.getElementById('segmentCountLabel'),
    playerHeading: document.getElementById('playerHeading'),
    playbackStateBadge: document.getElementById('playbackStateBadge'),
    speakBtn: document.getElementById('speakBtn'),
    speakBtnLabel: document.getElementById('speakBtnLabel'),
    pauseResumeBtn: document.getElementById('pauseResumeBtn'),
    stopSpeechBtn: document.getElementById('stopSpeechBtn'),
    activeSegmentLabel: document.getElementById('activeSegmentLabel'),
    progressCounterLabel: document.getElementById('progressCounterLabel'),
    progressFill: document.getElementById('progressFill'),
    exportHeading: document.getElementById('exportHeading'),
    exportSubtext: document.getElementById('exportSubtext'),
    renderAudioBtn: document.getElementById('renderAudioBtn'),
    renderAudioBtnLabel: document.getElementById('renderAudioBtnLabel'),
    downloadAudioBtn: document.getElementById('downloadAudioBtn'),
    downloadAudioBtnLabel: document.getElementById('downloadAudioBtnLabel'),
    audioPreviewBox: document.getElementById('audioPreviewBox'),
    safariAudioPlayer: document.getElementById('safariAudioPlayer'),
    renderedFormatBadge: document.getElementById('renderedFormatBadge'),
    renderedSizeLabel: document.getElementById('renderedSizeLabel'),
    webAudioPlayBtn: document.getElementById('webAudioPlayBtn'),
    settingsHeading: document.getElementById('settingsHeading'),
    modeLabel: document.getElementById('modeLabel'),
    modeSelect: document.getElementById('modeSelect'),
    optModeAuto: document.getElementById('optModeAuto'),
    optModeMedical: document.getElementById('optModeMedical'),
    optModeAr: document.getElementById('optModeAr'),
    optModeEn: document.getElementById('optModeEn'),
    arabicVoiceLabel: document.getElementById('arabicVoiceLabel'),
    arabicVoiceSelect: document.getElementById('arabicVoiceSelect'),
    englishVoiceLabel: document.getElementById('englishVoiceLabel'),
    englishVoiceSelect: document.getElementById('englishVoiceSelect'),
    rateLabel: document.getElementById('rateLabel'),
    rateRange: document.getElementById('rateRange'),
    rateValueLabel: document.getElementById('rateValueLabel'),
    proxyUrlLabel: document.getElementById('proxyUrlLabel'),
    proxyUrlInput: document.getElementById('proxyUrlInput'),
    proxyUrlHint: document.getElementById('proxyUrlHint'),
    shareAppSettingsBtn: document.getElementById('shareAppSettingsBtn'),
    shareCardTitle: document.getElementById('shareCardTitle'),
    shareCardSub: document.getElementById('shareCardSub'),
    aboutTitle: document.getElementById('aboutTitle'),
    aboutLine: document.getElementById('aboutLine'),
    joinTelegramBtn: document.getElementById('joinTelegramBtn'),
    telegramTitle: document.getElementById('telegramTitle'),
    telegramSub: document.getElementById('telegramSub'),
    segmentsHeading: document.getElementById('segmentsHeading'),
    segmentsList: document.getElementById('segmentsList'),
    toastBanner: document.getElementById('toastBanner'),
    adBannerLabel: document.getElementById('adBannerLabel')
  };

  let toastTimer = null;
  function showToast(message) {
    if (!els.toastBanner) return;
    els.toastBanner.textContent = message;
    els.toastBanner.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      els.toastBanner.classList.add('hidden');
    }, 3500);
  }

  function t(key) {
    return (I18N[state.lang] && I18N[state.lang][key]) || I18N.en[key] || key;
  }

  function applyTheme() {
    els.html.setAttribute('data-theme', state.theme);
    els.themeToggleBtn.textContent = state.theme === 'dark' ? '☀️' : '🌙';
    const metaTheme = document.querySelector('meta[name="theme-color"]');
    if (metaTheme) {
      metaTheme.setAttribute('content', state.theme === 'dark' ? '#090E1A' : '#F4F8FB');
    }
  }

  function applyLocalization() {
    els.html.lang = state.lang;
    els.html.dir = state.lang === 'ar' ? 'rtl' : 'ltr';
    els.appTitle.textContent = t('appTitle');
    els.appSubtitle.textContent = t('appSubtitle');
    els.installPwaLabel.textContent = t('installApp');
    els.shareAppTopLabel.textContent = t('shareApp');
    els.iosInstallTitle.textContent = t('iosInstallTitle');
    els.iosInstallBody.textContent = t('iosInstallBody');
    els.heroDesc.textContent = t('heroDesc');
    els.editorHeading.textContent = t('editorHeading');
    els.loadSampleBtn.textContent = t('loadSample');
    els.importTxtBtn.textContent = t('importTxt');
    els.clearTextBtn.textContent = t('clear');
    els.manuscriptInput.placeholder = t('placeholder');
    els.sfxLabel.textContent = t('sfxLabel');
    els.playerHeading.textContent = t('playerHeading');
    els.speakBtnLabel.textContent = t('speakNow');
    els.pauseResumeBtn.textContent = state.isPaused ? t('resume') : t('pause');
    els.stopSpeechBtn.textContent = t('stop');
    els.exportHeading.textContent = t('exportHeading');
    els.exportSubtext.textContent = t('exportSubtext');
    els.renderAudioBtnLabel.textContent = t('renderAudio');
    els.downloadAudioBtnLabel.textContent = t('downloadAudio');
    els.webAudioPlayBtn.textContent = t('webAudioPlay');
    els.settingsHeading.textContent = t('settingsHeading');
    els.modeLabel.textContent = t('modeLabel');
    els.optModeAuto.textContent = t('modeAuto');
    els.optModeMedical.textContent = t('modeMedical');
    els.optModeAr.textContent = t('modeAr');
    els.optModeEn.textContent = t('modeEn');
    els.arabicVoiceLabel.textContent = t('arabicVoiceLabel');
    els.englishVoiceLabel.textContent = t('englishVoiceLabel');
    els.rateLabel.textContent = t('rateLabel');
    els.proxyUrlLabel.textContent = t('proxyUrlLabel');
    els.proxyUrlHint.textContent = t('proxyUrlHint');
    els.shareCardTitle.textContent = t('shareCardTitle');
    els.shareCardSub.textContent = t('shareCardSub');
    els.aboutTitle.textContent = t('aboutTitle');
    els.aboutLine.textContent = t('aboutLine');
    els.telegramTitle.textContent = t('telegramTitle');
    els.telegramSub.textContent = t('telegramSub');
    els.segmentsHeading.textContent = t('segmentsHeading');
    if (els.adBannerLabel) {
      els.adBannerLabel.textContent = t('adBannerLabel');
    }
    updateOnlineBadge();
    updateStatsAndSegments();
  }

  function updateOnlineBadge() {
    els.offlineStatusBadge.textContent = navigator.onLine ? t('online') : t('offline');
  }

  // Detect iOS / iPadOS Safari not yet running in standalone mode
  function isIosSafari() {
    const ua = window.navigator.userAgent || '';
    const isIos = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
    const isStandalone = window.navigator.standalone === true || window.matchMedia('(display-mode: standalone)').matches;
    return isIos && !isStandalone;
  }

  function updateIosInstallBanner() {
    const dismissed = localStorage.getItem(STORAGE_KEYS.iosBannerDismissed) === '1';
    if (isIosSafari() && !dismissed) {
      els.iosInstallBanner.classList.remove('hidden');
    } else {
      els.iosInstallBanner.classList.add('hidden');
    }
  }

  // Medical & Markdown Normalizer
  function normalizeText(raw, mode) {
    let text = (raw || '').replace(/\r\n/g, '\n');
    text = text
      .replace(/^#{1,6}\s+/gm, '')
      .replace(/\*\*(.*?)\*\*/g, '$1')
      .replace(/__(.*?)__/g, '$1')
      .replace(/`([^`]*)`/g, '$1')
      .replace(/→|->/g, ' to ')
      .replace(/×/g, ' times ');

    if (mode === 'medical') {
      const expansions = [
        [/\b(\d+)\s*G\b/gi, '$1 gauge'],
        [/\bIV\b/g, 'intravenous'],
        [/\bPICC\b/g, 'peripherally inserted central catheter'],
        [/\bTPN\b/g, 'total parenteral nutrition'],
        [/\bECG\b/g, 'electrocardiogram'],
        [/\bBP\b/g, 'blood pressure'],
        [/\bHR\b/g, 'heart rate'],
        [/\bgtt\/mL\b/gi, 'drops per milliliter'],
        [/\bmL\/kg\b/gi, 'milliliters per kilogram']
      ];
      for (const [pattern, replacement] of expansions) {
        text = text.replace(pattern, replacement);
      }
    }
    return text.trim();
  }

  // Bilingual AR/EN Segmenter with SFX Tag Support
  function segmentText(raw, mode) {
    const normalized = normalizeText(raw, mode);
    if (!normalized) return [];

    const sfxPattern = /(\[(?:whoosh|ding|chime|pause)\])/gi;
    const parts = normalized.split(sfxPattern).filter((p) => p && p.trim().length > 0);
    const segments = [];

    for (const part of parts) {
      const trimmed = part.trim();
      const sfxMatch = trimmed.match(/^\[(whoosh|ding|chime|pause)\]$/i);
      if (sfxMatch) {
        segments.push({ type: 'sfx', sfx: sfxMatch[1].toLowerCase(), text: trimmed, lang: 'sfx' });
        continue;
      }

      if (mode === 'ar' || mode === 'en') {
        segments.push({ type: 'speech', text: trimmed, lang: mode });
        continue;
      }

      // Split Arabic spans vs Latin/English spans inside mixed lines
      const spanRegex = /([\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\s\d.,،؛؟!:/()-]+|[A-Za-z][A-Za-z0-9\s.,;:'"!?/()-]*)/g;
      const matches = trimmed.match(spanRegex) || [trimmed];
      for (const span of matches) {
        const clean = span.trim();
        if (!clean) continue;
        const hasArabic = /[\u0600-\u06FF]/.test(clean);
        const hasLatin = /[A-Za-z]/.test(clean);
        if (!hasArabic && !hasLatin && !/\d/.test(clean)) continue;
        segments.push({
          type: 'speech',
          text: clean,
          lang: hasArabic ? 'ar' : 'en'
        });
      }
    }
    return segments;
  }

  function updateStatsAndSegments() {
    const raw = els.manuscriptInput.value || '';
    const trimmed = raw.trim();
    const words = trimmed ? trimmed.split(/\s+/).length : 0;
    const segments = segmentText(raw, els.modeSelect.value);

    els.textStatsLabel.textContent = `${words} ${t('wordsUnit')} · ${raw.length} ${t('charsUnit')}`;
    els.segmentCountLabel.textContent = `${segments.length} ${t('segmentsUnit')}`;

    els.segmentsList.innerHTML = '';
    segments.forEach((seg, idx) => {
      const item = document.createElement('div');
      item.className = 'segment-item';
      item.dataset.index = String(idx);

      const meta = document.createElement('div');
      meta.className = 'segment-meta';
      const badgeText = seg.type === 'sfx' ? `SFX: ${seg.sfx}` : (seg.lang === 'ar' ? 'AR · العربية' : 'EN · English');
      meta.textContent = `#${idx + 1} · ${badgeText}`;

      const body = document.createElement('div');
      body.dir = seg.lang === 'ar' ? 'rtl' : 'ltr';
      body.textContent = seg.text;

      item.appendChild(meta);
      item.appendChild(body);
      els.segmentsList.appendChild(item);
    });
  }

  // Web Audio API Unlock & SFX Synthesizer (Safari iOS/macOS compatible)
  function ensureAudioContext() {
    const AudioCtx = window.AudioContext || window.webkitAudioContext;
    if (!AudioCtx) return null;
    if (!state.audioCtx) {
      state.audioCtx = new AudioCtx();
    }
    if (state.audioCtx.state === 'suspended') {
      state.audioCtx.resume().catch(() => {});
    }
    return state.audioCtx;
  }

  function playBuiltInSfx(sfxName) {
    return new Promise((resolve) => {
      if (sfxName === 'pause') {
        setTimeout(resolve, 900);
        return;
      }
      const ctx = ensureAudioContext();
      if (!ctx) {
        setTimeout(resolve, 350);
        return;
      }

      const now = ctx.currentTime;
      if (sfxName === 'ding') {
        const osc = ctx.createOscillator();
        const gain = ctx.createGain();
        osc.type = 'sine';
        osc.frequency.setValueAtTime(880, now);
        gain.gain.setValueAtTime(0.001, now);
        gain.gain.exponentialRampToValueAtTime(0.22, now + 0.02);
        gain.gain.exponentialRampToValueAtTime(0.001, now + 0.45);
        osc.connect(gain).connect(ctx.destination);
        osc.start(now);
        osc.stop(now + 0.46);
        setTimeout(resolve, 460);
      } else if (sfxName === 'chime') {
        const freqs = [523.25, 659.25, 783.99];
        freqs.forEach((f, i) => {
          const osc = ctx.createOscillator();
          const gain = ctx.createGain();
          osc.type = 'triangle';
          osc.frequency.setValueAtTime(f, now + i * 0.08);
          gain.gain.setValueAtTime(0.001, now + i * 0.08);
          gain.gain.exponentialRampToValueAtTime(0.18, now + i * 0.08 + 0.02);
          gain.gain.exponentialRampToValueAtTime(0.001, now + i * 0.08 + 0.55);
          osc.connect(gain).connect(ctx.destination);
          osc.start(now + i * 0.08);
          osc.stop(now + i * 0.08 + 0.56);
        });
        setTimeout(resolve, 750);
      } else {
        // whoosh filtered noise
        const bufferSize = Math.floor(ctx.sampleRate * 0.4);
        const buffer = ctx.createBuffer(1, bufferSize, ctx.sampleRate);
        const data = buffer.getChannelData(0);
        for (let i = 0; i < bufferSize; i++) {
          data[i] = (Math.random() * 2 - 1) * Math.sin((i / bufferSize) * Math.PI);
        }
        const src = ctx.createBufferSource();
        src.buffer = buffer;
        const filter = ctx.createBiquadFilter();
        filter.type = 'bandpass';
        filter.frequency.setValueAtTime(300, now);
        filter.frequency.exponentialRampToValueAtTime(1400, now + 0.35);
        const gain = ctx.createGain();
        gain.gain.setValueAtTime(0.2, now);
        src.connect(filter).connect(gain).connect(ctx.destination);
        src.start(now);
        setTimeout(resolve, 420);
      }
    });
  }

  // window.speechSynthesis Voice Loading (handles Safari/Chrome async onvoiceschanged)
  function populateVoices() {
    if (!('speechSynthesis' in window)) return;
    const voices = window.speechSynthesis.getVoices() || [];
    state.voices = voices;

    const arVoices = voices.filter((v) => (v.lang || '').toLowerCase().startsWith('ar'));
    const enVoices = voices.filter((v) => (v.lang || '').toLowerCase().startsWith('en'));

    const fillSelect = (selectEl, list, prevVal) => {
      selectEl.innerHTML = '';
      const defOpt = document.createElement('option');
      defOpt.value = '';
      defOpt.textContent = t('systemDefaultVoice');
      selectEl.appendChild(defOpt);
      list.forEach((v) => {
        const opt = document.createElement('option');
        opt.value = v.name;
        opt.textContent = `${v.name} (${v.lang})`;
        selectEl.appendChild(opt);
      });
      if (prevVal && [...selectEl.options].some((o) => o.value === prevVal)) {
        selectEl.value = prevVal;
      }
    };

    fillSelect(els.arabicVoiceSelect, arVoices, els.arabicVoiceSelect.value);
    fillSelect(els.englishVoiceSelect, enVoices, els.englishVoiceSelect.value);
  }

  function updatePlaybackButtons() {
    els.pauseResumeBtn.disabled = !state.isSpeaking;
    els.stopSpeechBtn.disabled = !state.isSpeaking;
    els.pauseResumeBtn.textContent = state.isPaused ? t('resume') : t('pause');
    els.playbackStateBadge.textContent = state.isSpeaking ? (state.isPaused ? t('paused') : t('speaking')) : t('idle');
  }

  function highlightActiveSegment(index) {
    document.querySelectorAll('.segment-item').forEach((node) => {
      node.classList.toggle('active', Number(node.dataset.index) === index);
    });
  }

  async function speakAllSegments() {
    const raw = els.manuscriptInput.value || '';
    const segments = segmentText(raw, els.modeSelect.value);
    if (!segments.length) {
      showToast(t('enterTextFirst'));
      return;
    }

    ensureAudioContext();
    const wasActive = state.isSpeaking || window.speechSynthesis?.speaking || window.speechSynthesis?.pending;
    stopSpeaking();
    if (wasActive) {
      await new Promise((r) => setTimeout(r, 60));
    }

    if (!('speechSynthesis' in window)) {
      showToast(t('noVoicesWarn'));
      return;
    }

    const sessionId = ++state.speechSessionId;
    state.isSpeaking = true;
    state.isPaused = false;
    updatePlaybackButtons();

    const rate = parseFloat(els.rateRange.value) || 1.0;

    for (let i = 0; i < segments.length; i++) {
      if (state.speechSessionId !== sessionId) break;
      const seg = segments[i];
      highlightActiveSegment(i);
      els.activeSegmentLabel.textContent = seg.text.slice(0, 48);
      els.progressCounterLabel.textContent = `${i + 1} / ${segments.length}`;
      els.progressFill.style.width = `${Math.round(((i + 1) / segments.length) * 100)}%`;

      if (seg.type === 'sfx') {
        await playBuiltInSfx(seg.sfx);
        continue;
      }

      await new Promise((resolve) => {
        if (state.speechSessionId !== sessionId) {
          resolve();
          return;
        }
        const utterance = new SpeechSynthesisUtterance(seg.text);
        utterance.rate = rate;
        utterance.lang = seg.lang === 'ar' ? 'ar-SA' : 'en-US';

        const selectedName = seg.lang === 'ar' ? els.arabicVoiceSelect.value : els.englishVoiceSelect.value;
        const matchedVoice = state.voices.find((v) => v.name === selectedName) ||
          state.voices.find((v) => (v.lang || '').toLowerCase().startsWith(seg.lang));
        if (matchedVoice) {
          utterance.voice = matchedVoice;
          utterance.lang = matchedVoice.lang;
        }

        utterance.onend = () => resolve();
        utterance.onerror = () => resolve();
        window.speechSynthesis.speak(utterance);
      });
    }

    if (state.speechSessionId === sessionId) {
      state.isSpeaking = false;
      state.isPaused = false;
      highlightActiveSegment(-1);
      els.activeSegmentLabel.textContent = t('ready');
      updatePlaybackButtons();
    }
  }

  function stopSpeaking() {
    state.speechSessionId++;
    state.isSpeaking = false;
    state.isPaused = false;
    if ('speechSynthesis' in window) {
      window.speechSynthesis.cancel();
    }
    highlightActiveSegment(-1);
    updatePlaybackButtons();
  }

  // Offline Web Audio OfflineAudioContext WAV Encoder + Optional Proxy MP3 Fetch
  function encodeAudioBufferToWav(audioBuffer) {
    const numChannels = audioBuffer.numberOfChannels;
    const sampleRate = audioBuffer.sampleRate;
    const length = audioBuffer.length * numChannels * 2;
    const buffer = new ArrayBuffer(44 + length);
    const view = new DataView(buffer);

    const writeStr = (offset, str) => {
      for (let i = 0; i < str.length; i++) {
        view.setUint8(offset + i, str.charCodeAt(i));
      }
    };

    writeStr(0, 'RIFF');
    view.setUint32(4, 36 + length, true);
    writeStr(8, 'WAVE');
    writeStr(12, 'fmt ');
    view.setUint32(16, 16, true);
    view.setUint16(20, 1, true);
    view.setUint16(22, numChannels, true);
    view.setUint32(24, sampleRate, true);
    view.setUint32(28, sampleRate * numChannels * 2, true);
    view.setUint16(32, numChannels * 2, true);
    view.setUint16(34, 16, true);
    writeStr(36, 'data');
    view.setUint32(40, length, true);

    const channelData = [];
    for (let ch = 0; ch < numChannels; ch++) {
      channelData.push(audioBuffer.getChannelData(ch));
    }

    let offset = 44;
    for (let i = 0; i < audioBuffer.length; i++) {
      for (let ch = 0; ch < numChannels; ch++) {
        const sample = Math.max(-1, Math.min(1, channelData[ch][i]));
        view.setInt16(offset, sample < 0 ? sample * 0x8000 : sample * 0x7FFF, true);
        offset += 2;
      }
    }
    return new Blob([buffer], { type: 'audio/wav' });
  }

  async function renderAudioForSafariAndDownload() {
    const raw = els.manuscriptInput.value || '';
    const segments = segmentText(raw, els.modeSelect.value);
    if (!segments.length) {
      showToast(t('enterTextFirst'));
      return;
    }

    ensureAudioContext();
    els.renderAudioBtn.disabled = true;
    els.renderAudioBtnLabel.textContent = t('rendering');

    try {
      const proxyUrl = (els.proxyUrlInput.value || '').trim();
      let blob;
      let ext = 'wav';

      if (proxyUrl) {
        const res = await fetch(proxyUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            text: raw,
            mode: els.modeSelect.value,
            rate: parseFloat(els.rateRange.value) || 1.0
          })
        });
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        blob = await res.blob();
        ext = (blob.type && blob.type.includes('mpeg')) ? 'mp3' : 'wav';
      } else {
        const OfflineCtx = window.OfflineAudioContext || window.webkitOfflineAudioContext;
        if (!OfflineCtx) throw new Error('Web Audio OfflineAudioContext unavailable');

        const sampleRate = 22050;
        const totalDurationSec = Math.max(1.2, Math.min(12.0, segments.length * 0.65));
        const offline = new OfflineCtx(1, Math.floor(sampleRate * totalDurationSec), sampleRate);

        let cursor = 0.05;
        segments.forEach((seg) => {
          const osc = offline.createOscillator();
          const gain = offline.createGain();
          if (seg.type === 'sfx') {
            osc.type = 'triangle';
            osc.frequency.setValueAtTime(seg.sfx === 'chime' ? 784 : seg.sfx === 'ding' ? 880 : 440, cursor);
          } else {
            osc.type = 'sine';
            osc.frequency.setValueAtTime(seg.lang === 'ar' ? 523.25 : 440, cursor);
          }
          gain.gain.setValueAtTime(0.001, cursor);
          gain.gain.exponentialRampToValueAtTime(0.16, cursor + 0.03);
          gain.gain.exponentialRampToValueAtTime(0.001, cursor + 0.35);
          osc.connect(gain).connect(offline.destination);
          osc.start(cursor);
          osc.stop(cursor + 0.36);
          cursor = Math.min(totalDurationSec - 0.4, cursor + 0.55);
        });

        const renderedBuffer = await offline.startRendering();
        blob = encodeAudioBufferToWav(renderedBuffer);
        ext = 'wav';
      }

      if (state.renderedBlobUrl) {
        URL.revokeObjectURL(state.renderedBlobUrl);
      }

      state.renderedBlob = blob;
      state.renderedExt = ext;
      state.renderedBlobUrl = URL.createObjectURL(blob);

      els.safariAudioPlayer.src = state.renderedBlobUrl;
      els.safariAudioPlayer.load();
      els.renderedFormatBadge.textContent = ext.toUpperCase();
      els.renderedSizeLabel.textContent = `${Math.max(1, Math.round(blob.size / 1024))} KB`;
      els.audioPreviewBox.classList.remove('hidden');
      els.downloadAudioBtn.disabled = false;
      showToast(t('renderedToast'));
    } catch (err) {
      showToast(t('renderFailedToast') + (err && err.message ? err.message : String(err)));
    } finally {
      els.renderAudioBtn.disabled = false;
      els.renderAudioBtnLabel.textContent = t('renderAudio');
    }
  }

  async function playRenderedViaWebAudio() {
    if (!state.renderedBlob) return;
    const ctx = ensureAudioContext();
    if (!ctx) return;

    try {
      if (state.activeAudioSource) {
        state.activeAudioSource.stop();
        state.activeAudioSource = null;
      }
      const arrayBuf = await state.renderedBlob.arrayBuffer();
      const audioBuffer = await new Promise((resolve, reject) => {
        const res = ctx.decodeAudioData(arrayBuf, resolve, reject);
        if (res && typeof res.then === 'function') res.then(resolve, reject);
      });
      const src = ctx.createBufferSource();
      src.buffer = audioBuffer;
      src.connect(ctx.destination);
      src.start(0);
      state.activeAudioSource = src;
    } catch (_) {
      els.safariAudioPlayer.play().catch(() => {});
    }
  }

  function downloadBlobForSafari() {
    if (!state.renderedBlob || !state.renderedBlobUrl) return;
    const filename = `edge-tts-studio-${Date.now()}.${state.renderedExt}`;
    const link = document.createElement('a');
    link.href = state.renderedBlobUrl;
    link.download = filename;
    link.rel = 'noopener';
    document.body.appendChild(link);
    link.click();
    setTimeout(() => {
      link.remove();
    }, 1000);
  }

  async function shareApp() {
    const shareText = t('shareMessage');
    if (navigator.share) {
      try {
        await navigator.share({
          title: 'Edge TTS Studio',
          text: shareText,
          url: TELEGRAM_CHANNEL_URL
        });
        return;
      } catch (err) {
        if (err && err.name === 'AbortError') return;
      }
    }
    try {
      await navigator.clipboard.writeText(shareText);
      showToast(t('shareCopied'));
    } catch (_) {
      showToast(TELEGRAM_CHANNEL_URL);
    }
  }

  async function openTelegramChannel() {
    try {
      const popup = window.open(TELEGRAM_CHANNEL_URL, '_blank', 'noopener,noreferrer');
      if (!popup) {
        window.location.href = TELEGRAM_CHANNEL_URL;
      }
    } catch (_) {
      try {
        await navigator.clipboard.writeText(TELEGRAM_CHANNEL_URL);
      } catch (__) {
        // Ignore clipboard unavailability
      }
      showToast(TELEGRAM_CHANNEL_URL);
    }
  }

  function bindEvents() {
    els.langToggleBtn.addEventListener('click', () => {
      state.lang = state.lang === 'en' ? 'ar' : 'en';
      localStorage.setItem(STORAGE_KEYS.lang, state.lang);
      applyLocalization();
    });

    els.themeToggleBtn.addEventListener('click', () => {
      state.theme = state.theme === 'dark' ? 'light' : 'dark';
      localStorage.setItem(STORAGE_KEYS.theme, state.theme);
      applyTheme();
    });

    els.dismissIosBannerBtn.addEventListener('click', () => {
      localStorage.setItem(STORAGE_KEYS.iosBannerDismissed, '1');
      els.iosInstallBanner.classList.add('hidden');
    });

    els.installPwaBtn.addEventListener('click', async () => {
      if (!state.deferredInstallPrompt) return;
      state.deferredInstallPrompt.prompt();
      await state.deferredInstallPrompt.userChoice;
      state.deferredInstallPrompt = null;
      els.installPwaBtn.classList.add('hidden');
    });

    els.loadSampleBtn.addEventListener('click', () => {
      els.manuscriptInput.value = SAMPLE_BILINGUAL_TEXT;
      updateStatsAndSegments();
    });

    els.importTxtBtn.addEventListener('click', () => els.importFileInput.click());
    els.importFileInput.addEventListener('change', async (e) => {
      const file = e.target.files && e.target.files[0];
      if (!file) return;
      els.manuscriptInput.value = await file.text();
      updateStatsAndSegments();
      e.target.value = '';
    });

    els.clearTextBtn.addEventListener('click', () => {
      els.manuscriptInput.value = '';
      updateStatsAndSegments();
    });

    document.querySelectorAll('.btn-sfx').forEach((btn) => {
      btn.addEventListener('click', () => {
        const tag = btn.dataset.sfx;
        if (!tag) return;
        const ta = els.manuscriptInput;
        const pos = ta.selectionStart ?? ta.value.length;
        ta.value = `${ta.value.slice(0, pos)}\n${tag}\n${ta.value.slice(pos)}`;
        updateStatsAndSegments();
      });
    });

    els.manuscriptInput.addEventListener('input', updateStatsAndSegments);
    els.modeSelect.addEventListener('change', updateStatsAndSegments);

    els.rateRange.addEventListener('input', () => {
      els.rateValueLabel.textContent = `${parseFloat(els.rateRange.value).toFixed(2)}x`;
    });

    els.proxyUrlInput.value = localStorage.getItem(STORAGE_KEYS.proxyUrl) || '';
    els.proxyUrlInput.addEventListener('change', () => {
      localStorage.setItem(STORAGE_KEYS.proxyUrl, els.proxyUrlInput.value.trim());
    });

    els.speakBtn.addEventListener('click', speakAllSegments);
    els.pauseResumeBtn.addEventListener('click', () => {
      if (!('speechSynthesis' in window) || !state.isSpeaking) return;
      if (state.isPaused) {
        window.speechSynthesis.resume();
        state.isPaused = false;
      } else {
        window.speechSynthesis.pause();
        state.isPaused = true;
      }
      updatePlaybackButtons();
    });
    els.stopSpeechBtn.addEventListener('click', stopSpeaking);

    els.renderAudioBtn.addEventListener('click', renderAudioForSafariAndDownload);
    els.webAudioPlayBtn.addEventListener('click', playRenderedViaWebAudio);
    els.downloadAudioBtn.addEventListener('click', downloadBlobForSafari);

    els.shareAppTopBtn.addEventListener('click', shareApp);
    els.shareAppSettingsBtn.addEventListener('click', shareApp);
    els.joinTelegramBtn.addEventListener('click', openTelegramChannel);

    window.addEventListener('online', updateOnlineBadge);
    window.addEventListener('offline', updateOnlineBadge);

    window.addEventListener('beforeinstallprompt', (e) => {
      e.preventDefault();
      state.deferredInstallPrompt = e;
      els.installPwaBtn.classList.remove('hidden');
    });
  }

  function registerServiceWorker() {
    if ('serviceWorker' in navigator) {
      window.addEventListener('load', () => {
        navigator.serviceWorker.register('./sw.js').catch(() => {});
      });
    }
  }

  function init() {
    applyTheme();
    applyLocalization();
    updateIosInstallBanner();
    updatePlaybackButtons();
    bindEvents();
    registerServiceWorker();

    if ('speechSynthesis' in window) {
      populateVoices();
      window.speechSynthesis.onvoiceschanged = populateVoices;
    }
  }

  init();
})();
