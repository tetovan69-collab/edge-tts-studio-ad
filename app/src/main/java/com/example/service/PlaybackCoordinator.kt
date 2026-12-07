package com.example.service

import android.content.Context
import androidx.core.content.ContextCompat
import com.example.audio.StudioAudioPlayer

object PlaybackCoordinator {
    val audioPlayer = StudioAudioPlayer()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var isListenerRegistered = false

    fun bindApplicationContext(context: Context) {
        val app = context.applicationContext
        appContext = app
        if (!isListenerRegistered) {
            isListenerRegistered = true
            audioPlayer.setBackgroundRequiredListener { shouldRunForeground ->
                val ctx = appContext ?: return@setBackgroundRequiredListener
                if (shouldRunForeground) {
                    runCatching {
                        ContextCompat.startForegroundService(
                            ctx,
                            AudioPlaybackService.createSyncIntent(ctx)
                        )
                    }
                }
            }
        }
    }
}
