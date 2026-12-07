package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Segment
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Segment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.JobRepository
import com.example.data.SettingsStore
import com.example.data.StudioPreferences
import com.example.engine.DocumentTextExtractor
import com.example.ui.components.BottomAdContainer
import com.example.ui.components.BrandedLaunchScreen
import com.example.ui.components.GuideBottomSheet
import com.example.ui.components.PresetsBottomSheet
import com.example.ui.components.ProjectHistoryBottomSheet
import com.example.ui.components.SaveAudioDialog
import com.example.ui.components.SleepTimerBottomSheet
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.InspectorScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.EdgeTtsStudioTheme
import com.example.viewmodel.StartupUiState
import com.example.viewmodel.StudioViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.example.MainActivity
import com.example.R
import com.example.ui.components.CrashReportDialog
import com.example.util.AppCrashHandler
import com.example.util.AppLanguage
import com.example.util.AppLanguageStore
import com.example.util.AppLocaleProvider
import com.example.util.FeedbackSupportHelper
import com.example.util.ShareAppHelper

private data class SaveDialogState(
    val jobId: String,
    val sourcePath: String? = null,
    val srtContent: String? = null,
    val fallbackBase: String,
    val requiredExtWithDot: String,
    val fileNameInput: String,
    val selectedTreeUri: Uri? = null,
    val folderLabel: String = JobRepository.DEFAULT_DOWNLOAD_FOLDER_LABEL
) {
    val isSrtMode: Boolean
        get() = requiredExtWithDot.equals(".srt", ignoreCase = true)
}

const val ROUTE_STUDIO = "studio"
const val ROUTE_INSPECTOR = "inspector"
const val ROUTE_HISTORY = "history"
const val ROUTE_DIAGNOSTICS = "diagnostics"

private data class StudioNavDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val studioDestinations = listOf(
    StudioNavDestination(ROUTE_STUDIO, R.string.nav_studio, Icons.Filled.GraphicEq, Icons.Outlined.GraphicEq),
    StudioNavDestination(ROUTE_INSPECTOR, R.string.nav_inspector, Icons.Filled.Segment, Icons.Outlined.Segment),
    StudioNavDestination(ROUTE_HISTORY, R.string.nav_history, Icons.Filled.History, Icons.Outlined.History),
    StudioNavDestination(ROUTE_DIAGNOSTICS, R.string.nav_diagnostics, Icons.Filled.NetworkCheck, Icons.Outlined.NetworkCheck)
)

private enum class StudioAppStage {
    LAUNCH,
    STUDIO
}

