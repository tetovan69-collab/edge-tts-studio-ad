package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.JobRepository
import com.example.data.ProjectHistoryRepository
import com.example.data.local.StudioDatabase
import com.example.engine.AndroidTtsEngine
import com.example.engine.BilingualSegmenter
import com.example.engine.ResilientSynthesizer
import com.example.engine.SubtitleGenerator
import com.example.model.JobProgress
import com.example.model.JobStage
import com.example.model.SavedJobRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TtsSynthesisService : Service() {

    companion object {
        const val CHANNEL_PROGRESS_ID = "tts_synthesis_progress"
        const val CHANNEL_COMPLETE_ID = "tts_synthesis_complete"
        const val NOTIFICATION_ID_PROGRESS = 1001
        const val NOTIFICATION_ID_COMPLETE = 1002

        const val ACTION_START_SYNTHESIS = "com.example.action.START_TTS_SYNTHESIS"
        const val ACTION_CANCEL_SYNTHESIS = "com.example.action.CANCEL_TTS_SYNTHESIS"
        const val EXTRA_JOB_ID = "extra_job_id"

        fun createStartIntent(context: Context, jobId: String): Intent {
            return Intent(context, TtsSynthesisService::class.java).apply {
                action = ACTION_START_SYNTHESIS
                putExtra(EXTRA_JOB_ID, jobId)
            }
        }

        fun createCancelIntent(context: Context): Intent {
            return Intent(context, TtsSynthesisService::class.java).apply {
                action = ACTION_CANCEL_SYNTHESIS
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var jobRepository: JobRepository
    private lateinit var projectHistoryRepository: ProjectHistoryRepository
    private lateinit var androidTtsEngine: AndroidTtsEngine
    private lateinit var synthesizer: ResilientSynthesizer
    private lateinit var notificationManager: NotificationManager

    private var activeJob: Job? = null
    private var timerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var lastNotifiedCompleted: Int = -1
    private var lastNotifiedTotal: Int = -1
    private var lastNotifiedStage: JobStage? = null

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannels()

        jobRepository = JobRepository(applicationContext)
        val db = StudioDatabase.getInstance(applicationContext)
        projectHistoryRepository = ProjectHistoryRepository(
            dao = db.projectHistoryDao(),
            folderDao = db.folderDao(),
            jobsRootDir = jobRepository.jobsRootDir
        )
        androidTtsEngine = AndroidTtsEngine(applicationContext)
        synthesizer = ResilientSynthesizer(applicationContext, jobRepository.jobsRootDir, androidTtsEngine)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_SYNTHESIS -> {
                cancelActiveSynthesis()
                return START_NOT_STICKY
            }

            ACTION_START_SYNTHESIS, null -> {
                val jobId = intent?.getStringExtra(EXTRA_JOB_ID)
                val request = jobId?.let { SynthesisCoordinator.consumeRequest(it) }
                if (request == null) {
                    if (activeJob?.isActive != true) {
                        stopSelfResult(startId)
                    }
                    return START_NOT_STICKY
                }
                startForegroundSynthesis(request)
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundSynthesis(request: SynthesisJobRequest) {
        activeJob?.cancel()
        timerJob?.cancel()
        lastNotifiedCompleted = -1
        lastNotifiedTotal = -1
        lastNotifiedStage = null

        SynthesisCoordinator.markStarting(request)

        val initialNotification = buildProgressNotification(
            completed = 0,
            total = 0,
            stage = JobStage.INITIALIZING
        )
        startForegroundCompat(initialNotification)

        acquireWakeLock()
        startElapsedTimer()

        activeJob = serviceScope.launch {
            var latestProgress = JobProgress(stage = JobStage.INITIALIZING)
            try {
                val result = if (request.isRetryMergeOnly) {
                    val preview = BilingualSegmenter.buildPreview(
                        rawText = request.rawText,
                        mode = request.mode,
                        pacing = request.pacing,
                        arVoice = request.arabicVoice,
                        enVoice = request.englishVoice
                    )
                    val merged = synthesizer.retryMergeOnly(
                        jobId = request.jobId,
                        segments = preview.segments,
                        bgmTrackPath = request.bgmTrackPath,
                        bgmVolumePercent = request.bgmVolumePercent,
                        autoSilenceRemoverEnabled = request.autoSilenceRemoverEnabled,
                        maxSilenceMs = request.maxSilenceMs,
                        customSfxPath = request.customSfxPath,
                        masteringEnabled = request.studioMasteringEnabled,
                        masteringLevel = request.masteringLevel
                    )
                    val completedProgress = JobProgress(
                        stage = JobStage.COMPLETED,
                        label = "Merged successfully",
                        completed = merged.totalChunks,
                        total = preview.segments.size,
                        percent = 100,
                        elapsedSeconds = merged.totalElapsedSeconds
                    )
                    latestProgress = completedProgress
                    SynthesisCoordinator.updateProgress(completedProgress)
                    merged
                } else {
                    synthesizer.runJob(
                        jobId = request.jobId,
                        rawText = request.rawText,
                        mode = request.mode,
                        pacing = request.pacing,
                        enginePreference = request.enginePreference,
                        arabicVoice = request.arabicVoice,
                        englishVoice = request.englishVoice,
                        ratePercent = request.ratePercent,
                        concurrency = request.concurrency,
                        maxRetries = request.maxRetries,
                        autoVoiceFallback = request.autoVoiceFallback,
                        isResume = request.isResume,
                        bgmTrackPath = request.bgmTrackPath,
                        bgmVolumePercent = request.bgmVolumePercent,
                        autoSilenceRemoverEnabled = request.autoSilenceRemoverEnabled,
                        maxSilenceMs = request.maxSilenceMs,
                        customSfxPath = request.customSfxPath,
                        masteringEnabled = request.studioMasteringEnabled,
                        masteringLevel = request.masteringLevel,
                        onProgress = { progress ->
                            latestProgress = progress
                            SynthesisCoordinator.updateProgress(progress)
                            maybeUpdateProgressNotification(progress)
                        }
                    )
                }

                val completedAt = System.currentTimeMillis()
                jobRepository.saveJobManifest(
                    SavedJobRecord(
                        jobId = request.jobId,
                        status = "completed",
                        createdAt = request.createdAt,
                        updatedAt = completedAt,
                        textPreview = request.rawText.trim().take(180),
                        fullText = request.rawText,
                        mode = request.mode,
                        pacing = request.pacing,
                        arabicVoice = request.arabicVoice,
                        englishVoice = request.englishVoice,
                        ratePercent = request.ratePercent,
                        completedChunks = latestProgress.completed,
                        skippedChunks = latestProgress.skipped,
                        totalChunks = latestProgress.total,
                        outputPath = result.outputPath,
                        dryOutputPath = result.dryOutputPath,
                        fileSizeBytes = result.fileSizeBytes,
                        durationSeconds = result.durationSeconds,
                        canResume = false,
                        canRetryMerge = false,
                        engineUsed = result.engineUsed,
                        hasBackgroundMusicMix = result.hasBackgroundMusicMix
                    )
                )

                jobRepository.saveJobSubtitles(request.jobId, result.subtitleCues)
                val generatedSrt = SubtitleGenerator.toSrtContent(result.subtitleCues).takeIf { it.isNotBlank() }

                projectHistoryRepository.autoSaveCompletedProject(
                    id = request.jobId,
                    fullText = request.rawText,
                    createdAt = completedAt,
                    tempAudioPath = result.outputPath,
                    mode = request.mode,
                    pacing = request.pacing,
                    arabicVoice = request.arabicVoice,
                    englishVoice = request.englishVoice,
                    ratePercent = request.ratePercent,
                    durationSeconds = result.durationSeconds,
                    fileSizeBytes = result.fileSizeBytes,
                    engineUsed = result.engineUsed,
                    srtContent = generatedSrt
                )

                val statusMsg = if (request.isExportRegeneration) {
                    "تمت إعادة التوليد بنجاح (${result.durationSeconds}s)"
                } else {
                    "Audio ready via ${result.engineUsed} (${result.totalChunks} segments, ${result.durationSeconds}s)"
                }
                SynthesisCoordinator.markCompleted(
                    result = result,
                    isExportRegeneration = request.isExportRegeneration,
                    statusMsg = statusMsg,
                    exportTarget = request.exportTarget
                )

                stopForegroundAndRelease()
                postCompletionNotification(
                    totalChunks = result.totalChunks,
                    durationSeconds = result.durationSeconds
                )
            } catch (_: CancellationException) {
                if (!request.isExportRegeneration && !request.isRetryMergeOnly) {
                    jobRepository.saveJobManifest(
                        SavedJobRecord(
                            jobId = request.jobId,
                            status = "cancelled",
                            createdAt = request.createdAt,
                            updatedAt = System.currentTimeMillis(),
                            textPreview = request.rawText.trim().take(180),
                            fullText = request.rawText,
                            mode = request.mode,
                            pacing = request.pacing,
                            arabicVoice = request.arabicVoice,
                            englishVoice = request.englishVoice,
                            ratePercent = request.ratePercent,
                            completedChunks = latestProgress.completed,
                            skippedChunks = latestProgress.skipped,
                            totalChunks = latestProgress.total,
                            outputPath = null,
                            fileSizeBytes = 0L,
                            durationSeconds = 0.0,
                            canResume = latestProgress.completed > 0,
                            canRetryMerge = false,
                            errorMessage = "Cancelled by user"
                        )
                    )
                }
                SynthesisCoordinator.markCancelled(
                    completedChunks = latestProgress.completed,
                    isExportRegeneration = request.isExportRegeneration
                )
                stopForegroundAndRelease()
            } catch (e: Exception) {
                val canResume = latestProgress.completed > 0 && !request.isExportRegeneration
                val canRetryMerge = latestProgress.canRetryMerge
                if (!request.isExportRegeneration && !request.isRetryMergeOnly) {
                    jobRepository.saveJobManifest(
                        SavedJobRecord(
                            jobId = request.jobId,
                            status = "failed",
                            createdAt = request.createdAt,
                            updatedAt = System.currentTimeMillis(),
                            textPreview = request.rawText.trim().take(180),
                            fullText = request.rawText,
                            mode = request.mode,
                            pacing = request.pacing,
                            arabicVoice = request.arabicVoice,
                            englishVoice = request.englishVoice,
                            ratePercent = request.ratePercent,
                            completedChunks = latestProgress.completed,
                            skippedChunks = latestProgress.skipped,
                            totalChunks = latestProgress.total,
                            outputPath = null,
                            fileSizeBytes = 0L,
                            durationSeconds = 0.0,
                            canResume = canResume,
                            canRetryMerge = canRetryMerge,
                            errorMessage = e.message
                        )
                    )
                }
                SynthesisCoordinator.markFailed(
                    errorMsg = e.message ?: "Synthesis failed",
                    canResume = canResume,
                    canRetryMerge = canRetryMerge
                )
                stopForegroundAndRelease()
            } finally {
                stopElapsedTimer()
                releaseWakeLock()
                stopSelf()
            }
        }
    }

    private fun cancelActiveSynthesis() {
        val job = activeJob
        if (job != null && job.isActive) {
            job.cancel()
        } else {
            stopForegroundAndRelease()
            releaseWakeLock()
            stopSelf()
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun stopForegroundAndRelease() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        notificationManager.cancel(NOTIFICATION_ID_PROGRESS)
    }

    private fun maybeUpdateProgressNotification(progress: JobProgress) {
        val total = progress.total
        val current = progress.completed.coerceIn(0, total.coerceAtLeast(0))
        if (current == lastNotifiedCompleted &&
            total == lastNotifiedTotal &&
            progress.stage == lastNotifiedStage
        ) {
            return
        }
        lastNotifiedCompleted = current
        lastNotifiedTotal = total
        lastNotifiedStage = progress.stage

        if (canPostNotifications()) {
            notificationManager.notify(
                NOTIFICATION_ID_PROGRESS,
                buildProgressNotification(current, total, progress.stage)
            )
        }
    }

    private fun buildProgressNotification(
        completed: Int,
        total: Int,
        stage: JobStage
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            101,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelPendingIntent = PendingIntent.getService(
            this,
            102,
            createCancelIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = when {
            stage == JobStage.MERGING -> "جاري دمج المقاطع الصوتية ($completed من $total)..."
            total > 0 -> "تم إنجاز مقطع $completed من $total"
            else -> "جاري تحضير المقاطع الصوتية..."
        }

        return NotificationCompat.Builder(this, CHANNEL_PROGRESS_ID)
            .setSmallIcon(R.drawable.ic_notification_tts)
            .setContentTitle("جاري توليد الملف الصوتي...")
            .setContentText(contentText)
            .setProgress(total.coerceAtLeast(0), completed.coerceAtLeast(0), total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "إلغاء",
                cancelPendingIntent
            )
            .build()
    }

    private fun postCompletionNotification(totalChunks: Int, durationSeconds: Double) {
        if (!canPostNotifications()) return
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            103,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.drawable.ic_notification_tts)
            .setContentTitle("اكتمل توليد الصوت بنجاح")
            .setContentText("تم تحويل $totalChunks مقطعاً صوتياً (${durationSeconds} ث) — اضغط للفتح")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openAppPendingIntent)
            .build()

        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID_COMPLETE, notification)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val progressChannel = NotificationChannel(
                CHANNEL_PROGRESS_ID,
                "تقدم توليد الصوت",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار مستمر يعرض تقدم تحويل النص إلى صوت في الخلفية"
                setShowBadge(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE_ID,
                "اكتمال توليد الصوت",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعار عند اكتمال توليد الملف الصوتي في الخلفية"
            }
            notificationManager.createNotificationChannel(progressChannel)
            notificationManager.createNotificationChannel(completeChannel)
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "EdgeTtsStudio::TtsSynthesisWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(60 * 60 * 1000L) // Safety ceiling; always released in finally/onDestroy
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { wl ->
            runCatching {
                if (wl.isHeld) {
                    wl.release()
                }
            }
        }
        wakeLock = null
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        val start = System.currentTimeMillis()
        timerJob = serviceScope.launch {
            while (isActive) {
                val elapsed = ((System.currentTimeMillis() - start) / 100.0).toInt() / 10.0
                SynthesisCoordinator.updateElapsed(elapsed)
                delay(200L)
            }
        }
    }

    private fun stopElapsedTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    override fun onDestroy() {
        activeJob?.cancel()
        stopElapsedTimer()
        releaseWakeLock()
        androidTtsEngine.shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }
}
