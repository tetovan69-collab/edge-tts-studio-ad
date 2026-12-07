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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.PlayerUiState
import com.example.audio.StudioAudioPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AudioPlaybackService : Service() {

    companion object {
        const val CHANNEL_PLAYBACK_ID = "tts_audio_playback"
        const val NOTIFICATION_ID_PLAYBACK = 2001

        const val ACTION_SYNC_PLAYBACK = "com.example.action.SYNC_PLAYBACK"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.action.PLAYBACK_TOGGLE"
        const val ACTION_CANCEL_SLEEP_TIMER = "com.example.action.CANCEL_SLEEP_TIMER"
        const val ACTION_STOP_PLAYBACK_SERVICE = "com.example.action.STOP_PLAYBACK_SERVICE"

        fun createSyncIntent(context: Context): Intent =
            Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_SYNC_PLAYBACK
            }

        fun createToggleIntent(context: Context): Intent =
            Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_TOGGLE_PLAY_PAUSE
            }

        fun createCancelSleepTimerIntent(context: Context): Intent =
            Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_CANCEL_SLEEP_TIMER
            }

        fun createStopIntent(context: Context): Intent =
            Intent(context, AudioPlaybackService::class.java).apply {
                action = ACTION_STOP_PLAYBACK_SERVICE
            }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationManager: NotificationManager
    private var observerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var isInForeground = false
    private var lastNotificationSignature: String = ""

    override fun onCreate() {
        super.onCreate()
        PlaybackCoordinator.bindApplicationContext(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> {
                PlaybackCoordinator.audioPlayer.togglePlayPause()
            }

            ACTION_CANCEL_SLEEP_TIMER -> {
                PlaybackCoordinator.audioPlayer.cancelSleepTimer()
            }

            ACTION_STOP_PLAYBACK_SERVICE -> {
                PlaybackCoordinator.audioPlayer.cancelSleepTimer()
                if (PlaybackCoordinator.audioPlayer.state.value.isPlaying) {
                    PlaybackCoordinator.audioPlayer.pause()
                }
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
        }

        val currentState = PlaybackCoordinator.audioPlayer.state.value
        if (currentState.isPlaying || currentState.isSleepTimerActive) {
            ensureForegroundStarted(currentState)
            acquireWakeLock()
            startObservingPlayerState()
        } else {
            stopForegroundAndSelf()
        }
        return START_NOT_STICKY
    }

    private fun startObservingPlayerState() {
        if (observerJob?.isActive == true) return
        observerJob = serviceScope.launch {
            PlaybackCoordinator.audioPlayer.state.collect { state ->
                if (state.isPlaying || state.isSleepTimerActive) {
                    ensureForegroundStarted(state)
                    acquireWakeLock()
                    updateNotificationIfNeeded(state)
                } else {
                    stopForegroundAndSelf()
                }
            }
        }
    }

    private fun ensureForegroundStarted(state: PlayerUiState) {
        if (!isInForeground) {
            val notification = buildPlaybackNotification(state)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID_PLAYBACK,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID_PLAYBACK, notification)
            }
            isInForeground = true
            lastNotificationSignature = notificationSignature(state)
        }
    }

    private fun updateNotificationIfNeeded(state: PlayerUiState) {
        val signature = notificationSignature(state)
        if (signature == lastNotificationSignature) return
        lastNotificationSignature = signature
        if (canPostNotifications()) {
            notificationManager.notify(NOTIFICATION_ID_PLAYBACK, buildPlaybackNotification(state))
        }
    }

    private fun notificationSignature(state: PlayerUiState): String {
        val countdown = if (state.isSleepTimerActive) {
            StudioAudioPlayer.formatSleepCountdown(state.sleepTimerRemainingMs)
        } else {
            ""
        }
        return "${state.isPlaying}|${state.sleepTimerMode}|$countdown|${state.isSleepTimerFadingOut}"
    }

    private fun buildPlaybackNotification(state: PlayerUiState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            201,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val togglePendingIntent = PendingIntent.getService(
            this,
            202,
            createToggleIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelTimerPendingIntent = PendingIntent.getService(
            this,
            203,
            createCancelSleepTimerIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (state.isSleepTimerActive) {
            "Edge TTS Studio · مؤقت النوم"
        } else {
            "Edge TTS Studio · مشغل الصوت"
        }

        val contentText = buildString {
            append(if (state.isPlaying) "جاري التشغيل" else "متوقف مؤقتاً")
            if (state.isSleepTimerActive) {
                val formatted = StudioAudioPlayer.formatSleepCountdown(state.sleepTimerRemainingMs)
                append(" · متبقي $formatted")
                if (state.isSleepTimerFadingOut) {
                    append(" (خفض تدريجي)")
                }
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_PLAYBACK_ID)
            .setSmallIcon(R.drawable.ic_notification_tts)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(state.isPlaying || state.isSleepTimerActive)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppPendingIntent)
            .addAction(
                if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (state.isPlaying) "إيقاف مؤقت" else "تشغيل",
                togglePendingIntent
            )

        if (state.isSleepTimerActive) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "إلغاء المؤقت",
                cancelTimerPendingIntent
            )
        }

        return builder.build()
    }

    private fun stopForegroundAndSelf() {
        observerJob?.cancel()
        observerJob = null
        releaseWakeLock()
        if (isInForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isInForeground = false
        }
        notificationManager.cancel(NOTIFICATION_ID_PLAYBACK)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "EdgeTtsStudio::PlaybackWakeLock"
        ).apply {
            setReferenceCounted(false)
            acquire(2 * 60 * 60 * 1000L) // Safety ceiling; released immediately on pause/stop/destroy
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

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_PLAYBACK_ID,
                "تشغيل الصوت ومؤقت النوم",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "إشعار مستمر لتشغيل الصوت والعد التنازلي لمؤقت النوم في الخلفية"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        observerJob?.cancel()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }
}