@Composable
fun StudioApp(
    startupState: StartupUiState? = null
) {
    val activityContext = LocalContext.current
    val scope = rememberCoroutineScope()
    val appLanguageStore = remember(activityContext) { AppLanguageStore(activityContext) }
    var appLanguage by remember {
        mutableStateOf(startupState?.takeIf { it.isReady }?.appLanguage ?: appLanguageStore.getLanguage())
    }
    val toggleAppLanguage: () -> Unit = {
        val next = appLanguage.toggled()
        appLanguageStore.setLanguage(next)
        appLanguage = next
    }

    val settingsStore = remember(activityContext) { SettingsStore(activityContext) }
    val themePrefs by settingsStore.preferencesFlow.collectAsStateWithLifecycle(
        initialValue = StudioPreferences(darkTheme = startupState?.darkTheme ?: true)
    )
    val activeCrashReport by AppCrashHandler.activeCrashReport.collectAsStateWithLifecycle()

    var isStartupResolved by remember { mutableStateOf(startupState?.isReady ?: false) }

    LaunchedEffect(startupState) {
        if (startupState != null) {
            if (startupState.isReady) {
                appLanguage = startupState.appLanguage
                isStartupResolved = true
            }
        } else if (!isStartupResolved) {
            withContext(Dispatchers.IO) {
                appLanguageStore.getLanguage()
            }.let { loadedLanguage ->
                appLanguage = loadedLanguage
            }
            isStartupResolved = true
        }
    }

    val currentStage = if (!isStartupResolved) {
        StudioAppStage.LAUNCH
    } else {
        StudioAppStage.STUDIO
    }

    EdgeTtsStudioTheme(darkTheme = themePrefs.darkTheme) {
        AppLocaleProvider(language = appLanguage) {
            Crossfade(
                targetState = currentStage,
                animationSpec = tween(durationMillis = 320),
                label = "studio_app_stage_fade"
            ) { stage ->
                when (stage) {
                    StudioAppStage.LAUNCH -> {
                        BrandedLaunchScreen()
                    }

                    StudioAppStage.STUDIO -> {
                        val studioViewModel: StudioViewModel = viewModel()
                        MainStudioContent(
                            viewModel = studioViewModel,
                            appLanguage = appLanguage,
                            onToggleLanguage = toggleAppLanguage
                        )
                    }
                }
            }
        }

        activeCrashReport?.let { crashReport ->
            AppLocaleProvider(language = appLanguage) {
                CrashReportDialog(
                    report = crashReport,
                    onDismiss = { AppCrashHandler.dismissActiveCrash(activityContext) },
                    onRestartApp = {
                        AppCrashHandler.dismissActiveCrash(activityContext)
                        val restartIntent = Intent(activityContext, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        }
                        runCatching { activityContext.startActivity(restartIntent) }
                    }
                )
            }
        }
    }
}

