package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlayerUiState
import com.example.engine.ArabicTashkeelProcessor
import com.example.engine.BuiltInSfxType
import com.example.engine.SfxCatalog
import com.example.model.CatalogVoices
import com.example.model.MasteringLevel
import com.example.model.PacingStyle
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import com.example.model.VoiceOption
import com.example.ui.components.AudioPlayerCard
import com.example.ui.components.BackgroundMusicCard
import com.example.ui.components.ContactFeedbackButton
import com.example.ui.components.ImportantTipsBanner
import com.example.ui.components.JoinTelegramChannelButton
import com.example.ui.components.ProgressStatusCard
import com.example.ui.components.ShareAppButton
import com.example.ui.components.StudioHeroCard
import com.example.ui.components.VoicePickerBottomSheet
import com.example.ui.theme.StudioMonoFontFamily
import com.example.util.FeedbackSupportHelper
import com.example.util.LocalAppLanguage
import com.example.util.ShareAppHelper
import com.example.viewmodel.StudioUiState
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    uiState: StudioUiState,
    playerState: PlayerUiState,
    onTextChanged: (String) -> Unit,
    onClearText: () -> Unit,
    onImportFileClick: () -> Unit,
    onCycleDirection: () -> Unit,
    onModeChanged: (TtsMode) -> Unit,
    onPacingChanged: (PacingStyle) -> Unit,
    onEngineChanged: (TtsEnginePreference) -> Unit,
    onArabicVoiceChanged: (String) -> Unit,
    onEnglishVoiceChanged: (String) -> Unit,
    onRateChanged: (Int) -> Unit,
    onConcurrencyChanged: (Int) -> Unit,
    onMaxRetriesChanged: (Int) -> Unit,
    onAutoFallbackChanged: (Boolean) -> Unit,
    onGenerateClick: () -> Unit,
    onCancelClick: () -> Unit,
    onResumeClick: () -> Unit,
    onRetryMergeClick: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onDismissProgress: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenGuide: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Int) -> Unit,
    onSkipBy: (Int) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onVolumeChanged: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onSaveMp3: () -> Unit,
    onExportSrt: () -> Unit,
    onShareMp3: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onPickBgmClick: () -> Unit,
    onClearBgmClick: () -> Unit,
    onBgmVolumeChanged: (Int) -> Unit,
    onApplyBgmMixToCurrentClick: () -> Unit,
    onSetTipsBannerExpanded: (Boolean) -> Unit,
    onAutoTashkeelClick: () -> Unit,
    onUndoTashkeelClick: () -> Unit,
    onAutoTashkeelBeforeTtsChanged: (Boolean) -> Unit,
    onAutoSilenceRemoverChanged: (Boolean) -> Unit,
    onMaxSilenceMsChanged: (Int) -> Unit,
    onDismissTashkeelError: () -> Unit = {},
    onScanOcrClick: () -> Unit = {},
    onPickCustomSfxClick: () -> Unit = {},
    onClearCustomSfxClick: () -> Unit = {},
    onStudioMasteringChanged: (Boolean) -> Unit = {},
    onMasteringLevelChanged: (MasteringLevel) -> Unit = {},
    onContactFeedbackClick: (() -> Unit)? = null,
    onShareAppClick: (() -> Unit)? = null,
    onJoinTelegramClick: (() -> Unit)? = null,
    onToggleLanguage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val localContext = LocalContext.current
    val currentLanguage = LocalAppLanguage.current
    val handleShareAppClick: () -> Unit = {
        onShareAppClick?.invoke() ?: ShareAppHelper.shareApp(localContext, currentLanguage)
    }
    val handleJoinTelegramClick: () -> Unit = {
        onJoinTelegramClick?.invoke() ?: ShareAppHelper.openTelegramChannel(localContext, currentLanguage)
    }
    var showArabicPicker by remember { mutableStateOf(false) }
    var showEnglishPicker by remember { mutableStateOf(false) }

    val selectedArVoice = remember(uiState.preferences.arabicVoice) {
        CatalogVoices.arabicVoices.firstOrNull { it.id == uiState.preferences.arabicVoice }
            ?: CatalogVoices.arabicVoices.first()
    }
    val selectedEnVoice = remember(uiState.preferences.englishVoice) {
        CatalogVoices.englishVoices.firstOrNull { it.id == uiState.preferences.englishVoice }
            ?: CatalogVoices.englishVoices.first()
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val showExpandedTopActions = maxWidth >= 700.dp
        val showHistoryLabelInTopBar = maxWidth >= 480.dp
        val isWide = maxWidth >= 840.dp

        Column(modifier = Modifier.fillMaxSize()) {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = onToggleLanguage,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .height(36.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("top_language_toggle_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.action_toggle_language),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    FilledTonalButton(
                        onClick = onOpenHistory,
                        contentPadding = PaddingValues(
                            horizontal = if (showHistoryLabelInTopBar) 10.dp else 8.dp,
                            vertical = 6.dp
                        ),
                        modifier = Modifier
                            .height(40.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("history_top_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.projectHistory.isNotEmpty()) {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ) {
                                        Text("${uiState.projectHistory.size}")
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.History,
                                contentDescription = stringResource(id = R.string.action_history),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (showHistoryLabelInTopBar) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.action_history),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    if (showExpandedTopActions) {
                        FilledTonalButton(
                            onClick = handleShareAppClick,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .height(40.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("share_app_top_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = stringResource(id = R.string.share_app_title),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(id = R.string.share_app_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    } else {
                        FilledTonalIconButton(
                            onClick = handleShareAppClick,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ),
                            modifier = Modifier
                                .size(38.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("share_app_top_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = stringResource(id = R.string.share_app_title),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.preferences.darkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = stringResource(
                                id = if (uiState.preferences.darkTheme) R.string.theme_switch_to_light else R.string.theme_switch_to_dark
                            ),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
                windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                StudioHeroCard(
                    onOpenPresets = onOpenPresets,
                    onOpenGuide = onOpenGuide
                )

            ProgressStatusCard(
                progress = uiState.progress,
                liveElapsedSeconds = uiState.liveElapsedSeconds,
                onResume = onResumeClick,
                onRetryMerge = onRetryMergeClick,
                onOpenTtsSettings = onOpenTtsSettings,
                onDismiss = onDismissProgress
            )

            val jobResult = uiState.jobResult
            if (jobResult != null && !uiState.isGenerating) {
                AudioPlayerCard(
                    result = jobResult,
                    playerState = playerState,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    onSkipBy = onSkipBy,
                    onSpeedSelected = onSpeedSelected,
                    onVolumeChanged = onVolumeChanged,
                    onToggleMute = onToggleMute,
                    onSaveMp3 = onSaveMp3,
                    onExportSrt = onExportSrt,
                    onShareMp3 = onShareMp3,
                    onOpenSleepTimer = onOpenSleepTimer
                )
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier.weight(1.15f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ImportantTipsBanner(
                            isOnline = uiState.isOnline,
                            textStats = uiState.textStats,
                            isExpanded = uiState.preferences.tipsBannerExpanded,
                            onSetExpanded = onSetTipsBannerExpanded
                        )
                        ManuscriptInputCard(
                            uiState = uiState,
                            onTextChanged = onTextChanged,
                            onClearText = onClearText,
                            onImportFileClick = onImportFileClick,
                            onScanOcrClick = onScanOcrClick,
                            onCycleDirection = onCycleDirection,
                            onAutoTashkeelClick = onAutoTashkeelClick,
                            onUndoTashkeelClick = onUndoTashkeelClick,
                            onDismissTashkeelError = onDismissTashkeelError,
                            onPickCustomSfxClick = onPickCustomSfxClick,
                            onClearCustomSfxClick = onClearCustomSfxClick
                        )
                    }
                    Column(
                        modifier = Modifier.weight(0.85f),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        VoiceSettingsCard(
                            uiState = uiState,
                            selectedArVoice = selectedArVoice,
                            selectedEnVoice = selectedEnVoice,
                            onModeChanged = onModeChanged,
                            onPacingChanged = onPacingChanged,
                            onEngineChanged = onEngineChanged,
                            onOpenArabicPicker = { showArabicPicker = true },
                            onOpenEnglishPicker = { showEnglishPicker = true },
                            onRateChanged = onRateChanged,
                            onConcurrencyChanged = onConcurrencyChanged,
                            onMaxRetriesChanged = onMaxRetriesChanged,
                            onAutoFallbackChanged = onAutoFallbackChanged,
                            onAutoTashkeelBeforeTtsChanged = onAutoTashkeelBeforeTtsChanged,
                            onAutoSilenceRemoverChanged = onAutoSilenceRemoverChanged,
                            onMaxSilenceMsChanged = onMaxSilenceMsChanged,
                            onStudioMasteringChanged = onStudioMasteringChanged,
                            onMasteringLevelChanged = onMasteringLevelChanged,
                            onContactFeedbackClick = {
                                onContactFeedbackClick?.invoke()
                                    ?: FeedbackSupportHelper.openFeedbackEmailOrCopy(localContext)
                            },
                            onShareAppClick = handleShareAppClick,
                            onJoinTelegramClick = handleJoinTelegramClick,
                            onToggleLanguage = onToggleLanguage,
                            onGenerateClick = onGenerateClick,
                            onCancelClick = onCancelClick
                        )
                        BackgroundMusicCard(
                            trackName = uiState.preferences.bgmTrackName,
                            volumePercent = uiState.preferences.bgmVolumePercent,
                            enabled = !uiState.isGenerating,
                            isMixing = uiState.isMixingBgm,
                            hasGeneratedAudio = uiState.jobResult != null,
                            onPickTrackClick = onPickBgmClick,
                            onClearTrackClick = onClearBgmClick,
                            onVolumePercentChanged = onBgmVolumeChanged,
                            onApplyMixToCurrentClick = onApplyBgmMixToCurrentClick
                        )
                    }
                }
            } else {
                ImportantTipsBanner(
                    isOnline = uiState.isOnline,
                    textStats = uiState.textStats,
                    isExpanded = uiState.preferences.tipsBannerExpanded,
                    onSetExpanded = onSetTipsBannerExpanded
                )
                ManuscriptInputCard(
                    uiState = uiState,
                    onTextChanged = onTextChanged,
                    onClearText = onClearText,
                    onImportFileClick = onImportFileClick,
                    onScanOcrClick = onScanOcrClick,
                    onCycleDirection = onCycleDirection,
                    onAutoTashkeelClick = onAutoTashkeelClick,
                    onUndoTashkeelClick = onUndoTashkeelClick,
                    onDismissTashkeelError = onDismissTashkeelError,
                    onPickCustomSfxClick = onPickCustomSfxClick,
                    onClearCustomSfxClick = onClearCustomSfxClick
                )
                BackgroundMusicCard(
                    trackName = uiState.preferences.bgmTrackName,
                    volumePercent = uiState.preferences.bgmVolumePercent,
                    enabled = !uiState.isGenerating,
                    isMixing = uiState.isMixingBgm,
                    hasGeneratedAudio = uiState.jobResult != null,
                    onPickTrackClick = onPickBgmClick,
                    onClearTrackClick = onClearBgmClick,
                    onVolumePercentChanged = onBgmVolumeChanged,
                    onApplyMixToCurrentClick = onApplyBgmMixToCurrentClick
                )
                VoiceSettingsCard(
                    uiState = uiState,
                    selectedArVoice = selectedArVoice,
                    selectedEnVoice = selectedEnVoice,
                    onModeChanged = onModeChanged,
                    onPacingChanged = onPacingChanged,
                    onEngineChanged = onEngineChanged,
                    onOpenArabicPicker = { showArabicPicker = true },
                    onOpenEnglishPicker = { showEnglishPicker = true },
                    onRateChanged = onRateChanged,
                    onConcurrencyChanged = onConcurrencyChanged,
                    onMaxRetriesChanged = onMaxRetriesChanged,
                    onAutoFallbackChanged = onAutoFallbackChanged,
                    onAutoTashkeelBeforeTtsChanged = onAutoTashkeelBeforeTtsChanged,
                    onAutoSilenceRemoverChanged = onAutoSilenceRemoverChanged,
                    onMaxSilenceMsChanged = onMaxSilenceMsChanged,
                    onStudioMasteringChanged = onStudioMasteringChanged,
                    onMasteringLevelChanged = onMasteringLevelChanged,
                    onContactFeedbackClick = {
                        onContactFeedbackClick?.invoke()
                            ?: FeedbackSupportHelper.openFeedbackEmailOrCopy(localContext)
                    },
                    onShareAppClick = handleShareAppClick,
                    onJoinTelegramClick = handleJoinTelegramClick,
                    onToggleLanguage = onToggleLanguage,
                    onGenerateClick = onGenerateClick,
                    onCancelClick = onCancelClick
                )
            }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showArabicPicker) {
        VoicePickerBottomSheet(
            title = stringResource(id = R.string.picker_arabic_title),
            voices = CatalogVoices.arabicVoices,
            selectedVoiceId = uiState.preferences.arabicVoice,
            onSelect = { onArabicVoiceChanged(it.id) },
            onDismiss = { showArabicPicker = false }
        )
    }

    if (showEnglishPicker) {
        VoicePickerBottomSheet(
            title = stringResource(id = R.string.picker_english_title),
            voices = CatalogVoices.englishVoices,
            selectedVoiceId = uiState.preferences.englishVoice,
            onSelect = { onEnglishVoiceChanged(it.id) },
            onDismiss = { showEnglishPicker = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManuscriptInputCard(
    uiState: StudioUiState,
    onTextChanged: (String) -> Unit,
    onClearText: () -> Unit,
    onImportFileClick: () -> Unit,
    onScanOcrClick: () -> Unit,
    onCycleDirection: () -> Unit,
    onAutoTashkeelClick: () -> Unit,
    onUndoTashkeelClick: () -> Unit,
    onDismissTashkeelError: () -> Unit,
    onPickCustomSfxClick: () -> Unit,
    onClearCustomSfxClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current
    val isBusy = uiState.isGenerating || uiState.isImportingDocument || uiState.isScanningOcr || uiState.isTashkeeling
    val hasArabic = remember(uiState.text) { ArabicTashkeelProcessor.containsArabic(uiState.text) }

    var textFieldValue by remember {
        mutableStateOf(
            TextFieldValue(
                text = uiState.text,
                selection = TextRange(uiState.text.length)
            )
        )
    }

    LaunchedEffect(uiState.text) {
        if (uiState.text != textFieldValue.text) {
            val safeCursor = textFieldValue.selection.start.coerceIn(0, uiState.text.length)
            textFieldValue = TextFieldValue(
                text = uiState.text,
                selection = TextRange(safeCursor)
            )
        }
    }

    fun insertSfxTagAtCursor(tag: String) {
        if (isBusy) return
        val currentText = textFieldValue.text
        val start = textFieldValue.selection.start.coerceIn(0, currentText.length)
        val end = textFieldValue.selection.end.coerceIn(0, currentText.length)
        val selMin = minOf(start, end)
        val selMax = maxOf(start, end)
        val needsLeadingSpace = selMin > 0 && !currentText[selMin - 1].isWhitespace()
        val needsTrailingSpace = selMax < currentText.length && !currentText[selMax].isWhitespace()
        val inserted = buildString {
            if (needsLeadingSpace) append(' ')
            append(tag)
            if (needsTrailingSpace) append(' ')
        }
        val updatedText = currentText.substring(0, selMin) + inserted + currentText.substring(selMax)
        val newCursor = selMin + (if (needsLeadingSpace) 1 else 0) + tag.length + (if (needsTrailingSpace) 1 else 0)
        textFieldValue = TextFieldValue(
            text = updatedText,
            selection = TextRange(newCursor)
        )
        onTextChanged(updatedText)
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = R.string.manuscript_input_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = uiState.textStats.languageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(
                        onClick = onCycleDirection,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_direction_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.textStats.isRtl)
                                Icons.AutoMirrored.Filled.FormatAlignRight
                            else
                                Icons.AutoMirrored.Filled.FormatAlignLeft,
                            contentDescription = stringResource(id = R.string.action_toggle_direction_cd),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = uiState.directionMode.label,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    IconButton(
                        onClick = {
                            val clip = clipboard.getText()?.text
                            if (!clip.isNullOrBlank()) {
                                val next = if (uiState.text.isBlank()) clip else "${uiState.text}\n$clip"
                                onTextChanged(next)
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("paste_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = stringResource(id = R.string.action_paste_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = onClearText,
                        enabled = !isBusy && uiState.text.isNotEmpty(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_text_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(id = R.string.action_clear_cd),
                            tint = if (uiState.text.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }
            }

            // Document import & Auto-Tashkeel toolbar
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onImportFileClick,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("import_document_button")
                ) {
                    if (uiState.isImportingDocument) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(id = R.string.action_importing_file), style = MaterialTheme.typography.labelLarge)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.UploadFile,
                            contentDescription = stringResource(id = R.string.action_import_file_cd),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(id = R.string.action_import_file), style = MaterialTheme.typography.labelLarge)
                    }
                }

                FilledTonalButton(
                    onClick = onScanOcrClick,
                    enabled = !isBusy,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("scan_ocr_button")
                ) {
                    if (uiState.isScanningOcr) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(16.dp)
                                .testTag("ocr_loading_spinner"),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = R.string.action_scanning_ocr),
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.DocumentScanner,
                            contentDescription = stringResource(id = R.string.action_scan_ocr),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = R.string.action_scan_ocr),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onAutoTashkeelClick,
                    enabled = !isBusy && hasArabic,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("auto_tashkeel_button")
                ) {
                    if (uiState.isTashkeeling) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(16.dp)
                                .testTag("tashkeel_loading_spinner"),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        val progressSuffix = uiState.tashkeelProgress?.let { (done, total) ->
                            if (total > 1) " ($done/$total)" else ""
                        } ?: ""
                        Text(
                            text = "${stringResource(id = R.string.action_tashkeeling_loading)}$progressSuffix",
                            style = MaterialTheme.typography.labelLarge
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.AutoFixHigh,
                            contentDescription = stringResource(id = R.string.action_auto_tashkeel),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = R.string.action_auto_tashkeel),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                AnimatedVisibility(visible = uiState.tashkeelUndoText != null && !uiState.isTashkeeling) {
                    OutlinedButton(
                        onClick = onUndoTashkeelClick,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("undo_tashkeel_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = stringResource(id = R.string.action_undo_tashkeel),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(id = R.string.action_undo_tashkeel),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                if (!uiState.importedFileName.isNullOrBlank() && !uiState.isImportingDocument) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = uiState.importedFileName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("imported_file_name")
                        )
                    }
                }
            }

            AnimatedVisibility(visible = uiState.isImportingDocument) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .testTag("import_loading_indicator")
                    )
                    Text(
                        text = stringResource(id = R.string.importing_file_status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            AnimatedVisibility(visible = uiState.isScanningOcr) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .testTag("ocr_loading_indicator")
                    )
                    Text(
                        text = stringResource(id = R.string.action_scanning_ocr),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            AnimatedVisibility(visible = uiState.isTashkeeling) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val fraction = uiState.tashkeelProgress?.let { (done, total) ->
                        if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                    }
                    if (fraction != null && (uiState.tashkeelProgress?.second ?: 0) > 1) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .testTag("tashkeel_loading_indicator")
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .testTag("tashkeel_loading_indicator")
                        )
                    }
                    val detail = uiState.tashkeelProgress?.let { (done, total) ->
                        if (total > 1) stringResource(id = R.string.tashkeel_progress_chunk, done, total)
                        else stringResource(id = R.string.tashkeel_progress_single)
                    } ?: stringResource(id = R.string.tashkeel_progress_connecting)
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            AnimatedVisibility(visible = !uiState.tashkeelError.isNullOrBlank() && !uiState.isTashkeeling) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tashkeel_error_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = uiState.tashkeelError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tashkeel_error_text")
                        )
                        IconButton(
                            onClick = onDismissTashkeelError,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dismiss_tashkeel_error_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(id = R.string.dismiss_error_cd),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            QuickInsertSfxBar(
                customSfxName = uiState.preferences.customSfxName,
                enabled = !isBusy,
                onInsertTag = ::insertSfxTagAtCursor,
                onPickCustomSfxClick = onPickCustomSfxClick,
                onClearCustomSfxClick = onClearCustomSfxClick
            )

            val textLayoutDir = if (uiState.textStats.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides textLayoutDir) {
                OutlinedTextField(
                    value = textFieldValue,
                    onValueChange = { updated ->
                        textFieldValue = updated
                        if (updated.text != uiState.text) {
                            onTextChanged(updated.text)
                        }
                    },
                    enabled = !isBusy,
                    placeholder = {
                        Text(
                            text = stringResource(id = R.string.editor_placeholder),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        focusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.55f),
                        unfocusedContainerColor = MaterialTheme.colorScheme.background.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp, max = 320.dp)
                        .testTag("manuscript_input")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val pageSuffix = if (uiState.textStats.estimatedPages > 0) {
                    stringResource(id = R.string.editor_stats_pages, uiState.textStats.estimatedPages)
                } else {
                    ""
                }
                Text(
                    text = stringResource(
                        id = R.string.editor_stats_summary,
                        uiState.textStats.words,
                        pageSuffix,
                        uiState.textStats.chars
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (uiState.textStats.exceedsRecommendedPages) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = stringResource(
                        id = R.string.editor_chunks_count,
                        uiState.preview?.segments?.size ?: 0
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun QuickInsertSfxBar(
    customSfxName: String?,
    enabled: Boolean,
    onInsertTag: (String) -> Unit,
    onPickCustomSfxClick: () -> Unit,
    onClearCustomSfxClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sfx_quick_insert_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(id = R.string.sfx_bar_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (customSfxName.isNullOrBlank()) {
                    TextButton(
                        onClick = onPickCustomSfxClick,
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("upload_custom_sfx_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AudioFile,
                            contentDescription = stringResource(id = R.string.sfx_upload_custom),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(id = R.string.sfx_upload_custom),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = enabled, onClick = onPickCustomSfxClick)
                                .testTag("custom_sfx_filename")
                        ) {
                            Text(
                                text = customSfxName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        IconButton(
                            onClick = onClearCustomSfxClick,
                            enabled = enabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_custom_sfx_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(id = R.string.sfx_clear_custom_cd),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("sfx_quick_insert_bar"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(SfxCatalog.quickInsertPresets, key = { it.id }) { sfx ->
                    val isArabicUi = LocalAppLanguage.current.isRtl
                    val isCustomLoaded = sfx == BuiltInSfxType.CUSTOM && !customSfxName.isNullOrBlank()
                    val localizedTag = sfx.tagForLanguage(isArabicUi)
                    val icon = when (sfx) {
                        BuiltInSfxType.WHOOSH -> Icons.Filled.AutoAwesome
                        BuiltInSfxType.DING -> Icons.Filled.NotificationsActive
                        BuiltInSfxType.CHIME -> Icons.Filled.CheckCircle
                        BuiltInSfxType.PAUSE -> Icons.Filled.PauseCircle
                        BuiltInSfxType.CUSTOM -> Icons.Filled.MusicNote
                    }
                    FilterChip(
                        selected = isCustomLoaded,
                        onClick = { onInsertTag(localizedTag) },
                        enabled = enabled,
                        leadingIcon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = localizedTag,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = "${stringResource(id = sfx.displayLabelRes)} $localizedTag",
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(sfx.testTag)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceSettingsCard(
    uiState: StudioUiState,
    selectedArVoice: VoiceOption,
    selectedEnVoice: VoiceOption,
    onModeChanged: (TtsMode) -> Unit,
    onPacingChanged: (PacingStyle) -> Unit,
    onEngineChanged: (TtsEnginePreference) -> Unit,
    onOpenArabicPicker: () -> Unit,
    onOpenEnglishPicker: () -> Unit,
    onRateChanged: (Int) -> Unit,
    onConcurrencyChanged: (Int) -> Unit,
    onMaxRetriesChanged: (Int) -> Unit,
    onAutoFallbackChanged: (Boolean) -> Unit,
    onAutoTashkeelBeforeTtsChanged: (Boolean) -> Unit,
    onAutoSilenceRemoverChanged: (Boolean) -> Unit,
    onMaxSilenceMsChanged: (Int) -> Unit,
    onStudioMasteringChanged: (Boolean) -> Unit,
    onMasteringLevelChanged: (MasteringLevel) -> Unit,
    onContactFeedbackClick: () -> Unit,
    onShareAppClick: () -> Unit,
    onJoinTelegramClick: () -> Unit,
    onToggleLanguage: () -> Unit,
    onGenerateClick: () -> Unit,
    onCancelClick: () -> Unit
) {
    var showAdvanced by remember { mutableStateOf(false) }
    val prefs = uiState.preferences

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_settings_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(id = R.string.voice_settings_header),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // App Language Switcher Row inside Settings
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = stringResource(id = R.string.settings_language_switch_cd),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(id = R.string.settings_language_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(id = R.string.settings_language_current),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onToggleLanguage,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_language_toggle_button")
                    ) {
                        Text(
                            text = stringResource(id = R.string.action_toggle_language),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Speech Engine Selector (Edge + Auto Android Fallback / Edge Only / Android Local)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(id = R.string.settings_speech_engine),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TtsEnginePreference.entries.forEach { engine ->
                    val selected = prefs.enginePreference == engine
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            1.dp,
                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !uiState.isGenerating) { onEngineChanged(engine) }
                            .testTag("engine_${engine.key}")
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(
                                text = stringResource(id = engine.titleRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(id = engine.subtitleRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Mode selector grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.settings_processing_mode),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TtsMode.entries.forEach { mode ->
                        val selected = prefs.mode == mode
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = !uiState.isGenerating) { onModeChanged(mode) }
                                .testTag("mode_${mode.key}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = stringResource(id = mode.titleRes),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = mode.subtitleRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Pacing style when Structured Medical is active
            AnimatedVisibility(visible = prefs.mode == TtsMode.STRUCTURED_MEDICAL) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(id = R.string.settings_pacing_style),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PacingStyle.entries.forEach { pacing ->
                            val selected = prefs.pacing == pacing
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(enabled = !uiState.isGenerating) { onPacingChanged(pacing) }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = stringResource(id = pacing.titleRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(id = pacing.subtitleRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Voice selectors
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.settings_neural_voices),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                VoiceSelectorRow(
                    label = stringResource(id = R.string.settings_arabic_voice_label),
                    voice = selectedArVoice,
                    enabled = !uiState.isGenerating && prefs.mode != TtsMode.ENGLISH_ONLY,
                    onClick = onOpenArabicPicker,
                    testTag = "arabic_voice_selector"
                )

                VoiceSelectorRow(
                    label = stringResource(id = R.string.settings_english_voice_label),
                    voice = selectedEnVoice,
                    enabled = !uiState.isGenerating && prefs.mode != TtsMode.ARABIC_ONLY,
                    onClick = onOpenEnglishPicker,
                    testTag = "english_voice_selector"
                )
            }

            // Speech Rate Slider
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.settings_speech_rate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (prefs.ratePercent >= 0) "+${prefs.ratePercent}%" else "${prefs.ratePercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = StudioMonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = prefs.ratePercent.toFloat(),
                    onValueChange = { onRateChanged((it / 5).toInt() * 5) },
                    valueRange = -50f..100f,
                    enabled = !uiState.isGenerating,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("speech_rate_slider")
                )
            }

            // Advanced Resilience Controls
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(id = R.string.settings_resilience_header),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = stringResource(id = R.string.settings_expand_advanced_cd),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier
                                .padding(horizontal = 14.dp)
                                .padding(bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.settings_auto_fallback_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(id = R.string.settings_auto_fallback_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = prefs.autoVoiceFallback,
                                    onCheckedChange = onAutoFallbackChanged,
                                    enabled = !uiState.isGenerating
                                )
                            }

                            NumberChipRow(
                                title = stringResource(id = R.string.settings_max_retries),
                                values = listOf(2, 3, 4, 5),
                                selectedValue = prefs.maxRetries,
                                suffix = "",
                                enabled = !uiState.isGenerating,
                                onSelect = onMaxRetriesChanged
                            )

                            NumberChipRow(
                                title = stringResource(id = R.string.settings_parallel_streams),
                                values = listOf(1, 2, 3, 4),
                                selectedValue = prefs.concurrency,
                                suffix = "x",
                                enabled = !uiState.isGenerating,
                                onSelect = onConcurrencyChanged
                            )
                        }
                    }
                }
            }

            // Auto-Tashkeel Before TTS setting
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(id = R.string.settings_auto_tashkeel_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(id = R.string.settings_auto_tashkeel_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = prefs.autoTashkeelBeforeTts,
                        onCheckedChange = onAutoTashkeelBeforeTtsChanged,
                        enabled = !uiState.isGenerating && !uiState.isTashkeeling,
                        modifier = Modifier.testTag("auto_tashkeel_switch")
                    )
                }
            }

            // Auto Silence Remover setting + max silence duration controls
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCut,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(id = R.string.settings_silence_remover_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = R.string.settings_silence_remover_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = prefs.autoSilenceRemoverEnabled,
                            onCheckedChange = onAutoSilenceRemoverChanged,
                            enabled = !uiState.isGenerating,
                            modifier = Modifier.testTag("auto_silence_remover_switch")
                        )
                    }

                    AnimatedVisibility(visible = prefs.autoSilenceRemoverEnabled) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(id = R.string.settings_max_silence_label),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val formattedSec = String.format(Locale.US, "%.2f", prefs.maxSilenceMs / 1000.0)
                                Text(
                                    text = stringResource(id = R.string.silence_value_format, formattedSec, prefs.maxSilenceMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = StudioMonoFontFamily,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.testTag("max_silence_value_label")
                                )
                            }

                            Slider(
                                value = prefs.maxSilenceMs.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 50f).roundToInt() * 50).coerceIn(100, 600)
                                    onMaxSilenceMsChanged(snapped)
                                },
                                valueRange = 100f..600f,
                                steps = 9,
                                enabled = !uiState.isGenerating,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.secondary,
                                    activeTrackColor = MaterialTheme.colorScheme.secondary
                                ),
                                modifier = Modifier.testTag("max_silence_slider")
                            )

                            val presets = listOf(
                                150 to stringResource(id = R.string.silence_preset_fast),
                                300 to stringResource(id = R.string.silence_preset_natural),
                                450 to stringResource(id = R.string.silence_preset_calm)
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                presets.forEach { (ms, label) ->
                                    val selected = prefs.maxSilenceMs == ms
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) {
                                                MaterialTheme.colorScheme.secondary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            }
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = !uiState.isGenerating) {
                                                onMaxSilenceMsChanged(ms)
                                            }
                                            .testTag("silence_preset_$ms")
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onSecondaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Studio Mastering & Normalization setting + Standard / Podcast Boost selector
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.22f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.38f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(id = R.string.settings_mastering_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(id = R.string.settings_mastering_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = prefs.studioMasteringEnabled,
                            onCheckedChange = onStudioMasteringChanged,
                            enabled = !uiState.isGenerating,
                            modifier = Modifier.testTag("studio_mastering_switch")
                        )
                    }

                    AnimatedVisibility(visible = prefs.studioMasteringEnabled) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
                            Text(
                                text = stringResource(id = R.string.settings_mastering_level_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val levels = listOf(
                                    Triple(
                                        MasteringLevel.STANDARD,
                                        stringResource(id = R.string.mastering_level_standard_title),
                                        stringResource(id = R.string.mastering_level_standard_subtitle)
                                    ),
                                    Triple(
                                        MasteringLevel.PODCAST_BOOST,
                                        stringResource(id = R.string.mastering_level_podcast_title),
                                        stringResource(id = R.string.mastering_level_podcast_subtitle)
                                    )
                                )
                                levels.forEach { (level, title, subtitle) ->
                                    val selected = prefs.masteringLevel == level
                                    val tag = if (level == MasteringLevel.STANDARD) {
                                        "mastering_level_standard"
                                    } else {
                                        "mastering_level_podcast_boost"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.tertiaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        },
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) {
                                                MaterialTheme.colorScheme.tertiary
                                            } else {
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            }
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = !uiState.isGenerating) {
                                                onMasteringLevelChanged(level)
                                            }
                                            .testTag(tag)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onTertiaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Share App (Telegram Channel & Android Share Sheet)
            ShareAppButton(
                onClick = onShareAppClick,
                testTag = "settings_share_app_button"
            )

            // Contact Us & Suggestions (Email Intent + Clipboard Fallback)
            ContactFeedbackButton(
                onClick = onContactFeedbackClick,
                testTag = "settings_contact_feedback_button"
            )

            // About Section (حول التطبيق) with COPPA 13+ Age Eligibility Note & Join Telegram Channel Button
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.32f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_about_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = stringResource(id = R.string.settings_about_title),
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = stringResource(id = R.string.settings_about_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(id = R.string.settings_about_app_line),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    JoinTelegramChannelButton(
                        onClick = onJoinTelegramClick,
                        testTag = "settings_about_telegram_button"
                    )
                }
            }

            // Generate / Cancel CTA
            if (!uiState.isGenerating) {
                val canGenerate = uiState.text.isNotBlank() && !uiState.isTashkeeling && !uiState.isImportingDocument && !uiState.isScanningOcr
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (canGenerate) {
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                            } else {
                                Brush.horizontalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceVariant,
                                        MaterialTheme.colorScheme.surfaceVariant
                                    )
                                )
                            }
                        )
                        .clickable(enabled = canGenerate, onClick = onGenerateClick)
                        .testTag("generate_mp3_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (uiState.isTashkeeling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(id = R.string.action_tashkeeling_loading),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = if (canGenerate) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stringResource(id = R.string.action_generate_mp3),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (canGenerate) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                Button(
                    onClick = onCancelClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("cancel_generation_button")
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(id = R.string.action_cancel_generation),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceSelectorRow(
    label: String,
    voice: VoiceOption,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.5f else 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(text = voice.flag, style = MaterialTheme.typography.titleMedium)
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = voice.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.Mic,
                contentDescription = stringResource(id = R.string.voice_choose_cd, label),
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun NumberChipRow(
    title: String,
    values: List<Int>,
    selectedValue: Int,
    suffix: String,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            values.forEach { value ->
                val selected = value == selectedValue
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled) { onSelect(value) }
                ) {
                    Text(
                        text = "$value$suffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
