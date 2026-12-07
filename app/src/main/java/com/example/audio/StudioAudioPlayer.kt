package com.example.audio

import android.media.MediaPlayer
import android.media.PlaybackParams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

enum class SleepTimerMode {
    OFF,
    FIXED_DURATION,
    END_OF_TRACK
}

data class PlayerUiState(
    val loadedFilePath: String? = null,
    val isPlaying: Boolean = false,
    val currentPositionMs: Int = 0,
    val durationMs: Int = 0,
    val playbackSpeed: Float = 1.0f,
    val volume: Float = 1.0f,
    val isMuted: Boolean = false,
    val error: String? = null,
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerMinutes: Int? = null,
    val sleepTimerRemainingMs: Long = 0L,
    val isSleepTimerFadingOut: Boolean = false
) {
    val isSleepTimerActive: Boolean
        get() = sleepTimerMode != SleepTimerMode.OFF
}

class StudioAudioPlayer(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L }
) {

    companion object {
        const val FADE_OUT_WINDOW_MS = 10_000L

        fun computeFadeMultiplier(
            remainingMs: Long,
            fadeWindowMs: Long = FADE_OUT_WINDOW_MS
        ): Float {
            if (fadeWindowMs <= 0L) return 1.0f
            if (remainingMs <= 0L) return 0.0f
            if (remainingMs >= fadeWindowMs) return 1.0f
            return (remainingMs.toFloat() / fadeWindowMs.toFloat()).coerceIn(0.0f, 1.0f)
        }

        fun formatSleepCountdown(remainingMs: Long): String {
            if (remainingMs <= 0L) return "00:00"
            val totalSeconds = (remainingMs + 999L) / 1000L
            val mins = totalSeconds / 60L
            val secs = totalSeconds % 60L
            return String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    private var onBackgroundRequiredChanged: ((Boolean) -> Unit)? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    fun setBackgroundRequiredListener(listener: ((Boolean) -> Unit)?) {
        onBackgroundRequiredChanged = listener
    }

    private fun notifyBackgroundState() {
        val s = _state.value
        onBackgroundRequiredChanged?.invoke(s.isPlaying || s.isSleepTimerActive)
    }

    fun loadFile(filePath: String, autoPlay: Boolean = false) {
        val file = File(filePath)
        if (!file.exists()) {
            _state.update { it.copy(error = "Audio file not found") }
            return
        }

        stopTicker()
        releasePlayerOnly()

        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                val vol = if (_state.value.isMuted) 0f else _state.value.volume
                setVolume(vol, vol)
                setOnCompletionListener {
                    stopTicker()
                    val wasEndOfTrackTimer = _state.value.sleepTimerMode == SleepTimerMode.END_OF_TRACK
                    if (wasEndOfTrackTimer) {
                        finishSleepTimerAndResetVolume(alreadyStoppedOrCompleted = true)
                    } else {
                        _state.update {
                            it.copy(
                                isPlaying = false,
                                currentPositionMs = it.durationMs
                            )
                        }
                        notifyBackgroundState()
                    }
                }
            }
            mediaPlayer = mp
            _state.update {
                it.copy(
                    loadedFilePath = filePath,
                    isPlaying = false,
                    currentPositionMs = 0,
                    durationMs = mp.duration.coerceAtLeast(0),
                    error = null
                )
            }
            if (autoPlay) {
                play()
            } else {
                notifyBackgroundState()
            }
        } catch (e: Exception) {
            _state.update { it.copy(error = "Unable to load MP3: ${e.message}") }
        }
    }

    fun togglePlayPause() {
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            pause()
        } else {
            play()
        }
    }

    fun play() {
        val mp = mediaPlayer ?: return
        try {
            if (_state.value.currentPositionMs >= _state.value.durationMs && _state.value.durationMs > 0) {
                mp.seekTo(0)
            }
            val effectiveVol = currentEffectiveVolume()
            mp.setVolume(effectiveVol, effectiveVol)
            applySpeedToPlayer(mp, _state.value.playbackSpeed)
            mp.start()
            _state.update { it.copy(isPlaying = true, error = null) }
            startTicker()
            notifyBackgroundState()
        } catch (e: Exception) {
            _state.update { it.copy(error = "Playback failed: ${e.message}") }
        }
    }

    fun pause() {
        val mp = mediaPlayer ?: return
        try {
            if (mp.isPlaying) mp.pause()
            stopTicker()
            _state.update { it.copy(isPlaying = false, currentPositionMs = mp.currentPosition) }
            notifyBackgroundState()
        } catch (_: Exception) {
        }
    }

    fun seekTo(positionMs: Int) {
        val mp = mediaPlayer ?: return
        val clamped = positionMs.coerceIn(0, _state.value.durationMs.coerceAtLeast(0))
        try {
            mp.seekTo(clamped)
            _state.update { it.copy(currentPositionMs = clamped) }
        } catch (_: Exception) {
        }
    }

    fun skipBy(deltaMs: Int) {
        val current = mediaPlayer?.currentPosition ?: _state.value.currentPositionMs
        seekTo(current + deltaMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        _state.update { it.copy(playbackSpeed = speed) }
        val mp = mediaPlayer ?: return
        if (mp.isPlaying) {
            applySpeedToPlayer(mp, speed)
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(volume = clamped, isMuted = clamped == 0f) }
        if (!_state.value.isSleepTimerFadingOut) {
            mediaPlayer?.setVolume(clamped, clamped)
        }
    }

    fun toggleMute() {
        val currentlyMuted = _state.value.isMuted
        val newMuted = !currentlyMuted
        val targetVol = if (newMuted) 0f else _state.value.volume.takeIf { it > 0f } ?: 1.0f
        _state.update {
            it.copy(
                isMuted = newMuted,
                volume = if (!newMuted && it.volume == 0f) 1.0f else it.volume
            )
        }
        if (!_state.value.isSleepTimerFadingOut) {
            mediaPlayer?.setVolume(targetVol, targetVol)
        }
    }

    fun startSleepTimerMinutes(minutes: Int) {
        val safeMinutes = minutes.coerceAtLeast(1)
        val totalDurationMs = safeMinutes * 60_000L
        startSleepTimerDurationMs(totalDurationMs, displayMinutes = safeMinutes)
    }

    internal fun startSleepTimerDurationMs(durationMs: Long, displayMinutes: Int? = null) {
        sleepTimerJob?.cancel()
        val endMs = nowMs() + durationMs
        val fadeWindow = minOf(FADE_OUT_WINDOW_MS, durationMs)

        _state.update {
            it.copy(
                sleepTimerMode = SleepTimerMode.FIXED_DURATION,
                sleepTimerMinutes = displayMinutes,
                sleepTimerRemainingMs = durationMs,
                isSleepTimerFadingOut = false
            )
        }
        notifyBackgroundState()

        sleepTimerJob = scope.launch {
            while (isActive) {
                val remainingMs = (endMs - nowMs()).coerceAtLeast(0L)
                if (remainingMs <= 0L) {
                    finishSleepTimerAndResetVolume(alreadyStoppedOrCompleted = false)
                    break
                }

                val isFading = remainingMs <= fadeWindow
                if (isFading) {
                    val baseVol = if (_state.value.isMuted) 0f else _state.value.volume
                    val multiplier = computeFadeMultiplier(remainingMs, fadeWindow)
                    val fadedVol = (baseVol * multiplier).coerceIn(0.0f, 1.0f)
                    runCatching { mediaPlayer?.setVolume(fadedVol, fadedVol) }
                }

                _state.update {
                    it.copy(
                        sleepTimerRemainingMs = remainingMs,
                        isSleepTimerFadingOut = isFading
                    )
                }
                delay(100L)
            }
        }
    }

    fun startSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        val initialRemainingMs = computeEndOfTrackRemainingMs()
        _state.update {
            it.copy(
                sleepTimerMode = SleepTimerMode.END_OF_TRACK,
                sleepTimerMinutes = null,
                sleepTimerRemainingMs = initialRemainingMs,
                isSleepTimerFadingOut = false
            )
        }
        notifyBackgroundState()

        sleepTimerJob = scope.launch {
            while (isActive) {
                val stateSnapshot = _state.value
                if (stateSnapshot.sleepTimerMode != SleepTimerMode.END_OF_TRACK) break

                val remainingMs = computeEndOfTrackRemainingMs()
                val totalWallMs = if (stateSnapshot.durationMs > 0) {
                    (stateSnapshot.durationMs / stateSnapshot.playbackSpeed.coerceAtLeast(0.25f)).toLong()
                } else {
                    0L
                }
                val fadeWindow = if (totalWallMs in 1L until (FADE_OUT_WINDOW_MS * 2L)) {
                    (totalWallMs / 2L).coerceAtLeast(1_000L)
                } else {
                    FADE_OUT_WINDOW_MS
                }

                if (stateSnapshot.isPlaying && stateSnapshot.durationMs > 0 && remainingMs <= 120L) {
                    finishSleepTimerAndResetVolume(alreadyStoppedOrCompleted = false)
                    break
                }

                val isFading = stateSnapshot.isPlaying && stateSnapshot.durationMs > 0 && remainingMs in 1L..fadeWindow
                if (isFading) {
                    val baseVol = if (stateSnapshot.isMuted) 0f else stateSnapshot.volume
                    val multiplier = computeFadeMultiplier(remainingMs, fadeWindow)
                    val fadedVol = (baseVol * multiplier).coerceIn(0.0f, 1.0f)
                    runCatching { mediaPlayer?.setVolume(fadedVol, fadedVol) }
                } else if (stateSnapshot.isSleepTimerFadingOut) {
                    val target = currentEffectiveVolume()
                    runCatching { mediaPlayer?.setVolume(target, target) }
                }

                _state.update {
                    it.copy(
                        sleepTimerRemainingMs = remainingMs,
                        isSleepTimerFadingOut = isFading
                    )
                }
                delay(100L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val restoreVol = if (_state.value.isMuted) 0f else _state.value.volume
        runCatching { mediaPlayer?.setVolume(restoreVol, restoreVol) }
        _state.update {
            it.copy(
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerMinutes = null,
                sleepTimerRemainingMs = 0L,
                isSleepTimerFadingOut = false
            )
        }
        notifyBackgroundState()
    }

    private fun finishSleepTimerAndResetVolume(alreadyStoppedOrCompleted: Boolean) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val mp = mediaPlayer
        if (mp != null) {
            runCatching {
                if (!alreadyStoppedOrCompleted && mp.isPlaying) {
                    mp.pause()
                }
            }
            // Restore internal MediaPlayer volume to 1.0f so it is ready at normal volume next time
            runCatching { mp.setVolume(1.0f, 1.0f) }
        }
        stopTicker()
        _state.update {
            val pos = if (alreadyStoppedOrCompleted) it.durationMs else (runCatching { mp?.currentPosition }.getOrNull() ?: it.currentPositionMs)
            it.copy(
                isPlaying = false,
                currentPositionMs = pos,
                volume = 1.0f,
                isMuted = false,
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerMinutes = null,
                sleepTimerRemainingMs = 0L,
                isSleepTimerFadingOut = false
            )
        }
        notifyBackgroundState()
    }

    private fun computeEndOfTrackRemainingMs(): Long {
        val mp = mediaPlayer
        val pos = runCatching { mp?.currentPosition }.getOrNull() ?: _state.value.currentPositionMs
        val dur = runCatching { mp?.duration }.getOrNull() ?: _state.value.durationMs
        val speed = _state.value.playbackSpeed.coerceAtLeast(0.25f)
        val rawRemaining = (dur - pos).coerceAtLeast(0)
        return (rawRemaining / speed).toLong()
    }

    private fun currentEffectiveVolume(): Float {
        val s = _state.value
        return if (s.isMuted) 0f else s.volume
    }

    private fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        try {
            mp.playbackParams = PlaybackParams().setSpeed(speed)
        } catch (_: Exception) {
        }
    }

    private fun startTicker() {
        stopTicker()
        tickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer
                if (mp != null && mp.isPlaying) {
                    _state.update { it.copy(currentPositionMs = mp.currentPosition) }
                }
                delay(120L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun releasePlayerOnly() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
    }

    fun stopAndUnload() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        stopTicker()
        releasePlayerOnly()
        _state.update {
            it.copy(
                loadedFilePath = null,
                isPlaying = false,
                currentPositionMs = 0,
                durationMs = 0,
                error = null,
                sleepTimerMode = SleepTimerMode.OFF,
                sleepTimerMinutes = null,
                sleepTimerRemainingMs = 0L,
                isSleepTimerFadingOut = false
            )
        }
        notifyBackgroundState()
    }

    fun release() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        stopTicker()
        releasePlayerOnly()
        notifyBackgroundState()
    }
}
