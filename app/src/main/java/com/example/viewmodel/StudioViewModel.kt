package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.PlayerUiState
import com.example.audio.StudioAudioPlayer
import com.example.data.JobRepository
import com.example.data.ProjectHistoryRepository
import com.example.data.SettingsStore
import com.example.data.StudioPreferences
import com.example.data.local.FolderEntity
import com.example.data.local.ProjectHistoryEntity
import com.example.data.local.StudioDatabase
import com.example.engine.AndroidTtsEngine
import com.example.engine.ArabicTashkeelProcessor
import com.example.engine.BilingualSegmenter
import com.example.engine.BuiltInSfxType
import com.example.engine.DocumentTextExtractor
import com.example.engine.EdgeTtsClient
import com.example.engine.ImageOcrExtractor
import com.example.engine.ResilientSynthesizer
import com.example.engine.SmartTashkeelEngine
import com.example.engine.SubtitleGenerator
import com.example.model.DiagnosticReport
import com.example.model.JobProgress
import com.example.model.JobResult
import com.example.model.JobStage
import com.example.model.MasteringLevel
import com.example.model.NormalizationPreview
import com.example.model.PacingStyle
import com.example.model.PresetItem
import com.example.model.PresetsCatalog
import com.example.model.SavedJobRecord
import com.example.model.TextDirectionMode
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import com.example.service.ExportTarget
import com.example.service.PlaybackCoordinator
import com.example.service.SynthesisCoordinator
import com.example.service.SynthesisJobRequest
import com.example.service.TtsSynthesisService
import com.example.util.AppLanguageManager
import com.example.util.AppLanguageStore
import com.example.util.NetworkMonitor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.example.engine.Mp3Validator
import java.io.File
import java.util.UUID

data class TextStats(
    val words: Int = 0,
    val chars: Int = 0,
    val lines: Int = 0,
    val estimatedPages: Int = 0,
    val languageLabel: String = "Neutral",
    val isRtl: Boolean = false
) {
    val exceedsRecommendedPages: Boolean
        get() = estimatedPages > MAX_RECOMMENDED_PAGES

    val recommendedStages: Int
        get() = if (estimatedPages <= 0) 0 else (estimatedPages + MAX_RECOMMENDED_PAGES - 1) / MAX_RECOMMENDED_PAGES

    companion object {
        const val WORDS_PER_PAGE = 265
        const val MAX_RECOMMENDED_PAGES = 15

        fun estimatePages(wordCount: Int): Int {
            if (wordCount <= 0) return 0
            return (wordCount + WORDS_PER_PAGE - 1) / WORDS_PER_PAGE
        }
    }
}

