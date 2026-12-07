package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.database.sqlite.SQLiteDatabase
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.audio.PlayerUiState
import com.example.audio.SleepTimerMode
import com.example.audio.StudioAudioPlayer
import com.example.data.JobRepository
import com.example.data.ProjectHistoryRepository
import com.example.data.SettingsStore
import com.example.data.StudioPreferences
import com.example.data.local.StudioDatabase
import com.example.engine.AndroidTtsEngine
import com.example.engine.ArabicTashkeelProcessor
import com.example.engine.AudioDecoder
import com.example.engine.AudioMixer
import com.example.engine.BilingualSegmenter
import com.example.engine.BuiltInSfxType
import com.example.engine.GeminiTashkeelEngine
import com.example.engine.ImageOcrExtractor
import com.example.engine.LocalArabicTashkeelEngine
import com.example.engine.MishkalTashkeelEngine
import com.example.engine.Mp3Validator
import com.example.engine.PcmAudio
import com.example.engine.ResilientSynthesizer
import com.example.engine.SfxAudioProcessor
import com.example.engine.SfxCatalog
import com.example.engine.SilenceTrimmer
import com.example.engine.SmartTashkeelEngine
import com.example.engine.SubtitleGenerator
import com.example.engine.TashkeelEngine
import com.example.engine.TimedChunkInput
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.SocketTimeoutException
import com.example.model.JobProgress
import com.example.model.JobResult
import com.example.model.JobStage
import com.example.model.MasteringLevel
import com.example.model.PacingStyle
import com.example.model.SegmentLanguage
import com.example.model.TextSegment
import com.example.model.TtsEnginePreference
import com.example.model.TtsMode
import com.example.service.AudioPlaybackService
import com.example.service.SynthesisCoordinator
import com.example.service.SynthesisJobRequest
import com.example.service.TtsSynthesisService
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.example.ui.StudioApp
import com.example.ui.components.BrandedLaunchScreen
import com.example.ui.components.ImportantTipsBanner
import com.example.ui.screens.StudioScreen
import com.example.ui.theme.EdgeTtsStudioTheme
import com.example.util.AppLanguage
import com.example.util.AppLanguageStore
import com.example.util.AppLocaleProvider
import com.example.util.FeedbackLaunchResult
import com.example.util.FeedbackSupportHelper
import com.example.util.NetworkMonitor
import com.example.util.ShareAppHelper
import java.util.Locale
import com.example.viewmodel.StartupDestination
import com.example.viewmodel.StartupUiState
import com.example.viewmodel.StartupViewModel
import com.example.viewmodel.StudioUiState
import com.example.viewmodel.StudioViewModel
import com.example.viewmodel.TextStats
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createComposeRule()

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Edge TTS Studio", appName)
  }

  @Test
  @Config(sdk = [28])
  fun `export audio on API 28 without permission falls back cleanly to app music dir`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = JobRepository(context)
    val srcMp3 = File(context.cacheDir, "test_export.mp3")
    val fakeMp3 = ByteArray(256) { 0x00 }.apply {
      this[0] = 'I'.code.toByte()
      this[1] = 'D'.code.toByte()
      this[2] = '3'.code.toByte()
      this[3] = 0x03
    }
    srcMp3.writeBytes(fakeMp3)

    val result = repo.exportAudioToDownloads(
      jobId = "job123456",
      sourcePath = srcMp3.absolutePath,
      customFileName = "my_lecture_audio"
    )
    assertTrue(result.isSuccess)
    val saved = result.getOrThrow()
    assertEquals("my_lecture_audio.mp3", saved.fileName)
    assertTrue(saved.finalPath.contains("EdgeTTSStudio"))
    assertTrue(File(saved.finalPath).exists())
  }

  @Test
  fun `project history repository auto-saves, sorts newest first, searches, and deletes temp audio`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, StudioDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val jobsDir = File(context.cacheDir, "test_jobs").apply { mkdirs() }
      val repo = ProjectHistoryRepository(db.projectHistoryDao(), db.folderDao(), jobsDir)

      val tempMp3 = File(jobsDir, "proj-2.mp3").apply {
        writeBytes(ByteArray(128) { 0x00 }.apply {
          this[0] = 'I'.code.toByte()
          this[1] = 'D'.code.toByte()
          this[2] = '3'.code.toByte()
        })
      }

      val longText = "   هذا نص طبي طويل جداً يتجاوز الأربعين حرفاً لاختبار العنوان التلقائي وحفظ الكلمات   "
      repo.autoSaveCompletedProject(
        id = "proj-1",
        fullText = "First short project text",
        createdAt = 1000L,
        tempAudioPath = null,
        mode = TtsMode.AUTO,
        pacing = PacingStyle.LECTURE,
        arabicVoice = "ar-EG-SalmaNeural",
        englishVoice = "en-US-AriaNeural",
        ratePercent = 0,
        durationSeconds = 2.5,
        fileSizeBytes = 1024L,
        engineUsed = "Edge"
      )
      repo.autoSaveCompletedProject(
        id = "proj-2",
        fullText = longText,
        createdAt = 2000L,
        tempAudioPath = tempMp3.absolutePath,
        mode = TtsMode.STRUCTURED_MEDICAL,
        pacing = PacingStyle.STUDY,
        arabicVoice = "ar-EG-SalmaNeural",
        englishVoice = "en-US-AriaNeural",
        ratePercent = 10,
        durationSeconds = 5.0,
        fileSizeBytes = 2048L,
        engineUsed = "Edge"
      )

      val all = repo.allProjects.first()
      assertEquals(2, all.size)
      // Sorted newest first
      assertEquals("proj-2", all[0].id)
      assertEquals("proj-1", all[1].id)
      assertEquals(40, all[0].title.length)
      assertEquals(13, all[0].wordCount)
      assertTrue(repo.isAudioFileAvailable(all[0].tempAudioPath))

      val searched = repo.searchProjects("طبي").first()
      assertEquals(1, searched.size)
      assertEquals("proj-2", searched[0].id)

      // Deleting removes both DB record and temporary audio file
      repo.deleteProjectAndAudio(all[0])
      assertFalse(tempMp3.exists())
      val remaining = repo.allProjects.first()
      assertEquals(1, remaining.size)
      assertEquals("proj-1", remaining[0].id)
    } finally {
      db.close()
    }
  }

  @Test
  fun `subject folders create, move, rename, preserve across re-export, and delete keeps projects as uncategorized`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val db = Room.inMemoryDatabaseBuilder(context, StudioDatabase::class.java)
      .allowMainThreadQueries()
      .build()
    try {
      val jobsDir = File(context.cacheDir, "folder_jobs").apply { mkdirs() }
      val repo = ProjectHistoryRepository(db.projectHistoryDao(), db.folderDao(), jobsDir)

      val internalMed = repo.createFolder(name = "  الباطنة  ", colorHex = "#0891B2")
      val surgery = repo.createFolder(name = "الجراحة", colorHex = "#059669")
      assertNotNull(internalMed)
      assertNotNull(surgery)
      assertEquals("الباطنة", internalMed!!.name)

      repo.autoSaveCompletedProject(
        id = "lec-1",
        fullText = "محاضرة أمراض القلب والأوعية الدموية",
        createdAt = 1000L,
        tempAudioPath = null,
        mode = TtsMode.AUTO,
        pacing = PacingStyle.LECTURE,
        arabicVoice = "ar-EG-SalmaNeural",
        englishVoice = "en-US-AriaNeural",
        ratePercent = 0,
        durationSeconds = 12.0,
        fileSizeBytes = 4096L,
        engineUsed = "Edge"
      )
      repo.autoSaveCompletedProject(
        id = "lec-2",
        fullText = "محاضرة مبادئ الجراحة العامة",
        createdAt = 2000L,
        tempAudioPath = null,
        mode = TtsMode.AUTO,
        pacing = PacingStyle.LECTURE,
        arabicVoice = "ar-EG-SalmaNeural",
        englishVoice = "en-US-AriaNeural",
        ratePercent = 0,
        durationSeconds = 15.0,
        fileSizeBytes = 5120L,
        engineUsed = "Edge"
      )

      // Move lec-1 to الباطنة, keep lec-2 uncategorized
      repo.moveProjectToFolder("lec-1", internalMed.id)
      var projects = repo.allProjects.first()
      assertEquals(internalMed.id, projects.first { it.id == "lec-1" }.folderId)
      assertNull(projects.first { it.id == "lec-2" }.folderId)

      // Re-saving same project ID (e.g. re-export) preserves folder assignment
      repo.autoSaveCompletedProject(
        id = "lec-1",
        fullText = "محاضرة أمراض القلب والأوعية الدموية",
        createdAt = 3000L,
        tempAudioPath = "/tmp/reexported.mp3",
        mode = TtsMode.AUTO,
        pacing = PacingStyle.LECTURE,
        arabicVoice = "ar-EG-SalmaNeural",
        englishVoice = "en-US-AriaNeural",
        ratePercent = 0,
        durationSeconds = 12.0,
        fileSizeBytes = 4096L,
        engineUsed = "Edge"
      )
      projects = repo.allProjects.first()
      assertEquals(internalMed.id, projects.first { it.id == "lec-1" }.folderId)

      // Rename folder
      assertTrue(repo.renameFolder(internalMed.id, "طب الباطنة السريري"))
      val foldersAfterRename = repo.allFolders.first()
      assertEquals("طب الباطنة السريري", foldersAfterRename.first { it.id == internalMed.id }.name)

      // Deleting folder clears folderId to null while keeping all projects under All
      repo.deleteFolderKeepingProjects(internalMed.id)
      val remainingFolders = repo.allFolders.first()
      assertEquals(1, remainingFolders.size)
      assertEquals(surgery!!.id, remainingFolders.first().id)

      val projectsAfterDelete = repo.allProjects.first()
      assertEquals(2, projectsAfterDelete.size)
      assertNull(projectsAfterDelete.first { it.id == "lec-1" }.folderId)
      assertNull(projectsAfterDelete.first { it.id == "lec-2" }.folderId)
    } finally {
      db.close()
    }
  }

  @Test
  fun `database migration 2 to 3 adds folders table and nullable folderId while preserving existing projects`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dbName = "migration_2_to_3_test.db"
    context.deleteDatabase(dbName)
    val dbFile = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }

    // Create v2 schema manually and seed a v2 project row
    val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
    rawDb.execSQL(
      "CREATE TABLE IF NOT EXISTS `project_history` (" +
        "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `fullText` TEXT NOT NULL, " +
        "`createdAt` INTEGER NOT NULL, `wordCount` INTEGER NOT NULL, `tempAudioPath` TEXT, " +
        "`modeKey` TEXT NOT NULL, `pacingKey` TEXT NOT NULL, `arabicVoice` TEXT NOT NULL, " +
        "`englishVoice` TEXT NOT NULL, `ratePercent` INTEGER NOT NULL, `durationSeconds` REAL NOT NULL, " +
        "`fileSizeBytes` INTEGER NOT NULL, `engineUsed` TEXT NOT NULL, `srtContent` TEXT, PRIMARY KEY(`id`))"
    )
    rawDb.execSQL(
      "INSERT INTO `project_history` VALUES ('old-1', 'Old Lecture', 'Old Lecture Full Text', 5000, 4, NULL, 'auto', 'lecture', 'ar', 'en', 0, 1.0, 100, 'Edge', NULL)"
    )
    rawDb.version = 2
    rawDb.close()

    val upgradedDb = Room.databaseBuilder(context, StudioDatabase::class.java, dbName)
      .addMigrations(StudioDatabase.MIGRATION_1_2, StudioDatabase.MIGRATION_2_3)
      .allowMainThreadQueries()
      .build()
    try {
      val existingProjects = upgradedDb.projectHistoryDao().observeAllProjects().first()
      assertEquals(1, existingProjects.size)
      assertEquals("old-1", existingProjects[0].id)
      assertNull(existingProjects[0].folderId)

      val jobsDir = File(context.cacheDir, "mig_jobs").apply { mkdirs() }
      val repo = ProjectHistoryRepository(upgradedDb.projectHistoryDao(), upgradedDb.folderDao(), jobsDir)
      val createdFolder = repo.createFolder("تشريح", "#7C3AED")
      assertNotNull(createdFolder)
      repo.moveProjectToFolder("old-1", createdFolder!!.id)

      val updated = upgradedDb.projectHistoryDao().getProjectById("old-1")
      assertEquals(createdFolder.id, updated?.folderId)
    } finally {
      upgradedDb.close()
      context.deleteDatabase(dbName)
    }
  }

  @Test
  fun `tts synthesis service creates channels and manifest declares dataSync foreground service`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val serviceController = Robolectric.buildService(TtsSynthesisService::class.java).create()
    try {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      assertNotNull(nm.getNotificationChannel(TtsSynthesisService.CHANNEL_PROGRESS_ID))
      assertNotNull(nm.getNotificationChannel(TtsSynthesisService.CHANNEL_COMPLETE_ID))

      val pkgInfo = context.packageManager.getPackageInfo(
        context.packageName,
        android.content.pm.PackageManager.GET_SERVICES
      )
      val serviceInfo = pkgInfo.services?.firstOrNull {
        it.name == TtsSynthesisService::class.java.name
      }
      assertNotNull(serviceInfo)
      assertEquals(
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        serviceInfo?.foregroundServiceType
      )
    } finally {
      serviceController.destroy()
    }
  }

  @Test
  fun `synthesis coordinator updates state flow across lifecycle stages`() {
    val req = SynthesisJobRequest(
      jobId = "fg-job-1",
      rawText = "Hello world",
      createdAt = 1000L,
      mode = TtsMode.AUTO,
      pacing = PacingStyle.LECTURE,
      enginePreference = TtsEnginePreference.EDGE_WITH_ANDROID_FALLBACK,
      arabicVoice = "ar-EG-SalmaNeural",
      englishVoice = "en-US-AriaNeural",
      ratePercent = 0,
      concurrency = 2,
      maxRetries = 3,
      autoVoiceFallback = true
    )
    SynthesisCoordinator.enqueueRequest(req)
    SynthesisCoordinator.markStarting(req)
    assertTrue(SynthesisCoordinator.state.value.isRunning)
    assertEquals("fg-job-1", SynthesisCoordinator.state.value.activeJobId)

    SynthesisCoordinator.updateProgress(
      JobProgress(
        stage = JobStage.SYNTHESIZING,
        label = "Chunk 5/50",
        completed = 5,
        total = 50,
        percent = 10
      )
    )
    assertEquals(5, SynthesisCoordinator.state.value.progress.completed)
    assertEquals(50, SynthesisCoordinator.state.value.progress.total)

    val result = JobResult(
      jobId = "fg-job-1",
      outputPath = "/tmp/out.mp3",
      fileSizeBytes = 1024L,
      durationSeconds = 4.2,
      totalChunks = 50,
      totalElapsedSeconds = 3.0,
      wordsProcessed = 100,
      charsProcessed = 500
    )
    SynthesisCoordinator.markCompleted(result, isExportRegeneration = false, statusMsg = "Done")
    assertFalse(SynthesisCoordinator.state.value.isRunning)
    assertEquals("/tmp/out.mp3", SynthesisCoordinator.state.value.completedResult?.outputPath)
  }

  @Test
  fun `sleep timer fade multiplier and countdown formatting behave accurately`() {
    assertEquals(1.0f, StudioAudioPlayer.computeFadeMultiplier(15_000L), 0.0001f)
    assertEquals(1.0f, StudioAudioPlayer.computeFadeMultiplier(10_000L), 0.0001f)
    assertEquals(0.5f, StudioAudioPlayer.computeFadeMultiplier(5_000L), 0.0001f)
    assertEquals(0.1f, StudioAudioPlayer.computeFadeMultiplier(1_000L), 0.0001f)
    assertEquals(0.0f, StudioAudioPlayer.computeFadeMultiplier(0L), 0.0001f)

    assertEquals("15:00", StudioAudioPlayer.formatSleepCountdown(900_000L))
    assertEquals("14:59", StudioAudioPlayer.formatSleepCountdown(899_000L))
    assertEquals("00:10", StudioAudioPlayer.formatSleepCountdown(10_000L))
    assertEquals("00:00", StudioAudioPlayer.formatSleepCountdown(0L))
  }

  @Test
  fun `sleep timer fades out over last 10 seconds, stops, and resets volume to 1_0f`() = runTest {
    var fakeClockMs = 1_000L
    val bgStates = mutableListOf<Boolean>()
    val player = StudioAudioPlayer(scope = this, nowMs = { fakeClockMs })
    player.setBackgroundRequiredListener { bgStates.add(it) }
    player.setVolume(0.75f)

    // Start a 20-second timer
    player.startSleepTimerDurationMs(durationMs = 20_000L, displayMinutes = 1)
    runCurrent()

    assertTrue(player.state.value.isSleepTimerActive)
    assertEquals(SleepTimerMode.FIXED_DURATION, player.state.value.sleepTimerMode)
    assertFalse(player.state.value.isSleepTimerFadingOut)
    assertTrue(bgStates.last())

    // Advance into the final 10-second fade-out window (remaining = 6_000ms)
    fakeClockMs += 14_000L
    advanceTimeBy(120L)
    runCurrent()
    assertTrue(player.state.value.isSleepTimerFadingOut)
    assertEquals(6_000L, player.state.value.sleepTimerRemainingMs)

    // Advance past expiration -> stops playing, clears timer, and restores volume to 1.0f
    fakeClockMs += 6_500L
    advanceTimeBy(120L)
    runCurrent()

    assertFalse(player.state.value.isSleepTimerActive)
    assertFalse(player.state.value.isSleepTimerFadingOut)
    assertFalse(player.state.value.isPlaying)
    assertEquals(SleepTimerMode.OFF, player.state.value.sleepTimerMode)
    assertEquals(1.0f, player.state.value.volume, 0.0001f)
    assertFalse(player.state.value.isMuted)
    assertFalse(bgStates.last())
  }

  @Test
  fun `sleep timer cancel stops countdown immediately`() = runTest {
    var fakeClockMs = 5_000L
    val player = StudioAudioPlayer(scope = this, nowMs = { fakeClockMs })
    player.startSleepTimerMinutes(15)
    runCurrent()
    assertTrue(player.state.value.isSleepTimerActive)
    assertEquals(15, player.state.value.sleepTimerMinutes)

    player.cancelSleepTimer()
    assertFalse(player.state.value.isSleepTimerActive)
    assertEquals(SleepTimerMode.OFF, player.state.value.sleepTimerMode)
    assertEquals(0L, player.state.value.sleepTimerRemainingMs)
  }

  @Test
  fun `audio playback service creates notification channel and manifest declares mediaPlayback`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val serviceController = Robolectric.buildService(AudioPlaybackService::class.java).create()
    try {
      val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
      assertNotNull(nm.getNotificationChannel(AudioPlaybackService.CHANNEL_PLAYBACK_ID))

      val pkgInfo = context.packageManager.getPackageInfo(
        context.packageName,
        android.content.pm.PackageManager.GET_SERVICES
      )
      val serviceInfo = pkgInfo.services?.firstOrNull {
        it.name == AudioPlaybackService::class.java.name
      }
      assertNotNull(serviceInfo)
      assertEquals(
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        serviceInfo?.foregroundServiceType
      )
    } finally {
      serviceController.destroy()
    }
  }

  @Test
  fun `srt timestamp formatting, pause accumulation, and 80-char wrapping follow standard SRT spec`() {
    assertEquals("00:00:00,000", SubtitleGenerator.formatSrtTimestamp(0L))
    assertEquals("00:00:05,250", SubtitleGenerator.formatSrtTimestamp(5_250L))
    assertEquals("01:02:03,045", SubtitleGenerator.formatSrtTimestamp(3_723_045L))

    val longSentence =
      "This clinical bilingual narration explains intravenous therapy guidelines clearly for medical students preparing for exams."
    val cues = SubtitleGenerator.buildSubtitleCues(
      timedChunks = listOf(
        TimedChunkInput(segmentIndex = 0, text = "مرحباً بكم في المحاضرة الطبية.", durationMs = 2_450L),
        TimedChunkInput(segmentIndex = 1, text = longSentence, durationMs = 4_100L)
      ),
      interChunkPauseMs = 300L
    )

    assertEquals(2, cues.size)
    assertEquals(1, cues[0].index)
    assertEquals(0L, cues[0].startMs)
    assertEquals(2_450L, cues[0].endMs)
    // Second chunk starts after 300ms pause
    assertEquals(2, cues[1].index)
    assertEquals(2_750L, cues[1].startMs)
    assertEquals(6_850L, cues[1].endMs)

    val srt = SubtitleGenerator.toSrtContent(cues)
    assertTrue(srt.contains("1\n00:00:00,000 --> 00:00:02,450\nمرحباً بكم في المحاضرة الطبية.\n\n"))
    assertTrue(srt.contains("2\n00:00:02,750 --> 00:00:06,850\n"))

    // Every subtitle text line must respect the 80-character wrapping cap
    val secondBlockLines = srt.trim().split("\n\n")[1].lines().drop(2)
    assertTrue(secondBlockLines.size >= 2)
    assertTrue(secondBlockLines.all { it.length <= 80 })
  }

  @Test
  fun `wav pcm duration measurement and pause-aware merging stay frame-accurate`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val dir = File(context.cacheDir, "wav_srt_test").apply { mkdirs() }
    val wav1 = File(dir, "chunk1.wav")
    val wav2 = File(dir, "chunk2.wav")
    val merged = File(dir, "merged.wav")

    // 16kHz mono 16-bit PCM -> 32000 bytes/sec => 500ms = 16000 PCM bytes, 1000ms = 32000 PCM bytes
    writeSilentWav(wav1, sampleRate = 16_000, durationMs = 500)
    writeSilentWav(wav2, sampleRate = 16_000, durationMs = 1_000)

    assertEquals(500L, Mp3Validator.inspectWavDurationMs(wav1))
    assertEquals(1_000L, Mp3Validator.inspectWavDurationMs(wav2))

    Mp3Validator.mergeWavChunks(listOf(wav1, wav2), merged, interChunkPauseMs = 250L)
    assertEquals(1_750L, Mp3Validator.inspectWavDurationMs(merged))
  }

  @Test
  fun `srt filename normalization and UTF-8 download export preserve Arabic and English text`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = JobRepository(context)
    assertEquals(
      "lecture_notes.srt",
      JobRepository.normalizeAudioFileName("lecture_notes.mp3", "fallback", ".srt")
    )
    assertEquals(
      "my_caps.srt",
      JobRepository.normalizeAudioFileName("my_caps.srt", "fallback", ".srt")
    )

    val cues = SubtitleGenerator.buildSubtitleCues(
      listOf(
        TimedChunkInput(0, "السلام عليكم ومرحباً بكم", 1_500L),
        TimedChunkInput(1, "Welcome to Bilingual Edge TTS", 2_000L)
      )
    )
    repo.saveJobSubtitles("srt-job-1", cues)
    val loaded = repo.loadJobSrtContent("srt-job-1")
    assertNotNull(loaded)
    assertTrue(loaded!!.contains("السلام عليكم ومرحباً بكم"))
    assertTrue(loaded.contains("00:00:01,500 --> 00:00:03,500"))

    val exported = repo.exportSrtToDownloads(
      jobId = "srt-job-1",
      srtContent = loaded,
      customFileName = "capcut_subs"
    )
    assertTrue(exported.isSuccess)
    val saved = exported.getOrThrow()
    assertEquals("capcut_subs.srt", saved.fileName)
    assertTrue(saved.finalPath.contains("EdgeTTSStudio"))
    val savedFile = File(saved.finalPath)
    if (savedFile.exists()) {
      assertEquals(loaded, savedFile.readText(Charsets.UTF_8))
    }
  }

  @Test
  fun `estimated page calculation and chunk split thresholds match 15-page rule`() {
    assertEquals(0, TextStats.estimatePages(0))
    assertEquals(1, TextStats.estimatePages(1))
    assertEquals(1, TextStats.estimatePages(265))
    assertEquals(15, TextStats.estimatePages(3_975))
    assertFalse(TextStats(words = 3_975, estimatedPages = TextStats.estimatePages(3_975)).exceedsRecommendedPages)

    val fourThousandWords = TextStats(words = 4_000, estimatedPages = TextStats.estimatePages(4_000))
    assertEquals(16, fourThousandWords.estimatedPages)
    assertTrue(fourThousandWords.exceedsRecommendedPages)
    assertEquals(2, fourThousandWords.recommendedStages)

    val hugeLecture = TextStats(words = 8_500, estimatedPages = TextStats.estimatePages(8_500))
    assertEquals(33, hugeLecture.estimatedPages)
    assertTrue(hugeLecture.exceedsRecommendedPages)
    assertEquals(3, hugeLecture.recommendedStages)
  }

  @Test
  fun `network monitor reflects ConnectivityManager online and offline capabilities`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val shadowCm = Shadows.shadowOf(cm)

    val monitor = NetworkMonitor(context)
    val active = cm.activeNetwork
    assertNotNull(active)

    // With internet capability -> online
    val onlineCaps = ShadowNetworkCapabilities.newInstance()
    Shadows.shadowOf(onlineCaps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    shadowCm.setNetworkCapabilities(active, onlineCaps)
    assertTrue(monitor.isCurrentlyOnline())

    // Without internet capability -> offline
    val offlineCaps = ShadowNetworkCapabilities.newInstance()
    shadowCm.setNetworkCapabilities(active, offlineCaps)
    assertFalse(monitor.isCurrentlyOnline())
  }

  @Test
  fun `important tips banner displays warnings for offline and over 15 pages and toggles collapse`() {
    var expandedState by mutableStateOf(true)
    var onlineState by mutableStateOf(false)
    var statsState by mutableStateOf(TextStats(words = 4_800, estimatedPages = 19))

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        ImportantTipsBanner(
          isOnline = onlineState,
          textStats = statsState,
          isExpanded = expandedState,
          onSetExpanded = { expandedState = it }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("important_tips_banner").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tip_internet_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tip_content_size_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tip_internet_status_badge").assertTextContains("Offline")
    composeTestRule.onNodeWithTag("tip_page_limit_warning").assertIsDisplayed()

    // Switch back online and under 15 pages -> warning hides and badge turns online
    onlineState = true
    statsState = TextStats(words = 600, estimatedPages = 3)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tip_internet_status_badge").assertTextContains("Online")
    composeTestRule.onNodeWithTag("tip_page_limit_warning").assertDoesNotExist()

    // Collapse banner and restore it again
    composeTestRule.onNodeWithTag("tips_banner_collapse_button").performClick()
    composeTestRule.waitForIdle()
    assertFalse(expandedState)
    composeTestRule.onNodeWithTag("tips_banner_collapsed_bar").assertIsDisplayed()

    composeTestRule.onNodeWithTag("tips_banner_expand_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(expandedState)
    composeTestRule.onNodeWithTag("important_tips_banner").assertIsDisplayed()
  }

  @Test
  fun `gemini tashkeel engine configures at least 60s timeouts and uses gemini-2_5-flash with api key header`() = kotlinx.coroutines.runBlocking {
    val client = GeminiTashkeelEngine.defaultOkHttpClient
    assertTrue(client.connectTimeoutMillis >= 60_000)
    assertTrue(client.readTimeoutMillis >= 60_000)
    assertTrue(client.writeTimeoutMillis >= 60_000)
    assertEquals("gemini-2.5-flash", GeminiTashkeelEngine.MODEL_NAME)

    var capturedUrl = ""
    var capturedApiKeyHeader: String? = null
    val mockClient = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        capturedUrl = req.url.toString()
        capturedApiKeyHeader = req.header("x-goog-api-key")
        val json = """
          {
            "candidates": [
              {
                "content": {
                  "parts": [{ "text": "السَّلَامُ عَلَيْكُمْ" }]
                }
              }
            ]
          }
        """.trimIndent()
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(json.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

    val engine = GeminiTashkeelEngine(
      httpClient = mockClient,
      apiKeyProvider = { "test-secret-key-123" }
    )
    val output = engine.diacritizeChunk("السلام عليكم")
    assertEquals("السَّلَامُ عَلَيْكُمْ", output)
    assertTrue(capturedUrl.contains("/models/gemini-2.5-flash:generateContent"))
    assertEquals("test-secret-key-123", capturedApiKeyHeader)
  }

  @Test
  fun `gemini tashkeel engine surfaces real HTTP error, socket timeout, and missing key messages`() = kotlinx.coroutines.runBlocking {
    // 1. Missing or placeholder API key
    val missingKeyEngine = GeminiTashkeelEngine(apiKeyProvider = { "GEMINI_API_KEY_DEFAULT_VALUE" })
    val missingErr = runCatching { missingKeyEngine.diacritizeChunk("مرحبا") }.exceptionOrNull()
    assertTrue(missingErr?.message?.contains("GEMINI_API_KEY") == true)

    // 2. Real API error message from Gemini JSON response
    val httpErrorClient = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val errJson = """
          {
            "error": {
              "code": 400,
              "message": "API key not valid. Please pass a valid API key.",
              "status": "INVALID_ARGUMENT"
            }
          }
        """.trimIndent()
        Response.Builder()
          .request(chain.request())
          .protocol(Protocol.HTTP_1_1)
          .code(400)
          .message("Bad Request")
          .body(errJson.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()
    val httpErrEngine = GeminiTashkeelEngine(
      httpClient = httpErrorClient,
      apiKeyProvider = { "bad-key" }
    )
    val httpErr = runCatching { httpErrEngine.diacritizeChunk("مرحبا") }.exceptionOrNull()
    assertTrue(httpErr?.message?.contains("HTTP 400 (INVALID_ARGUMENT): API key not valid") == true)

    // 3. Real network exception detail (SocketTimeoutException)
    val timeoutClient = OkHttpClient.Builder()
      .addInterceptor { _ ->
        throw SocketTimeoutException("Read timed out after 90000ms")
      }
      .build()
    val timeoutEngine = GeminiTashkeelEngine(
      httpClient = timeoutClient,
      apiKeyProvider = { "valid-key" }
    )
    val timeoutErr = runCatching { timeoutEngine.diacritizeChunk("مرحبا") }.exceptionOrNull()
    assertTrue(timeoutErr?.message?.contains("SocketTimeoutException") == true)
    assertTrue(timeoutErr?.message?.contains("Read timed out after 90000ms") == true)
  }

  @Test
  fun `arabic tashkeel processor chunks long paragraphs at 1500 chars, skips English chunks, and preserves whitespace`() = runTest {
    val arPara1 = "العلم نور والجهل ظلام في كل زمان ومكان. ".repeat(22).trim()
    val englishPara = "IV Fluid Calculation: 100 mL/kg x 10 kg = 1000 mL."
    val arPara2 = "يتعلم الطالب الطب بعزيمة وإصرار كبيرين.".repeat(35).trim()

    val combined = "$arPara1\n\n$englishPara\n\n$arPara2"
    val chunks = ArabicTashkeelProcessor.splitIntoParagraphChunks(combined, maxChunkChars = 1500)
    assertTrue(chunks.size >= 2)
    assertTrue(chunks.all { it.length <= 1500 })
    assertEquals(combined, chunks.joinToString(""))

    val calledChunks = mutableListOf<String>()
    val progressEvents = mutableListOf<Pair<Int, Int>>()
    val fakeEngine = object : TashkeelEngine {
      override suspend fun diacritizeChunk(chunk: String): String {
        calledChunks.add(chunk)
        return "«$chunk»"
      }
    }

    val processor = ArabicTashkeelProcessor(fakeEngine)
    val result = processor.diacritizeText(combined, maxChunkChars = 1000) { done, total ->
      progressEvents.add(done to total)
    }

    assertFalse(calledChunks.any { it == englishPara })
    assertTrue(result.contains("\n\n$englishPara\n\n"))
    assertTrue(progressEvents.isNotEmpty())
    assertEquals(calledChunks.size, progressEvents.last().first)
    assertEquals(calledChunks.size, progressEvents.last().second)
  }

  @Test
  fun `settings store persists autoTashkeelBeforeTts toggle`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = SettingsStore(context)
    assertFalse(store.preferencesFlow.first().autoTashkeelBeforeTts)

    store.updatePreferences { it.copy(autoTashkeelBeforeTts = true) }
    assertTrue(store.preferencesFlow.first().autoTashkeelBeforeTts)

    store.updatePreferences { it.copy(autoTashkeelBeforeTts = false) }
    assertFalse(store.preferencesFlow.first().autoTashkeelBeforeTts)
  }

  @Test
  fun `studio screen displays Auto-Tashkeel button, loading progress, Undo button, error banner, and settings switch`() {
    var state by mutableStateOf(
      StudioUiState(
        text = "السلام عليكم ورحمة الله",
        preferences = StudioPreferences(autoTashkeelBeforeTts = false)
      )
    )
    var tashkeelClicked = false
    var undoClicked = false
    var switchToggledTo: Boolean? = null

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        StudioScreen(
          uiState = state,
          playerState = PlayerUiState(),
          onTextChanged = { state = state.copy(text = it) },
          onClearText = { state = state.copy(text = "", tashkeelUndoText = null) },
          onImportFileClick = {},
          onCycleDirection = {},
          onModeChanged = {},
          onPacingChanged = {},
          onEngineChanged = {},
          onArabicVoiceChanged = {},
          onEnglishVoiceChanged = {},
          onRateChanged = {},
          onConcurrencyChanged = {},
          onMaxRetriesChanged = {},
          onAutoFallbackChanged = {},
          onGenerateClick = {},
          onCancelClick = {},
          onResumeClick = {},
          onRetryMergeClick = {},
          onOpenTtsSettings = {},
          onDismissProgress = {},
          onToggleTheme = {},
          onOpenHistory = {},
          onOpenPresets = {},
          onOpenGuide = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = {},
          onSpeedSelected = {},
          onVolumeChanged = {},
          onToggleMute = {},
          onSaveMp3 = {},
          onExportSrt = {},
          onShareMp3 = {},
          onOpenSleepTimer = {},
          onPickBgmClick = {},
          onClearBgmClick = {},
          onBgmVolumeChanged = {},
          onApplyBgmMixToCurrentClick = {},
          onSetTipsBannerExpanded = {},
          onAutoTashkeelClick = { tashkeelClicked = true },
          onUndoTashkeelClick = { undoClicked = true },
          onAutoTashkeelBeforeTtsChanged = {
            switchToggledTo = it
            state = state.copy(preferences = state.preferences.copy(autoTashkeelBeforeTts = it))
          },
          onAutoSilenceRemoverChanged = {},
          onMaxSilenceMsChanged = {},
          onDismissTashkeelError = { state = state.copy(tashkeelError = null) }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auto_tashkeel_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("undo_tashkeel_button").assertDoesNotExist()
    composeTestRule.onNodeWithTag("auto_tashkeel_button").performClick()
    assertTrue(tashkeelClicked)

    // Loading state shows spinner + progress bar
    state = state.copy(isTashkeeling = true, tashkeelProgress = 1 to 3)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tashkeel_loading_indicator").performScrollTo().assertIsDisplayed()

    // Error state shows full technical error message and dismiss button
    state = state.copy(
      isTashkeeling = false,
      tashkeelProgress = null,
      tashkeelError = "تعذر تشكيل النص: HTTP 400 (INVALID_ARGUMENT): API key not valid"
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tashkeel_error_banner").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("tashkeel_error_text").assertTextContains("API key not valid", substring = true)
    composeTestRule.onNodeWithTag("dismiss_tashkeel_error_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("tashkeel_error_banner").assertDoesNotExist()

    // Completed state shows Undo button
    state = state.copy(
      isTashkeeling = false,
      tashkeelProgress = null,
      text = "السَّلَامُ عَلَيْكُمْ وَرَحْمَةُ اللَّهِ",
      tashkeelUndoText = "السلام عليكم ورحمة الله"
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("undo_tashkeel_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("undo_tashkeel_button").performClick()
    assertTrue(undoClicked)

    // Settings switch toggles autoTashkeelBeforeTts
    composeTestRule.onNodeWithTag("auto_tashkeel_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(true, switchToggledTo)
    assertTrue(state.preferences.autoTashkeelBeforeTts)
  }

  @Test
  fun `silence trimmer removes excess silence below -40dB while preserving 50ms speech safety padding`() {
    val sampleRate = 16_000
    // 400ms lead silence + 300ms tone + 1200ms mid silence + 300ms tone + 500ms trail silence = 2700ms
    val pcm = buildSpeechSilenceWaveform(
      sampleRate = sampleRate,
      segments = listOf(
        400 to 0,
        300 to 10_000,
        1200 to 0,
        300 to 10_000,
        500 to 0
      )
    )
    assertEquals(2.7, pcm.durationSeconds, 0.01)

    val trimmed = SilenceTrimmer.trimLongSilences(
      pcm = pcm,
      maxSilenceMs = 150,
      thresholdDb = -40.0,
      paddingMs = 50
    )
    val trimmedMs = ((trimmed.frameCount.toDouble() / sampleRate) * 1000.0).toLong()
    // Expected: ~50ms lead pad + 300ms speech + 150ms mid gap + 300ms speech + 50ms trail pad = ~850ms
    assertTrue("Expected trimmed duration around 850ms, got $trimmedMs", trimmedMs in 810L..900L)

    // Both speech bursts (300ms each = 600ms total active frames) must remain intact
    val activeFrames = trimmed.samples.count { kotlin.math.abs(it.toInt()) > 1000 }
    val origActiveFrames = pcm.samples.count { kotlin.math.abs(it.toInt()) > 1000 }
    assertEquals(origActiveFrames, activeFrames)

    // Short internal silence (120ms <= 300ms maxSilenceMs) must NOT be trimmed
    val shortGapPcm = buildSpeechSilenceWaveform(
      sampleRate = sampleRate,
      segments = listOf(300 to 10_000, 120 to 0, 300 to 10_000)
    )
    val unchanged = SilenceTrimmer.trimLongSilences(
      pcm = shortGapPcm,
      maxSilenceMs = 300,
      thresholdDb = -40.0,
      paddingMs = 50
    )
    assertEquals(shortGapPcm.frameCount, unchanged.frameCount)
  }

  @Test
  fun `silence trimming runs before SRT calculation and before continuous BGM mixing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jobsRoot = File(context.cacheDir, "silence_order_jobs").apply {
      deleteRecursively()
      mkdirs()
    }
    val jobId = "trim-order-1"
    val jobDir = File(jobsRoot, jobId).apply { mkdirs() }
    val chunksDir = File(jobDir, "chunks").apply { mkdirs() }

    val seg0 = TextSegment(0, "مرحبا بكم في الحلقة", SegmentLanguage.AR, "ar-EG-SalmaNeural", 4, 19)
    val seg1 = TextSegment(1, "Welcome back listeners", SegmentLanguage.EN, "en-US-AriaNeural", 3, 22)

    val chunk0File = File(chunksDir, "chunk_00000_ar.wav")
    val chunk1File = File(chunksDir, "chunk_00001_en.wav")
    // Chunk 0: 300ms speech + 900ms trailing silence (1200ms)
    AudioDecoder.writePcm16ToWav(
      buildSpeechSilenceWaveform(16_000, listOf(300 to 9000, 900 to 0)),
      chunk0File
    )
    // Chunk 1: 700ms leading silence + 300ms speech + 500ms trailing silence (1500ms)
    AudioDecoder.writePcm16ToWav(
      buildSpeechSilenceWaveform(16_000, listOf(700 to 0, 300 to 9000, 500 to 0)),
      chunk1File
    )

    val synth = ResilientSynthesizer(context, jobsRoot, AndroidTtsEngine(context))
    val (dryFile, _, cues) = synth.mergeResolvedSegments(
      jobDir = jobDir,
      chunksDir = chunksDir,
      speakableSegments = listOf(seg0, seg1),
      autoSilenceRemoverEnabled = true,
      maxSilenceMs = 150
    )

    val dryDurationMs = Mp3Validator.inspectWavDurationMs(dryFile)
    // Original was 2700ms; after trimming long silences each chunk keeps ~350ms speech+pad + 50ms inter-chunk pause = ~750ms
    assertTrue("Expected trimmed merged dry audio < 1000ms, got $dryDurationMs", dryDurationMs in 650L..950L)

    // SRT cues MUST reflect post-trim timings and end cleanly at dryDurationMs
    assertEquals(2, cues.size)
    assertEquals(0L, cues[0].startMs)
    assertTrue(cues[0].endMs in 300L..420L)
    assertEquals(cues[0].endMs + 50L, cues[1].startMs)
    assertTrue("SRT final endMs (${cues[1].endMs}) must match trimmed dry WAV ($dryDurationMs)",
      kotlin.math.abs(cues[1].endMs - dryDurationMs) <= 10L)

    // Mix continuous background music AFTER silence removal so BGM spans the entire dry track cleanly
    val bgmFile = File(jobDir, "bgm_loop.wav")
    AudioDecoder.writePcm16ToWav(
      buildSpeechSilenceWaveform(16_000, listOf(2000 to 4000)),
      bgmFile
    )
    val mixedFile = File(jobDir, "mixed_output.wav")
    AudioMixer.mixSpeechWithBackgroundMusic(
      speechFile = dryFile,
      bgmFile = bgmFile,
      outputWavFile = mixedFile,
      bgmVolume = 0.25f,
      fadeOutSeconds = 0.0
    )
    val mixedPcm = AudioDecoder.parseWavToPcm16(mixedFile)
    assertEquals(dryDurationMs, Mp3Validator.inspectWavDurationMs(mixedFile))
    // Middle pause region (~350..450ms) still has continuous BGM signal (amplitude > 100)
    val midSampleStart = (16_000 * 380) / 1000
    val midSampleEnd = (16_000 * 430) / 1000
    val hasContinuousBgm = (midSampleStart until minOf(midSampleEnd, mixedPcm.frameCount)).any { f ->
      kotlin.math.abs(mixedPcm.samples[f].toInt()) > 100
    }
    assertTrue("BGM must remain continuous during trimmed inter-chunk pause", hasContinuousBgm)
  }

  @Test
  fun `settings store persists autoSilenceRemoverEnabled and maxSilenceMs`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = SettingsStore(context)
    assertFalse(store.preferencesFlow.first().autoSilenceRemoverEnabled)
    assertEquals(300, store.preferencesFlow.first().maxSilenceMs)

    store.updatePreferences {
      it.copy(autoSilenceRemoverEnabled = true, maxSilenceMs = 150)
    }
    val updated = store.preferencesFlow.first()
    assertTrue(updated.autoSilenceRemoverEnabled)
    assertEquals(150, updated.maxSilenceMs)
  }

  @Test
  fun `studio screen displays Auto Silence Remover switch and reveals slider and preset chips when enabled`() {
    var state by mutableStateOf(
      StudioUiState(
        text = "اختبار إزالة الصمت التلقائي.",
        preferences = StudioPreferences(
          autoSilenceRemoverEnabled = false,
          maxSilenceMs = 300
        )
      )
    )

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        StudioScreen(
          uiState = state,
          playerState = PlayerUiState(),
          onTextChanged = { state = state.copy(text = it) },
          onClearText = {},
          onImportFileClick = {},
          onCycleDirection = {},
          onModeChanged = {},
          onPacingChanged = {},
          onEngineChanged = {},
          onArabicVoiceChanged = {},
          onEnglishVoiceChanged = {},
          onRateChanged = {},
          onConcurrencyChanged = {},
          onMaxRetriesChanged = {},
          onAutoFallbackChanged = {},
          onGenerateClick = {},
          onCancelClick = {},
          onResumeClick = {},
          onRetryMergeClick = {},
          onOpenTtsSettings = {},
          onDismissProgress = {},
          onToggleTheme = {},
          onOpenHistory = {},
          onOpenPresets = {},
          onOpenGuide = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = {},
          onSpeedSelected = {},
          onVolumeChanged = {},
          onToggleMute = {},
          onSaveMp3 = {},
          onExportSrt = {},
          onShareMp3 = {},
          onOpenSleepTimer = {},
          onPickBgmClick = {},
          onClearBgmClick = {},
          onBgmVolumeChanged = {},
          onApplyBgmMixToCurrentClick = {},
          onSetTipsBannerExpanded = {},
          onAutoTashkeelClick = {},
          onUndoTashkeelClick = {},
          onAutoTashkeelBeforeTtsChanged = {},
          onAutoSilenceRemoverChanged = { enabled ->
            state = state.copy(
              preferences = state.preferences.copy(autoSilenceRemoverEnabled = enabled)
            )
          },
          onMaxSilenceMsChanged = { ms ->
            state = state.copy(
              preferences = state.preferences.copy(maxSilenceMs = ms)
            )
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("max_silence_slider").assertDoesNotExist()
    composeTestRule.onNodeWithTag("auto_silence_remover_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertTrue(state.preferences.autoSilenceRemoverEnabled)
    composeTestRule.onNodeWithTag("max_silence_slider").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("silence_preset_150").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(150, state.preferences.maxSilenceMs)
    composeTestRule.onNodeWithTag("max_silence_value_label").assertTextContains("0.15 s", substring = true)
  }

  @Test
  fun `smart tashkeel engine uses free Mishkal online and falls back seamlessly to local rules when key absent or offline`() = kotlinx.coroutines.runBlocking {
    var requestedUrl = ""
    val mishkalOkClient = OkHttpClient.Builder()
      .addInterceptor { chain ->
        val req = chain.request()
        requestedUrl = req.url.toString()
        val body = """{"result":"السَّلَامُ عَلَيْكُمْ"}"""
        Response.Builder()
          .request(req)
          .protocol(Protocol.HTTP_1_1)
          .code(200)
          .message("OK")
          .body(body.toResponseBody("application/json".toMediaType()))
          .build()
      }
      .build()

    val smartOnline = SmartTashkeelEngine(
      geminiEngine = GeminiTashkeelEngine(apiKeyProvider = { "GEMINI_API_KEY_DEFAULT_VALUE" }),
      mishkalEngine = MishkalTashkeelEngine(httpClient = mishkalOkClient),
      localEngine = LocalArabicTashkeelEngine(),
      isOnlineProvider = { true },
      apiKeyProvider = { "GEMINI_API_KEY_DEFAULT_VALUE" }
    )
    val mishkalOut = smartOnline.diacritizeChunk("السلام عليكم")
    assertEquals("السَّلَامُ عَلَيْكُمْ", mishkalOut)
    assertTrue(requestedUrl.contains("action=TashkeelText"))

    // When Mishkal fails / errors out -> falls back to local Arabic engine with NO exception
    val failingClient = OkHttpClient.Builder()
      .addInterceptor { _ -> throw SocketTimeoutException("Mishkal timeout") }
      .build()
    val smartFallbackOnFailure = SmartTashkeelEngine(
      mishkalEngine = MishkalTashkeelEngine(httpClient = failingClient),
      localEngine = LocalArabicTashkeelEngine(),
      isOnlineProvider = { true },
      apiKeyProvider = { "" }
    )
    val localOut = smartFallbackOnFailure.diacritizeChunk("السلام عليكم في الطب")
    assertTrue(localOut.contains("السَّلَامُ"))
    assertTrue(localOut.contains("فِي"))
    assertTrue(localOut.contains("الطِّبُّ"))

    // When offline -> directly uses local Arabic engine with NO exception
    val smartOffline = SmartTashkeelEngine(
      mishkalEngine = MishkalTashkeelEngine(httpClient = failingClient),
      localEngine = LocalArabicTashkeelEngine(),
      isOnlineProvider = { false },
      apiKeyProvider = { "" }
    )
    val offlineOut = smartOffline.diacritizeChunk("هذا تشكيل مكتوب في IV fluid")
    assertTrue(offlineOut.contains("هَذَا"))
    assertTrue(offlineOut.contains("تَشْكِيل"))
    assertTrue(offlineOut.contains("مَكْتُوب"))
    assertTrue(offlineOut.contains("IV fluid"))
  }

  @Test
  fun `image ocr cleaner normalizes whitespace and studio screen shows scan OCR button and progress`() {
    val cleaned = ImageOcrExtractor.cleanRecognizedText("  Acute   Kidney Injury\r\n\r\n\r\nStage 2   Management  ")
    assertEquals("Acute Kidney Injury\n\nStage 2 Management", cleaned)

    var state by mutableStateOf(StudioUiState(text = ""))
    var ocrClicked = false

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        StudioScreen(
          uiState = state,
          playerState = PlayerUiState(),
          onTextChanged = { state = state.copy(text = it) },
          onClearText = {},
          onImportFileClick = {},
          onScanOcrClick = { ocrClicked = true },
          onCycleDirection = {},
          onModeChanged = {},
          onPacingChanged = {},
          onEngineChanged = {},
          onArabicVoiceChanged = {},
          onEnglishVoiceChanged = {},
          onRateChanged = {},
          onConcurrencyChanged = {},
          onMaxRetriesChanged = {},
          onAutoFallbackChanged = {},
          onGenerateClick = {},
          onCancelClick = {},
          onResumeClick = {},
          onRetryMergeClick = {},
          onOpenTtsSettings = {},
          onDismissProgress = {},
          onToggleTheme = {},
          onOpenHistory = {},
          onOpenPresets = {},
          onOpenGuide = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = {},
          onSpeedSelected = {},
          onVolumeChanged = {},
          onToggleMute = {},
          onSaveMp3 = {},
          onExportSrt = {},
          onShareMp3 = {},
          onOpenSleepTimer = {},
          onPickBgmClick = {},
          onClearBgmClick = {},
          onBgmVolumeChanged = {},
          onApplyBgmMixToCurrentClick = {},
          onSetTipsBannerExpanded = {},
          onAutoTashkeelClick = {},
          onUndoTashkeelClick = {},
          onAutoTashkeelBeforeTtsChanged = {},
          onAutoSilenceRemoverChanged = {},
          onMaxSilenceMsChanged = {}
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("scan_ocr_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("scan_ocr_button").performClick()
    assertTrue(ocrClicked)

    state = state.copy(isScanningOcr = true)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("ocr_loading_indicator").performScrollTo().assertIsDisplayed()
  }

  private fun buildSpeechSilenceWaveform(
    sampleRate: Int,
    segments: List<Pair<Int, Int>>
  ): PcmAudio {
    val totalFrames = segments.sumOf { (sampleRate * it.first) / 1000 }
    val samples = ShortArray(totalFrames)
    var cursor = 0
    for ((durationMs, amplitude) in segments) {
      val frames = (sampleRate * durationMs) / 1000
      for (i in 0 until frames) {
        samples[cursor + i] = if (amplitude == 0) {
          0
        } else {
          // 1000 Hz sine wave so RMS equals amplitude / sqrt(2)
          val angle = (2.0 * Math.PI * 1000.0 * i) / sampleRate.toDouble()
          (kotlin.math.sin(angle) * amplitude).toInt().toShort()
        }
      }
      cursor += frames
    }
    return PcmAudio(sampleRate = sampleRate, channels = 1, samples = samples)
  }

  private fun writeSilentWav(file: File, sampleRate: Int, durationMs: Int) {
    val channels = 1
    val bitsPerSample = 16
    val frameCount = (sampleRate * durationMs) / 1000
    val dataSize = frameCount * channels * (bitsPerSample / 8)
    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
      put("RIFF".toByteArray(Charsets.US_ASCII))
      putInt(36 + dataSize)
      put("WAVE".toByteArray(Charsets.US_ASCII))
      put("fmt ".toByteArray(Charsets.US_ASCII))
      putInt(16)
      putShort(1.toShort())
      putShort(channels.toShort())
      putInt(sampleRate)
      putInt(sampleRate * channels * (bitsPerSample / 8))
      putShort((channels * (bitsPerSample / 8)).toShort())
      putShort(bitsPerSample.toShort())
      put("data".toByteArray(Charsets.US_ASCII))
      putInt(dataSize)
    }
    file.writeBytes(header.array() + ByteArray(dataSize))
  }

  @Test
  fun `sfx audio processor loads all built-in raw wav resources and prepares custom wav`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val workDir = File(context.cacheDir, "sfx_raw_res_test_${System.currentTimeMillis()}")
    workDir.mkdirs()
    try {
      val whooshOut = File(workDir, "whoosh.wav")
      val dingOut = File(workDir, "ding.wav")
      val chimeOut = File(workDir, "chime.wav")
      val pauseOut = File(workDir, "pause.wav")

      SfxAudioProcessor.prepareSfxWav(context, "[انتقال]", null, whooshOut)
      SfxAudioProcessor.prepareSfxWav(context, "[تنبيه]", null, dingOut)
      SfxAudioProcessor.prepareSfxWav(context, "[نجاح]", null, chimeOut)
      SfxAudioProcessor.prepareSfxWav(context, "[فاصل]", null, pauseOut)

      assertTrue(Mp3Validator.isValidWavFile(whooshOut))
      assertTrue(Mp3Validator.isValidWavFile(dingOut))
      assertTrue(Mp3Validator.isValidWavFile(chimeOut))
      assertTrue(Mp3Validator.isValidWavFile(pauseOut))

      assertEquals(750L, Mp3Validator.inspectWavDurationMs(whooshOut))
      assertEquals(700L, Mp3Validator.inspectWavDurationMs(dingOut))
      assertEquals(950L, Mp3Validator.inspectWavDurationMs(chimeOut))
      assertEquals(1500L, Mp3Validator.inspectWavDurationMs(pauseOut))

      // Verify custom WAV upload is loaded, balanced, and written cleanly
      val customSrc = File(workDir, "custom_loud.wav")
      val customSamples = ShortArray(24000 / 2) { i ->
        (kotlin.math.sin(2.0 * Math.PI * 523.25 * i / 24000.0) * 30000.0).toInt().toShort()
      }
      AudioDecoder.writePcm16ToWav(PcmAudio(24000, 1, customSamples), customSrc)

      val customOut = File(workDir, "custom_prepared.wav")
      SfxAudioProcessor.prepareSfxWav(context, "[مؤثر_مخصص]", customSrc.absolutePath, customOut)
      assertTrue(Mp3Validator.isValidWavFile(customOut))
      val customRms = SfxAudioProcessor.computeActiveRmsNormalized(AudioDecoder.parseWavToPcm16(customOut))
      assertTrue("Custom SFX should be balanced near speech RMS, was $customRms", customRms in 0.08..0.18)
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun `resilient synthesizer merges speech and sfx sequentially preserving pause duration and subtitle timing`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jobsRoot = File(context.cacheDir, "sfx_merge_root_${System.currentTimeMillis()}").apply {
      deleteRecursively()
      mkdirs()
    }
    val jobDir = File(jobsRoot, "job-sfx-1")
    val chunksDir = File(jobDir, "chunks")
    chunksDir.mkdirs()
    try {
      val synthesizer = ResilientSynthesizer(context, jobsRoot, AndroidTtsEngine(context))
      val segSpeech1 = TextSegment(
        index = 0,
        text = "أولاً",
        language = SegmentLanguage.AR,
        voice = "ar-EG-SalmaNeural",
        isSpeakable = true,
        wordCount = 1,
        charCount = 5
      )
      val segPause = TextSegment(
        index = 1,
        text = "[فاصل]",
        language = SegmentLanguage.AR,
        voice = "SFX",
        isSpeakable = false,
        sfxTag = "[فاصل]",
        segmentType = TextSegment.TYPE_SFX,
        wordCount = 0,
        charCount = 6
      )
      val segDing = TextSegment(
        index = 2,
        text = "[تنبيه]",
        language = SegmentLanguage.AR,
        voice = "SFX",
        isSpeakable = false,
        sfxTag = "[تنبيه]",
        segmentType = TextSegment.TYPE_SFX,
        wordCount = 0,
        charCount = 6
      )
      val segSpeech2 = TextSegment(
        index = 3,
        text = "ثانياً",
        language = SegmentLanguage.EN,
        voice = "en-US-AriaNeural",
        isSpeakable = true,
        wordCount = 1,
        charCount = 6
      )

      val speech1Pcm = buildSpeechSilenceWaveform(24000, listOf(400 to 6000))
      val speech2Pcm = buildSpeechSilenceWaveform(24000, listOf(450 to 6000))
      AudioDecoder.writePcm16ToWav(speech1Pcm, File(chunksDir, "chunk_00000_ar.wav"))
      SfxAudioProcessor.prepareSfxWav(context, "[فاصل]", null, File(chunksDir, "chunk_00001_sfx.wav"))
      SfxAudioProcessor.prepareSfxWav(context, "[تنبيه]", null, File(chunksDir, "chunk_00002_sfx.wav"))
      AudioDecoder.writePcm16ToWav(speech2Pcm, File(chunksDir, "chunk_00003_en.wav"))

      val (mergedFile, _, cues) = synthesizer.mergeResolvedSegments(
        jobDir = jobDir,
        chunksDir = chunksDir,
        speakableSegments = listOf(segSpeech1, segPause, segDing, segSpeech2),
        interChunkPauseMs = 0L,
        autoSilenceRemoverEnabled = true, // Even when Auto Silence Remover is ON, [فاصل] must NOT be trimmed!
        maxSilenceMs = 150
      )

      assertTrue(Mp3Validator.isValidWavFile(mergedFile))
      val totalDurationMs = Mp3Validator.inspectWavDurationMs(mergedFile)
      // 400ms speech1 + 1500ms pause + 700ms ding + 450ms speech2 = 3050ms
      assertTrue("Expected total duration >= 2950ms so 1500ms pause is intact, got $totalDurationMs", totalDurationMs >= 2950L)

      // SRT cues must ONLY include speech segments (2 cues), never bracket tags, and second cue must start after speech1 + 1500ms + 700ms
      assertEquals(2, cues.size)
      assertEquals("أولاً", cues[0].text)
      assertEquals("ثانياً", cues[1].text)
      assertTrue("Second cue startMs (${cues[1].startMs}) should reflect 1500ms pause + 700ms ding", cues[1].startMs >= 2500L)
    } finally {
      jobsRoot.deleteRecursively()
    }
  }

  @Test
  fun `settings store persists customSfxName and customSfxPath`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = SettingsStore(context)
    val dummyFile = File(context.filesDir, "bell_intro_test.wav").apply {
      parentFile?.mkdirs()
      writeBytes(byteArrayOf(1, 2, 3, 4))
    }
    try {
      assertNull(store.preferencesFlow.first().customSfxName)
      assertNull(store.preferencesFlow.first().customSfxPath)

      store.updatePreferences {
        it.copy(customSfxName = "bell_intro.wav", customSfxPath = dummyFile.absolutePath)
      }
      val updated = store.preferencesFlow.first()
      assertEquals("bell_intro.wav", updated.customSfxName)
      assertEquals(dummyFile.absolutePath, updated.customSfxPath)
    } finally {
      dummyFile.delete()
    }
  }

  @Test
  fun `studio screen quick insert sfx bar inserts tags into manuscript and displays custom sfx`() {
    var state by mutableStateOf(
      StudioUiState(
        text = "مقدمة الدرس",
        preferences = StudioPreferences(customSfxName = null, customSfxPath = null)
      )
    )
    var pickCustomClicked = false
    var clearCustomClicked = false

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        StudioScreen(
          uiState = state,
          playerState = PlayerUiState(),
          onTextChanged = { state = state.copy(text = it) },
          onClearText = {},
          onImportFileClick = {},
          onCycleDirection = {},
          onModeChanged = {},
          onPacingChanged = {},
          onEngineChanged = {},
          onArabicVoiceChanged = {},
          onEnglishVoiceChanged = {},
          onRateChanged = {},
          onConcurrencyChanged = {},
          onMaxRetriesChanged = {},
          onAutoFallbackChanged = {},
          onGenerateClick = {},
          onCancelClick = {},
          onResumeClick = {},
          onRetryMergeClick = {},
          onOpenTtsSettings = {},
          onDismissProgress = {},
          onToggleTheme = {},
          onOpenHistory = {},
          onOpenPresets = {},
          onOpenGuide = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = {},
          onSpeedSelected = {},
          onVolumeChanged = {},
          onToggleMute = {},
          onSaveMp3 = {},
          onExportSrt = {},
          onShareMp3 = {},
          onOpenSleepTimer = {},
          onPickBgmClick = {},
          onClearBgmClick = {},
          onBgmVolumeChanged = {},
          onApplyBgmMixToCurrentClick = {},
          onSetTipsBannerExpanded = {},
          onAutoTashkeelClick = {},
          onUndoTashkeelClick = {},
          onAutoTashkeelBeforeTtsChanged = {},
          onAutoSilenceRemoverChanged = {},
          onMaxSilenceMsChanged = {},
          onPickCustomSfxClick = { pickCustomClicked = true },
          onClearCustomSfxClick = { clearCustomClicked = true }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("sfx_quick_insert_bar").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("sfx_chip_ding").performClick()
    composeTestRule.waitForIdle()
    assertTrue("Expected [ding] in manuscript text, got: ${state.text}", state.text.contains("[ding]"))

    composeTestRule.onNodeWithTag("sfx_chip_pause").performClick()
    composeTestRule.waitForIdle()
    assertTrue("Expected [pause] in manuscript text, got: ${state.text}", state.text.contains("[pause]"))

    composeTestRule.onNodeWithTag("upload_custom_sfx_button").performClick()
    assertTrue(pickCustomClicked)

    state = state.copy(
      preferences = state.preferences.copy(customSfxName = "my_alert.mp3", customSfxPath = "/tmp/my_alert.mp3")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("custom_sfx_filename").assertTextContains("my_alert.mp3", substring = true)
    composeTestRule.onNodeWithTag("clear_custom_sfx_button").performClick()
    assertTrue(clearCustomClicked)
  }

  @Test
  fun `settings store defaults studioMasteringEnabled to true and persists masteringLevel`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = SettingsStore(context)
    val initial = store.preferencesFlow.first()
    assertTrue("Studio Mastering should be ON by default", initial.studioMasteringEnabled)
    assertEquals(MasteringLevel.STANDARD, initial.masteringLevel)

    store.updatePreferences {
      it.copy(studioMasteringEnabled = false, masteringLevel = MasteringLevel.PODCAST_BOOST)
    }
    val updated = store.preferencesFlow.first()
    assertFalse(updated.studioMasteringEnabled)
    assertEquals(MasteringLevel.PODCAST_BOOST, updated.masteringLevel)
  }

  @Test
  fun `resilient synthesizer applies studio mastering in retryMergeOnly and mixExistingSpeechWithBgm`() = kotlinx.coroutines.runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val jobsRoot = File(context.cacheDir, "mastering_merge_root_${System.currentTimeMillis()}").apply {
      deleteRecursively()
      mkdirs()
    }
    val jobId = "master-job-1"
    val jobDir = File(jobsRoot, jobId).apply { mkdirs() }
    val chunksDir = File(jobDir, "chunks").apply { mkdirs() }
    try {
      val seg = TextSegment(
        index = 0,
        text = "تجربة تحسين جودة الصوت النهائي",
        language = SegmentLanguage.AR,
        voice = "ar-EG-SalmaNeural",
        isSpeakable = true,
        wordCount = 5,
        charCount = 30
      )
      // Write deliberately quiet speech (peak = 3,500)
      val quietPcm = buildSpeechSilenceWaveform(24000, listOf(600 to 3500))
      AudioDecoder.writePcm16ToWav(quietPcm, File(chunksDir, "chunk_00000_ar.wav"))

      val synthesizer = ResilientSynthesizer(context, jobsRoot, AndroidTtsEngine(context))
      val result = synthesizer.retryMergeOnly(
        jobId = jobId,
        segments = listOf(seg),
        bgmTrackPath = null,
        bgmVolumePercent = 0,
        masteringEnabled = true,
        masteringLevel = MasteringLevel.STANDARD
      )

      val masteredFile = File(result.outputPath)
      assertTrue(Mp3Validator.isValidWavFile(masteredFile))
      assertTrue(masteredFile.name.contains("mastered_output"))
      assertTrue(result.engineUsed.contains("Mastered"))

      val masteredPcm = AudioDecoder.parseWavToPcm16(masteredFile)
      val peak = masteredPcm.samples.maxOf { kotlin.math.abs(it.toInt()) }
      assertTrue("Expected quiet 3500 peak normalized to ~ -1.0 dBFS (28000..29800), got $peak", peak in 28000..29800)

      // Also verify mixExistingSpeechWithBgm applies mastering with Podcast Boost
      val bgmFile = File(jobDir, "bgm.wav")
      AudioDecoder.writePcm16ToWav(buildSpeechSilenceWaveform(24000, listOf(800 to 12000)), bgmFile)
      val (mixedMasteredFile, _, _) = synthesizer.mixExistingSpeechWithBgm(
        jobId = jobId,
        drySpeechPath = result.dryOutputPath,
        bgmTrackPath = bgmFile.absolutePath,
        bgmVolumePercent = 20,
        masteringEnabled = true,
        masteringLevel = MasteringLevel.PODCAST_BOOST
      )
      assertTrue(Mp3Validator.isValidWavFile(mixedMasteredFile))
      val mixedMasteredPcm = AudioDecoder.parseWavToPcm16(mixedMasteredFile)
      val mixedPeak = mixedMasteredPcm.samples.maxOf { kotlin.math.abs(it.toInt()) }
      assertTrue("Expected BGM+Speech mastered peak near -1.0 dBFS, got $mixedPeak", mixedPeak in 28000..29800)
    } finally {
      jobsRoot.deleteRecursively()
    }
  }

  @Test
  fun `studio screen displays studio mastering switch on by default and switches mastering profiles`() {
    var state by mutableStateOf(
      StudioUiState(
        text = "اختبار تحسين جودة الاستوديو",
        preferences = StudioPreferences(
          studioMasteringEnabled = true,
          masteringLevel = MasteringLevel.STANDARD
        )
      )
    )

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        StudioScreen(
          uiState = state,
          playerState = PlayerUiState(),
          onTextChanged = { state = state.copy(text = it) },
          onClearText = {},
          onImportFileClick = {},
          onCycleDirection = {},
          onModeChanged = {},
          onPacingChanged = {},
          onEngineChanged = {},
          onArabicVoiceChanged = {},
          onEnglishVoiceChanged = {},
          onRateChanged = {},
          onConcurrencyChanged = {},
          onMaxRetriesChanged = {},
          onAutoFallbackChanged = {},
          onGenerateClick = {},
          onCancelClick = {},
          onResumeClick = {},
          onRetryMergeClick = {},
          onOpenTtsSettings = {},
          onDismissProgress = {},
          onToggleTheme = {},
          onOpenHistory = {},
          onOpenPresets = {},
          onOpenGuide = {},
          onTogglePlayPause = {},
          onSeekTo = {},
          onSkipBy = {},
          onSpeedSelected = {},
          onVolumeChanged = {},
          onToggleMute = {},
          onSaveMp3 = {},
          onExportSrt = {},
          onShareMp3 = {},
          onOpenSleepTimer = {},
          onPickBgmClick = {},
          onClearBgmClick = {},
          onBgmVolumeChanged = {},
          onApplyBgmMixToCurrentClick = {},
          onSetTipsBannerExpanded = {},
          onAutoTashkeelClick = {},
          onUndoTashkeelClick = {},
          onAutoTashkeelBeforeTtsChanged = {},
          onAutoSilenceRemoverChanged = {},
          onMaxSilenceMsChanged = {},
          onStudioMasteringChanged = { enabled ->
            state = state.copy(preferences = state.preferences.copy(studioMasteringEnabled = enabled))
          },
          onMasteringLevelChanged = { level ->
            state = state.copy(preferences = state.preferences.copy(masteringLevel = level))
          }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("studio_mastering_switch").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("mastering_level_standard").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("mastering_level_podcast_boost").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(MasteringLevel.PODCAST_BOOST, state.preferences.masteringLevel)

    // Turn off studio mastering -> profile chips hide
    composeTestRule.onNodeWithTag("studio_mastering_switch").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertFalse(state.preferences.studioMasteringEnabled)
    composeTestRule.onNodeWithTag("mastering_level_standard").assertDoesNotExist()
  }

  @Test
  fun `app language store defaults to english regardless of system arabic locale and persists arabic choice`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val previousLocale = Locale.getDefault()
    val store1 = AppLanguageStore(context)
    store1.clearForTesting()
    try {
      Locale.setDefault(Locale.forLanguageTag("ar-EG"))
      val freshStore = AppLanguageStore(context)
      assertEquals(AppLanguage.ENGLISH, freshStore.getLanguage())
      assertEquals("en", freshStore.getLanguage().code)
      assertFalse(freshStore.getLanguage().isRtl)

      freshStore.setLanguage(AppLanguage.ARABIC)
      val reloadedStore = AppLanguageStore(context)
      assertEquals(AppLanguage.ARABIC, reloadedStore.getLanguage())
      assertEquals("ar", reloadedStore.getLanguage().code)
      assertTrue(reloadedStore.getLanguage().isRtl)
    } finally {
      store1.clearForTesting()
      Locale.setDefault(previousLocale)
    }
  }

  @Test
  fun `language switcher appears in top bar and settings and flips layout direction and labels instantaneously`() {
    var currentLanguage by mutableStateOf(AppLanguage.ENGLISH)
    var observedDirection: LayoutDirection? = null
    var state by mutableStateOf(StudioUiState(text = "Sample text"))

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = false) {
        AppLocaleProvider(language = currentLanguage) {
          observedDirection = LocalLayoutDirection.current
          StudioScreen(
            uiState = state,
            playerState = PlayerUiState(),
            onTextChanged = { state = state.copy(text = it) },
            onClearText = {},
            onImportFileClick = {},
            onCycleDirection = {},
            onModeChanged = {},
            onPacingChanged = {},
            onEngineChanged = {},
            onArabicVoiceChanged = {},
            onEnglishVoiceChanged = {},
            onRateChanged = {},
            onConcurrencyChanged = {},
            onMaxRetriesChanged = {},
            onAutoFallbackChanged = {},
            onGenerateClick = {},
            onCancelClick = {},
            onResumeClick = {},
            onRetryMergeClick = {},
            onOpenTtsSettings = {},
            onDismissProgress = {},
            onToggleTheme = {},
            onToggleLanguage = { currentLanguage = currentLanguage.toggled() },
            onOpenHistory = {},
            onOpenPresets = {},
            onOpenGuide = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipBy = {},
            onSpeedSelected = {},
            onVolumeChanged = {},
            onToggleMute = {},
            onSaveMp3 = {},
            onExportSrt = {},
            onShareMp3 = {},
            onOpenSleepTimer = {},
            onPickBgmClick = {},
            onClearBgmClick = {},
            onBgmVolumeChanged = {},
            onApplyBgmMixToCurrentClick = {},
            onSetTipsBannerExpanded = {},
            onAutoTashkeelClick = {},
            onUndoTashkeelClick = {},
            onAutoTashkeelBeforeTtsChanged = {},
            onAutoSilenceRemoverChanged = {},
            onMaxSilenceMsChanged = {}
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    assertEquals(LayoutDirection.Ltr, observedDirection)
    composeTestRule.onNodeWithTag("top_language_toggle_button").assertIsDisplayed().assertTextContains("العربية / EN")
    composeTestRule.onNodeWithTag("generate_mp3_button").performScrollTo().assertTextContains("Generate MP3")
    composeTestRule.onNodeWithTag("settings_language_toggle_button").performScrollTo().assertIsDisplayed().assertTextContains("العربية / EN")

    // Switch to Arabic via Top Bar button
    composeTestRule.onNodeWithTag("top_language_toggle_button").performClick()
    composeTestRule.waitForIdle()
    assertEquals(AppLanguage.ARABIC, currentLanguage)
    assertEquals(LayoutDirection.Rtl, observedDirection)
    composeTestRule.onNodeWithTag("generate_mp3_button").performScrollTo().assertTextContains("توليد MP3")
    composeTestRule.onNodeWithTag("sfx_quick_insert_bar").performScrollTo()
    composeTestRule.onNodeWithTag("sfx_chip_pause").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertTrue("Expected [فاصل] in Arabic mode, got: ${state.text}", state.text.contains("[فاصل]"))

    // Switch back to English via Settings button
    composeTestRule.onNodeWithTag("settings_language_toggle_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(AppLanguage.ENGLISH, currentLanguage)
    assertEquals(LayoutDirection.Ltr, observedDirection)
    composeTestRule.onNodeWithTag("generate_mp3_button").performScrollTo().assertTextContains("Generate MP3")
  }

  @Test
  fun `manifest configures Theme_App_Starting on MainActivity for instant splash launch`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val activityInfo = context.packageManager.getActivityInfo(
      ComponentName(context, MainActivity::class.java),
      PackageManager.GET_META_DATA
    )
    assertEquals(R.style.Theme_App_Starting, activityInfo.theme)
  }

  @Test
  fun `startup viewModel resolves asynchronously directly to studio destination`() {
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<android.app.Application>()
      val languageStore = AppLanguageStore(app)
      languageStore.clearForTesting()

      try {
        val vm = StartupViewModel(
          application = app,
          ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
          prewarmHeavyLibraries = false
        )
        val resolved = withTimeout(5_000L) { vm.state.first { it.isReady } }
        assertTrue(resolved.isReady)
        assertEquals(StartupDestination.STUDIO, resolved.destination)
        assertEquals(AppLanguage.ENGLISH, resolved.appLanguage)
      } finally {
        languageStore.clearForTesting()
      }
    }
  }

  @Test
  fun `branded launch screen renders icon title tagline and progress indicator in English and Arabic`() {
    var language by mutableStateOf(AppLanguage.ENGLISH)

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        AppLocaleProvider(language = language) {
          BrandedLaunchScreen()
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("branded_launch_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("splash_app_icon").assertIsDisplayed()
    composeTestRule.onNodeWithTag("splash_app_title").assertIsDisplayed().assertTextContains("Edge TTS Studio")
    composeTestRule.onNodeWithTag("splash_tagline").assertIsDisplayed().assertTextContains("Smart AI Voice Studio")
    composeTestRule.onNodeWithTag("splash_loading_indicator").assertIsDisplayed()

    language = AppLanguage.ARABIC
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("splash_tagline").assertIsDisplayed()
      .assertTextContains("استوديو الصوت الذكي بالذكاء الاصطناعي")
  }

  @Test
  fun `studio app shows branded launch screen while initializing then transitions cleanly to studio`() {
    var startupState by mutableStateOf(StartupUiState(isReady = false))

    composeTestRule.setContent {
      StudioApp(startupState = startupState)
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("branded_launch_screen").assertIsDisplayed()

    // Transition directly to Studio once startup verification finishes
    startupState = StartupUiState(
      isReady = true,
      appLanguage = AppLanguage.ENGLISH,
      darkTheme = true,
      destination = StartupDestination.STUDIO
    )
    composeTestRule.mainClock.advanceTimeBy(450)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("nav_studio").assertIsDisplayed()
    composeTestRule.onNodeWithTag("top_language_toggle_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("manuscript_input").performScrollTo().assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("terms_disclaimer_dialog").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("auth_screen_card").assertCountEquals(0)
  }

  @Test
  fun `feedback support helper builds ACTION_SENDTO mailto intent with diagnostics and falls back to clipboard on ActivityNotFoundException`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val intent = FeedbackSupportHelper.buildFeedbackEmailIntent(context)
    assertEquals(Intent.ACTION_SENDTO, intent.action)
    assertEquals(Uri.parse("mailto:edgettsstudio@gmail.com"), intent.data)
    assertEquals("Edge TTS Studio - Feedback & Support", intent.getStringExtra(Intent.EXTRA_SUBJECT))

    val body = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
    assertTrue("Expected app version in diagnostic body, got: $body", body.contains(BuildConfig.VERSION_NAME))
    assertTrue("Expected Android OS info in diagnostic body, got: $body", body.contains("Android OS:"))
    assertTrue("Expected device info in diagnostic body, got: $body", body.contains("Device:"))

    // When ActivityNotFoundException is thrown (no email client installed), fall back to Clipboard + confirmation
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("empty", ""))
    var fallbackMessage: String? = null
    val noEmailAppContext = object : ContextWrapper(context) {
      override fun startActivity(intent: Intent?) {
        throw ActivityNotFoundException("No email client installed")
      }
    }

    val result = FeedbackSupportHelper.openFeedbackEmailOrCopy(noEmailAppContext) { msg ->
      fallbackMessage = msg
    }

    assertEquals(FeedbackLaunchResult.COPIED_FALLBACK, result)
    assertEquals("edgettsstudio@gmail.com", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    assertNotNull(fallbackMessage)
    assertTrue(fallbackMessage!!.contains("edgettsstudio@gmail.com"))
    val latestToast = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
    assertNotNull(latestToast)
    assertTrue(latestToast.contains("edgettsstudio@gmail.com"))
  }

  @Test
  fun `studio screen settings displays bilingual contact feedback button and triggers handler`() {
    var language by mutableStateOf(AppLanguage.ENGLISH)
    var settingsClicks = 0

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = false) {
        AppLocaleProvider(language = language) {
          StudioScreen(
            uiState = StudioUiState(text = "Hello"),
            playerState = PlayerUiState(),
            onTextChanged = {},
            onClearText = {},
            onImportFileClick = {},
            onCycleDirection = {},
            onModeChanged = {},
            onPacingChanged = {},
            onEngineChanged = {},
            onArabicVoiceChanged = {},
            onEnglishVoiceChanged = {},
            onRateChanged = {},
            onConcurrencyChanged = {},
            onMaxRetriesChanged = {},
            onAutoFallbackChanged = {},
            onGenerateClick = {},
            onCancelClick = {},
            onResumeClick = {},
            onRetryMergeClick = {},
            onOpenTtsSettings = {},
            onDismissProgress = {},
            onToggleTheme = {},
            onOpenHistory = {},
            onOpenPresets = {},
            onOpenGuide = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipBy = {},
            onSpeedSelected = {},
            onVolumeChanged = {},
            onToggleMute = {},
            onSaveMp3 = {},
            onExportSrt = {},
            onShareMp3 = {},
            onOpenSleepTimer = {},
            onPickBgmClick = {},
            onClearBgmClick = {},
            onBgmVolumeChanged = {},
            onApplyBgmMixToCurrentClick = {},
            onSetTipsBannerExpanded = {},
            onAutoTashkeelClick = {},
            onUndoTashkeelClick = {},
            onAutoTashkeelBeforeTtsChanged = {},
            onAutoSilenceRemoverChanged = {},
            onMaxSilenceMsChanged = {},
            onContactFeedbackClick = { settingsClicks++ }
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_contact_feedback_button")
      .performScrollTo()
      .assertIsDisplayed()
      .assertTextContains("Contact Us & Suggestions")
    composeTestRule.onNodeWithTag("settings_contact_feedback_button")
      .assertTextContains("edgettsstudio@gmail.com")
    composeTestRule.onNodeWithTag("settings_contact_feedback_button").performClick()
    assertEquals(1, settingsClicks)

    // Switch to Arabic and verify translated label
    language = AppLanguage.ARABIC
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_contact_feedback_button")
      .performScrollTo()
      .assertTextContains("تواصل معنا للشكاوى والاقتراحات")
  }

  @Test
  fun `share app helper builds localized ACTION_SEND and chooser intents with Telegram link`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val enSend = ShareAppHelper.buildSendIntent(context, AppLanguage.ENGLISH)
    assertEquals(Intent.ACTION_SEND, enSend.action)
    assertEquals("text/plain", enSend.type)
    assertEquals("Edge TTS Studio", enSend.getStringExtra(Intent.EXTRA_SUBJECT))
    assertEquals(
      "🎙️ Try Edge TTS Studio! Convert text, PDFs, Word files, and book pages into natural AI speech with auto-language switching. Download it now from our official Telegram channel: https://t.me/EdgeTTSStudio",
      enSend.getStringExtra(Intent.EXTRA_TEXT)
    )

    val arSend = ShareAppHelper.buildSendIntent(context, AppLanguage.ARABIC)
    assertEquals(Intent.ACTION_SEND, arSend.action)
    assertEquals("text/plain", arSend.type)
    assertEquals("Edge TTS Studio", arSend.getStringExtra(Intent.EXTRA_SUBJECT))
    assertEquals(
      "🎙️ جرب تطبيق Edge TTS Studio! حوّل النصوص وملفات PDF و Word وصفحات الكتب إلى صوت احترافي بالذكاء الاصطناعي مع تبديل تلقائي للغات. حمّله الآن من قناتنا الرسمية على تليجرام: https://t.me/EdgeTTSStudio",
      arSend.getStringExtra(Intent.EXTRA_TEXT)
    )

    val chooser = ShareAppHelper.buildChooserIntent(context, AppLanguage.ARABIC)
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    assertEquals("Share Edge TTS Studio", chooser.getStringExtra(Intent.EXTRA_TITLE))
    @Suppress("DEPRECATION")
    val targetIntent = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
    assertNotNull(targetIntent)
    assertEquals(Intent.ACTION_SEND, targetIntent?.action)
    assertEquals("text/plain", targetIntent?.type)
    assertEquals("Edge TTS Studio", targetIntent?.getStringExtra(Intent.EXTRA_SUBJECT))
    assertTrue(targetIntent?.getStringExtra(Intent.EXTRA_TEXT)?.contains("https://t.me/EdgeTTSStudio") == true)
  }

  @Test
  fun `studio screen displays Share App button in top bar and settings in English and Arabic`() {
    var language by mutableStateOf(AppLanguage.ENGLISH)
    var shareClicks = 0

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = false) {
        AppLocaleProvider(language = language) {
          StudioScreen(
            uiState = StudioUiState(text = "Hello"),
            playerState = PlayerUiState(),
            onTextChanged = {},
            onClearText = {},
            onImportFileClick = {},
            onCycleDirection = {},
            onModeChanged = {},
            onPacingChanged = {},
            onEngineChanged = {},
            onArabicVoiceChanged = {},
            onEnglishVoiceChanged = {},
            onRateChanged = {},
            onConcurrencyChanged = {},
            onMaxRetriesChanged = {},
            onAutoFallbackChanged = {},
            onGenerateClick = {},
            onCancelClick = {},
            onResumeClick = {},
            onRetryMergeClick = {},
            onOpenTtsSettings = {},
            onDismissProgress = {},
            onToggleTheme = {},
            onOpenHistory = {},
            onOpenPresets = {},
            onOpenGuide = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipBy = {},
            onSpeedSelected = {},
            onVolumeChanged = {},
            onToggleMute = {},
            onSaveMp3 = {},
            onExportSrt = {},
            onShareMp3 = {},
            onOpenSleepTimer = {},
            onPickBgmClick = {},
            onClearBgmClick = {},
            onBgmVolumeChanged = {},
            onApplyBgmMixToCurrentClick = {},
            onSetTipsBannerExpanded = {},
            onAutoTashkeelClick = {},
            onUndoTashkeelClick = {},
            onAutoTashkeelBeforeTtsChanged = {},
            onAutoSilenceRemoverChanged = {},
            onMaxSilenceMsChanged = {},
            onShareAppClick = { shareClicks++ }
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("share_app_top_button").assertIsDisplayed().performClick()
    assertEquals(1, shareClicks)

    composeTestRule.onNodeWithTag("settings_share_app_button")
      .performScrollTo()
      .assertIsDisplayed()
      .assertTextContains("Share App")
      .performClick()
    assertEquals(2, shareClicks)

    language = AppLanguage.ARABIC
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_share_app_button")
      .performScrollTo()
      .assertTextContains("مشاركة التطبيق")
      .performClick()
    assertEquals(3, shareClicks)
  }

  @Test
  fun `open telegram channel builds ACTION_VIEW intent and falls back to clipboard when no browser exists`() {
    val context = ApplicationProvider.getApplicationContext<Context>()

    val viewIntent = ShareAppHelper.buildTelegramChannelIntent(context)
    assertEquals(Intent.ACTION_VIEW, viewIntent.action)
    assertEquals(Uri.parse("https://t.me/EdgeTTSStudio"), viewIntent.data)

    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("empty", ""))
    var fallbackMessage: String? = null
    val noBrowserContext = object : ContextWrapper(context) {
      override fun startActivity(intent: Intent?) {
        throw ActivityNotFoundException("No browser or Telegram installed")
      }
    }

    val opened = ShareAppHelper.openTelegramChannel(noBrowserContext, AppLanguage.ARABIC) { msg ->
      fallbackMessage = msg
    }

    assertFalse(opened)
    assertEquals("https://t.me/EdgeTTSStudio", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    assertNotNull(fallbackMessage)
    assertTrue(fallbackMessage!!.contains("https://t.me/EdgeTTSStudio"))
    val latestToast = org.robolectric.shadows.ShadowToast.getTextOfLatestToast()
    assertNotNull(latestToast)
    assertTrue(latestToast.contains("https://t.me/EdgeTTSStudio"))
  }

  @Test
  fun `studio screen about section displays bilingual Join Official Telegram Channel button`() {
    var language by mutableStateOf(AppLanguage.ENGLISH)
    var telegramClicks = 0

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        AppLocaleProvider(language = language) {
          StudioScreen(
            uiState = StudioUiState(text = "Hello"),
            playerState = PlayerUiState(),
            onTextChanged = {},
            onClearText = {},
            onImportFileClick = {},
            onCycleDirection = {},
            onModeChanged = {},
            onPacingChanged = {},
            onEngineChanged = {},
            onArabicVoiceChanged = {},
            onEnglishVoiceChanged = {},
            onRateChanged = {},
            onConcurrencyChanged = {},
            onMaxRetriesChanged = {},
            onAutoFallbackChanged = {},
            onGenerateClick = {},
            onCancelClick = {},
            onResumeClick = {},
            onRetryMergeClick = {},
            onOpenTtsSettings = {},
            onDismissProgress = {},
            onToggleTheme = {},
            onOpenHistory = {},
            onOpenPresets = {},
            onOpenGuide = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipBy = {},
            onSpeedSelected = {},
            onVolumeChanged = {},
            onToggleMute = {},
            onSaveMp3 = {},
            onExportSrt = {},
            onShareMp3 = {},
            onOpenSleepTimer = {},
            onPickBgmClick = {},
            onClearBgmClick = {},
            onBgmVolumeChanged = {},
            onApplyBgmMixToCurrentClick = {},
            onSetTipsBannerExpanded = {},
            onAutoTashkeelClick = {},
            onUndoTashkeelClick = {},
            onAutoTashkeelBeforeTtsChanged = {},
            onAutoSilenceRemoverChanged = {},
            onMaxSilenceMsChanged = {},
            onJoinTelegramClick = { telegramClicks++ }
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_about_card").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_about_telegram_button")
      .performScrollTo()
      .assertIsDisplayed()
      .assertTextContains("Join Official Telegram Channel")
      .assertTextContains("Follow updates & download latest versions")
      .performClick()
    assertEquals(1, telegramClicks)

    language = AppLanguage.ARABIC
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("settings_about_telegram_button")
      .performScrollTo()
      .assertTextContains("انضم لقناتنا الرسمية على تليجرام")
      .assertTextContains("لمتابعة التحديثات الجديدة وتحميل أحدث الإصدارات")
      .performClick()
    assertEquals(2, telegramClicks)
  }

  @Test
  fun `main activity launches cleanly with EdgeTtsApplication and global crash handler captures culprit line`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    com.example.util.AppCrashHandler.uninstallForTesting()
    try {
      val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
      val activity = controller.get()
      assertFalse(activity.isFinishing)
      assertFalse(activity.isDestroyed)

      val handler = Thread.getDefaultUncaughtExceptionHandler()
      assertNotNull(handler)

      val simulatedError = IllegalStateException("Simulated startup check failure")
      com.example.util.AppCrashHandler.handleUncaughtException(
        context = context,
        thread = Thread("bg-worker"),
        throwable = simulatedError,
        launchRecoveryOnMainThreadCrash = false
      )

      val report = com.example.util.AppCrashHandler.activeCrashReport.value
      assertNotNull(report)
      assertTrue(report!!.culpritLocation.contains("ExampleRobolectricTest.kt"))
      assertEquals("Simulated startup check failure", report.message)
      assertFalse(report.isMainThread)

      controller.pause().stop().destroy()
    } finally {
      com.example.util.AppCrashHandler.uninstallForTesting()
    }
  }

  @Test
  fun `crash report dialog renders culprit line and dismisses cleanly`() {
    val sampleReport = com.example.util.CrashReport(
      exceptionClass = "java.lang.IllegalStateException",
      message = "Missing firebase config",
      culpritLocation = "MainActivity.kt:42 (MainActivity.onCreate)",
      threadName = "main",
      timestampMs = 1_700_000_000_000L,
      stackTrace = "java.lang.IllegalStateException: Missing firebase config\n\tat com.example.MainActivity.onCreate(MainActivity.kt:42)",
      isMainThread = true
    )
    var dismissed = false
    var restarted = false

    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        com.example.ui.components.CrashReportDialog(
          report = sampleReport,
          onDismiss = { dismissed = true },
          onRestartApp = { restarted = true }
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("crash_report_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("crash_culprit_location_text")
      .assertTextContains("MainActivity.kt:42", substring = true)
    composeTestRule.onNodeWithTag("crash_dismiss_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(dismissed)
    composeTestRule.onNodeWithTag("crash_restart_button").performClick()
    composeTestRule.waitForIdle()
    assertTrue(restarted)
  }

  @Test
  fun `app locale provider preserves ActivityResultRegistryOwner LifecycleOwner and SavedStateRegistryOwner in EN and AR`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val languageStore = AppLanguageStore(context)
    languageStore.setLanguage(AppLanguage.ARABIC)
    com.example.util.AppCrashHandler.uninstallForTesting()

    try {
      val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
      val activity = controller.get()

      // Allow StartupViewModel coroutine on Dispatchers.IO to complete and enter STUDIO stage (AuthenticatedStudioApp)
      val deadline = System.currentTimeMillis() + 5_000L
      while (System.currentTimeMillis() < deadline && com.example.util.AppCrashHandler.activeCrashReport.value == null) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        Thread.sleep(25)
      }

      assertNull(
        "Expected no crash when opening AuthenticatedStudioApp, but got: ${com.example.util.AppCrashHandler.activeCrashReport.value}",
        com.example.util.AppCrashHandler.activeCrashReport.value
      )
      assertFalse(activity.isFinishing)
      assertFalse(activity.isDestroyed)

      // Explicitly verify CompositionLocals remain intact inside AppLocaleProvider
      var resolvedRegistryOwner: androidx.activity.result.ActivityResultRegistryOwner? = null
      var resolvedLifecycleOwner: androidx.lifecycle.LifecycleOwner? = null
      var resolvedSavedStateOwner: androidx.savedstate.SavedStateRegistryOwner? = null
      var language by mutableStateOf(AppLanguage.ARABIC)

      composeTestRule.setContent {
        androidx.compose.runtime.CompositionLocalProvider(
          androidx.activity.compose.LocalActivityResultRegistryOwner provides activity
        ) {
          AppLocaleProvider(language = language) {
            resolvedRegistryOwner = androidx.activity.compose.LocalActivityResultRegistryOwner.current
            resolvedLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            resolvedSavedStateOwner = androidx.compose.ui.platform.LocalSavedStateRegistryOwner.current
          }
        }
      }

      composeTestRule.waitForIdle()
      assertEquals(activity, resolvedRegistryOwner)
      assertNotNull(resolvedLifecycleOwner)
      assertNotNull(resolvedSavedStateOwner)

      language = AppLanguage.ENGLISH
      composeTestRule.waitForIdle()
      assertEquals(activity, resolvedRegistryOwner)
      assertNotNull(resolvedLifecycleOwner)
      assertNotNull(resolvedSavedStateOwner)

      controller.pause().stop().destroy()
    } finally {
      com.example.util.AppCrashHandler.uninstallForTesting()
      languageStore.clearForTesting()
    }
  }

  @Test
  fun `viewmodel executes tashkeel without daily quota or ad prompts`() {
    val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    val vm = com.example.viewmodel.StudioViewModel(app)
    vm.tashkeelProcessor = ArabicTashkeelProcessor(
      object : TashkeelEngine {
        override suspend fun diacritizeChunk(chunk: String): String = "مَرْحَبًا"
      }
    )

    repeat(5) {
      vm.onTextChanged("مرحبا")
      vm.diacritizeCurrentText()
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      assertEquals("مَرْحَبًا", vm.uiState.value.text)
      assertNull(vm.uiState.value.errorBanner)
    }
  }

  @Test
  fun `studio screen renders without ad banners or pro quota badge`() {
    composeTestRule.setContent {
      EdgeTtsStudioTheme(darkTheme = true) {
        AppLocaleProvider(language = AppLanguage.ENGLISH) {
          StudioScreen(
            uiState = StudioUiState(text = "Hello"),
            playerState = PlayerUiState(),
            onTextChanged = {},
            onClearText = {},
            onImportFileClick = {},
            onCycleDirection = {},
            onModeChanged = {},
            onPacingChanged = {},
            onEngineChanged = {},
            onArabicVoiceChanged = {},
            onEnglishVoiceChanged = {},
            onRateChanged = {},
            onConcurrencyChanged = {},
            onMaxRetriesChanged = {},
            onAutoFallbackChanged = {},
            onGenerateClick = {},
            onCancelClick = {},
            onResumeClick = {},
            onRetryMergeClick = {},
            onOpenTtsSettings = {},
            onDismissProgress = {},
            onToggleTheme = {},
            onOpenHistory = {},
            onOpenPresets = {},
            onOpenGuide = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipBy = {},
            onSpeedSelected = {},
            onVolumeChanged = {},
            onToggleMute = {},
            onSaveMp3 = {},
            onExportSrt = {},
            onShareMp3 = {},
            onOpenSleepTimer = {},
            onPickBgmClick = {},
            onClearBgmClick = {},
            onBgmVolumeChanged = {},
            onApplyBgmMixToCurrentClick = {},
            onSetTipsBannerExpanded = {},
            onAutoTashkeelClick = {},
            onUndoTashkeelClick = {},
            onAutoTashkeelBeforeTtsChanged = {},
            onAutoSilenceRemoverChanged = {},
            onMaxSilenceMsChanged = {}
          )
        }
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithTag("top_ad_banner").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("middle_ad_banner").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("bottom_ad_banner").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("pro_quota_badge").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("reward_dialog_message").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("reward_watch_ad_button").assertCountEquals(0)
  }

  @Test
  fun `studio app opens directly into studio without terms, auth, guest, ads, or remote config gates`() {
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<android.app.Application>()

      val vm = StartupViewModel(
        application = app,
        ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
        prewarmHeavyLibraries = false
      )
      val resolved = withTimeout(5_000L) { vm.state.first { it.isReady } }
      assertTrue(resolved.isReady)
      assertEquals(StartupDestination.STUDIO, resolved.destination)

      composeTestRule.setContent {
        StudioApp(startupState = resolved)
      }

      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("nav_studio").assertIsDisplayed()
      composeTestRule.onNodeWithTag("top_language_toggle_button").assertIsDisplayed()
      composeTestRule.onNodeWithTag("manuscript_input").performScrollTo().assertIsDisplayed()
      composeTestRule.onAllNodesWithTag("terms_disclaimer_dialog").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("auth_screen_card").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("profile_top_button").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("open_terms_settings_button").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("remote_verification_screen").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("remote_connection_required_screen").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("maintenance_lock_screen").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("force_update_full_screen").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("bottom_ad_banner").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("pro_quota_badge").assertCountEquals(0)
      composeTestRule.onAllNodesWithTag("reward_dialog_message").assertCountEquals(0)
    }
  }

  @Test
  fun `bottom ad container is displayed with at least 50dp height inside studio app`() {
    runBlocking {
      val app = ApplicationProvider.getApplicationContext<android.app.Application>()
      val vm = StartupViewModel(
        application = app,
        ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
        prewarmHeavyLibraries = false
      )
      val resolved = withTimeout(5_000L) { vm.state.first { it.isReady } }

      composeTestRule.setContent {
        StudioApp(startupState = resolved)
      }

      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag("bottom_ad_container").assertIsDisplayed()
      val bounds = composeTestRule.onNodeWithTag("bottom_ad_container").fetchSemanticsNode().boundsInRoot
      val density = composeTestRule.density
      val heightDp = with(density) { (bounds.bottom - bounds.top).toDp().value }
      assertTrue("Expected BottomAdContainer height >= 50dp, got $heightDp", heightDp >= 50f)
    }
  }
}