@Composable
private fun MainStudioContent(
    viewModel: StudioViewModel,
    appLanguage: AppLanguage,
    onToggleLanguage: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(appLanguage) {
        viewModel.refreshLocalizedStats()
    }

    var showPresetsSheet by remember { mutableStateOf(false) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var showProjectHistorySheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var saveDialogState by remember { mutableStateOf<SaveDialogState?>(null) }
    var pendingLegacySaveRequest by remember { mutableStateOf<SaveDialogState?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingNotificationAction?.invoke()
        pendingNotificationAction = null
    }

    fun runWithNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingNotificationAction = action
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingLegacySaveRequest?.let { req ->
            if (req.isSrtMode) {
                viewModel.exportSrtToDownloads(
                    jobId = req.jobId,
                    srtContent = req.srtContent.orEmpty(),
                    customFileName = req.fileNameInput,
                    targetTreeUri = req.selectedTreeUri,
                    displayFolderName = req.folderLabel
                )
            } else {
                viewModel.exportAudioToDownloads(
                    jobId = req.jobId,
                    filePath = req.sourcePath.orEmpty(),
                    customFileName = req.fileNameInput,
                    targetTreeUri = req.selectedTreeUri,
                    displayFolderName = req.folderLabel
                )
            }
        }
        pendingLegacySaveRequest = null
    }

    val openDocumentTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            } catch (_: Exception) {
            }
            val label = viewModel.resolveTreeFolderLabel(treeUri)
            saveDialogState = saveDialogState?.copy(
                selectedTreeUri = treeUri,
                folderLabel = label
            )
        }
    }

    val pickBgmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { audioUri ->
        if (audioUri != null) {
            viewModel.selectBgmUri(audioUri)
        }
    }

    val pickCustomSfxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { audioUri ->
        if (audioUri != null) {
            viewModel.selectCustomSfxUri(audioUri)
        }
    }

    val importDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { docUri ->
        if (docUri != null) {
            viewModel.importDocumentUri(docUri)
        }
    }

    val scanPageOcrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { imageUri ->
        if (imageUri != null) {
            viewModel.scanImageUri(imageUri)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    LaunchedEffect(uiState.lastSavedNotice) {
        val notice = uiState.lastSavedNotice
        if (!notice.isNullOrBlank()) {
            Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
            viewModel.consumeSavedNotice()
        }
    }

    LaunchedEffect(uiState.statusBanner, uiState.errorBanner) {
        val isError = !uiState.errorBanner.isNullOrBlank()
        val msg = uiState.errorBanner ?: uiState.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(
                message = msg,
                duration = if (isError) SnackbarDuration.Long else SnackbarDuration.Short
            )
            viewModel.dismissBanners()
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openSaveDialog(jobId: String, filePath: String) {
        val suggested = viewModel.suggestSaveFileName(jobId, filePath)
        val ext = if (File(filePath).extension.equals("wav", ignoreCase = true)) ".wav" else ".mp3"
        val base = suggested.removeSuffix(ext)
        saveDialogState = SaveDialogState(
            jobId = jobId,
            sourcePath = filePath,
            srtContent = null,
            fallbackBase = base,
            requiredExtWithDot = ext,
            fileNameInput = suggested,
            selectedTreeUri = null,
            folderLabel = JobRepository.DEFAULT_DOWNLOAD_FOLDER_LABEL
        )
    }

    fun openSaveSrtDialog(jobId: String, srtContent: String) {
        val suggested = viewModel.suggestSrtFileName(jobId)
        val base = suggested.removeSuffix(".srt")
        saveDialogState = SaveDialogState(
            jobId = jobId,
            sourcePath = null,
            srtContent = srtContent,
            fallbackBase = base,
            requiredExtWithDot = ".srt",
            fileNameInput = suggested,
            selectedTreeUri = null,
            folderLabel = JobRepository.DEFAULT_DOWNLOAD_FOLDER_LABEL
        )
    }

    LaunchedEffect(uiState.pendingExportReady) {
        val ready = uiState.pendingExportReady ?: return@LaunchedEffect
        openSaveDialog(ready.first, ready.second)
        viewModel.consumePendingExportReady()
    }

    LaunchedEffect(uiState.pendingSrtExportReady) {
        val ready = uiState.pendingSrtExportReady ?: return@LaunchedEffect
        openSaveSrtDialog(ready.first, ready.second)
        viewModel.consumePendingSrtExportReady()
    }

    fun confirmSaveRequest(req: SaveDialogState) {
        if (req.selectedTreeUri == null && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingLegacySaveRequest = req
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        if (req.isSrtMode) {
            viewModel.exportSrtToDownloads(
                jobId = req.jobId,
                srtContent = req.srtContent.orEmpty(),
                customFileName = req.fileNameInput,
                targetTreeUri = req.selectedTreeUri,
                displayFolderName = req.folderLabel
            )
        } else {
            viewModel.exportAudioToDownloads(
                jobId = req.jobId,
                filePath = req.sourcePath.orEmpty(),
                customFileName = req.fileNameInput,
                targetTreeUri = req.selectedTreeUri,
                displayFolderName = req.folderLabel
            )
        }
    }

    fun shareMp3File(path: String) {
        val intent = viewModel.createShareIntent(path)
        if (intent != null) {
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.share_audio_chooser_title))
            )
        }
    }

    fun openTtsVoiceSettings() {
        for (intent in viewModel.createTtsSettingsIntents()) {
            try {
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    EdgeTtsStudioTheme(darkTheme = uiState.preferences.darkTheme) {
        androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 840.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                                windowInsets = WindowInsets(0, 0, 0, 0)
                            ) {
                                studioDestinations.forEach { dest ->
                                    val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                    val labelText = stringResource(id = dest.labelRes)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(dest.route) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = labelText
                                            )
                                        },
                                        label = { Text(labelText, style = MaterialTheme.typography.labelSmall) },
                                        modifier = Modifier.testTag("nav_${dest.route}")
                                    )
                                }
                            }
                        }

                        // Fixed 50dp Bottom Ad Container; Scaffold's innerPadding automatically adds
                        // bottom padding to the main content so buttons and text are never covered.
                        BottomAdContainer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            studioDestinations.forEach { dest ->
                                val selected = currentDestination?.hierarchy?.any { it.route == dest.route } == true
                                val labelText = stringResource(id = dest.labelRes)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = labelText
                                        )
                                    },
                                    label = { Text(labelText, style = MaterialTheme.typography.labelSmall) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_STUDIO,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(ROUTE_STUDIO) {
                            StudioScreen(
                                uiState = uiState,
                                playerState = playerState,
                                onTextChanged = viewModel::onTextChanged,
                                onClearText = viewModel::clearText,
                                onImportFileClick = {
                                    importDocumentLauncher.launch(DocumentTextExtractor.ACCEPTED_MIME_TYPES)
                                },
                                onScanOcrClick = {
                                    scanPageOcrLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onCycleDirection = viewModel::cycleDirectionMode,
                                onModeChanged = viewModel::setMode,
                                onPacingChanged = viewModel::setPacing,
                                onEngineChanged = viewModel::setEnginePreference,
                                onArabicVoiceChanged = viewModel::setArabicVoice,
                                onEnglishVoiceChanged = viewModel::setEnglishVoice,
                                onRateChanged = viewModel::setRatePercent,
                                onConcurrencyChanged = viewModel::setConcurrency,
                                onMaxRetriesChanged = viewModel::setMaxRetries,
                                onAutoFallbackChanged = viewModel::setAutoVoiceFallback,
                                onGenerateClick = {
                                    runWithNotificationPermission { viewModel.startSynthesis() }
                                },
                                onCancelClick = viewModel::cancelSynthesis,
                                onResumeClick = {
                                    uiState.currentJobId?.let { jobId ->
                                        runWithNotificationPermission { viewModel.startSynthesis(resumeJobId = jobId) }
                                    }
                                },
                                onRetryMergeClick = {
                                    runWithNotificationPermission { viewModel.retryMergeCurrentJob() }
                                },
                                onOpenTtsSettings = ::openTtsVoiceSettings,
                                onDismissProgress = viewModel::dismissProgressBanner,
                                onToggleTheme = viewModel::toggleTheme,
                                onOpenHistory = { showProjectHistorySheet = true },
                                onOpenPresets = { showPresetsSheet = true },
                                onOpenGuide = { showGuideSheet = true },
                                onTogglePlayPause = viewModel.audioPlayer::togglePlayPause,
                                onSeekTo = viewModel.audioPlayer::seekTo,
                                onSkipBy = viewModel.audioPlayer::skipBy,
                                onSpeedSelected = viewModel.audioPlayer::setPlaybackSpeed,
                                onVolumeChanged = viewModel.audioPlayer::setVolume,
                                onToggleMute = viewModel.audioPlayer::toggleMute,
                                onSaveMp3 = {
                                    uiState.jobResult?.let { res ->
                                        openSaveDialog(res.jobId, res.outputPath)
                                    }
                                },
                                onExportSrt = {
                                    uiState.jobResult?.let { res ->
                                        viewModel.exportResultSrt(res) { jobId, srt ->
                                            openSaveSrtDialog(jobId, srt)
                                        }
                                    }
                                },
                                onShareMp3 = {
                                    uiState.jobResult?.let { res -> shareMp3File(res.outputPath) }
                                },
                                onOpenSleepTimer = { showSleepTimerSheet = true },
                                onPickBgmClick = { pickBgmLauncher.launch("audio/*") },
                                onClearBgmClick = viewModel::clearBgmTrack,
                                onBgmVolumeChanged = viewModel::setBgmVolumePercent,
                                onApplyBgmMixToCurrentClick = { viewModel.applyBgmMixToCurrentJob() },
                                onSetTipsBannerExpanded = viewModel::setTipsBannerExpanded,
                                onAutoTashkeelClick = viewModel::diacritizeCurrentText,
                                onUndoTashkeelClick = viewModel::undoTashkeel,
                                onAutoTashkeelBeforeTtsChanged = viewModel::setAutoTashkeelBeforeTts,
                                onAutoSilenceRemoverChanged = viewModel::setAutoSilenceRemoverEnabled,
                                onMaxSilenceMsChanged = viewModel::setMaxSilenceMs,
                                onDismissTashkeelError = viewModel::dismissTashkeelError,
                                onPickCustomSfxClick = { pickCustomSfxLauncher.launch("audio/*") },
                                onClearCustomSfxClick = viewModel::clearCustomSfx,
                                onStudioMasteringChanged = viewModel::setStudioMasteringEnabled,
                                onMasteringLevelChanged = viewModel::setMasteringLevel,
                                onContactFeedbackClick = {
                                    FeedbackSupportHelper.openFeedbackEmailOrCopy(context) { copiedMsg ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = copiedMsg,
                                                duration = SnackbarDuration.Long
                                            )
                                        }
                                    }
                                },
                                onShareAppClick = {
                                    ShareAppHelper.shareApp(context, appLanguage)
                                },
                                onJoinTelegramClick = {
                                    ShareAppHelper.openTelegramChannel(context, appLanguage) { copiedMsg ->
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = copiedMsg,
                                                duration = SnackbarDuration.Long
                                            )
                                        }
                                    }
                                },
                                onToggleLanguage = onToggleLanguage
                            )
                        }

                        composable(ROUTE_INSPECTOR) {
                            InspectorScreen(uiState = uiState)
                        }

                        composable(ROUTE_HISTORY) {
                            HistoryScreen(
                                uiState = uiState,
                                onRefresh = viewModel::refreshJobHistory,
                                onPlayJob = { job ->
                                    viewModel.loadJobIntoPlayer(job, autoPlay = true)
                                    navigateToTab(ROUTE_STUDIO)
                                },
                                onSaveJobMp3 = { job ->
                                    job.outputPath?.let { openSaveDialog(job.jobId, it) }
                                },
                                onExportJobSrt = { job ->
                                    viewModel.exportJobRecordSrt(job) { jobId, srt ->
                                        openSaveSrtDialog(jobId, srt)
                                    }
                                },
                                onShareJobMp3 = { job ->
                                    job.outputPath?.let { shareMp3File(it) }
                                },
                                onResumeJob = { job ->
                                    runWithNotificationPermission {
                                        viewModel.resumeSavedJob(job)
                                        navigateToTab(ROUTE_STUDIO)
                                    }
                                },
                                onLoadText = { job ->
                                    viewModel.loadJobTextIntoEditor(job)
                                    navigateToTab(ROUTE_STUDIO)
                                },
                                onDeleteJob = viewModel::deleteSavedJob
                            )
                        }

                        composable(ROUTE_DIAGNOSTICS) {
                            DiagnosticsScreen(
                                uiState = uiState,
                                onRunDiagnostics = viewModel::runDiagnostics
                            )
                        }
                    }
                }
            }
        }

        if (showPresetsSheet) {
            PresetsBottomSheet(
                onSelectPreset = viewModel::applyPreset,
                onDismiss = { showPresetsSheet = false }
            )
        }

        if (showGuideSheet) {
            GuideBottomSheet(
                onDismiss = { showGuideSheet = false }
            )
        }

        if (showProjectHistorySheet) {
            ProjectHistoryBottomSheet(
                projects = uiState.projectHistory,
                folders = uiState.folders,
                selectedFolderId = uiState.selectedFolderId,
                searchQuery = uiState.historySearchQuery,
                isAudioAvailable = viewModel::isProjectAudioAvailable,
                onSearchQueryChange = viewModel::onHistorySearchQueryChanged,
                onSelectFolder = viewModel::selectFolderFilter,
                onCreateFolder = { name, colorHex ->
                    viewModel.createFolder(name = name, colorHex = colorHex, selectAfterCreate = true)
                },
                onUpdateFolder = { folderId, newName, colorHex ->
                    viewModel.updateFolder(folderId = folderId, newName = newName, colorHex = colorHex)
                },
                onDeleteFolder = viewModel::deleteFolder,
                onMoveProjectToFolder = viewModel::moveProjectToFolder,
                onLoadIntoEditor = { project ->
                    viewModel.loadProjectIntoEditor(project)
                    showProjectHistorySheet = false
                },
                onExportProject = { project ->
                    showProjectHistorySheet = false
                    if (viewModel.isProjectAudioAvailable(project)) {
                        viewModel.exportProject(project) { jobId, audioPath ->
                            openSaveDialog(jobId, audioPath)
                        }
                    } else {
                        runWithNotificationPermission {
                            viewModel.exportProject(project) { jobId, audioPath ->
                                openSaveDialog(jobId, audioPath)
                            }
                        }
                    }
                },
                onExportProjectSrt = { project ->
                    showProjectHistorySheet = false
                    if (viewModel.hasProjectSrtAvailable(project)) {
                        viewModel.exportProjectSrt(project) { jobId, srt ->
                            openSaveSrtDialog(jobId, srt)
                        }
                    } else {
                        runWithNotificationPermission {
                            viewModel.exportProjectSrt(project) { jobId, srt ->
                                openSaveSrtDialog(jobId, srt)
                            }
                        }
                    }
                },
                onDeleteProject = { project ->
                    viewModel.deleteProjectFromHistory(project)
                },
                onDismiss = { showProjectHistorySheet = false }
            )
        }

        if (showSleepTimerSheet) {
            SleepTimerBottomSheet(
                playerState = playerState,
                onSelectMinutes = { minutes ->
                    runWithNotificationPermission {
                        viewModel.audioPlayer.startSleepTimerMinutes(minutes)
                    }
                },
                onSelectEndOfTrack = {
                    runWithNotificationPermission {
                        viewModel.audioPlayer.startSleepTimerEndOfTrack()
                    }
                },
                onCancelTimer = {
                    viewModel.audioPlayer.cancelSleepTimer()
                },
                onDismiss = { showSleepTimerSheet = false }
            )
        }

        val currentSaveDialog = saveDialogState
        if (currentSaveDialog != null) {
            val previewName = JobRepository.normalizeAudioFileName(
                rawName = currentSaveDialog.fileNameInput,
                fallbackBase = currentSaveDialog.fallbackBase,
                requiredExtWithDot = currentSaveDialog.requiredExtWithDot
            )
            SaveAudioDialog(
                fileName = currentSaveDialog.fileNameInput,
                requiredExtWithDot = currentSaveDialog.requiredExtWithDot,
                folderPathLabel = currentSaveDialog.folderLabel,
                isCustomFolder = currentSaveDialog.selectedTreeUri != null,
                previewNormalizedFileName = previewName,
                dialogTitle = stringResource(
                    id = if (currentSaveDialog.isSrtMode) {
                        R.string.save_srt_dialog_title
                    } else {
                        R.string.save_audio_dialog_title
                    }
                ),
                confirmIcon = if (currentSaveDialog.isSrtMode) {
                    Icons.Filled.Subtitles
                } else {
                    Icons.Filled.Download
                },
                onFileNameChange = { updated ->
                    saveDialogState = currentSaveDialog.copy(fileNameInput = updated)
                },
                onChangeFolderClick = {
                    openDocumentTreeLauncher.launch(currentSaveDialog.selectedTreeUri)
                },
                onResetDefaultFolder = {
                    saveDialogState = currentSaveDialog.copy(
                        selectedTreeUri = null,
                        folderLabel = JobRepository.DEFAULT_DOWNLOAD_FOLDER_LABEL
                    )
                },
                onConfirmSave = {
                    saveDialogState = null
                    confirmSaveRequest(currentSaveDialog)
                },
                onDismiss = {
                    saveDialogState = null
                }
            )
        }
    }
}