data class StudioUiState(
    val text: String = PresetsCatalog.items.first().content,
    val directionMode: TextDirectionMode = TextDirectionMode.AUTO,
    val preferences: StudioPreferences = StudioPreferences(mode = PresetsCatalog.items.first().mode),
    val textStats: TextStats = TextStats(),
    val currentJobId: String? = null,
    val isGenerating: Boolean = false,
    val isMixingBgm: Boolean = false,
    val isImportingDocument: Boolean = false,
    val isScanningOcr: Boolean = false,
    val importedFileName: String? = null,
    val progress: JobProgress = JobProgress(),
    val liveElapsedSeconds: Double = 0.0,
    val jobResult: JobResult? = null,
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val lastSavedNotice: String? = null,
    val preview: NormalizationPreview? = null,
    val savedJobs: List<SavedJobRecord> = emptyList(),
    val projectHistory: List<ProjectHistoryEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val selectedFolderId: String? = null,
    val historySearchQuery: String = "",
    val isRegeneratingProjectForExport: Boolean = false,
    val pendingExportReady: Pair<String, String>? = null,
    val pendingSrtExportReady: Pair<String, String>? = null,
    val isLoadingHistory: Boolean = false,
    val diagnosticReport: DiagnosticReport? = null,
    val isRunningDiagnostics: Boolean = false,
    val isOnline: Boolean = true,
    val isTashkeeling: Boolean = false,
    val tashkeelProgress: Pair<Int, Int>? = null,
    val tashkeelUndoText: String? = null,
    val lastTashkeelResultText: String? = null,
    val tashkeelError: String? = null
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsStore = SettingsStore(application)
    private val jobRepository = JobRepository(application)
    private val database by lazy { StudioDatabase.getInstance(application) }
    private val projectHistoryRepository by lazy {
        ProjectHistoryRepository(
            dao = database.projectHistoryDao(),
            folderDao = database.folderDao(),
            jobsRootDir = jobRepository.jobsRootDir
        )
    }
    private val androidTtsEngine = AndroidTtsEngine(application)
    private val synthesizer by lazy {
        ResilientSynthesizer(application, jobRepository.jobsRootDir, androidTtsEngine)
    }
    private val networkMonitor = NetworkMonitor(application)
    internal var tashkeelProcessor: ArabicTashkeelProcessor = ArabicTashkeelProcessor(
        SmartTashkeelEngine(
            isOnlineProvider = { networkMonitor.isCurrentlyOnline() }
        )
    )
    val audioPlayer = PlaybackCoordinator.audioPlayer

    val playerState: StateFlow<PlayerUiState> = audioPlayer.state

    private val _uiState = MutableStateFlow(
        StudioUiState(
            isOnline = networkMonitor.isCurrentlyOnline()
        )
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var lastHandledServiceEventSeq: Long = SynthesisCoordinator.state.value.eventSeq

    private val arabicRegex = Regex("""[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]""")
    private val latinRegex = Regex("""[a-zA-Z]""")

    private fun localizedContext() = AppLanguageManager.wrapContext(getApplication())

    private fun str(@StringRes resId: Int, vararg args: Any): String {
        return localizedContext().getString(resId, *args)
    }

    fun refreshLocalizedStats() {
        updateTextStats(_uiState.value.text, _uiState.value.directionMode)
    }

    init {
        PlaybackCoordinator.bindApplicationContext(application)
        viewModelScope.launch {
            settingsStore.preferencesFlow
                .catch { /* Keep default preferences if DataStore read fails */ }
                .collect { prefs ->
                    _uiState.update { state ->
                        state.copy(preferences = prefs)
                    }
                    refreshPreview()
                }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                projectHistoryRepository.allProjects
                    .catch { /* Keep empty history if Room fails */ }
                    .collect { projects ->
                        _uiState.update { state ->
                            state.copy(projectHistory = projects)
                        }
                    }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                projectHistoryRepository.allFolders
                    .catch { /* Keep empty folders if Room fails */ }
                    .collect { folders ->
                        _uiState.update { state ->
                            val validSelected = state.selectedFolderId?.takeIf { sel ->
                                folders.any { it.id == sel }
                            }
                            state.copy(
                                folders = folders,
                                selectedFolderId = validSelected
                            )
                        }
                    }
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnlineFlow
                .catch { emit(true) }
                .collect { online ->
                    _uiState.update { state ->
                        state.copy(isOnline = online)
                    }
                }
        }
        viewModelScope.launch {
            SynthesisCoordinator.state.collect { serviceState ->
                val isNewEvent = serviceState.eventSeq > lastHandledServiceEventSeq
                if (isNewEvent) {
                    lastHandledServiceEventSeq = serviceState.eventSeq
                }
                val completedResult = serviceState.completedResult
                val succeeded = isNewEvent &&
                    !serviceState.isRunning &&
                    completedResult != null &&
                    serviceState.errorMessage == null &&
                    serviceState.progress.stage == JobStage.COMPLETED

                if (succeeded && completedResult != null) {
                    audioPlayer.loadFile(completedResult.outputPath, autoPlay = false)
                }

                _uiState.update { current ->
                    current.copy(
                        currentJobId = serviceState.activeJobId ?: current.currentJobId,
                        isGenerating = serviceState.isRunning,
                        isRegeneratingProjectForExport = serviceState.isRegeneratingForExport,
                        progress = serviceState.progress,
                        liveElapsedSeconds = serviceState.liveElapsedSeconds,
                        jobResult = when {
                            succeeded && completedResult != null -> completedResult
                            serviceState.isRunning && !serviceState.isRegeneratingForExport -> serviceState.completedResult ?: current.jobResult
                            else -> current.jobResult
                        },
                        pendingExportReady = if (
                            succeeded &&
                            serviceState.completedForExport &&
                            serviceState.completedExportTarget == ExportTarget.AUDIO &&
                            completedResult != null
                        ) {
                            completedResult.jobId to completedResult.outputPath
                        } else {
                            current.pendingExportReady
                        },
                        pendingSrtExportReady = if (
                            succeeded &&
                            serviceState.completedForExport &&
                            serviceState.completedExportTarget == ExportTarget.SRT &&
                            completedResult != null
                        ) {
                            val srt = SubtitleGenerator.toSrtContent(completedResult.subtitleCues)
                            if (srt.isNotBlank()) completedResult.jobId to srt else current.pendingSrtExportReady
                        } else {
                            current.pendingSrtExportReady
                        },
                        statusBanner = if (isNewEvent && serviceState.statusMessage != null) {
                            serviceState.statusMessage
                        } else {
                            current.statusBanner
                        },
                        errorBanner = if (isNewEvent && serviceState.errorMessage != null) {
                            serviceState.errorMessage
                        } else {
                            current.errorBanner
                        }
                    )
                }

                if (isNewEvent && !serviceState.isRunning) {
                    refreshJobHistory()
                }
            }
        }
        viewModelScope.launch(Dispatchers.Default) {
            updateTextStats(_uiState.value.text, _uiState.value.directionMode)
            refreshPreview()
        }
        refreshJobHistory()
    }

    fun onTextChanged(newText: String) {
        _uiState.update { state ->
            val clearLastMatch = newText != state.lastTashkeelResultText
            state.copy(
                text = newText,
                errorBanner = null,
                tashkeelError = null,
                lastTashkeelResultText = if (clearLastMatch) null else state.lastTashkeelResultText
            )
        }
        updateTextStats(newText, _uiState.value.directionMode)
        refreshPreview()
    }

    fun clearText() {
        onTextChanged("")
        _uiState.update {
            it.copy(
                statusBanner = null,
                errorBanner = null,
                importedFileName = null,
                tashkeelUndoText = null,
                lastTashkeelResultText = null,
                tashkeelError = null
            )
        }
    }

    fun importDocumentUri(uri: Uri) {
        if (_uiState.value.isImportingDocument || _uiState.value.isGenerating) return
        viewModelScope.launch {
            val fileName = withContext(Dispatchers.IO) {
                jobRepository.resolveContentDisplayName(uri)
            }
            _uiState.update {
                it.copy(
                    isImportingDocument = true,
                    errorBanner = null,
                    statusBanner = null
                )
            }
            try {
                val extracted = withContext(Dispatchers.IO) {
                    DocumentTextExtractor.extractFromUri(
                        context = getApplication(),
                        uri = uri,
                        displayNameHint = fileName
                    )
                }
                onTextChanged(extracted)
                _uiState.update {
                    it.copy(
                        isImportingDocument = false,
                        importedFileName = fileName,
                        tashkeelUndoText = null,
                        lastTashkeelResultText = null,
                        tashkeelError = null,
                        statusBanner = str(R.string.vm_imported_file, fileName, extracted.length),
                        errorBanner = null
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isImportingDocument = false,
                        errorBanner = e.message ?: str(R.string.vm_import_failed)
                    )
                }
            }
        }
    }

    fun scanImageUri(uri: Uri) {
        val snapshot = _uiState.value
        if (snapshot.isScanningOcr || snapshot.isImportingDocument || snapshot.isGenerating || snapshot.isTashkeeling) {
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningOcr = true,
                    errorBanner = null,
                    statusBanner = null
                )
            }
            try {
                val extracted = ImageOcrExtractor.extractFromUri(
                    context = getApplication(),
                    uri = uri
                )
                val currentText = _uiState.value.text
                val defaultPreset = PresetsCatalog.items.first().content
                val updatedText = if (currentText.isBlank() || currentText == defaultPreset) {
                    extracted
                } else {
                    "${currentText.trimEnd()}\n\n$extracted"
                }
                onTextChanged(updatedText)
                _uiState.update {
                    it.copy(
                        isScanningOcr = false,
                        importedFileName = null,
                        tashkeelUndoText = null,
                        lastTashkeelResultText = null,
                        tashkeelError = null,
                        statusBanner = str(R.string.vm_ocr_success, extracted.length),
                        errorBanner = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningOcr = false,
                        errorBanner = e.message ?: str(R.string.vm_ocr_failed)
                    )
                }
            }
        }
    }

    fun cycleDirectionMode() {
        val next = when (_uiState.value.directionMode) {
            TextDirectionMode.AUTO -> TextDirectionMode.LTR
            TextDirectionMode.LTR -> TextDirectionMode.RTL
            TextDirectionMode.RTL -> TextDirectionMode.AUTO
        }
        _uiState.update { it.copy(directionMode = next) }
        updateTextStats(_uiState.value.text, next)
    }

    fun applyPreset(preset: PresetItem) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(mode = preset.mode) }
        }
        _uiState.update {
            it.copy(
                text = preset.content,
                tashkeelUndoText = null,
                lastTashkeelResultText = null,
                tashkeelError = null,
                statusBanner = str(R.string.vm_preset_loaded, preset.title),
                errorBanner = null
            )
        }
        updateTextStats(preset.content, _uiState.value.directionMode)
        refreshPreview()
    }

    fun setMode(mode: TtsMode) {
        viewModelScope.launch { settingsStore.updatePreferences { it.copy(mode = mode) } }
    }

    fun setPacing(pacing: PacingStyle) {
        viewModelScope.launch { settingsStore.updatePreferences { it.copy(pacing = pacing) } }
    }

    fun setEnginePreference(engine: TtsEnginePreference) {
        viewModelScope.launch { settingsStore.updatePreferences { it.copy(enginePreference = engine) } }
    }

    fun setArabicVoice(voiceId: String) {
        viewModelScope.launch { settingsStore.updatePreferences { it.copy(arabicVoice = voiceId) } }
    }

    fun setEnglishVoice(voiceId: String) {
        viewModelScope.launch { settingsStore.updatePreferences { it.copy(englishVoice = voiceId) } }
    }

    fun setRatePercent(rate: Int) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(ratePercent = rate.coerceIn(-50, 100)) }
        }
    }

    fun setConcurrency(concurrency: Int) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(concurrency = concurrency.coerceIn(1, 4)) }
        }
    }

    fun setMaxRetries(retries: Int) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(maxRetries = retries.coerceIn(2, 5)) }
        }
    }

    fun setAutoVoiceFallback(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(autoVoiceFallback = enabled) }
        }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(darkTheme = !it.darkTheme) }
        }
    }

    fun setTipsBannerExpanded(expanded: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(tipsBannerExpanded = expanded) }
        }
    }

    fun setAutoTashkeelBeforeTts(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(autoTashkeelBeforeTts = enabled) }
        }
    }

    fun setAutoSilenceRemoverEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(autoSilenceRemoverEnabled = enabled) }
        }
    }

    fun setMaxSilenceMs(maxMs: Int) {
        val clamped = maxMs.coerceIn(100, 600)
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(maxSilenceMs = clamped) }
        }
    }

    fun setStudioMasteringEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(studioMasteringEnabled = enabled) }
            reapplyAudioPostProcessingIfLoaded(masteringEnabledOverride = enabled)
        }
    }

    fun setMasteringLevel(level: MasteringLevel) {
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(masteringLevel = level) }
            reapplyAudioPostProcessingIfLoaded(masteringLevelOverride = level)
        }
    }

    private data class ProcessedAudioResult(
        val file: File,
        val sizeBytes: Long,
        val durationSeconds: Double,
        val engineUsed: String
    )

    private suspend fun reapplyAudioPostProcessingIfLoaded(
        masteringEnabledOverride: Boolean? = null,
        masteringLevelOverride: MasteringLevel? = null
    ) {
        val state = _uiState.value
        val current = state.jobResult ?: return
        if (state.isGenerating || state.isMixingBgm) return
        val dryFile = File(current.dryOutputPath)
        if (!dryFile.exists()) return

        val prefs = state.preferences
        val useMastering = masteringEnabledOverride ?: prefs.studioMasteringEnabled
        val level = masteringLevelOverride ?: prefs.masteringLevel
        val bgmPath = prefs.bgmTrackPath?.takeIf { it.isNotBlank() && File(it).exists() }
        val useBgm = bgmPath != null && prefs.bgmVolumePercent > 0

        runCatching {
            val baseEngine = current.engineUsed
                .substringBefore(" + BGM")
                .substringBefore(" + Mastered")
            val processed = if (useBgm && bgmPath != null) {
                val (out, bytes, dur) = synthesizer.mixExistingSpeechWithBgm(
                    jobId = current.jobId,
                    drySpeechPath = dryFile.absolutePath,
                    bgmTrackPath = bgmPath,
                    bgmVolumePercent = prefs.bgmVolumePercent,
                    masteringEnabled = useMastering,
                    masteringLevel = level
                )
                val suffix = if (useMastering) " + BGM (${prefs.bgmVolumePercent}%) + Mastered (${level.key})"
                else " + BGM (${prefs.bgmVolumePercent}%)"
                ProcessedAudioResult(out, bytes, dur, "$baseEngine$suffix")
            } else if (useMastering) {
                val (out, bytes, dur) = synthesizer.masterExistingAudio(
                    jobId = current.jobId,
                    sourceAudioPath = dryFile.absolutePath,
                    level = level
                )
                ProcessedAudioResult(out, bytes, dur, "$baseEngine + Mastered (${level.key})")
            } else {
                val dur = Mp3Validator.inspectMp3DurationSeconds(dryFile)
                ProcessedAudioResult(dryFile, dryFile.length(), dur, baseEngine)
            }
            val updated = current.copy(
                outputPath = processed.file.absolutePath,
                fileSizeBytes = processed.sizeBytes,
                durationSeconds = processed.durationSeconds,
                engineUsed = processed.engineUsed,
                hasBackgroundMusicMix = useBgm
            )
            audioPlayer.loadFile(updated.outputPath, autoPlay = false)
            updateSavedManifestForResult(updated)
            _uiState.update { it.copy(jobResult = updated) }
            refreshJobHistory()
        }
    }

    fun dismissTashkeelError() {
        _uiState.update { it.copy(tashkeelError = null) }
    }

    fun diacritizeCurrentText() {
        val state = _uiState.value
        val rawText = state.text
        if (rawText.isBlank()) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_tashkeel_empty_error)) }
            return
        }
        if (!ArabicTashkeelProcessor.containsArabic(rawText)) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_tashkeel_no_arabic)) }
            return
        }
        if (state.isGenerating || state.isTashkeeling || state.isImportingDocument || state.isScanningOcr) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTashkeeling = true,
                    tashkeelProgress = null,
                    tashkeelError = null,
                    errorBanner = null,
                    statusBanner = null
                )
            }
            try {
                val diacritized = tashkeelProcessor.diacritizeText(rawText) { completed, total ->
                    _uiState.update { it.copy(tashkeelProgress = completed to total) }
                }
                _uiState.update {
                    it.copy(
                        text = diacritized,
                        tashkeelUndoText = rawText,
                        lastTashkeelResultText = diacritized,
                        isTashkeeling = false,
                        tashkeelProgress = null,
                        tashkeelError = null,
                        statusBanner = str(R.string.vm_tashkeel_success),
                        errorBanner = null
                    )
                }
                updateTextStats(diacritized, _uiState.value.directionMode)
                refreshPreview()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val technicalDetail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                val fullError = str(R.string.vm_tashkeel_failed, technicalDetail)
                _uiState.update {
                    it.copy(
                        isTashkeeling = false,
                        tashkeelProgress = null,
                        tashkeelError = fullError,
                        errorBanner = fullError
                    )
                }
            }
        }
    }

    fun undoTashkeel() {
        val state = _uiState.value
        if (state.isTashkeeling || state.isGenerating) return
        val original = state.tashkeelUndoText ?: return
        _uiState.update {
            it.copy(
                text = original,
                tashkeelUndoText = null,
                lastTashkeelResultText = null,
                tashkeelError = null,
                statusBanner = str(R.string.vm_tashkeel_restored),
                errorBanner = null
            )
        }
        updateTextStats(original, _uiState.value.directionMode)
        refreshPreview()
    }

    fun setBgmVolumePercent(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        viewModelScope.launch {
            settingsStore.updatePreferences { it.copy(bgmVolumePercent = clamped) }
        }
    }

    fun selectBgmUri(uri: Uri) {
        viewModelScope.launch {
            val imported = jobRepository.importBgmTrack(uri)
            imported.onSuccess { (displayName, cachedPath) ->
                settingsStore.updatePreferences {
                    it.copy(
                        bgmTrackName = displayName,
                        bgmTrackPath = cachedPath
                    )
                }
                val activeResult = _uiState.value.jobResult
                val volPercent = _uiState.value.preferences.bgmVolumePercent
                if (activeResult != null && !_uiState.value.isGenerating && volPercent > 0) {
                    applyBgmMixToCurrentJob(bgmPathOverride = cachedPath, bgmNameOverride = displayName)
                } else {
                    _uiState.update {
                        it.copy(
                            statusBanner = str(R.string.vm_bgm_selected, displayName, volPercent),
                            errorBanner = null
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorBanner = err.message ?: str(R.string.vm_bgm_load_failed))
                }
            }
        }
    }

    fun clearBgmTrack() {
        viewModelScope.launch {
            jobRepository.clearBgmTrack()
            settingsStore.updatePreferences {
                it.copy(bgmTrackName = null, bgmTrackPath = null)
            }
            val current = _uiState.value.jobResult
            if (current != null && current.hasBackgroundMusicMix) {
                val dryFile = File(current.dryOutputPath)
                if (dryFile.exists()) {
                    val prefs = _uiState.value.preferences
                    val baseEngine = current.engineUsed
                        .substringBefore(" + BGM")
                        .substringBefore(" + Mastered")
                    val restoredResult = if (prefs.studioMasteringEnabled) {
                        val (masterFile, masterBytes, masterDur) = synthesizer.masterExistingAudio(
                            jobId = current.jobId,
                            sourceAudioPath = dryFile.absolutePath,
                            level = prefs.masteringLevel
                        )
                        ProcessedAudioResult(masterFile, masterBytes, masterDur, "$baseEngine + Mastered (${prefs.masteringLevel.key})")
                    } else {
                        val dryDuration = Mp3Validator.inspectMp3DurationSeconds(dryFile)
                        ProcessedAudioResult(dryFile, dryFile.length(), dryDuration, baseEngine)
                    }
                    val restored = current.copy(
                        outputPath = restoredResult.file.absolutePath,
                        fileSizeBytes = restoredResult.sizeBytes,
                        durationSeconds = restoredResult.durationSeconds,
                        engineUsed = restoredResult.engineUsed,
                        hasBackgroundMusicMix = false
                    )
                    audioPlayer.loadFile(restored.outputPath, autoPlay = false)
                    updateSavedManifestForResult(restored)
                    _uiState.update {
                        it.copy(
                            jobResult = restored,
                            statusBanner = str(R.string.vm_bgm_removed_restored)
                        )
                    }
                    refreshJobHistory()
                    return@launch
                }
            }
            _uiState.update { it.copy(statusBanner = str(R.string.vm_bgm_cleared)) }
        }
    }

    fun selectCustomSfxUri(uri: Uri) {
        viewModelScope.launch {
            val imported = jobRepository.importCustomSfx(uri)
            imported.onSuccess { (displayName, cachedPath) ->
                settingsStore.updatePreferences {
                    it.copy(
                        customSfxName = displayName,
                        customSfxPath = cachedPath
                    )
                }
                val customTag = BuiltInSfxType.CUSTOM.tagForLanguage(AppLanguageStore(getApplication()).getLanguage().isRtl)
                _uiState.update {
                    it.copy(
                        statusBanner = str(R.string.vm_custom_sfx_bound, displayName, customTag),
                        errorBanner = null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(errorBanner = err.message ?: str(R.string.vm_custom_sfx_load_failed))
                }
            }
        }
    }

    fun clearCustomSfx() {
        viewModelScope.launch {
            jobRepository.clearCustomSfx()
            settingsStore.updatePreferences {
                it.copy(customSfxName = null, customSfxPath = null)
            }
            _uiState.update { it.copy(statusBanner = str(R.string.vm_custom_sfx_cleared)) }
        }
    }

    fun applyBgmMixToCurrentJob(
        bgmPathOverride: String? = null,
        bgmNameOverride: String? = null
    ) {
        val state = _uiState.value
        val currentResult = state.jobResult ?: return
        if (state.isGenerating || state.isMixingBgm) return

        val bgmPath = bgmPathOverride ?: state.preferences.bgmTrackPath
        val bgmVol = state.preferences.bgmVolumePercent
        val bgmName = bgmNameOverride ?: state.preferences.bgmTrackName ?: str(R.string.vm_bgm_default_name)

        if (bgmPath.isNullOrBlank() || !File(bgmPath).exists()) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_bgm_pick_first)) }
            return
        }

        viewModelScope.launch {
            val prefs = _uiState.value.preferences
            if (bgmVol <= 0) {
                val dryFile = File(currentResult.dryOutputPath)
                if (dryFile.exists()) {
                    val baseEngine = currentResult.engineUsed
                        .substringBefore(" + BGM")
                        .substringBefore(" + Mastered")
                    val restoredResult = if (prefs.studioMasteringEnabled) {
                        val (masterFile, masterBytes, masterDur) = synthesizer.masterExistingAudio(
                            jobId = currentResult.jobId,
                            sourceAudioPath = dryFile.absolutePath,
                            level = prefs.masteringLevel
                        )
                        ProcessedAudioResult(masterFile, masterBytes, masterDur, "$baseEngine + Mastered (${prefs.masteringLevel.key})")
                    } else {
                        val dryDuration = Mp3Validator.inspectMp3DurationSeconds(dryFile)
                        ProcessedAudioResult(dryFile, dryFile.length(), dryDuration, baseEngine)
                    }
                    val restored = currentResult.copy(
                        outputPath = restoredResult.file.absolutePath,
                        fileSizeBytes = restoredResult.sizeBytes,
                        durationSeconds = restoredResult.durationSeconds,
                        engineUsed = restoredResult.engineUsed,
                        hasBackgroundMusicMix = false
                    )
                    audioPlayer.loadFile(restored.outputPath, autoPlay = false)
                    updateSavedManifestForResult(restored)
                    _uiState.update {
                        it.copy(
                            jobResult = restored,
                            statusBanner = str(R.string.vm_bgm_zero_vol)
                        )
                    }
                    refreshJobHistory()
                }
                return@launch
            }

            _uiState.update { it.copy(isMixingBgm = true, errorBanner = null) }
            try {
                val (mixedFile, mixedBytes, mixedDuration) = synthesizer.mixExistingSpeechWithBgm(
                    jobId = currentResult.jobId,
                    drySpeechPath = currentResult.dryOutputPath,
                    bgmTrackPath = bgmPath,
                    bgmVolumePercent = bgmVol,
                    masteringEnabled = prefs.studioMasteringEnabled,
                    masteringLevel = prefs.masteringLevel
                )
                val baseEngine = currentResult.engineUsed
                    .substringBefore(" + BGM")
                    .substringBefore(" + Mastered")
                val masterSuffix = if (prefs.studioMasteringEnabled) " + Mastered (${prefs.masteringLevel.key})" else ""
                val updatedResult = currentResult.copy(
                    outputPath = mixedFile.absolutePath,
                    fileSizeBytes = mixedBytes,
                    durationSeconds = mixedDuration,
                    engineUsed = "$baseEngine + BGM ($bgmVol%)$masterSuffix",
                    hasBackgroundMusicMix = true
                )
                audioPlayer.loadFile(updatedResult.outputPath, autoPlay = false)
                updateSavedManifestForResult(updatedResult)
                _uiState.update {
                    it.copy(
                        isMixingBgm = false,
                        jobResult = updatedResult,
                        statusBanner = str(R.string.vm_bgm_mixed_success, bgmName, bgmVol)
                    )
                }
                refreshJobHistory()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isMixingBgm = false,
                        errorBanner = str(R.string.vm_bgm_mix_failed, e.message ?: e.javaClass.simpleName)
                    )
                }
            }
        }
    }

    private suspend fun updateSavedManifestForResult(result: JobResult) {
        projectHistoryRepository.updateProjectAudio(
            id = result.jobId,
            tempAudioPath = result.outputPath,
            fileSizeBytes = result.fileSizeBytes,
            durationSeconds = result.durationSeconds,
            engineUsed = result.engineUsed
        )
        val existing = _uiState.value.savedJobs.firstOrNull { it.jobId == result.jobId } ?: return
        jobRepository.saveJobManifest(
            existing.copy(
                updatedAt = System.currentTimeMillis(),
                outputPath = result.outputPath,
                dryOutputPath = result.dryOutputPath,
                fileSizeBytes = result.fileSizeBytes,
                durationSeconds = result.durationSeconds,
                engineUsed = result.engineUsed,
                hasBackgroundMusicMix = result.hasBackgroundMusicMix
            )
        )
    }

    fun refreshPreview() {
        val state = _uiState.value
        val preview = BilingualSegmenter.buildPreview(
            rawText = state.text,
            mode = state.preferences.mode,
            pacing = state.preferences.pacing,
            arVoice = state.preferences.arabicVoice,
            enVoice = state.preferences.englishVoice
        )
        _uiState.update { it.copy(preview = preview) }
    }

    fun startSynthesis(resumeJobId: String? = null) {
        val state = _uiState.value
        val rawText = state.text
        if (rawText.isBlank()) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_generate_empty_text)) }
            return
        }
        if (state.isGenerating || state.isTashkeeling || state.isImportingDocument || state.isScanningOcr) return

        val isResume = resumeJobId != null
        val jobId = resumeJobId ?: UUID.randomUUID().toString()

        val prefs = state.preferences
        val shouldAutoTashkeel = !isResume &&
            prefs.autoTashkeelBeforeTts &&
            ArabicTashkeelProcessor.containsArabic(rawText) &&
            rawText != state.lastTashkeelResultText

        if (shouldAutoTashkeel) {
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        isTashkeeling = true,
                        tashkeelProgress = null,
                        tashkeelError = null,
                        errorBanner = null,
                        statusBanner = str(R.string.vm_tashkeel_before_tts)
                    )
                }
                try {
                    val diacritized = tashkeelProcessor.diacritizeText(rawText) { completed, total ->
                        _uiState.update { it.copy(tashkeelProgress = completed to total) }
                    }
                    _uiState.update {
                        it.copy(
                            text = diacritized,
                            tashkeelUndoText = rawText,
                            lastTashkeelResultText = diacritized,
                            isTashkeeling = false,
                            tashkeelProgress = null,
                            tashkeelError = null
                        )
                    }
                    updateTextStats(diacritized, _uiState.value.directionMode)
                    refreshPreview()

                    val request = SynthesisJobRequest(
                        jobId = jobId,
                        rawText = diacritized,
                        createdAt = System.currentTimeMillis(),
                        mode = prefs.mode,
                        pacing = prefs.pacing,
                        enginePreference = prefs.enginePreference,
                        arabicVoice = prefs.arabicVoice,
                        englishVoice = prefs.englishVoice,
                        ratePercent = prefs.ratePercent,
                        concurrency = prefs.concurrency,
                        maxRetries = prefs.maxRetries,
                        autoVoiceFallback = prefs.autoVoiceFallback,
                        isResume = false,
                        isRetryMergeOnly = false,
                        isExportRegeneration = false,
                        bgmTrackPath = prefs.bgmTrackPath,
                        bgmVolumePercent = prefs.bgmVolumePercent,
                        autoSilenceRemoverEnabled = prefs.autoSilenceRemoverEnabled,
                        maxSilenceMs = prefs.maxSilenceMs,
                        customSfxPath = prefs.customSfxPath,
                        studioMasteringEnabled = prefs.studioMasteringEnabled,
                        masteringLevel = prefs.masteringLevel
                    )
                    launchForegroundSynthesis(request)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val technicalDetail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                    val fullError = str(R.string.vm_tashkeel_before_tts_failed, technicalDetail)
                    _uiState.update {
                        it.copy(
                            isTashkeeling = false,
                            tashkeelProgress = null,
                            tashkeelError = fullError,
                            errorBanner = fullError
                        )
                    }
                }
            }
            return
        }

        val createdAt = System.currentTimeMillis()
        val request = SynthesisJobRequest(
            jobId = jobId,
            rawText = rawText,
            createdAt = createdAt,
            mode = prefs.mode,
            pacing = prefs.pacing,
            enginePreference = prefs.enginePreference,
            arabicVoice = prefs.arabicVoice,
            englishVoice = prefs.englishVoice,
            ratePercent = prefs.ratePercent,
            concurrency = prefs.concurrency,
            maxRetries = prefs.maxRetries,
            autoVoiceFallback = prefs.autoVoiceFallback,
            isResume = isResume,
            isRetryMergeOnly = false,
            isExportRegeneration = false,
            bgmTrackPath = prefs.bgmTrackPath,
            bgmVolumePercent = prefs.bgmVolumePercent,
            autoSilenceRemoverEnabled = prefs.autoSilenceRemoverEnabled,
            maxSilenceMs = prefs.maxSilenceMs,
            customSfxPath = prefs.customSfxPath,
            studioMasteringEnabled = prefs.studioMasteringEnabled,
            masteringLevel = prefs.masteringLevel
        )
        launchForegroundSynthesis(request)
    }

    fun cancelSynthesis() {
        val app = getApplication<Application>()
        app.startService(TtsSynthesisService.createCancelIntent(app))
    }

    fun retryMergeCurrentJob() {
        val state = _uiState.value
        val jobId = state.currentJobId ?: return
        if (state.isGenerating) return
        val prefs = state.preferences

        val request = SynthesisJobRequest(
            jobId = jobId,
            rawText = state.text,
            createdAt = System.currentTimeMillis(),
            mode = prefs.mode,
            pacing = prefs.pacing,
            enginePreference = prefs.enginePreference,
            arabicVoice = prefs.arabicVoice,
            englishVoice = prefs.englishVoice,
            ratePercent = prefs.ratePercent,
            concurrency = prefs.concurrency,
            maxRetries = prefs.maxRetries,
            autoVoiceFallback = prefs.autoVoiceFallback,
            isResume = false,
            isRetryMergeOnly = true,
            isExportRegeneration = false,
            bgmTrackPath = prefs.bgmTrackPath,
            bgmVolumePercent = prefs.bgmVolumePercent,
            autoSilenceRemoverEnabled = prefs.autoSilenceRemoverEnabled,
            maxSilenceMs = prefs.maxSilenceMs,
            customSfxPath = prefs.customSfxPath,
            studioMasteringEnabled = prefs.studioMasteringEnabled,
            masteringLevel = prefs.masteringLevel
        )
        launchForegroundSynthesis(request)
    }

    private fun launchForegroundSynthesis(request: SynthesisJobRequest) {
        val app = getApplication<Application>()
        SynthesisCoordinator.enqueueRequest(request)
        ContextCompat.startForegroundService(
            app,
            TtsSynthesisService.createStartIntent(app, request.jobId)
        )
    }

    fun dismissProgressBanner() {
        SynthesisCoordinator.clearProgress()
        _uiState.update {
            it.copy(
                progress = JobProgress(),
                errorBanner = null,
                statusBanner = null
            )
        }
    }

    fun dismissBanners() {
        _uiState.update { it.copy(errorBanner = null, statusBanner = null) }
    }

    fun consumeSavedNotice() {
        _uiState.update { it.copy(lastSavedNotice = null) }
    }

    fun refreshJobHistory() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingHistory = true) }
            val jobs = jobRepository.loadAllJobs()
            projectHistoryRepository.backfillCompletedJobsIfEmpty(jobs)
            _uiState.update { it.copy(savedJobs = jobs, isLoadingHistory = false) }
        }
    }

    fun onHistorySearchQueryChanged(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
    }

    fun selectFolderFilter(folderId: String?) {
        _uiState.update { it.copy(selectedFolderId = folderId) }
    }

    fun createFolder(
        name: String,
        colorHex: String,
        iconName: String? = null,
        selectAfterCreate: Boolean = false
    ) {
        val clean = name.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_folder_name_required)) }
            return
        }
        viewModelScope.launch {
            val created = projectHistoryRepository.createFolder(clean, colorHex, iconName)
            if (created != null) {
                _uiState.update { state ->
                    state.copy(
                        selectedFolderId = if (selectAfterCreate) created.id else state.selectedFolderId,
                        statusBanner = str(R.string.vm_folder_created, created.name)
                    )
                }
            }
        }
    }

    fun updateFolder(
        folderId: String,
        newName: String,
        colorHex: String,
        iconName: String? = null
    ) {
        val clean = newName.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_folder_name_empty)) }
            return
        }
        viewModelScope.launch {
            if (projectHistoryRepository.updateFolder(folderId, clean, colorHex, iconName)) {
                _uiState.update { it.copy(statusBanner = str(R.string.vm_folder_renamed, clean)) }
            }
        }
    }

    fun deleteFolder(folder: FolderEntity) {
        viewModelScope.launch {
            projectHistoryRepository.deleteFolderKeepingProjects(folder.id)
            _uiState.update { state ->
                state.copy(
                    selectedFolderId = if (state.selectedFolderId == folder.id) null else state.selectedFolderId,
                    statusBanner = str(R.string.vm_folder_deleted, folder.name)
                )
            }
        }
    }

    fun moveProjectToFolder(project: ProjectHistoryEntity, targetFolder: FolderEntity?) {
        viewModelScope.launch {
            projectHistoryRepository.moveProjectToFolder(project.id, targetFolder?.id)
            val msg = if (targetFolder != null) {
                str(R.string.vm_project_moved_folder, targetFolder.name)
            } else {
                str(R.string.vm_project_moved_uncategorized)
            }
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun isProjectAudioAvailable(project: ProjectHistoryEntity): Boolean {
        return projectHistoryRepository.isAudioFileAvailable(project.tempAudioPath)
    }

    fun loadProjectIntoEditor(project: ProjectHistoryEntity) {
        if (project.fullText.isBlank()) return
        onTextChanged(project.fullText)
        _uiState.update {
            it.copy(
                importedFileName = null,
                tashkeelUndoText = null,
                lastTashkeelResultText = null,
                tashkeelError = null,
                statusBanner = str(R.string.vm_project_opened_editor, project.wordCount),
                errorBanner = null
            )
        }
    }

    fun exportProject(
        project: ProjectHistoryEntity,
        onAudioReady: (jobId: String, filePath: String) -> Unit
    ) {
        val cachedPath = project.tempAudioPath
        if (cachedPath != null && projectHistoryRepository.isAudioFileAvailable(cachedPath)) {
            onAudioReady(project.id, cachedPath)
            return
        }

        if (_uiState.value.isGenerating || _uiState.value.isRegeneratingProjectForExport) {
            _uiState.update { it.copy(errorBanner = str(R.string.vm_generation_in_progress)) }
            return
        }

        val prefs = _uiState.value.preferences
        val mode = TtsMode.fromKey(project.modeKey)
        val pacing = PacingStyle.fromKey(project.pacingKey)

        val request = SynthesisJobRequest(
            jobId = project.id,
            rawText = project.fullText,
            createdAt = project.createdAt,
            mode = mode,
            pacing = pacing,
            enginePreference = prefs.enginePreference,
            arabicVoice = project.arabicVoice.ifBlank { prefs.arabicVoice },
            englishVoice = project.englishVoice.ifBlank { prefs.englishVoice },
            ratePercent = project.ratePercent,
            concurrency = prefs.concurrency,
            maxRetries = prefs.maxRetries,
            autoVoiceFallback = prefs.autoVoiceFallback,
            isResume = false,
            isRetryMergeOnly = false,
            isExportRegeneration = true,
            bgmTrackPath = null,
            bgmVolumePercent = 0,
            autoSilenceRemoverEnabled = prefs.autoSilenceRemoverEnabled,
            maxSilenceMs = prefs.maxSilenceMs,
            customSfxPath = prefs.customSfxPath,
            studioMasteringEnabled = prefs.studioMasteringEnabled,
            masteringLevel = prefs.masteringLevel
        )
        launchForegroundSynthesis(request)
    }

    fun consumePendingExportReady() {
        _uiState.update { it.copy(pendingExportReady = null) }
    }

    fun consumePendingSrtExportReady() {
        _uiState.update { it.copy(pendingSrtExportReady = null) }
    }

    fun hasProjectSrtAvailable(project: ProjectHistoryEntity): Boolean {
        if (!project.srtContent.isNullOrBlank()) return true
        val jobDir = File(jobRepository.jobsRootDir, project.id)
        return File(jobDir, "subtitles.srt").exists() || File(jobDir, "subtitles.json").exists()
    }

    fun exportResultSrt(
        result: JobResult,
        onSrtReady: (jobId: String, srtContent: String) -> Unit
    ) {
        val inMemory = SubtitleGenerator.toSrtContent(result.subtitleCues)
        if (inMemory.isNotBlank()) {
            onSrtReady(result.jobId, inMemory)
            return
        }
        viewModelScope.launch {
            val fromDisk = jobRepository.loadJobSrtContent(result.jobId)
            if (!fromDisk.isNullOrBlank()) {
                onSrtReady(result.jobId, fromDisk)
            } else {
                _uiState.update {
                    it.copy(errorBanner = str(R.string.vm_srt_timing_missing))
                }
            }
        }
    }

    fun exportProjectSrt(
        project: ProjectHistoryEntity,
        onSrtReady: (jobId: String, srtContent: String) -> Unit
    ) {
        val cachedSrt = project.srtContent?.takeIf { it.isNotBlank() }
        if (cachedSrt != null) {
            onSrtReady(project.id, cachedSrt)
            return
        }

        viewModelScope.launch {
            val diskSrt = jobRepository.loadJobSrtContent(project.id)
            if (!diskSrt.isNullOrBlank()) {
                projectHistoryRepository.updateProjectSrt(project.id, diskSrt)
                onSrtReady(project.id, diskSrt)
                return@launch
            }

            if (_uiState.value.isGenerating || _uiState.value.isRegeneratingProjectForExport) {
                _uiState.update { it.copy(errorBanner = str(R.string.vm_generation_in_progress)) }
                return@launch
            }

            val prefs = _uiState.value.preferences
            val mode = TtsMode.fromKey(project.modeKey)
            val pacing = PacingStyle.fromKey(project.pacingKey)

            val request = SynthesisJobRequest(
                jobId = project.id,
                rawText = project.fullText,
                createdAt = project.createdAt,
                mode = mode,
                pacing = pacing,
                enginePreference = prefs.enginePreference,
                arabicVoice = project.arabicVoice.ifBlank { prefs.arabicVoice },
                englishVoice = project.englishVoice.ifBlank { prefs.englishVoice },
                ratePercent = project.ratePercent,
                concurrency = prefs.concurrency,
                maxRetries = prefs.maxRetries,
                autoVoiceFallback = prefs.autoVoiceFallback,
                isResume = false,
                isRetryMergeOnly = false,
                isExportRegeneration = true,
                exportTarget = ExportTarget.SRT,
                bgmTrackPath = null,
                bgmVolumePercent = 0,
                autoSilenceRemoverEnabled = prefs.autoSilenceRemoverEnabled,
                maxSilenceMs = prefs.maxSilenceMs,
                customSfxPath = prefs.customSfxPath,
                studioMasteringEnabled = prefs.studioMasteringEnabled,
                masteringLevel = prefs.masteringLevel
            )
            launchForegroundSynthesis(request)
        }
    }

    fun exportJobRecordSrt(
        record: SavedJobRecord,
        onSrtReady: (jobId: String, srtContent: String) -> Unit
    ) {
        viewModelScope.launch {
            val diskSrt = jobRepository.loadJobSrtContent(record.jobId)
            if (!diskSrt.isNullOrBlank()) {
                onSrtReady(record.jobId, diskSrt)
            } else {
                val syntheticProject = ProjectHistoryEntity(
                    id = record.jobId,
                    title = record.textPreview.take(40),
                    fullText = record.fullText,
                    createdAt = record.createdAt,
                    wordCount = record.fullText.trim().split(Regex("""\s+""")).count { it.isNotEmpty() },
                    tempAudioPath = record.outputPath,
                    modeKey = record.mode.key,
                    pacingKey = record.pacing.key,
                    arabicVoice = record.arabicVoice,
                    englishVoice = record.englishVoice,
                    ratePercent = record.ratePercent,
                    durationSeconds = record.durationSeconds,
                    fileSizeBytes = record.fileSizeBytes,
                    engineUsed = record.engineUsed
                )
                exportProjectSrt(syntheticProject, onSrtReady)
            }
        }
    }

    fun deleteProjectFromHistory(project: ProjectHistoryEntity) {
        viewModelScope.launch {
            val activeResult = _uiState.value.jobResult
            if (activeResult?.jobId == project.id) {
                audioPlayer.stopAndUnload()
            }
            projectHistoryRepository.deleteProjectAndAudio(project)
            _uiState.update { state ->
                state.copy(
                    jobResult = if (state.jobResult?.jobId == project.id) null else state.jobResult,
                    currentJobId = if (state.currentJobId == project.id) null else state.currentJobId,
                    statusBanner = str(R.string.vm_project_deleted)
                )
            }
            refreshJobHistory()
        }
    }

    fun loadJobIntoPlayer(record: SavedJobRecord, autoPlay: Boolean = true) {
        val path = record.outputPath ?: return
        audioPlayer.loadFile(path, autoPlay = autoPlay)
        _uiState.update {
            it.copy(
                currentJobId = record.jobId,
                jobResult = JobResult(
                    jobId = record.jobId,
                    outputPath = path,
                    dryOutputPath = record.dryOutputPath ?: path,
                    fileSizeBytes = record.fileSizeBytes,
                    durationSeconds = record.durationSeconds,
                    totalChunks = record.completedChunks,
                    totalElapsedSeconds = 0.0,
                    wordsProcessed = record.fullText.split(Regex("""\s+""")).count { w -> w.isNotEmpty() },
                    charsProcessed = record.fullText.length,
                    engineUsed = record.engineUsed,
                    hasBackgroundMusicMix = record.hasBackgroundMusicMix
                ),
                statusBanner = str(R.string.vm_loaded_saved_audio, record.durationSeconds.toString())
            )
        }
    }

    fun loadJobTextIntoEditor(record: SavedJobRecord) {
        if (record.fullText.isBlank()) return
        onTextChanged(record.fullText)
        _uiState.update { it.copy(statusBanner = str(R.string.vm_loaded_manuscript, record.jobId.take(8))) }
    }

    fun resumeSavedJob(record: SavedJobRecord) {
        if (record.fullText.isBlank()) return
        onTextChanged(record.fullText)
        viewModelScope.launch {
            settingsStore.updatePreferences {
                it.copy(
                    mode = record.mode,
                    pacing = record.pacing,
                    arabicVoice = record.arabicVoice,
                    englishVoice = record.englishVoice,
                    ratePercent = record.ratePercent
                )
            }
            startSynthesis(resumeJobId = record.jobId)
        }
    }

    fun deleteSavedJob(jobId: String) {
        viewModelScope.launch {
            jobRepository.deleteJob(jobId)
            projectHistoryRepository.deleteProjectById(jobId)
            refreshJobHistory()
        }
    }

    fun suggestSaveFileName(jobId: String, filePath: String): String =
        jobRepository.suggestDefaultFileName(jobId, filePath)

    fun suggestSrtFileName(jobId: String): String =
        jobRepository.suggestDefaultSrtFileName(jobId)

    fun resolveTreeFolderLabel(treeUri: Uri): String =
        jobRepository.resolveTreeDisplayPath(treeUri)

    fun exportAudioToDownloads(
        jobId: String,
        filePath: String,
        customFileName: String? = null,
        targetTreeUri: Uri? = null,
        displayFolderName: String? = null
    ) {
        viewModelScope.launch {
            val result = jobRepository.exportAudioToDownloads(
                jobId = jobId,
                sourcePath = filePath,
                customFileName = customFileName,
                targetTreeUri = targetTreeUri,
                displayFolderName = displayFolderName
            )
            result.onSuccess { saved ->
                val msg = str(R.string.vm_saved_notice, saved.fileName, saved.finalPath)
                _uiState.update {
                    it.copy(
                        statusBanner = str(R.string.vm_saved_banner, saved.fileName, saved.finalPath),
                        lastSavedNotice = msg,
                        errorBanner = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = str(R.string.vm_save_failed, err.message ?: err.javaClass.simpleName)) }
            }
        }
    }

    fun exportSrtToDownloads(
        jobId: String,
        srtContent: String,
        customFileName: String? = null,
        targetTreeUri: Uri? = null,
        displayFolderName: String? = null
    ) {
        viewModelScope.launch {
            val result = jobRepository.exportSrtToDownloads(
                jobId = jobId,
                srtContent = srtContent,
                customFileName = customFileName,
                targetTreeUri = targetTreeUri,
                displayFolderName = displayFolderName
            )
            result.onSuccess { saved ->
                val msg = str(R.string.vm_srt_exported_notice, saved.fileName, saved.finalPath)
                _uiState.update {
                    it.copy(
                        statusBanner = str(R.string.vm_srt_exported_banner, saved.fileName, saved.finalPath),
                        lastSavedNotice = msg,
                        errorBanner = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = str(R.string.vm_srt_export_failed, err.message ?: err.javaClass.simpleName)) }
            }
        }
    }

    fun createShareIntent(filePath: String): Intent? = jobRepository.buildShareIntent(filePath)

    fun createTtsSettingsIntents(): List<Intent> = androidTtsEngine.createInstallOrSettingsIntents()

    fun runDiagnostics() {
        if (_uiState.value.isRunningDiagnostics) return
        val prefs = _uiState.value.preferences
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningDiagnostics = true) }
            val report = EdgeTtsClient.runDiagnostics(
                tempDir = jobRepository.diagnosticsDir,
                enVoice = prefs.englishVoice,
                arVoice = prefs.arabicVoice,
                androidTtsEngine = androidTtsEngine
            )
            _uiState.update {
                it.copy(
                    diagnosticReport = report,
                    isRunningDiagnostics = false
                )
            }
        }
    }

    private fun updateTextStats(text: String, directionMode: TextDirectionMode) {
        val chars = text.length
        val words = if (text.isBlank()) 0 else text.trim().split(Regex("""\s+""")).size
        val lines = if (text.isEmpty()) 0 else text.split('\n').size
        val arCount = arabicRegex.findAll(text).count()
        val enCount = latinRegex.findAll(text).count()
        val totalLetters = arCount + enCount
        val label = when {
            totalLetters == 0 -> str(R.string.vm_stats_lang_neutral)
            arCount > 0 && enCount > 0 -> {
                val arPct = (arCount * 100) / totalLetters
                val enPct = 100 - arPct
                str(R.string.vm_stats_lang_bilingual, arPct, enPct)
            }
            arCount > 0 -> str(R.string.vm_stats_lang_arabic)
            else -> str(R.string.vm_stats_lang_english)
        }
        val sample = text.trim().take(100)
        val isRtl = when (directionMode) {
            TextDirectionMode.RTL -> true
            TextDirectionMode.LTR -> false
            TextDirectionMode.AUTO -> arabicRegex.containsMatchIn(sample)
        }
        val estimatedPages = TextStats.estimatePages(words)
        _uiState.update {
            it.copy(
                textStats = TextStats(
                    words = words,
                    chars = chars,
                    lines = lines,
                    estimatedPages = estimatedPages,
                    languageLabel = label,
                    isRtl = isRtl
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        val s = audioPlayer.state.value
        if (!s.isPlaying && !s.isSleepTimerActive) {
            audioPlayer.release()
        }
        androidTtsEngine.shutdown()
    }
}
