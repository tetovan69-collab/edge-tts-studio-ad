/**
 * Edge TTS Studio — Main PWA Controller
 * Connects UI, 4-Tab Navigation, Inspector, History, Diagnostics, Project Folders,
 * Auto-Tashkeel, OCR/Import, Web Audio DSP Mixing/Mastering, and Sleep Timer.
 */
(function () {
  'use strict';

  const Engine = window.StudioEngine;
  const Store = window.StudioStorage;
  const AudioMod = window.StudioAudio;
  const { t } = window.StudioI18n;

  const $ = (id) => document.getElementById(id);
  const esc = (s) =>
    String(s == null ? '' : s)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');

  const formatMmSs = (ms) => {
    const totalSec = Math.max(0, Math.floor((ms || 0) / 1000));
    const m = Math.floor(totalSec / 60);
    const s = totalSec % 60;
    return `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  };

  const formatBytes = (bytes) => {
    if (!bytes || bytes <= 0) return 'Live Stream';
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  };

  const ICONS = {
    play: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M8 5v14l11-7z"/></svg>',
    pause: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M6 19h4V5H6v14zm8-14v14h4V5h-4z"/></svg>',
    stop: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M6 6h12v12H6z"/></svg>',
    mic: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M7 18h2V6H7v12zm4 4h2V2h-2v20zm-8-8h2v-4H3v4zm12 4h2V6h-2v12zm4-8v4h2v-4h-2z"/></svg>',
    volUp: '<svg class="ui-icon-sm" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0014 7.97v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z"/></svg>',
    volOff: '<svg class="ui-icon-sm" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M16.5 12A4.5 4.5 0 0014 7.97v2.21l2.45 2.45c.03-.2.05-.41.05-.63zm2.5 0c0 .94-.2 1.82-.54 2.64l1.51 1.51A8.796 8.796 0 0021 12c0-4.28-2.99-7.86-7-8.77v2.06c2.89.86 5 3.54 5 6.71zM4.27 3L3 4.27 7.73 9H3v6h4l5 5v-6.73l4.25 4.25c-.67.52-1.42.93-2.25 1.18v2.06a8.99 8.99 0 003.69-1.81L19.73 21 21 19.73l-9-9L4.27 3zM12 4L9.91 6.09 12 8.18V4z"/></svg>',
    sun: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M6.76 4.84l-1.8-1.79-1.41 1.41 1.79 1.79 1.42-1.41zM4 10.5H1v2h3v-2zm9-9.95h-2V3.5h2V.55zm7.45 3.91l-1.41-1.41-1.79 1.79 1.41 1.41 1.79-1.79zm-3.21 13.7l1.79 1.8 1.41-1.41-1.8-1.79-1.4 1.4zM20 10.5v2h3v-2h-3zm-8-5c-3.31 0-6 2.69-6 6s2.69 6 6 6 6-2.69 6-6-2.69-6-6-6zm-1 16.95h2V19.5h-2v2.95zm-7.45-3.91l1.41 1.41 1.79-1.8-1.41-1.41-1.79 1.8z"/></svg>',
    moon: '<svg class="ui-icon" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12.34 2.02C6.59 1.82 2 6.42 2 12c0 5.52 4.48 10 10 10 3.71 0 6.93-2.02 8.66-5.02-7.51-.25-12.09-8.43-8.32-14.96z"/></svg>',
    wifiOn: '<svg class="ui-icon-sm" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3a4.237 4.237 0 00-6 0zm-4-4l2 2a7.074 7.074 0 0110 0l2-2C15.14 9.14 8.87 9.14 5 13z"/></svg>',
    wifiOff: '<svg class="ui-icon-sm" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M23.64 7c-.45-.34-4.93-4-11.64-4-1.5 0-2.89.19-4.15.48L18.18 13.8 23.64 7zm-6.6 8.22L3.27 1.44 2 2.72l2.05 2.06C1.91 5.76.59 6.82.36 7l11.63 14.49.01.01.01-.01 3.9-4.86 3.32 3.32 1.27-1.27-3.46-3.46z"/></svg>'
  };

  const appState = {
    prefs: Store.loadPreferences(),
    activeTab: 'studio',
    text: Engine.DEFAULT_MANUSCRIPT_TEXT,
    importedFileName: null,
    directionMode: Engine.TextDirectionMode.AUTO,
    isOnline: typeof navigator !== 'undefined' ? navigator.onLine !== false : true,
    tashkeelUndoText: null,
    lastTashkeelResultText: null,
    isTashkeeling: false,
    isImportingDoc: false,
    isScanningOcr: false,
    isGenerating: false,
    abortController: null,
    preview: null,
    inspectorViewMode: 'segments', // 'segments' | 'normalized'
    currentResult: null,
    bgmBlob: null,
    customSfxBlob: null,
    projects: [],
    folders: [],
    selectedFolderId: null,
    projectSearch: '',
    savedJobs: [],
    editingFolderId: null,
    selectedFolderColor: Engine.StudioFolderColorOptions[0].hex,
    movingProjectId: null,
    saveDialogTarget: null, // { type: 'audio' | 'srt', jobId, blob?, srtContent? }
    diagnosticReport: null,
    pendingProUnlockAction: null,
    pendingProUnlockFeature: null,
    proUnlockTickerId: null,
    isRemoteDisabled: false,
    hasBootstrappedStudio: false,
    remoteConfigTimerId: null
  };

  let toastTimer = null;
  function showToast(msg) {
    const el = $('toastBanner');
    if (!el) return;
    el.textContent = msg;
    el.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.add('hidden'), 3200);
  }

  // -------------------- Remote Kill Switch (/api/status + config.json) --------------------
  function activateRemoteKillSwitch(message, link) {
    appState.isRemoteDisabled = true;

    if (appState.abortController) {
      try {
        appState.abortController.abort();
      } catch (_) {}
    }
    try {
      player.stopAndUnload();
    } catch (_) {}
    if ('speechSynthesis' in window) {
      try {
        window.speechSynthesis.cancel();
      } catch (_) {}
    }
    try {
      closeAllModals();
    } catch (_) {}

    const splash = $('appSplashScreen');
    if (splash) splash.classList.add('hidden');

    const toast = $('toastBanner');
    if (toast) toast.classList.add('hidden');

    const shell = $('appShell');
    if (shell) {
      shell.classList.add('hidden');
      shell.setAttribute('aria-hidden', 'true');
    }

    const msgEl = $('remoteKillMessage');
    if (msgEl) {
      const cleanMsg = typeof message === 'string' && message.trim()
        ? message.trim()
        : 'التطبيق متوقف حالياً للصيانة.';
      msgEl.textContent = cleanMsg;
    }

    const linkEl = $('remoteKillLink');
    if (linkEl) {
      const cleanLink = typeof link === 'string' ? link.trim() : '';
      if (/^https?:\/\//i.test(cleanLink)) {
        linkEl.href = cleanLink;
        linkEl.classList.remove('hidden');
      } else {
        linkEl.removeAttribute('href');
        linkEl.classList.add('hidden');
      }
    }

    const overlay = $('remoteKillOverlay');
    if (overlay) {
      overlay.classList.remove('hidden');
    }
  }

  function deactivateRemoteKillSwitch() {
    const wasDisabled = appState.isRemoteDisabled;
    appState.isRemoteDisabled = false;

    const overlay = $('remoteKillOverlay');
    if (overlay) overlay.classList.add('hidden');

    const linkEl = $('remoteKillLink');
    if (linkEl) {
      linkEl.removeAttribute('href');
      linkEl.classList.add('hidden');
    }

    const shell = $('appShell');
    if (shell) {
      shell.classList.remove('hidden');
      shell.removeAttribute('aria-hidden');
    }

    if (wasDisabled && !appState.hasBootstrappedStudio) {
      window.location.reload();
    }
  }

  async function fetchNoCacheJson(url) {
    try {
      const response = await fetch(url, {
        method: 'GET',
        cache: 'no-store',
        headers: {
          'Cache-Control': 'no-cache, no-store, must-revalidate',
          Pragma: 'no-cache'
        }
      });
      if (!response.ok) return null;
      return await response.json();
    } catch (_) {
      return null;
    }
  }

  async function checkRemoteConfigStatus() {
    try {
      const bust = Date.now();
      const [statusData, configData] = await Promise.all([
        fetchNoCacheJson(`./api/status?_=${bust}`),
        fetchNoCacheJson(`./config.json?_=${bust}`)
      ]);

      if (statusData && statusData.maintenance === true) {
        activateRemoteKillSwitch(statusData.message, statusData.link);
        return false;
      }

      if (configData && (configData.enabled === false || configData.maintenance === true)) {
        activateRemoteKillSwitch(configData.message, configData.link);
        return false;
      }

      if (appState.isRemoteDisabled) {
        deactivateRemoteKillSwitch();
      }
      return true;
    } catch (_) {
      return !appState.isRemoteDisabled;
    }
  }

  function bindRemoteKillSwitchListeners() {
    const retryBtn = $('btnRetryRemoteConfig');
    if (retryBtn && !retryBtn.dataset.boundRemote) {
      retryBtn.dataset.boundRemote = '1';
      retryBtn.addEventListener('click', async () => {
        retryBtn.disabled = true;
        try {
          await checkRemoteConfigStatus();
        } finally {
          retryBtn.disabled = false;
        }
      });
    }

    if (!appState.remoteConfigTimerId) {
      window.addEventListener('focus', () => {
        checkRemoteConfigStatus();
      });
      document.addEventListener('visibilitychange', () => {
        if (!document.hidden) {
          checkRemoteConfigStatus();
        }
      });
      appState.remoteConfigTimerId = setInterval(() => {
        checkRemoteConfigStatus();
      }, 60 * 1000);
    }
  }

  // -------------------- Audio Player Controller --------------------
  const player = new AudioMod.StudioAudioPlayerController((ps) => renderPlayerState(ps));

  function renderPlayerState(ps) {
    $('playPauseIconHost').innerHTML = ps.isPlaying ? ICONS.pause : ICONS.play;
    $('playerCurrentTime').textContent = formatMmSs(ps.currentPositionMs);
    $('playerTotalTime').textContent = formatMmSs(ps.durationMs);
    const scrubber = $('playerScrubber');
    if (ps.durationMs > 0) {
      scrubber.value = String(Math.round((ps.currentPositionMs / ps.durationMs) * 1000));
    } else {
      scrubber.value = '0';
    }
    $('btnMuteToggle').innerHTML = ps.isMuted || ps.volume === 0 ? ICONS.volOff : ICONS.volUp;
    $('playerVolumeSlider').value = String(Math.round(ps.volume * 100));

    document.querySelectorAll('#speedPillsRow .speed-pill').forEach((btn) => {
      const spd = parseFloat(btn.dataset.speed);
      btn.classList.toggle('active', Math.abs(spd - ps.playbackSpeed) < 0.02);
    });

    // Sleep timer badge & sheet state
    const countdown = AudioMod.StudioAudioPlayerController.formatSleepCountdown(ps.sleepTimerRemainingMs);
    const isSleep = ps.sleepTimerMode !== 'off';
    $('sleepTimerBtnLabel').textContent = isSleep
      ? `${countdown}`
      : t(appState.prefs.uiLang, 'sleepTimerBtn');
    $('btnOpenSleepTimer').classList.toggle('active', isSleep);

    $('sleepActiveBanner').classList.toggle('hidden', !isSleep);
    $('btnCancelSleepTimer').classList.toggle('hidden', !isSleep);
    if (isSleep) {
      $('sleepModalCountdown').textContent = countdown;
      $('sleepActiveStatusTitle').textContent =
        ps.sleepTimerMode === 'end_of_track'
          ? t(appState.prefs.uiLang, 'sleepActiveEnd')
          : t(appState.prefs.uiLang, 'sleepActiveDuration');
      $('sleepFadingSub').classList.toggle('hidden', !ps.isSleepTimerFadingOut);
    }
    document.querySelectorAll('#sleepPresetButtons [data-sleep-min]').forEach((btn) => {
      const m = parseInt(btn.dataset.sleepMin, 10);
      btn.classList.toggle('active', ps.sleepTimerMode === 'fixed' && ps.sleepTimerMinutes === m);
    });
    $('btnSleepEndOfTrack').classList.toggle('active', ps.sleepTimerMode === 'end_of_track');
  }

  // -------------------- Localization & Theme Application --------------------
  function applyThemeAndLocalization() {
    const lang = appState.prefs.uiLang === 'ar' ? 'ar' : 'en';
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
    document.documentElement.setAttribute('data-theme', appState.prefs.theme === 'light' ? 'light' : 'dark');
    $('themeIconGlyph').innerHTML = appState.prefs.theme === 'light' ? ICONS.moon : ICONS.sun;

    document.querySelectorAll('[data-i18n]').forEach((el) => {
      const key = el.getAttribute('data-i18n');
      if (key) el.textContent = t(lang, key);
    });
    $('langToggleText').textContent = t(lang, 'langToggle');
    $('manuscriptInput').placeholder = t(lang, 'manuscriptPlaceholder');
    $('projectSearchInput').placeholder = t(lang, 'searchHint');
    $('rateValueLabel').textContent = t(
      lang,
      'rateLabelFmt',
      `${appState.prefs.ratePercent >= 0 ? '+' : ''}${appState.prefs.ratePercent}%`
    );
    $('bgmVolumeLabel').textContent = t(lang, 'bgmVolumeFmt', appState.prefs.bgmVolumePercent);
    $('mixBgmBtnText').textContent = t(lang, 'bgmMixBtnFmt', appState.prefs.bgmVolumePercent);
    $('maxSilenceLabel').textContent = t(
      lang,
      'maxSilenceLabelFmt',
      (appState.prefs.maxSilenceMs / 1000).toFixed(2)
    );
    if (!appState.isGenerating) {
      $('generateCtaIcon').innerHTML = ICONS.mic;
    }
    renderOnlineState();
    renderSfxChips();
    refreshTextAndPreview();
    renderInspector();
    renderSavedJobs();
    renderDiagnosticsReport();
    updateProUnlockUi();
  }

  function renderOnlineState() {
    const online = appState.isOnline;
    const lang = appState.prefs.uiLang;
    const heroNet = $('heroNetBadge');
    heroNet.textContent = online
      ? lang === 'ar' ? '● متصل' : '● Online'
      : lang === 'ar' ? '● غير متصل' : '● Offline';
    heroNet.classList.toggle('offline', !online);

    const strip = $('tipsNetStrip');
    strip.className = `status-strip ${online ? 'status-strip-online' : 'status-strip-offline'}`;
    $('tipsNetIcon').innerHTML = online ? ICONS.wifiOn : ICONS.wifiOff;
    $('tipsNetText').textContent = t(lang, online ? 'tipsInternetOnline' : 'tipsInternetOffline');
  }

  // -------------------- Text Stats, Preview & SFX Chips --------------------
  function renderSfxChips() {
    const isAr = appState.prefs.uiLang === 'ar';
    const row = $('sfxChipsRow');
    row.innerHTML = '';
    Engine.SfxCatalog.quickInsertPresets.forEach((preset) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'sfx-tag-chip';
      const tagText = isAr ? preset.primaryTag : preset.englishTag;
      const labelText = isAr ? preset.labelAr : preset.labelEn;
      btn.textContent = `+ ${labelText} ${tagText}`;
      btn.title = tagText;
      btn.addEventListener('click', () => insertTextAtCursor(tagText));
      row.appendChild(btn);
    });
  }

  function insertTextAtCursor(insertion) {
    const ta = $('manuscriptInput');
    const val = ta.value;
    const start = ta.selectionStart != null ? ta.selectionStart : val.length;
    const end = ta.selectionEnd != null ? ta.selectionEnd : val.length;
    const needsLeadSpace = start > 0 && !/\s/.test(val[start - 1]);
    const needsTrailSpace = end < val.length && !/\s/.test(val[end]);
    const finalInsert = `${needsLeadSpace ? ' ' : ''}${insertion}${needsTrailSpace ? ' ' : ''}`;
    ta.value = val.slice(0, start) + finalInsert + val.slice(end);
    const nextPos = start + finalInsert.length;
    ta.focus();
    ta.setSelectionRange(nextPos, nextPos);
    onManuscriptChanged(ta.value);
  }

  function onManuscriptChanged(newText) {
    appState.text = newText;
    if (newText !== appState.lastTashkeelResultText) {
      appState.lastTashkeelResultText = null;
    }
    refreshTextAndPreview();
    if (appState.activeTab === 'inspector') renderInspector();
  }

  function refreshTextAndPreview() {
    const lang = appState.prefs.uiLang;
    const stats = Engine.computeTextStats(appState.text, appState.directionMode, lang);
    const preview = Engine.BilingualSegmenter.buildPreview(
      appState.text,
      appState.prefs.mode,
      appState.prefs.pacing,
      appState.prefs.arabicVoice,
      appState.prefs.englishVoice
    );
    appState.preview = preview;

    $('languageStatsLabel').textContent = stats.languageLabel;
    $('btnCycleDir').textContent = appState.directionMode;
    $('manuscriptInput').dir = stats.isRtl ? 'rtl' : 'ltr';
    $('footerStatsText').textContent = t(lang, 'footerStatsFmt', stats.words, stats.estimatedPages, stats.chars);
    $('footerStatsText').style.color = stats.exceedsRecommendedPages ? 'var(--tertiary)' : '';
    const playableCount = preview.segments.filter((s) => s.isPlayableAudio).length;
    $('footerChunksBadge').textContent = t(lang, 'footerChunksFmt', playableCount);

    const pagesBadge = $('tipsPagesBadge');
    pagesBadge.textContent = t(lang, 'tipsPagesFmt', stats.estimatedPages);
    pagesBadge.classList.toggle('warn', stats.exceedsRecommendedPages);

    const longWarn = $('tipsLongTextAlert');
    longWarn.classList.toggle('hidden', !stats.exceedsRecommendedPages);
    if (stats.exceedsRecommendedPages) {
      $('tipsLongTitle').textContent = t(lang, 'tipsLongWarningTitle', stats.estimatedPages);
      $('tipsLongDesc').textContent = t(lang, 'tipsLongWarningBody', stats.recommendedStages);
    }

    const collapsedWarn = $('tipsCollapsedWarning');
    const showCollapsedWarn = !appState.prefs.tipsBannerExpanded && stats.exceedsRecommendedPages;
    collapsedWarn.classList.toggle('hidden', !showCollapsedWarn);
    if (showCollapsedWarn) {
      $('tipsCollapsedWarningText').textContent = t(
        lang,
        'tipsLongWarningCompact',
        stats.estimatedPages,
        stats.recommendedStages
      );
    }

    const filePill = $('importedFilePill');
    if (appState.importedFileName) {
      filePill.classList.remove('hidden');
      $('importedFileNameText').textContent = t(lang, 'importedFileBadgeFmt', appState.importedFileName);
    } else {
      filePill.classList.add('hidden');
    }
  }

  // -------------------- Settings UI Sync --------------------
  function syncSettingsUi() {
    const p = appState.prefs;
    $('tipsBody').classList.toggle('hidden', !p.tipsBannerExpanded);
    $('tipsChevron').classList.toggle('rotated', Boolean(p.tipsBannerExpanded));
    $('btnToggleTips').setAttribute('aria-expanded', p.tipsBannerExpanded ? 'true' : 'false');
    refreshTextAndPreview();

    document.querySelectorAll('#engineSelectorList [data-engine]').forEach((b) => {
      b.classList.toggle('active', b.dataset.engine === p.enginePreference);
    });
    document.querySelectorAll('#modeSelectorGrid [data-mode]').forEach((b) => {
      b.classList.toggle('active', b.dataset.mode === p.mode);
    });
    $('pacingSectionBlock').classList.toggle('hidden', p.mode !== Engine.TtsMode.STRUCTURED_MEDICAL);
    document.querySelectorAll('#pacingSelectorGrid [data-pacing]').forEach((b) => {
      b.classList.toggle('active', b.dataset.pacing === p.pacing);
    });

    const arVoiceObj = Engine.CatalogVoices.arabicVoices.find((v) => v.id === p.arabicVoice) || Engine.CatalogVoices.arabicVoices[0];
    const enVoiceObj = Engine.CatalogVoices.englishVoices.find((v) => v.id === p.englishVoice) || Engine.CatalogVoices.englishVoices[0];
    $('selectedArabicVoiceName').textContent = `${arVoiceObj.flag} ${arVoiceObj.name}`;
    $('selectedEnglishVoiceName').textContent = `${enVoiceObj.flag} ${enVoiceObj.name}`;

    $('rateSlider').value = String(p.ratePercent);
    $('rateValueLabel').textContent = t(p.uiLang, 'rateLabelFmt', `${p.ratePercent >= 0 ? '+' : ''}${p.ratePercent}%`);

    $('chkAutoFallback').checked = Boolean(p.autoVoiceFallback);
    document.querySelectorAll('#retriesChipGroup [data-retries]').forEach((b) => {
      b.classList.toggle('active', parseInt(b.dataset.retries, 10) === p.maxRetries);
    });
    document.querySelectorAll('#concurrencyChipGroup [data-concurrency]').forEach((b) => {
      b.classList.toggle('active', parseInt(b.dataset.concurrency, 10) === p.concurrency);
    });
    $('edgeProxyUrlInput').value = p.edgeProxyUrl || '';

    $('chkAutoTashkeelBefore').checked = Boolean(p.autoTashkeelBeforeTts);
    $('chkSilenceRemover').checked = Boolean(p.autoSilenceRemoverEnabled);
    $('silenceControlsSub').classList.toggle('hidden', !p.autoSilenceRemoverEnabled);
    $('maxSilenceSlider').value = String(p.maxSilenceMs);
    $('maxSilenceLabel').textContent = t(p.uiLang, 'maxSilenceLabelFmt', (p.maxSilenceMs / 1000).toFixed(2));
    document.querySelectorAll('#silencePresetsRow [data-silence]').forEach((b) => {
      b.classList.toggle('active', parseInt(b.dataset.silence, 10) === p.maxSilenceMs);
    });

    $('chkStudioMastering').checked = Boolean(p.studioMasteringEnabled);
    $('masteringLevelGrid').classList.toggle('hidden', !p.studioMasteringEnabled);
    document.querySelectorAll('#masteringLevelGrid [data-mastering]').forEach((b) => {
      b.classList.toggle('active', b.dataset.mastering === p.masteringLevel);
    });

    // BGM & Custom SFX labels
    const canMixCurrent = Boolean(appState.currentResult && (appState.currentResult.dryPcm || appState.currentResult.finalBlob));
    if (p.bgmTrackName && appState.bgmBlob) {
      $('bgmTrackLabel').textContent = p.bgmTrackName;
      $('btnClearBgm').classList.remove('hidden');
      $('btnMixBgmNow').classList.toggle('hidden', !canMixCurrent);
    } else {
      $('bgmTrackLabel').textContent = t(p.uiLang, 'bgmNoTrack');
      $('btnClearBgm').classList.add('hidden');
      $('btnMixBgmNow').classList.add('hidden');
    }
    $('bgmVolumeSlider').value = String(p.bgmVolumePercent);
    $('bgmVolumeLabel').textContent = t(p.uiLang, 'bgmVolumeFmt', p.bgmVolumePercent);
    $('mixBgmBtnText').textContent = t(p.uiLang, 'bgmMixBtnFmt', p.bgmVolumePercent);

    if (p.customSfxName && appState.customSfxBlob) {
      $('customSfxNameLabel').textContent = t(p.uiLang, 'sfxCustomBound', p.customSfxName);
      $('customSfxNameLabel').classList.remove('hidden');
      $('btnClearCustomSfx').classList.remove('hidden');
    } else {
      $('customSfxNameLabel').classList.add('hidden');
      $('btnClearCustomSfx').classList.add('hidden');
    }
    if ($('accSpeedSummaryPill')) {
      $('accSpeedSummaryPill').textContent = `${p.ratePercent >= 0 ? '+' : ''}${p.ratePercent}%`;
    }
    if ($('accSfxSummaryPill')) {
      $('accSfxSummaryPill').textContent = p.customSfxName && appState.customSfxBlob ? '★ SFX' : 'SFX';
    }
    if ($('accBgmSummaryPill')) {
      $('accBgmSummaryPill').textContent =
        p.bgmTrackName && appState.bgmBlob ? `♪ ${p.bgmVolumePercent}%` : `${p.bgmVolumePercent}%`;
    }
    if ($('accMasteringSummaryPill')) {
      $('accMasteringSummaryPill').textContent = p.studioMasteringEnabled
        ? p.masteringLevel === 'podcast_boost'
          ? 'BOOST'
          : 'EQ'
        : 'OFF';
    }
    updateProUnlockUi();
  }

  // -------------------- Pro Feature 2-Hour Ad Unlock System --------------------
  const PRO_UNLOCK_STORAGE_KEY = 'edge_tts_pro_unlock_until_v1';

  function getProUnlockDurationMs() {
    const cfg = window.STUDIO_AD_CONFIG;
    const ms = cfg && Number(cfg.unlockDurationMs);
    return Number.isFinite(ms) && ms > 0 ? ms : 2 * 60 * 60 * 1000;
  }

  function getProUnlockRemainingMs() {
    try {
      const raw = localStorage.getItem(PRO_UNLOCK_STORAGE_KEY);
      if (!raw) return 0;
      const until = Number(raw);
      if (!Number.isFinite(until)) {
        localStorage.removeItem(PRO_UNLOCK_STORAGE_KEY);
        return 0;
      }
      const rem = until - Date.now();
      if (rem <= 0) {
        localStorage.removeItem(PRO_UNLOCK_STORAGE_KEY);
        return 0;
      }
      return rem;
    } catch (_) {
      return 0;
    }
  }

  function isProUnlocked() {
    return getProUnlockRemainingMs() > 0;
  }

  function formatProCountdown(ms) {
    const totalSec = Math.max(0, Math.floor(ms / 1000));
    const h = Math.floor(totalSec / 3600);
    const m = Math.floor((totalSec % 3600) / 60);
    const s = totalSec % 60;
    return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
  }

  function updateProUnlockUi() {
    const lang = appState.prefs.uiLang;
    const rem = getProUnlockRemainingMs();
    const unlocked = rem > 0;
    const badgeLabel = unlocked ? `✓ ${formatProCountdown(rem)}` : t(lang, 'proLockedBadge');

    ['srtProBadge', 'podcastBoostProBadge'].forEach((id) => {
      const el = $(id);
      if (!el) return;
      el.textContent = badgeLabel;
      el.classList.toggle('unlocked', unlocked);
    });

    document.querySelectorAll('.dynamic-srt-badge').forEach((el) => {
      el.textContent = unlocked ? '✓' : 'PRO';
      el.classList.toggle('unlocked', unlocked);
    });
  }

  function ensureProUnlockTicker() {
    if (appState.proUnlockTickerId) {
      clearInterval(appState.proUnlockTickerId);
      appState.proUnlockTickerId = null;
    }
    if (!isProUnlocked()) return;
    appState.proUnlockTickerId = setInterval(() => {
      if (!isProUnlocked()) {
        clearInterval(appState.proUnlockTickerId);
        appState.proUnlockTickerId = null;
        if (appState.prefs.masteringLevel === 'podcast_boost') {
          appState.prefs = { ...appState.prefs, masteringLevel: 'standard' };
          Store.savePreferences(appState.prefs);
          syncSettingsUi();
        }
        updateProUnlockUi();
        showToast(t(appState.prefs.uiLang, 'proExpiredToast'));
      } else {
        updateProUnlockUi();
      }
    }, 1000);
  }

  function grantProUnlockTwoHours() {
    const expiresAt = Date.now() + getProUnlockDurationMs();
    try {
      localStorage.setItem(PRO_UNLOCK_STORAGE_KEY, String(expiresAt));
    } catch (_) {}
    updateProUnlockUi();
    ensureProUnlockTicker();
    return expiresAt;
  }

  function openProUnlockModal(featureKey, onUnlocked) {
    const lang = appState.prefs.uiLang;
    appState.pendingProUnlockFeature = featureKey;
    appState.pendingProUnlockAction = typeof onUnlocked === 'function' ? onUnlocked : null;
    const labelKey = featureKey === 'srt' ? 'proUnlockFeatureSrt' : 'proUnlockFeaturePodcast';
    $('proUnlockFeatureName').textContent = t(lang, labelKey);
    openModal('proUnlockModal');
  }

  function requireProUnlock(featureKey, onUnlocked) {
    if (isProUnlocked()) {
      return Promise.resolve(typeof onUnlocked === 'function' ? onUnlocked() : undefined);
    }
    openProUnlockModal(featureKey, onUnlocked);
    return Promise.resolve(false);
  }

  function updatePrefs(patch) {
    appState.prefs = { ...appState.prefs, ...patch };
    Store.savePreferences(appState.prefs);
    syncSettingsUi();
  }

  // -------------------- Tab Navigation --------------------
  function switchTab(tabName) {
    appState.activeTab = tabName;
    document.querySelectorAll('.tab-panel').forEach((p) => p.classList.toggle('active', p.id === `tab-${tabName}`));
    document.querySelectorAll('[data-tab]').forEach((b) => b.classList.toggle('active', b.dataset.tab === tabName));
    if (tabName === 'inspector') renderInspector();
    if (tabName === 'history') renderSavedJobs();
  }

  // -------------------- Modals Helper --------------------
  function openModal(modalId) {
    $('modalBackdrop').classList.remove('hidden');
    $(modalId).classList.remove('hidden');
  }
  function closeModal(modalId) {
    $(modalId).classList.add('hidden');
    if (modalId === 'proUnlockModal') {
      appState.pendingProUnlockAction = null;
      appState.pendingProUnlockFeature = null;
    }
    const anyOpen = document.querySelector('.sheet-modal:not(.hidden), .center-modal:not(.hidden)');
    if (!anyOpen) $('modalBackdrop').classList.add('hidden');
  }
  function closeAllModals() {
    document.querySelectorAll('.sheet-modal, .center-modal').forEach((m) => m.classList.add('hidden'));
    $('modalBackdrop').classList.add('hidden');
    appState.pendingProUnlockAction = null;
    appState.pendingProUnlockFeature = null;
  }

  // -------------------- Auto-Tashkeel Action --------------------
  async function runAutoTashkeel({ silentIfNoArabic = false } = {}) {
    const raw = appState.text;
    if (!raw.trim()) {
      if (!silentIfNoArabic) showToast(appState.prefs.uiLang === 'ar' ? 'أدخل نصاً أولاً' : 'Please enter text first.');
      return null;
    }
    if (!Engine.ArabicTashkeelProcessor.containsArabic(raw)) {
      if (!silentIfNoArabic) showToast(appState.prefs.uiLang === 'ar' ? 'لا يوجد نص عربي للتشكيل' : 'No Arabic text detected.');
      return null;
    }
    if (appState.isTashkeeling) return null;

    appState.isTashkeeling = true;
    $('tashkeelErrorBanner').classList.add('hidden');
    $('tashkeelProgressWrap').classList.remove('hidden');
    $('btnAutoTashkeel').disabled = true;
    $('tashkeelBtnSpinner').classList.remove('hidden');
    $('tashkeelBtnIcon').classList.add('hidden');

    try {
      const res = await Engine.ArabicTashkeelProcessor.diacritizeWithSmartRouting(raw, {
        isOnline: appState.isOnline,
        onProgress: (done, total) => {
          const pct = total > 0 ? Math.round((done / total) * 100) : 100;
          $('tashkeelProgressBar').style.width = `${pct}%`;
          $('tashkeelProgressLabel').textContent = `${done} / ${total}`;
        }
      });
      appState.tashkeelUndoText = raw;
      appState.lastTashkeelResultText = res.text;
      $('manuscriptInput').value = res.text;
      appState.text = res.text;
      $('btnUndoTashkeel').classList.remove('hidden');
      refreshTextAndPreview();
      showToast(
        appState.prefs.uiLang === 'ar'
          ? `تم تشكيل النص (${res.engine === 'mishkal' ? 'مشكال' : 'محلي'})`
          : `Text diacritized (${res.engine})`
      );
      return res.text;
    } catch (err) {
      $('tashkeelErrorText').textContent = err.message || 'Auto-Tashkeel failed';
      $('tashkeelErrorBanner').classList.remove('hidden');
      return null;
    } finally {
      appState.isTashkeeling = false;
      $('btnAutoTashkeel').disabled = false;
      $('tashkeelBtnSpinner').classList.add('hidden');
      $('tashkeelBtnIcon').classList.remove('hidden');
      setTimeout(() => $('tashkeelProgressWrap').classList.add('hidden'), 600);
    }
  }

  // -------------------- Document Import & Image OCR --------------------
  function setDocImportProgress(visible, pct = 0, label = '') {
    const wrap = $('docImportProgressWrap');
    wrap.classList.toggle('hidden', !visible);
    $('docImportProgressBar').style.width = `${Math.max(0, Math.min(100, pct))}%`;
    $('docImportProgressLabel').textContent = label || `${Math.round(pct)}%`;
  }

  async function handleDocumentImport(file) {
    if (!file || appState.isImportingDoc) return;
    const lang = appState.prefs.uiLang;
    const name = file.name || 'document';
    const ext = name.split('.').pop().toLowerCase();

    appState.isImportingDoc = true;
    $('btnImportFile').disabled = true;
    $('importBtnSpinner').classList.remove('hidden');
    $('importBtnIcon').classList.add('hidden');
    $('importBtnLabel').textContent = t(lang, 'importingLabel');
    setDocImportProgress(true, 18, name);

    try {
      let extracted = '';
      if (ext === 'docx') {
        const buf = await file.arrayBuffer();
        setDocImportProgress(true, 60, 'DOCX');
        extracted = await Engine.extractDocxFromBuffer(buf);
      } else if (ext === 'pdf') {
        const ab = await file.arrayBuffer();
        setDocImportProgress(true, 30, 'PDF');
        let usedPdfJs = false;
        if (appState.isOnline && typeof window.pdfjsLib === 'undefined') {
          try {
            await loadScriptOnce('https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.min.js');
          } catch (_) {
            // Fall through to pure-JS PDF fallback
          }
        }
        if (window.pdfjsLib) {
          try {
            usedPdfJs = true;
            window.pdfjsLib.GlobalWorkerOptions.workerSrc =
              'https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js';
            const doc = await window.pdfjsLib.getDocument({
              data: ab.slice(0),
              cMapUrl: 'https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/cmaps/',
              cMapPacked: true
            }).promise;
            const pages = [];
            for (let p = 1; p <= doc.numPages; p++) {
              const page = await doc.getPage(p);
              const tc = await page.getTextContent();
              pages.push(tc.items.map((it) => it.str).join(' '));
              setDocImportProgress(true, 30 + Math.round((p / doc.numPages) * 65), `${p}/${doc.numPages}`);
            }
            extracted = Engine.cleanExtractedText(pages.join('\n\n'));
          } catch (pdfErr) {
            if (pdfErr && (pdfErr.name === 'PasswordException' || /password/i.test(pdfErr.message || ''))) {
              throw new Error(t(lang, 'pdfEncryptedErr'));
            }
            usedPdfJs = false;
          }
        }
        if (!usedPdfJs) {
          setDocImportProgress(true, 65, 'PDF Local');
          try {
            extracted = await Engine.extractPdfTextFallback(ab);
          } catch (fbErr) {
            if (fbErr && fbErr.message === 'ENCRYPTED_PDF') {
              throw new Error(t(lang, 'pdfEncryptedErr'));
            }
            throw fbErr;
          }
        }
        if (!extracted) {
          throw new Error(t(lang, 'pdfEmptyScanHint'));
        }
      } else {
        extracted = Engine.cleanExtractedText(await file.text());
      }

      if (!extracted) {
        throw new Error(lang === 'ar' ? 'الملف فارغ أو لا يحتوي على نص.' : 'Selected file contained no extractable text.');
      }

      appState.importedFileName = name;
      appState.tashkeelUndoText = null;
      $('btnUndoTashkeel').classList.add('hidden');
      $('manuscriptInput').value = extracted;
      onManuscriptChanged(extracted);
      setDocImportProgress(true, 100, '100%');
      showToast(`${name} (${extracted.length} chars)`);
    } catch (err) {
      showToast(err.message || 'Import failed');
    } finally {
      appState.isImportingDoc = false;
      $('btnImportFile').disabled = false;
      $('importBtnSpinner').classList.add('hidden');
      $('importBtnIcon').classList.remove('hidden');
      $('importBtnLabel').textContent = t(appState.prefs.uiLang, 'importBtn');
      setTimeout(() => setDocImportProgress(false), 500);
    }
  }

  async function handleOcrImage(file) {
    if (!file || appState.isScanningOcr) return;
    const lang = appState.prefs.uiLang;

    appState.isScanningOcr = true;
    $('btnScanOcr').disabled = true;
    $('ocrBtnSpinner').classList.remove('hidden');
    $('ocrBtnIcon').classList.add('hidden');
    $('ocrBtnLabel').textContent = t(lang, 'scanningOcrLabel');
    setDocImportProgress(true, 15, 'OCR');

    try {
      let recognized = '';
      // Tier 1: Native Chrome/Android Shape Detection TextDetector API if available
      if (typeof window.TextDetector === 'function') {
        let bmp = null;
        try {
          const detector = new window.TextDetector();
          bmp = await createImageBitmap(file);
          const blocks = await detector.detect(bmp);
          recognized = blocks.map((b) => b.rawValue).join('\n').trim();
        } catch (_) {
          recognized = '';
        } finally {
          if (bmp && typeof bmp.close === 'function') {
            try { bmp.close(); } catch (_) {}
          }
        }
      }

      // Tier 2: Tesseract.js when online
      if (!recognized) {
        if (!appState.isOnline) {
          throw new Error(lang === 'ar' ? 'المسح الضوئي يحتاج اتصالاً بالإنترنت أو محرك متصفح مدعوم.' : 'OCR requires internet connection for Tesseract engine.');
        }
        if (typeof window.Tesseract === 'undefined') {
          setDocImportProgress(true, 25, 'Tesseract');
          await loadScriptOnce('https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/tesseract.min.js');
        }
        const res = await window.Tesseract.recognize(file, 'ara+eng', {
          logger: (m) => {
            if (m && typeof m.progress === 'number') {
              const pct = Math.round(25 + m.progress * 75);
              setDocImportProgress(true, pct, `${pct}%`);
            }
          }
        });
        recognized = (res && res.data && res.data.text ? res.data.text : '').trim();
      }

      if (!recognized) {
        throw new Error(lang === 'ar' ? 'لم يتم اكتشاف نص داخل الصورة.' : 'No text detected in image.');
      }

      const cur = $('manuscriptInput').value.trim();
      const updated = !cur || cur === Engine.DEFAULT_MANUSCRIPT_TEXT || cur === Engine.PresetsCatalog[0].content ? recognized : `${cur}\n\n${recognized}`;
      appState.importedFileName = file.name || 'OCR Scan';
      appState.tashkeelUndoText = null;
      $('btnUndoTashkeel').classList.add('hidden');
      $('manuscriptInput').value = updated;
      onManuscriptChanged(updated);
      setDocImportProgress(true, 100, '100%');
      showToast(lang === 'ar' ? `تم استخراج ${recognized.length} حرفاً` : `Scanned ${recognized.length} characters`);
    } catch (err) {
      showToast(err.message || 'OCR failed');
    } finally {
      appState.isScanningOcr = false;
      $('btnScanOcr').disabled = false;
      $('ocrBtnSpinner').classList.add('hidden');
      $('ocrBtnIcon').classList.remove('hidden');
      $('ocrBtnLabel').textContent = t(appState.prefs.uiLang, 'scanBtn');
      setTimeout(() => setDocImportProgress(false), 500);
    }
  }

  function loadScriptOnce(src) {
    return new Promise((resolve, reject) => {
      if (document.querySelector(`script[src="${src}"]`)) { resolve(); return; }
      const s = document.createElement('script');
      s.src = src;
      s.async = true;
      s.onload = resolve;
      s.onerror = () => reject(new Error(`Failed to load ${src}`));
      document.head.appendChild(s);
    });
  }

  // -------------------- Synthesis Orchestration --------------------
  async function startOrCancelSynthesis(resumeJob = null) {
    if (appState.isGenerating) {
      if (appState.abortController) appState.abortController.abort();
      return;
    }

    // Unlock SpeechSynthesis & AudioContext synchronously inside click user-gesture
    AudioMod.unlockSpeechSynthesis();

    if (appState.prefs.autoTashkeelBeforeTts && Engine.ArabicTashkeelProcessor.containsArabic(appState.text) && appState.text !== appState.lastTashkeelResultText) {
      await runAutoTashkeel({ silentIfNoArabic: true });
    }

    refreshTextAndPreview();
    const preview = appState.preview;
    const playable = preview.segments.filter((s) => s.isPlayableAudio);
    if (playable.length === 0) {
      showToast(appState.prefs.uiLang === 'ar' ? 'لا يوجد نص أو مؤثر قابل للتشغيل.' : 'No speakable segments found.');
      return;
    }

    const jobId = (resumeJob && resumeJob.jobId) || (crypto.randomUUID ? crypto.randomUUID() : `job_${Date.now()}`);
    appState.isGenerating = true;
    appState.abortController = new AbortController();
    $('btnGenerateMain').classList.add('cancelling');
    $('generateCtaIcon').innerHTML = ICONS.stop;
    $('generateCtaText').textContent = t(appState.prefs.uiLang, 'cancelCta');

    const progressCard = $('progressCard');
    progressCard.classList.remove('hidden');
    $('progressSpinner').classList.remove('hidden');
    $('btnProgressCancel').classList.remove('hidden');
    $('btnProgressDismiss').classList.add('hidden');

    const renderProgress = (prog) => {
      $('progressStageTitle').textContent = prog.stage.toUpperCase();
      $('progressStageLabel').textContent = prog.label || '';
      $('progressPercentBadge').textContent = `${prog.percent}%`;
      $('progressElapsedText').textContent = `${prog.elapsedSeconds.toFixed(1)}s`;
      $('synthesisProgressBar').style.width = `${prog.percent}%`;
      const list = $('chunkProgressList');
      list.innerHTML = (prog.chunkStates || [])
        .map((c) => `<div class="chunk-row"><span>#${c.index + 1} · ${esc(c.language.toUpperCase())}</span><span class="flex-1" style="margin:0 8px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(c.preview)}</span><span class="mono-pill">${esc(c.status)}</span></div>`)
        .join('');
    };

    try {
      const outcome = await AudioMod.runResilientBatchSynthesis({
        preview,
        mode: appState.prefs.mode,
        pacing: appState.prefs.pacing,
        enginePreference: appState.prefs.enginePreference,
        arabicVoice: appState.prefs.arabicVoice,
        englishVoice: appState.prefs.englishVoice,
        ratePercent: appState.prefs.ratePercent,
        concurrency: appState.prefs.concurrency,
        maxRetries: appState.prefs.maxRetries,
        autoSilenceRemoverEnabled: appState.prefs.autoSilenceRemoverEnabled,
        maxSilenceMs: appState.prefs.maxSilenceMs,
        studioMasteringEnabled: appState.prefs.studioMasteringEnabled,
        masteringLevelKey: appState.prefs.masteringLevel,
        bgmBlob: appState.bgmBlob,
        bgmVolumePercent: appState.prefs.bgmVolumePercent,
        customSfxBlob: appState.customSfxBlob,
        edgeProxyUrl: appState.prefs.edgeProxyUrl,
        signal: appState.abortController.signal,
        onProgress: renderProgress
      });

      const stats = Engine.computeTextStats(appState.text, appState.directionMode, appState.prefs.uiLang);
      let resultObj;

      if (outcome.mode === 'wav_buffer') {
        resultObj = {
          jobId,
          mode: 'buffer',
          dryPcm: outcome.dryPcm,
          dryBlob: outcome.dryBlob,
          finalBlob: outcome.finalBlob,
          fileSizeBytes: outcome.sizeBytes,
          durationSeconds: outcome.durationSeconds,
          totalChunks: outcome.totalChunks,
          elapsedSeconds: outcome.elapsedSeconds,
          wordsProcessed: stats.words,
          charsProcessed: stats.chars,
          engineUsed: outcome.engineUsed,
          hasBackgroundMusicMix: outcome.hasBackgroundMusicMix,
          subtitleCues: outcome.subtitleCues,
          srtContent: Engine.SubtitleGenerator.toSrtContent(outcome.subtitleCues)
        };
        player.loadBlob(resultObj.finalBlob, resultObj.durationSeconds, false);
        $('playerReadyTitle').textContent = t(appState.prefs.uiLang, 'playerReadyWav');
      } else {
        // Browser Neural SpeechSynthesis + Web Audio SFX fallback
        player.loadLiveSpeechSegments(playable, { ...appState.prefs }, appState.customSfxBlob, true);
        const estDurSec = Math.max(1, player.state.durationMs / 1000);
        const timed = playable.map((s) => ({
          segmentIndex: s.index,
          text: s.text,
          durationMs: s.isSfx ? (s.sfxId === 'pause' ? 1500 : 500) : Math.max(900, Math.round((s.wordCount || 3) * 420)),
          isSfx: Boolean(s.isSfx)
        }));
        const cues = Engine.SubtitleGenerator.buildSubtitleCues(timed, 120);
        resultObj = {
          jobId,
          mode: 'live',
          dryPcm: null,
          finalBlob: null,
          fileSizeBytes: 0,
          durationSeconds: estDurSec,
          totalChunks: playable.length,
          elapsedSeconds: 0.2,
          wordsProcessed: stats.words,
          charsProcessed: stats.chars,
          engineUsed: 'Browser Bilingual Web Speech (Auto ar-SA/ar-EG & en-US)',
          hasBackgroundMusicMix: false,
          subtitleCues: cues,
          srtContent: Engine.SubtitleGenerator.toSrtContent(cues)
        };
        $('playerReadyTitle').textContent = t(appState.prefs.uiLang, 'playerReadyLive');
        renderProgress({
          stage: 'completed',
          label: appState.prefs.uiLang === 'ar'
            ? 'تشغيل النطق المباشر التلقائي نشط (العربية ar-SA/ar-EG والإنجليزية en-US)'
            : 'Browser Bilingual Playback Active (Auto-detected ar-SA/ar-EG & en-US)',
          percent: 100,
          elapsedSeconds: 0.2,
          chunkStates: playable.map((s) => ({
            index: s.index,
            status: 'done',
            language: s.isSfx ? 'sfx' : s.language,
            preview: s.text.slice(0, 60)
          }))
        });
      }

      appState.currentResult = resultObj;
      showLoadedResultInPlayer(resultObj);
      await persistCompletedJobAndProject(jobId, resultObj);
      syncSettingsUi();
    } catch (err) {
      const cancelled = err.name === 'AbortError';
      $('progressStageTitle').textContent = t(appState.prefs.uiLang, cancelled ? 'progressCancelled' : 'progressFailed');
      $('progressStageLabel').textContent = err.message || '';
      await Store.upsertSavedJob({
        jobId,
        status: cancelled ? 'CANCELLED' : 'FAILED',
        createdAt: Date.now(),
        updatedAt: Date.now(),
        textPreview: appState.text.trim().slice(0, 120),
        fullText: appState.text,
        modeKey: appState.prefs.mode,
        pacingKey: appState.prefs.pacing,
        arabicVoice: appState.prefs.arabicVoice,
        englishVoice: appState.prefs.englishVoice,
        ratePercent: appState.prefs.ratePercent,
        completedChunks: 0,
        skippedChunks: 0,
        totalChunks: playable.length,
        fileSizeBytes: 0,
        durationSeconds: 0,
        canResume: true,
        errorMessage: err.message
      });
      await loadStoredCollections();
    } finally {
      appState.isGenerating = false;
      appState.abortController = null;
      $('btnGenerateMain').classList.remove('cancelling');
      $('generateCtaIcon').innerHTML = ICONS.mic;
      $('generateCtaText').textContent = t(appState.prefs.uiLang, 'generateCta');
      $('progressSpinner').classList.add('hidden');
      $('btnProgressCancel').classList.add('hidden');
      $('btnProgressDismiss').classList.remove('hidden');
    }
  }

  function showLoadedResultInPlayer(res) {
    $('playerCard').classList.remove('hidden');
    $('playerMetaSubtitle').textContent = `${res.engineUsed} · ${res.totalChunks} chunks · ${formatBytes(res.fileSizeBytes)}`;
    $('metricDurationVal').textContent = formatMmSs(res.durationSeconds * 1000);
    $('metricRenderVal').textContent = `${(res.elapsedSeconds || 0).toFixed(1)}s`;
    $('metricWordsVal').textContent = String(res.wordsProcessed || 0);
    $('btnPlayerSave').disabled = !res.finalBlob;
    $('btnPlayerShare').disabled = !res.finalBlob;
    $('btnPlayerSrt').disabled = !res.srtContent;
  }

  async function reapplyBgmAndMasteringOnBuffer() {
    const cur = appState.currentResult;
    if (!cur) return;
    if (!cur.dryPcm && cur.finalBlob) {
      try {
        cur.dryPcm = await AudioMod.decodeAudioBlobToPcm16(cur.finalBlob, AudioMod.DEFAULT_SAMPLE_RATE);
      } catch (_) {
        return;
      }
    }
    if (!cur.dryPcm) return;
    try {
      let bgmPcm = null;
      if (appState.bgmBlob && appState.prefs.bgmVolumePercent > 0) {
        bgmPcm = await AudioMod.decodeAudioBlobToPcm16(appState.bgmBlob, AudioMod.DEFAULT_SAMPLE_RATE);
      }
      const post = AudioMod.applyPostProcessingPipeline({
        dryPcm: cur.dryPcm,
        bgmPcm,
        bgmVolumePercent: appState.prefs.bgmVolumePercent,
        studioMasteringEnabled: appState.prefs.studioMasteringEnabled,
        masteringLevelKey: appState.prefs.masteringLevel
      });
      const baseEngine = cur.engineUsed.split(' + BGM')[0].split(' + Mastered')[0];
      let eng = baseEngine;
      if (post.hasBackgroundMusicMix) eng += ` + BGM (${appState.prefs.bgmVolumePercent}%)`;
      if (appState.prefs.studioMasteringEnabled) eng += ` + Mastered (${appState.prefs.masteringLevel})`;

      cur.finalBlob = post.blob;
      cur.fileSizeBytes = post.sizeBytes;
      cur.durationSeconds = post.durationSeconds;
      cur.hasBackgroundMusicMix = post.hasBackgroundMusicMix;
      cur.engineUsed = eng;

      player.loadBlob(cur.finalBlob, cur.durationSeconds, false);
      showLoadedResultInPlayer(cur);
      await Store.updateProjectFields(cur.jobId, {
        audioBlob: cur.finalBlob,
        fileSizeBytes: cur.fileSizeBytes,
        durationSeconds: cur.durationSeconds,
        engineUsed: cur.engineUsed
      });
      await loadStoredCollections();
      showToast(appState.prefs.uiLang === 'ar' ? 'تم تطبيق المعالجة الصوتية بنجاح' : 'Audio post-processing applied');
    } catch (err) {
      showToast(err.message || 'Audio remix failed');
    }
  }

  async function persistCompletedJobAndProject(jobId, res) {
    const now = Date.now();
    const firstLine = (appState.text.trim().split('\n')[0] || 'Untitled Project').slice(0, 60);
    await Store.upsertProject({
      id: jobId,
      title: firstLine,
      fullText: appState.text,
      createdAt: now,
      updatedAt: now,
      wordCount: res.wordsProcessed,
      folderId: appState.selectedFolderId,
      modeKey: appState.prefs.mode,
      pacingKey: appState.prefs.pacing,
      arabicVoice: appState.prefs.arabicVoice,
      englishVoice: appState.prefs.englishVoice,
      ratePercent: appState.prefs.ratePercent,
      durationSeconds: res.durationSeconds,
      fileSizeBytes: res.fileSizeBytes,
      engineUsed: res.engineUsed,
      srtContent: res.srtContent,
      audioBlob: res.finalBlob
    });

    await Store.upsertSavedJob({
      jobId,
      status: 'COMPLETED',
      createdAt: now,
      updatedAt: now,
      textPreview: appState.text.trim().slice(0, 140),
      fullText: appState.text,
      modeKey: appState.prefs.mode,
      pacingKey: appState.prefs.pacing,
      arabicVoice: appState.prefs.arabicVoice,
      englishVoice: appState.prefs.englishVoice,
      ratePercent: appState.prefs.ratePercent,
      completedChunks: res.totalChunks,
      skippedChunks: 0,
      totalChunks: res.totalChunks,
      fileSizeBytes: res.fileSizeBytes,
      durationSeconds: res.durationSeconds,
      canResume: false,
      engineUsed: res.engineUsed,
      hasBackgroundMusicMix: res.hasBackgroundMusicMix,
      srtContent: res.srtContent,
      audioBlob: res.finalBlob
    });

    await loadStoredCollections();
  }

  // -------------------- Inspector Renderer --------------------
  function renderInspector() {
    const container = $('inspectorContent');
    const lang = appState.prefs.uiLang;
    const prev = appState.preview;
    if (!appState.text.trim() || !prev) {
      container.innerHTML = `<div class="card" style="text-align:center;padding:32px;"><h3>${esc(t(lang, 'inspectorEmptyTitle'))}</h3><p class="subtext-xs">${esc(t(lang, 'inspectorEmptySub'))}</p></div>`;
      return;
    }

    const st = prev.completenessStats;
    const rulesHtml = prev.logs.length
      ? prev.logs.map((l) => `<div class="chunk-row"><strong>${esc(l.rule)}</strong><span class="subtext-xs">${esc(l.desc)}</span></div>`).join('')
      : `<p class="subtext-xs">${esc(t(lang, 'rulesNone'))}</p>`;

    const bodyHtml =
      appState.inspectorViewMode === 'normalized'
        ? `<div class="card"><pre style="white-space:pre-wrap;margin:0;font-family:inherit;line-height:1.6;">${esc(prev.normalizedText)}</pre></div>`
        : prev.segments
            .map((seg) => {
              const cls = seg.isSfx ? 'sfx' : seg.language === 'ar' ? 'ar' : 'en';
              const statusTxt = seg.isSfx
                ? t(lang, 'statusSfx')
                : seg.isSpeakable
                  ? t(lang, 'statusSpeakable')
                  : t(lang, 'statusSkipped');
              return `<div class="segment-card ${seg.isSfx ? 'sfx' : ''}">
                <div class="segment-meta-row">
                  <div style="display:flex;gap:6px;align-items:center;">
                    <span class="lang-badge ${cls}">#${seg.index + 1} · ${seg.isSfx ? 'SFX' : seg.language.toUpperCase()}</span>
                    ${seg.segmentType !== 'text' ? `<span class="mono-pill">${esc(seg.segmentType)}</span>` : ''}
                  </div>
                  <span class="subtext-xs">${esc(seg.isSfx ? (lang === 'ar' ? seg.voice : seg.sfxLabelEn) : seg.voice)}</span>
                </div>
                <div dir="auto" style="font-size:0.9rem;line-height:1.5;">${esc(seg.text)}</div>
                <div class="segment-meta-row subtext-xs">
                  <span>${seg.wordCount} w · ${seg.charCount} ch · L${seg.lineNumber || '-'}</span>
                  <span>${esc(statusTxt)}</span>
                </div>
              </div>`;
            })
            .join('');

    container.innerHTML = `
      <div class="card">
        <div class="card-header-row">
          <h2 class="card-title">${esc(t(lang, 'auditTitle'))}</h2>
          <span class="mono-pill">${st.completenessPercentage.toFixed(1)}%</span>
        </div>
        <div class="audit-grid">
          <div class="metric-tile"><span class="metric-lbl">${esc(t(lang, 'auditLines'))}</span><strong class="metric-val mono-text">${st.meaningfulLines}</strong></div>
          <div class="metric-tile"><span class="metric-lbl">${esc(t(lang, 'auditChunks'))}</span><strong class="metric-val mono-text">${st.totalChunksGenerated}</strong></div>
          <div class="metric-tile"><span class="metric-lbl">${esc(t(lang, 'auditSpeakable'))}</span><strong class="metric-val mono-text">${st.speakableChunksCount}</strong></div>
          <div class="metric-tile"><span class="metric-lbl">${esc(t(lang, 'auditSfx'))}</span><strong class="metric-val mono-text">${st.sfxChunksCount}</strong></div>
          <div class="metric-tile"><span class="metric-lbl">${esc(t(lang, 'auditSkipped'))}</span><strong class="metric-val mono-text">${st.skippedChunksCount}</strong></div>
        </div>
      </div>
      <div class="card">
        <h3 class="card-title-sm">${esc(t(lang, 'rulesTitle'))}</h3>
        <div style="display:flex;flex-direction:column;gap:6px;">${rulesHtml}</div>
      </div>
      <div class="action-bar">
        <button type="button" class="chip-btn ${appState.inspectorViewMode === 'segments' ? 'active' : ''}" id="btnInspSegments">${esc(t(lang, 'filterSegments'))} (${prev.segments.length})</button>
        <button type="button" class="chip-btn ${appState.inspectorViewMode === 'normalized' ? 'active' : ''}" id="btnInspNormalized">${esc(t(lang, 'filterNormalized'))}</button>
      </div>
      ${bodyHtml}
    `;

    $('btnInspSegments').addEventListener('click', () => {
      appState.inspectorViewMode = 'segments';
      renderInspector();
    });
    $('btnInspNormalized').addEventListener('click', () => {
      appState.inspectorViewMode = 'normalized';
      renderInspector();
    });
  }

  // -------------------- History Tab (Saved Synthesis Jobs) --------------------
  function replaySavedTextLive(job) {
    AudioMod.unlockSpeechSynthesis();
    const fullText = job.fullText || '';
    const preview = Engine.BilingualSegmenter.buildPreview(
      fullText,
      job.modeKey || appState.prefs.mode,
      job.pacingKey || appState.prefs.pacing,
      job.arabicVoice || appState.prefs.arabicVoice,
      job.englishVoice || appState.prefs.englishVoice
    );
    const playable = preview.segments.filter((s) => s.isPlayableAudio);
    if (!playable.length) return;
    player.loadLiveSpeechSegments(
      playable,
      {
        mode: job.modeKey || appState.prefs.mode,
        pacing: job.pacingKey || appState.prefs.pacing,
        arabicVoice: job.arabicVoice || appState.prefs.arabicVoice,
        englishVoice: job.englishVoice || appState.prefs.englishVoice,
        ratePercent: job.ratePercent != null ? job.ratePercent : appState.prefs.ratePercent
      },
      appState.customSfxBlob,
      true
    );
    const estDur = Math.max(1, player.state.durationMs / 1000);
    appState.currentResult = {
      jobId: job.jobId,
      mode: 'live',
      dryPcm: null,
      finalBlob: null,
      fileSizeBytes: 0,
      durationSeconds: estDur,
      totalChunks: playable.length,
      elapsedSeconds: 0,
      wordsProcessed: fullText.trim().split(/\s+/).filter(Boolean).length,
      engineUsed: job.engineUsed || 'Browser Neural + Phonetic',
      srtContent: job.srtContent
    };
    $('playerReadyTitle').textContent = t(appState.prefs.uiLang, 'playerReadyLive');
    showLoadedResultInPlayer(appState.currentResult);
    syncSettingsUi();
    renderSavedJobs();
    switchTab('studio');
  }

  function renderSavedJobs() {
    const list = $('savedJobsContainer');
    const lang = appState.prefs.uiLang;
    if (!appState.savedJobs.length) {
      list.innerHTML = `<div style="text-align:center;padding:28px 16px;"><h3>${esc(t(lang, 'historyEmptyTitle'))}</h3><p class="subtext-xs">${esc(t(lang, 'historyEmptySub'))}</p></div>`;
      return;
    }

    const activeJobId = appState.currentResult ? appState.currentResult.jobId : null;
    list.innerHTML = appState.savedJobs
      .map((job) => {
        const dt = new Date(job.updatedAt || job.createdAt).toLocaleString();
        const hasBlob = Boolean(job.audioBlob);
        const canLiveReplay = !hasBlob && job.status === 'COMPLETED' && Boolean(job.fullText && job.fullText.trim());
        const isActive = activeJobId === job.jobId;
        return `<div class="job-card ${isActive ? 'active-job' : ''}" data-job-id="${esc(job.jobId)}">
          <div class="card-header-row">
            <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
              <span class="mono-pill">${esc(job.status)}</span>
              ${isActive ? `<span class="mono-pill" style="background:var(--secondary-container);color:var(--on-secondary-container);">${esc(t(lang, 'activeJobBadge'))}</span>` : ''}
            </div>
            <span class="subtext-xs mono-text">${esc(dt)}</span>
          </div>
          <div dir="auto" style="font-size:0.86rem;">${esc(job.textPreview)}</div>
          <div class="subtext-xs mono-text">${esc(job.engineUsed || '')} · ${job.completedChunks}/${job.totalChunks} chunks · ${formatMmSs((job.durationSeconds || 0) * 1000)} · ${formatBytes(job.fileSizeBytes)}</div>
          <div class="job-actions-row">
            ${hasBlob ? `<button type="button" class="chip-btn chip-btn-primary" data-job-act="play">${ICONS.play} ${esc(t(lang, 'actionPlay'))}</button>` : ''}
            ${canLiveReplay ? `<button type="button" class="chip-btn chip-btn-primary" data-job-act="replayLive">${ICONS.play} ${esc(t(lang, 'actionLiveReplay'))}</button>` : ''}
            ${hasBlob ? `<button type="button" class="chip-btn" data-job-act="save">${esc(t(lang, 'playerSaveBtn'))}</button>` : ''}
            ${job.srtContent ? `<button type="button" class="chip-btn" data-job-act="srt">SRT <span class="pro-badge dynamic-srt-badge ${isProUnlocked() ? 'unlocked' : ''}">${isProUnlocked() ? '✓' : 'PRO'}</span></button>` : ''}
            <button type="button" class="chip-btn" data-job-act="load">${esc(t(lang, 'actionLoadText'))}</button>
            ${job.canResume ? `<button type="button" class="chip-btn" data-job-act="resume">${esc(t(lang, 'actionResume'))}</button>` : ''}
            <button type="button" class="chip-btn chip-btn-danger" data-job-act="delete">${esc(t(lang, 'actionDelete'))}</button>
          </div>
        </div>`;
      })
      .join('');

    list.querySelectorAll('[data-job-act]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const jobId = btn.closest('[data-job-id]').dataset.jobId;
        const job = appState.savedJobs.find((j) => j.jobId === jobId);
        if (!job) return;
        const act = btn.dataset.jobAct;
        if (act === 'play' && job.audioBlob) {
          let decodedDry = null;
          try {
            decodedDry = await AudioMod.decodeAudioBlobToPcm16(job.audioBlob, AudioMod.DEFAULT_SAMPLE_RATE);
          } catch (_) {}
          appState.currentResult = {
            jobId: job.jobId,
            mode: 'buffer',
            dryPcm: decodedDry,
            finalBlob: job.audioBlob,
            fileSizeBytes: job.fileSizeBytes,
            durationSeconds: job.durationSeconds,
            totalChunks: job.completedChunks,
            elapsedSeconds: 0,
            wordsProcessed: (job.fullText || '').trim().split(/\s+/).filter(Boolean).length,
            engineUsed: job.engineUsed,
            srtContent: job.srtContent
          };
          player.loadBlob(job.audioBlob, job.durationSeconds, true);
          $('playerReadyTitle').textContent = t(appState.prefs.uiLang, 'playerReadyWav');
          showLoadedResultInPlayer(appState.currentResult);
          syncSettingsUi();
          renderSavedJobs();
          switchTab('studio');
        } else if (act === 'replayLive') {
          replaySavedTextLive(job);
        } else if (act === 'save' && job.audioBlob) {
          openSaveDialog('audio', job.jobId, job.audioBlob);
        } else if (act === 'srt' && job.srtContent) {
          requireProUnlock('srt', () => openSaveDialog('srt', job.jobId, null, job.srtContent));
        } else if (act === 'load') {
          appState.tashkeelUndoText = null;
          $('btnUndoTashkeel').classList.add('hidden');
          $('manuscriptInput').value = job.fullText;
          onManuscriptChanged(job.fullText);
          switchTab('studio');
        } else if (act === 'resume') {
          appState.tashkeelUndoText = null;
          $('btnUndoTashkeel').classList.add('hidden');
          $('manuscriptInput').value = job.fullText;
          onManuscriptChanged(job.fullText);
          switchTab('studio');
          startOrCancelSynthesis(job);
        } else if (act === 'delete') {
          if (appState.currentResult && appState.currentResult.jobId === job.jobId) {
            player.stopAndUnload();
            appState.currentResult = null;
            $('playerCard').classList.add('hidden');
          }
          await Store.deleteSavedJob(job.jobId);
          await loadStoredCollections();
        }
      });
    });
  }

  // -------------------- Diagnostics (Live Neural Health Probe) --------------------
  async function runDiagnosticsProbe() {
    $('btnRunDiagnostics').disabled = true;
    $('diagRunBtnText').textContent = t(appState.prefs.uiLang, 'diagRunning');
    const checks = [];

    // 1. SpeechSynthesis Voices Probe
    const t1 = performance.now();
    const voices = await AudioMod.waitForBrowserVoices(1200);
    const arVoices = voices.filter((v) => (v.lang || '').replace(/_/g, '-').toLowerCase().startsWith('ar')).length;
    const enVoices = voices.filter((v) => (v.lang || '').replace(/_/g, '-').toLowerCase().startsWith('en')).length;
    const bestAr = AudioMod.matchBrowserVoice('ar', appState.prefs.arabicVoice);
    checks.push({
      name: 'Browser SpeechSynthesis Neural Voices',
      status: voices.length > 0 && arVoices > 0 && enVoices > 0 ? 'PASS' : voices.length > 0 ? 'WARN' : 'FAIL',
      latencyMs: Math.round(performance.now() - t1),
      message: `${voices.length} total (${arVoices} Arabic, ${enVoices} English${bestAr ? ` · Best AR: ${bestAr.name} [${bestAr.lang}]` : ''})`
    });

    // 2. Web Audio DSP & Mastering Benchmark
    const t2 = performance.now();
    try {
      const dummyPcm = AudioMod.generateBuiltInSfxPcm16('ding', 24000);
      const trimmed = AudioMod.SilenceTrimmer.trimLongSilences(dummyPcm, 300);
      const mastered = AudioMod.AudioMasteringEngine.masterPcm16(trimmed, Engine.MasteringLevel.STANDARD);
      const wav = AudioMod.encodeWavFromPcm16(mastered);
      checks.push({
        name: 'Web Audio PCM16 DSP & Mastering',
        status: wav.byteLength > 44 ? 'PASS' : 'FAIL',
        latencyMs: Math.round(performance.now() - t2),
        message: `Generated, trimmed & mastered ${wav.byteLength} WAV bytes`
      });
    } catch (e) {
      checks.push({
        name: 'Web Audio PCM16 DSP & Mastering',
        status: 'FAIL',
        latencyMs: Math.round(performance.now() - t2),
        message: e.message
      });
    }

    // 3. IndexedDB Persistence Probe
    const t3 = performance.now();
    try {
      await Store.getAllFolders();
      checks.push({
        name: 'IndexedDB Persistent Storage',
        status: 'PASS',
        latencyMs: Math.round(performance.now() - t3),
        message: `Connected (${appState.projects.length} projects, ${appState.folders.length} folders, ${appState.savedJobs.length} jobs)`
      });
    } catch (e) {
      checks.push({
        name: 'IndexedDB Persistent Storage',
        status: 'FAIL',
        latencyMs: Math.round(performance.now() - t3),
        message: e.message
      });
    }

    // 4. Local Arabic Tashkeel Engine Probe
    const t4 = performance.now();
    const diacritized = Engine.LocalArabicTashkeelEngine.diacritizeChunk('العلم نور في القلب');
    checks.push({
      name: 'Arabic Auto-Tashkeel Engine',
      status: /[\u064B-\u0652]/.test(diacritized) ? 'PASS' : 'WARN',
      latencyMs: Math.round(performance.now() - t4),
      message: `Offline diacritizer ready ("${diacritized}")`
    });

    // 5. Vercel Serverless (/api/tts), Custom Proxy & Edge WebSocket Tier Probe
    const t5 = performance.now();
    const proxyUrl = (appState.prefs.edgeProxyUrl || '').trim();
    if (!appState.isOnline) {
      checks.push({
        name: 'Vercel Edge Proxy & Cloud Tier',
        status: 'WARN',
        latencyMs: 0,
        message: 'Offline mode active; bilingual Web Speech (ar-SA/en-US) & offline Tashkeel active'
      });
    } else {
      const targetProxy = proxyUrl || AudioMod.getDefaultSameOriginProxyUrl();
      const proxyRes = targetProxy ? await AudioMod.probeEdgeProxy(targetProxy, 4500) : { ok: false, reason: 'No HTTP host' };
      if (proxyRes.ok) {
        checks.push({
          name: proxyUrl ? 'Configured Edge TTS Proxy' : 'Vercel Edge Neural Proxy (/api/tts)',
          status: 'PASS',
          latencyMs: Math.round(performance.now() - t5),
          message: `Online (${proxyRes.data?.service || 'edge-tts-proxy'} · Azure Arabic & English WAV export ready)`
        });
      } else {
        try {
          const testPcm = await AudioMod.synthesizeViaEdgeWebSocket({
            text: 'OK',
            voice: 'en-US-JennyNeural',
            ratePercent: 0,
            timeoutMs: 4500
          });
          checks.push({
            name: 'Edge Neural WebSocket Endpoint',
            status: testPcm && testPcm.samples.length > 0 ? 'PASS' : 'WARN',
            latencyMs: Math.round(performance.now() - t5),
            message: 'Direct Edge Neural WebSocket reachable (WAV export ready)'
          });
        } catch (wsErr) {
          checks.push({
            name: 'Vercel Edge Proxy & Cloud Tier',
            status: 'WARN',
            latencyMs: Math.round(performance.now() - t5),
            message: `Proxy unavailable (${proxyRes.reason || wsErr.message}); bilingual Web Speech (ar-SA/ar-EG & en-US) active`
          });
        }
      }
    }

    const overall = checks.some((c) => c.status === 'FAIL')
      ? 'FAIL'
      : checks.some((c) => c.status === 'WARN')
        ? 'WARN'
        : 'PASS';

    appState.diagnosticReport = { overall, checks };
    renderDiagnosticsReport();
    $('btnRunDiagnostics').disabled = false;
    $('diagRunBtnText').textContent = t(appState.prefs.uiLang, 'diagRunBtn');
  }

  function renderDiagnosticsReport() {
    const rep = appState.diagnosticReport;
    const container = $('diagnosticsReportContainer');
    const lang = appState.prefs.uiLang;
    if (!rep) {
      container.innerHTML = `<div class="card" style="text-align:center;padding:24px;"><p class="subtext-xs">${esc(t(lang, 'diagEmptyReady'))}</p></div>`;
      return;
    }
    const cls = rep.overall === 'PASS' ? 'status-strip-online' : rep.overall === 'WARN' ? 'status-strip-warn' : 'status-strip-offline';
    container.innerHTML = `
      <div class="card">
        <div class="status-strip ${cls}">
          <strong>${esc(rep.overall === 'PASS' ? 'ALL CHECKS PASSED' : rep.overall === 'WARN' ? 'WARNINGS DETECTED' : 'CONNECTIVITY / ENGINE ISSUE')}</strong>
          <span class="mono-text">${rep.checks.length} probes</span>
        </div>
        ${rep.checks
          .map((c) => `<div class="diag-check-card">
            <div class="card-header-row">
              <strong>${esc(c.name)}</strong>
              <span class="mono-pill">${esc(c.status)} · ${c.latencyMs}ms</span>
            </div>
            <p class="subtext-xs">${esc(c.message)}</p>
          </div>`)
          .join('')}
      </div>
    `;
  }

  // -------------------- Project History Bottom Sheet & Subject Folders --------------------
  async function loadStoredCollections() {
    const [projects, folders, jobs] = await Promise.all([
      Store.getAllProjects(),
      Store.getAllFolders(),
      Store.getAllSavedJobs()
    ]);
    appState.projects = projects;
    appState.folders = folders;
    appState.savedJobs = jobs;
    if (appState.selectedFolderId && !folders.some((f) => f.id === appState.selectedFolderId)) {
      appState.selectedFolderId = null;
    }

    const badge = $('projectHistoryBadge');
    badge.textContent = String(projects.length);
    badge.classList.toggle('hidden', projects.length === 0);
    renderSavedJobs();
    if (!$('projectHistoryModal').classList.contains('hidden')) {
      renderProjectHistoryModal();
    }
  }

  function renderProjectHistoryModal() {
    const lang = appState.prefs.uiLang;
    $('sheetProjectCount').textContent = String(appState.projects.length);

    // Folder counts
    const counts = {};
    appState.projects.forEach((p) => {
      const k = p.folderId || '__none';
      counts[k] = (counts[k] || 0) + 1;
    });

    const bar = $('foldersBar');
    bar.innerHTML = '';
    const allChip = document.createElement('button');
    allChip.type = 'button';
    allChip.className = `folder-chip ${appState.selectedFolderId === null ? 'active' : ''}`;
    allChip.textContent = `📁 ${t(lang, 'folderAll')} (${appState.projects.length})`;
    allChip.addEventListener('click', () => {
      appState.selectedFolderId = null;
      renderProjectHistoryModal();
    });
    bar.appendChild(allChip);

    appState.folders.forEach((f) => {
      const chip = document.createElement('button');
      chip.type = 'button';
      chip.className = `folder-chip ${appState.selectedFolderId === f.id ? 'active' : ''}`;
      chip.innerHTML = `<span class="folder-dot" style="background:${esc(f.colorHex)}"></span><span>${esc(f.name)} (${counts[f.id] || 0})</span>`;
      chip.addEventListener('click', () => {
        appState.selectedFolderId = f.id;
        renderProjectHistoryModal();
      });
      bar.appendChild(chip);
    });

    const newChip = document.createElement('button');
    newChip.type = 'button';
    newChip.className = 'folder-chip';
    newChip.textContent = `+ ${t(lang, 'folderNew')}`;
    newChip.addEventListener('click', () => openFolderEditor(null));
    bar.appendChild(newChip);

    // Selected Folder Management Strip
    const selectedFolder = appState.folders.find((f) => f.id === appState.selectedFolderId);
    const strip = $('selectedFolderBar');
    if (selectedFolder) {
      strip.classList.remove('hidden');
      strip.style.borderColor = selectedFolder.colorHex;
      strip.innerHTML = `
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="folder-dot" style="background:${esc(selectedFolder.colorHex)}"></span>
          <strong>${esc(selectedFolder.name)} (${counts[selectedFolder.id] || 0})</strong>
        </div>
        <div style="display:flex;gap:6px;">
          <button type="button" class="chip-btn" id="btnRenameSelectedFolder">${esc(t(lang, 'folderRename'))}</button>
          <button type="button" class="chip-btn chip-btn-danger" id="btnDeleteSelectedFolder">${esc(t(lang, 'folderDelete'))}</button>
        </div>
      `;
      $('btnRenameSelectedFolder').addEventListener('click', () => openFolderEditor(selectedFolder));
      $('btnDeleteSelectedFolder').addEventListener('click', async () => {
        if (!window.confirm(t(lang, 'deleteFolderTitle', selectedFolder.name) + '\n' + t(lang, 'deleteFolderBody'))) return;
        await Store.deleteFolderKeepingProjects(selectedFolder.id);
        await loadStoredCollections();
      });
    } else {
      strip.classList.add('hidden');
    }

    // Filter projects
    const q = appState.projectSearch.trim().toLowerCase();
    $('btnClearProjectSearch').classList.toggle('hidden', !appState.projectSearch);
    const filtered = appState.projects.filter((p) => {
      if (appState.selectedFolderId !== null && p.folderId !== appState.selectedFolderId) return false;
      if (!q) return true;
      return (p.title || '').toLowerCase().includes(q) || (p.fullText || '').toLowerCase().includes(q);
    });

    const listEl = $('projectHistoryList');
    if (!filtered.length) {
      const hasProjectsAtAll = appState.projects.length > 0;
      const emptyTitle = t(lang, hasProjectsAtAll ? 'projectsFilteredEmptyTitle' : 'projectsEmptyTitle');
      const emptySub = t(lang, hasProjectsAtAll ? 'projectsFilteredEmptySub' : 'projectsEmptySub');
      listEl.innerHTML = `<div style="text-align:center;padding:24px;">
        <h3>${esc(emptyTitle)}</h3>
        <p class="subtext-xs" style="margin-bottom:10px;">${esc(emptySub)}</p>
        ${hasProjectsAtAll && q ? `<button type="button" class="chip-btn chip-btn-primary" id="btnResetFilteredSearch">${esc(t(lang, 'clearSearchBtn'))}</button>` : ''}
      </div>`;
      const resetBtn = $('btnResetFilteredSearch');
      if (resetBtn) {
        resetBtn.addEventListener('click', () => {
          appState.projectSearch = '';
          $('projectSearchInput').value = '';
          renderProjectHistoryModal();
        });
      }
      return;
    }

    listEl.innerHTML = filtered
      .map((p) => {
        const folder = appState.folders.find((f) => f.id === p.folderId);
        const dt = new Date(p.createdAt).toLocaleString();
        return `<div class="job-card" data-project-id="${esc(p.id)}">
          <div class="card-header-row">
            <strong dir="auto" style="flex:1;">${esc(p.title)}</strong>
            <button type="button" class="chip-btn" data-proj-act="move">
              ${folder ? `<span class="folder-dot" style="background:${esc(folder.colorHex)}"></span> ${esc(folder.name)}` : esc(t(lang, 'folderUncategorized'))}
            </button>
          </div>
          <div class="subtext-xs mono-text">${esc(dt)} · ${p.wordCount || 0} words · ${formatBytes(p.fileSizeBytes)}</div>
          <p class="subtext-xs" dir="auto" style="display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;">${esc(p.fullText)}</p>
          <div class="job-actions-row">
            <button type="button" class="chip-btn chip-btn-primary" data-proj-act="open">${esc(t(lang, 'actionOpenEditor'))}</button>
            ${p.audioBlob ? `<button type="button" class="chip-btn" data-proj-act="exportAudio">${esc(t(lang, 'actionExportAudio'))}</button>` : ''}
            ${p.srtContent ? `<button type="button" class="chip-btn" data-proj-act="exportSrt">SRT <span class="pro-badge dynamic-srt-badge ${isProUnlocked() ? 'unlocked' : ''}">${isProUnlocked() ? '✓' : 'PRO'}</span></button>` : ''}
            <button type="button" class="chip-btn" data-proj-act="move">${esc(t(lang, 'actionMoveFolder'))}</button>
            <button type="button" class="chip-btn chip-btn-danger" data-proj-act="delete">${esc(t(lang, 'actionDelete'))}</button>
          </div>
        </div>`;
      })
      .join('');

    listEl.querySelectorAll('[data-proj-act]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const pid = btn.closest('[data-project-id]').dataset.projectId;
        const proj = appState.projects.find((p) => p.id === pid);
        if (!proj) return;
        const act = btn.dataset.projAct;
        if (act === 'open') {
          appState.tashkeelUndoText = null;
          $('btnUndoTashkeel').classList.add('hidden');
          $('manuscriptInput').value = proj.fullText;
          onManuscriptChanged(proj.fullText);
          if (proj.audioBlob) {
            let decodedDry = null;
            try {
              decodedDry = await AudioMod.decodeAudioBlobToPcm16(proj.audioBlob, AudioMod.DEFAULT_SAMPLE_RATE);
            } catch (_) {}
            appState.currentResult = {
              jobId: proj.id,
              mode: 'buffer',
              dryPcm: decodedDry,
              finalBlob: proj.audioBlob,
              fileSizeBytes: proj.fileSizeBytes,
              durationSeconds: proj.durationSeconds,
              totalChunks: 1,
              wordsProcessed: proj.wordCount,
              engineUsed: proj.engineUsed || 'Saved Project',
              srtContent: proj.srtContent
            };
            player.loadBlob(proj.audioBlob, proj.durationSeconds, false);
            $('playerReadyTitle').textContent = t(appState.prefs.uiLang, 'playerReadyWav');
            showLoadedResultInPlayer(appState.currentResult);
            syncSettingsUi();
          }
          closeAllModals();
          switchTab('studio');
        } else if (act === 'exportAudio' && proj.audioBlob) {
          openSaveDialog('audio', proj.id, proj.audioBlob);
        } else if (act === 'exportSrt' && proj.srtContent) {
          requireProUnlock('srt', () => openSaveDialog('srt', proj.id, null, proj.srtContent));
        } else if (act === 'move') {
          openMoveFolderModal(proj);
        } else if (act === 'delete') {
          await Store.deleteProject(proj.id);
          await loadStoredCollections();
        }
      });
    });
  }

  function openFolderEditor(folder) {
    appState.editingFolderId = folder ? folder.id : null;
    appState.selectedFolderColor = folder ? folder.colorHex : Engine.StudioFolderColorOptions[0].hex;
    $('folderEditorTitle').textContent = t(appState.prefs.uiLang, folder ? 'folderRenameTitle' : 'folderNewTitle');
    $('folderNameInput').value = folder ? folder.name : '';

    const swatches = $('folderColorSwatches');
    swatches.innerHTML = '';
    Engine.StudioFolderColorOptions.forEach((opt) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = `color-swatch ${opt.hex === appState.selectedFolderColor ? 'active' : ''}`;
      btn.style.background = opt.hex;
      btn.textContent = opt.hex === appState.selectedFolderColor ? '✓' : '';
      btn.addEventListener('click', () => {
        appState.selectedFolderColor = opt.hex;
        openFolderEditor({ id: appState.editingFolderId, name: $('folderNameInput').value, colorHex: opt.hex });
      });
      swatches.appendChild(btn);
    });
    openModal('folderEditorModal');
  }

  function openMoveFolderModal(project) {
    appState.movingProjectId = project.id;
    $('moveProjectTitlePreview').textContent = project.title;
    const list = $('moveFolderTargetsList');
    const lang = appState.prefs.uiLang;
    list.innerHTML = '';

    const makeRow = (label, folderId, colorHex) => {
      const b = document.createElement('button');
      b.type = 'button';
      b.className = `select-card ${project.folderId === folderId ? 'active' : ''}`;
      b.innerHTML = `<div style="display:flex;align-items:center;gap:8px;">${colorHex ? `<span class="folder-dot" style="background:${esc(colorHex)}"></span>` : '📂'} <strong>${esc(label)}</strong></div>`;
      b.addEventListener('click', async () => {
        await Store.updateProjectFields(project.id, { folderId });
        closeModal('moveFolderModal');
        await loadStoredCollections();
      });
      list.appendChild(b);
    };

    makeRow(t(lang, 'folderUncategorized'), null, null);
    appState.folders.forEach((f) => makeRow(f.name, f.id, f.colorHex));
    openModal('moveFolderModal');
  }

  // -------------------- Voice Picker, Presets, Guide & Save Modals --------------------
  function openVoicePickerModal(kind) {
    const isAr = kind === 'ar';
    $('voicePickerTitle').textContent = t(appState.prefs.uiLang, isAr ? 'voicePickerAr' : 'voicePickerEn');
    const voices = isAr ? Engine.CatalogVoices.arabicVoices : Engine.CatalogVoices.englishVoices;
    const selectedId = isAr ? appState.prefs.arabicVoice : appState.prefs.englishVoice;
    const list = $('voicePickerList');
    list.innerHTML = '';

    voices.forEach((v) => {
      const card = document.createElement('div');
      card.className = `select-card ${v.id === selectedId ? 'active' : ''}`;
      card.style.flexDirection = 'row';
      card.style.alignItems = 'center';
      card.style.justifyContent = 'space-between';
      card.innerHTML = `
        <div style="flex:1;cursor:pointer;">
          <strong>${esc(v.flag)} ${esc(v.name)}</strong>
          <div class="subtext-xs">${esc(v.gender)} · ${esc(v.region)}</div>
        </div>
        <button type="button" class="chip-btn">${esc(t(appState.prefs.uiLang, 'auditionBtn'))}</button>
      `;
      card.firstElementChild.addEventListener('click', () => {
        updatePrefs(isAr ? { arabicVoice: v.id } : { englishVoice: v.id });
        closeModal('voicePickerModal');
      });
      card.querySelector('button').addEventListener('click', async (e) => {
        e.stopPropagation();
        try {
          showToast(t(appState.prefs.uiLang, 'auditionPlaying'));
          await AudioMod.auditionVoice({
            text: isAr ? 'مرحباً بكم في Text to Voice Online.' : 'Welcome to Text to Voice Online.',
            voiceId: v.id,
            langCode: isAr ? 'ar' : 'en',
            ratePercent: appState.prefs.ratePercent,
            edgeProxyUrl: appState.prefs.edgeProxyUrl
          });
        } catch (_) {
          showToast(t(appState.prefs.uiLang, 'auditionUnavailable'));
        }
      });
      list.appendChild(card);
    });
    openModal('voicePickerModal');
  }

  function openPresetsModal() {
    const isAr = appState.prefs.uiLang === 'ar';
    const list = $('presetsList');
    list.innerHTML = '';
    Engine.PresetsCatalog.forEach((p) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'select-card';
      btn.innerHTML = `
        <div style="display:flex;justify-content:space-between;width:100%;align-items:center;">
          <strong>${esc(isAr ? p.titleAr : p.title)}</strong>
          <span class="mono-pill">${esc(p.mode)}</span>
        </div>
        <span>${esc(isAr ? p.descriptionAr : p.description)}</span>
      `;
      btn.addEventListener('click', () => {
        appState.tashkeelUndoText = null;
        appState.importedFileName = null;
        $('btnUndoTashkeel').classList.add('hidden');
        $('manuscriptInput').value = p.content;
        appState.text = p.content;
        updatePrefs({ mode: p.mode });
        refreshTextAndPreview();
        closeModal('presetsModal');
        showToast(isAr ? p.titleAr : p.title);
      });
      list.appendChild(btn);
    });
    openModal('presetsModal');
  }

  function openGuideModal() {
    const isAr = appState.prefs.uiLang === 'ar';
    const items = isAr
      ? [
          ['١. التطبيع الطبي وثنائي اللغة', 'ينظف علامات Markdown والأسهم (→) والجداول تلقائياً، ويفك اختصارات الوحدات والجرعات السريرية مثل 20G و mg/dL و IV و PICC.'],
          ['٢. التشكيل والمؤثرات الصوتية وموسيقى الخلفية', 'يدعم التشكيل التلقائي (مشكال + قاموس وأوزان محلية بدون إنترنت)، وإدراج المؤثرات الصوتية [انتقال] و[تنبيه] و[نجاح] و[فاصل] أو مؤثر مخصص، مع دمج موسيقى الخلفية والماسترينج الاحترافي.'],
          ['٣. موثوقية التشغيل والتصدير', 'يوفر 4 مستويات توليد وتصدير WAV وترجمة SRT ومؤقت النوم وحفظ المشاريع في مجلدات موضوعية داخل IndexedDB.']
        ]
      : [
          ['1. Medical & Bilingual Normalization', 'Automatically strips Markdown, tables, and arrows (→), expands clinical dosages & catheter gauges (e.g. 20G, mg/dL, IV, PICC), and routes AR/EN spans cleanly.'],
          ['2. Auto-Tashkeel, SFX & BGM Mastering', 'Supports smart Auto-Tashkeel (online Mishkal + offline morphological fallback), inline SFX tags ([whoosh], [ding], [chime], [pause], [custom_sfx]), background music looping/fade-out, silence trimming, and broadcast mastering.'],
          ['3. Multi-Tier Resilience & Exports', 'Combines Edge Proxy, Cloud TTS, Browser Neural SpeechSynthesis, and Phonetic fallback with full WAV/SRT downloads, Sleep Timer, and IndexedDB Project Folders.']
        ];
    $('guideContentList').innerHTML = items
      .map(([title, desc]) => `<div class="segment-card"><strong>${esc(title)}</strong><p class="subtext-xs">${esc(desc)}</p></div>`)
      .join('');
    openModal('guideModal');
  }

  function openSaveDialog(type, jobId, blob = null, srtContent = '') {
    if (type === 'srt' && !isProUnlocked()) {
      requireProUnlock('srt', () => openSaveDialog(type, jobId, blob, srtContent));
      return;
    }
    appState.saveDialogTarget = { type, jobId, blob, srtContent };
    $('saveFileModalTitle').textContent = t(appState.prefs.uiLang, type === 'audio' ? 'saveDialogTitleAudio' : 'saveDialogTitleSrt');
    const shortId = String(jobId || 'studio').slice(0, 8);
    $('saveFilenameInput').value = type === 'audio' ? `text_to_voice_${shortId}.wav` : `text_to_voice_${shortId}.srt`;
    openModal('saveFileModal');
  }

  function triggerBlobDownload(blob, filename) {
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
  }

  // -------------------- Event Bindings --------------------
  function bindEvents() {
    window.addEventListener('online', () => { appState.isOnline = true; renderOnlineState(); });
    window.addEventListener('offline', () => { appState.isOnline = false; renderOnlineState(); });
    if ('speechSynthesis' in window && window.speechSynthesis.addEventListener) {
      window.speechSynthesis.addEventListener('voiceschanged', () => {
        if (appState.activeTab === 'diagnostics') runDiagnosticsProbe();
      });
    }

    document.querySelectorAll('[data-tab]').forEach((btn) => {
      btn.addEventListener('click', () => switchTab(btn.dataset.tab));
    });

    const toggleLang = () => {
      updatePrefs({ uiLang: appState.prefs.uiLang === 'ar' ? 'en' : 'ar' });
      applyThemeAndLocalization();
    };
    $('btnToggleLang').addEventListener('click', toggleLang);
    $('btnSettingsLangSwitch').addEventListener('click', toggleLang);

    $('btnToggleTheme').addEventListener('click', () => {
      updatePrefs({ theme: appState.prefs.theme === 'dark' ? 'light' : 'dark' });
      applyThemeAndLocalization();
    });

    $('btnToggleTips').addEventListener('click', () => updatePrefs({ tipsBannerExpanded: !appState.prefs.tipsBannerExpanded }));

    $('btnCycleDir').addEventListener('click', () => {
      const order = [Engine.TextDirectionMode.AUTO, Engine.TextDirectionMode.LTR, Engine.TextDirectionMode.RTL];
      appState.directionMode = order[(order.indexOf(appState.directionMode) + 1) % order.length];
      refreshTextAndPreview();
    });

    $('manuscriptInput').addEventListener('input', (e) => onManuscriptChanged(e.target.value));
    $('btnPasteText').addEventListener('click', async () => {
      try {
        const clip = await navigator.clipboard.readText();
        if (clip) {
          const cur = $('manuscriptInput').value;
          const updated = cur.trim() ? `${cur}\n${clip}` : clip;
          $('manuscriptInput').value = updated;
          onManuscriptChanged(updated);
          showToast(t(appState.prefs.uiLang, 'pastedToast'));
        }
      } catch (_) { showToast('Clipboard read blocked by browser permissions'); }
    });
    $('btnClearText').addEventListener('click', () => {
      $('manuscriptInput').value = '';
      appState.tashkeelUndoText = null;
      appState.importedFileName = null;
      $('btnUndoTashkeel').classList.add('hidden');
      onManuscriptChanged('');
    });
    $('btnDismissImportedFile').addEventListener('click', () => {
      appState.importedFileName = null;
      refreshTextAndPreview();
    });

    $('btnImportFile').addEventListener('click', () => $('inputDocumentFile').click());
    $('inputDocumentFile').addEventListener('change', (e) => {
      handleDocumentImport(e.target.files[0]);
      e.target.value = '';
    });

    $('btnScanOcr').addEventListener('click', () => $('inputOcrImage').click());
    $('inputOcrImage').addEventListener('change', (e) => {
      handleOcrImage(e.target.files[0]);
      e.target.value = '';
    });

    $('btnAutoTashkeel').addEventListener('click', () => runAutoTashkeel());
    $('btnUndoTashkeel').addEventListener('click', () => {
      if (!appState.tashkeelUndoText) return;
      $('manuscriptInput').value = appState.tashkeelUndoText;
      onManuscriptChanged(appState.tashkeelUndoText);
      appState.tashkeelUndoText = null;
      $('btnUndoTashkeel').classList.add('hidden');
    });
    $('btnDismissTashkeelErr').addEventListener('click', () => $('tashkeelErrorBanner').classList.add('hidden'));

    // Custom SFX
    $('btnUploadCustomSfx').addEventListener('click', () => $('inputCustomSfx').click());
    $('inputCustomSfx').addEventListener('change', async (e) => {
      const file = e.target.files[0];
      if (!file) return;
      appState.customSfxBlob = file;
      await Store.saveCustomMedia('custom_sfx', file.name, file);
      updatePrefs({ customSfxName: file.name });
      showToast(t(appState.prefs.uiLang, 'sfxCustomBound', file.name));
      e.target.value = '';
    });
    $('btnClearCustomSfx').addEventListener('click', async () => {
      appState.customSfxBlob = null;
      await Store.deleteCustomMedia('custom_sfx');
      updatePrefs({ customSfxName: null });
    });

    // BGM controls
    $('btnPickBgm').addEventListener('click', () => $('inputBgmFile').click());
    $('inputBgmFile').addEventListener('change', async (e) => {
      const file = e.target.files[0];
      if (!file) return;
      appState.bgmBlob = file;
      await Store.saveCustomMedia('bgm', file.name, file);
      updatePrefs({ bgmTrackName: file.name });
      e.target.value = '';
    });
    $('btnClearBgm').addEventListener('click', async () => {
      appState.bgmBlob = null;
      await Store.deleteCustomMedia('bgm');
      updatePrefs({ bgmTrackName: null });
      if (appState.currentResult && appState.currentResult.dryPcm) {
        await reapplyBgmAndMasteringOnBuffer();
      }
    });
    $('bgmVolumeSlider').addEventListener('input', (e) => updatePrefs({ bgmVolumePercent: parseInt(e.target.value, 10) }));
    $('btnMixBgmNow').addEventListener('click', () => reapplyBgmAndMasteringOnBuffer());

    // Settings selectors
    document.querySelectorAll('#engineSelectorList [data-engine]').forEach((b) =>
      b.addEventListener('click', () => updatePrefs({ enginePreference: b.dataset.engine }))
    );
    document.querySelectorAll('#modeSelectorGrid [data-mode]').forEach((b) =>
      b.addEventListener('click', () => {
        updatePrefs({ mode: b.dataset.mode });
        refreshTextAndPreview();
      })
    );
    document.querySelectorAll('#pacingSelectorGrid [data-pacing]').forEach((b) =>
      b.addEventListener('click', () => {
        updatePrefs({ pacing: b.dataset.pacing });
        refreshTextAndPreview();
      })
    );
    $('btnPickArabicVoice').addEventListener('click', () => openVoicePickerModal('ar'));
    $('btnPickEnglishVoice').addEventListener('click', () => openVoicePickerModal('en'));
    $('rateSlider').addEventListener('input', (e) => updatePrefs({ ratePercent: parseInt(e.target.value, 10) }));

    document.querySelectorAll('[data-accordion-target]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const targetId = btn.getAttribute('data-accordion-target');
        const body = targetId ? $(targetId) : null;
        if (!body) return;
        const nowHidden = body.classList.toggle('hidden');
        btn.setAttribute('aria-expanded', nowHidden ? 'false' : 'true');
        const chev = btn.querySelector('.chevron-icon');
        if (chev) chev.classList.toggle('rotated', !nowHidden);
      });
    });

    $('btnToggleResilience').addEventListener('click', () => {
      const hidden = $('resilienceBody').classList.toggle('hidden');
      $('resilienceChevron').textContent = hidden ? '▸' : '▾';
    });
    $('chkAutoFallback').addEventListener('change', (e) => updatePrefs({ autoVoiceFallback: e.target.checked }));
    document.querySelectorAll('#retriesChipGroup [data-retries]').forEach((b) =>
      b.addEventListener('click', () => updatePrefs({ maxRetries: parseInt(b.dataset.retries, 10) }))
    );
    document.querySelectorAll('#concurrencyChipGroup [data-concurrency]').forEach((b) =>
      b.addEventListener('click', () => updatePrefs({ concurrency: parseInt(b.dataset.concurrency, 10) }))
    );
    $('edgeProxyUrlInput').addEventListener('change', (e) => updatePrefs({ edgeProxyUrl: e.target.value.trim() }));
    $('chkAutoTashkeelBefore').addEventListener('change', (e) => updatePrefs({ autoTashkeelBeforeTts: e.target.checked }));

    $('chkSilenceRemover').addEventListener('change', (e) => updatePrefs({ autoSilenceRemoverEnabled: e.target.checked }));
    $('maxSilenceSlider').addEventListener('input', (e) => updatePrefs({ maxSilenceMs: parseInt(e.target.value, 10) }));
    document.querySelectorAll('#silencePresetsRow [data-silence]').forEach((b) =>
      b.addEventListener('click', () => updatePrefs({ maxSilenceMs: parseInt(b.dataset.silence, 10) }))
    );

    $('chkStudioMastering').addEventListener('change', async (e) => {
      updatePrefs({ studioMasteringEnabled: e.target.checked });
      await reapplyBgmAndMasteringOnBuffer();
    });
    document.querySelectorAll('#masteringLevelGrid [data-mastering]').forEach((b) =>
      b.addEventListener('click', async () => {
        const targetLevel = b.dataset.mastering;
        const applyLevel = async () => {
          updatePrefs({ masteringLevel: targetLevel });
          await reapplyBgmAndMasteringOnBuffer();
        };
        if (targetLevel === 'podcast_boost' && !isProUnlocked()) {
          requireProUnlock('podcast_boost', applyLevel);
          return;
        }
        await applyLevel();
      })
    );

    // Generation & Progress
    $('btnGenerateMain').addEventListener('click', () => startOrCancelSynthesis());
    $('btnProgressCancel').addEventListener('click', () => {
      if (appState.abortController) appState.abortController.abort();
    });
    $('btnProgressDismiss').addEventListener('click', () => $('progressCard').classList.add('hidden'));

    // Audio Player
    $('btnPlayPause').addEventListener('click', () => {
      AudioMod.unlockSpeechSynthesis();
      player.togglePlayPause();
    });
    $('btnSkipBack').addEventListener('click', () => player.skipBy(-5000));
    $('btnSkipFwd').addEventListener('click', () => player.skipBy(5000));
    $('playerScrubber').addEventListener('input', (e) => {
      const ratio = parseInt(e.target.value, 10) / 1000;
      player.seekTo(ratio * player.state.durationMs);
    });
    $('btnMuteToggle').addEventListener('click', () => player.toggleMute());
    $('playerVolumeSlider').addEventListener('input', (e) => player.setVolume(parseInt(e.target.value, 10) / 100));
    document.querySelectorAll('#speedPillsRow .speed-pill').forEach((b) =>
      b.addEventListener('click', () => player.setSpeed(parseFloat(b.dataset.speed)))
    );
    $('btnOpenSleepTimer').addEventListener('click', () => openModal('sleepTimerModal'));
    document.querySelectorAll('#sleepPresetButtons [data-sleep-min]').forEach((b) =>
      b.addEventListener('click', () => {
        player.startSleepTimerMinutes(parseInt(b.dataset.sleepMin, 10));
        closeModal('sleepTimerModal');
      })
    );
    $('btnSleepEndOfTrack').addEventListener('click', () => {
      player.startSleepTimerEndOfTrack();
      closeModal('sleepTimerModal');
    });
    $('btnCancelSleepTimer').addEventListener('click', () => {
      player.cancelSleepTimer();
      closeModal('sleepTimerModal');
    });

    $('btnPlayerSave').addEventListener('click', () => {
      const r = appState.currentResult;
      if (r && r.finalBlob) openSaveDialog('audio', r.jobId, r.finalBlob);
    });
    $('btnPlayerSrt').addEventListener('click', () => {
      const r = appState.currentResult;
      if (r && r.srtContent) {
        requireProUnlock('srt', () => openSaveDialog('srt', r.jobId, null, r.srtContent));
      }
    });
    $('btnPlayerShare').addEventListener('click', async () => {
      const r = appState.currentResult;
      if (!r || !r.finalBlob) return;
      const file = new File([r.finalBlob], `text_to_voice_${r.jobId.slice(0, 8)}.wav`, { type: 'audio/wav' });
      if (navigator.canShare && navigator.canShare({ files: [file] })) {
        await navigator.share({ title: 'Text to Voice Online Audio', files: [file] });
      } else {
        openSaveDialog('audio', r.jobId, r.finalBlob);
      }
    });

    const submitSaveDialog = () => {
      const tgt = appState.saveDialogTarget;
      if (!tgt) return;
      let name = ($('saveFilenameInput').value || '').trim();
      if (!name) name = `text_to_voice_${String(tgt.jobId).slice(0, 8)}`;
      if (tgt.type === 'audio' && tgt.blob) {
        if (!name.toLowerCase().endsWith('.wav')) name += '.wav';
        triggerBlobDownload(tgt.blob, name);
      } else if (tgt.type === 'srt' && tgt.srtContent) {
        if (!name.toLowerCase().endsWith('.srt')) name += '.srt';
        triggerBlobDownload(new Blob([tgt.srtContent], { type: 'application/x-subrip;charset=utf-8' }), name);
      }
      closeModal('saveFileModal');
    };
    $('btnConfirmSaveFile').addEventListener('click', submitSaveDialog);
    $('saveFilenameInput').addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { e.preventDefault(); submitSaveDialog(); }
    });

    // Share & Contact
    const shareAppFn = async () => {
      const shareData = {
        title: 'Text to Voice Online',
        text: appState.prefs.uiLang === 'ar'
          ? 'جرّب Text to Voice Online لتوليد الصوت الذكي ثنائي اللغة (عربي/إنجليزي)!'
          : 'Try Text to Voice Online — Bilingual Arabic-English AI Voice Generator!',
        url: window.location.href
      };
      if (navigator.share) {
        try { await navigator.share(shareData); return; } catch (_) {}
      }
      try {
        await navigator.clipboard.writeText(`${shareData.text} ${shareData.url}`);
        showToast(appState.prefs.uiLang === 'ar' ? 'تم نسخ رابط المشاركة!' : 'Share link copied to clipboard!');
      } catch (_) {}
    };
    $('btnTopShare').addEventListener('click', shareAppFn);
    $('btnSettingsShare').addEventListener('click', shareAppFn);

    $('btnContactUs').addEventListener('click', async () => {
      try { await navigator.clipboard.writeText('edgettsstudio@gmail.com'); } catch (_) {}
      showToast('edgettsstudio@gmail.com');
      window.location.href = 'mailto:edgettsstudio@gmail.com?subject=Edge%20TTS%20Studio%20Feedback';
    });

    // History, Folders & Modals
    $('btnOpenProjectHistory').addEventListener('click', () => {
      renderProjectHistoryModal();
      openModal('projectHistoryModal');
    });
    $('projectSearchInput').addEventListener('input', (e) => {
      appState.projectSearch = e.target.value;
      renderProjectHistoryModal();
    });
    $('btnClearProjectSearch').addEventListener('click', () => {
      appState.projectSearch = '';
      $('projectSearchInput').value = '';
      renderProjectHistoryModal();
      $('projectSearchInput').focus();
    });

    const submitFolderDialog = async () => {
      const name = ($('folderNameInput').value || '').trim();
      if (!name) return;
      const folder = {
        id: appState.editingFolderId || (crypto.randomUUID ? crypto.randomUUID() : `fld_${Date.now()}`),
        name,
        colorHex: appState.selectedFolderColor,
        createdAt: Date.now()
      };
      await Store.upsertFolder(folder);
      closeModal('folderEditorModal');
      await loadStoredCollections();
    };
    $('btnSaveFolder').addEventListener('click', submitFolderDialog);
    $('folderNameInput').addEventListener('keydown', (e) => {
      if (e.key === 'Enter') { e.preventDefault(); submitFolderDialog(); }
    });
    $('btnMoveCreateNewFolder').addEventListener('click', () => {
      closeModal('moveFolderModal');
      openFolderEditor(null);
    });

    $('btnOpenPresets').addEventListener('click', openPresetsModal);
    $('btnOpenGuide').addEventListener('click', openGuideModal);
    $('btnRefreshJobs').addEventListener('click', loadStoredCollections);
    $('btnRunDiagnostics').addEventListener('click', runDiagnosticsProbe);

    $('btnConfirmProUnlock').addEventListener('click', async () => {
      const cfg = window.STUDIO_AD_CONFIG || {};
      const directUrl = typeof cfg.directLinkUrl === 'string' ? cfg.directLinkUrl.trim() : '';
      if (directUrl && /^https?:\/\//i.test(directUrl)) {
        try {
          window.open(directUrl, '_blank', 'noopener,noreferrer');
        } catch (_) {}
      }
      const nextAction = appState.pendingProUnlockAction;
      grantProUnlockTwoHours();
      closeModal('proUnlockModal');
      showToast(t(appState.prefs.uiLang, 'proUnlockToast'));
      if (typeof nextAction === 'function') {
        await nextAction();
      }
    });

    document.querySelectorAll('[data-close-modal]').forEach((b) =>
      b.addEventListener('click', () => closeModal(b.dataset.closeModal))
    );
    $('modalBackdrop').addEventListener('click', closeAllModals);
  }

  // -------------------- Initialization --------------------
  async function init() {
    // Purge any legacy browser caches so the app never runs offline from stale assets
    if ('caches' in window) {
      caches.keys()
        .then((keys) => Promise.all(keys.map((k) => caches.delete(k))))
        .catch(() => {});
    }
    if ('serviceWorker' in navigator) {
      navigator.serviceWorker
        .register('./sw.js', { updateViaCache: 'none' })
        .then((reg) => reg.update().catch(() => {}))
        .catch(() => {});
    }

    bindRemoteKillSwitchListeners();
    const isEnabled = await checkRemoteConfigStatus();
    if (!isEnabled) {
      return;
    }

    if (!isProUnlocked() && appState.prefs.masteringLevel === 'podcast_boost') {
      appState.prefs = { ...appState.prefs, masteringLevel: 'standard' };
      Store.savePreferences(appState.prefs);
    }
    $('manuscriptInput').value = appState.text;

    const [bgmMedia, sfxMedia] = await Promise.all([
      Store.getCustomMedia('bgm'),
      Store.getCustomMedia('custom_sfx')
    ]);
    if (bgmMedia && bgmMedia.blob) {
      appState.bgmBlob = bgmMedia.blob;
      appState.prefs.bgmTrackName = bgmMedia.name;
    }
    if (sfxMedia && sfxMedia.blob) {
      appState.customSfxBlob = sfxMedia.blob;
      appState.prefs.customSfxName = sfxMedia.name;
    }

    bindEvents();
    syncSettingsUi();
    applyThemeAndLocalization();
    ensureProUnlockTicker();
    updateProUnlockUi();
    await loadStoredCollections();
    appState.hasBootstrappedStudio = true;

    const splash = $('appSplashScreen');
    if (splash) {
      setTimeout(() => {
        splash.classList.add('is-fading');
        setTimeout(() => splash.classList.add('hidden'), 380);
      }, 320);
    }
  }

  init();
})();
