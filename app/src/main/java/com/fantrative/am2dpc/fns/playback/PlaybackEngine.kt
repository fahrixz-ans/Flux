package com.fantrative.am2dpc.fns.playback

import android.content.Context
import com.fantrative.am2dpc.fns.audio.AudioTrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pure Kotlin deterministic playback clock math so unit tests can verify play/pause/seek/scrub/end-of-project
 * behavior without requiring hardware AudioTrack instances.
 */
object PlaybackClockMath {

    fun clampPosition(positionMs: Long, durationMs: Long): Long {
        val safeDuration = durationMs.coerceAtLeast(0L)
        return positionMs.coerceIn(0L, safeDuration)
    }

    fun stepDelta(currentMs: Long, deltaMs: Long, durationMs: Long): Pair<Long, Boolean> {
        val safeDuration = durationMs.coerceAtLeast(0L)
        if (safeDuration <= 0L) return 0L to true
        val next = (currentMs + deltaMs.coerceAtLeast(0L)).coerceAtMost(safeDuration)
        val reachedEnd = next >= safeDuration
        return next to reachedEnd
    }

    fun resolveSyncedPosition(
        visualClockMs: Long,
        audioClockMs: Long?,
        durationMs: Long,
        driftThresholdMs: Long = 45L
    ): Long {
        val clampedVisual = clampPosition(visualClockMs, durationMs)
        if (audioClockMs == null) return clampedVisual
        val clampedAudio = clampPosition(audioClockMs, durationMs)
        return if (kotlin.math.abs(clampedVisual - clampedAudio) > driftThresholdMs) {
            clampedAudio
        } else {
            clampedVisual
        }
    }
}

data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val fps: Int = 30
) {
    val progressFraction: Float
        get() = if (durationMs <= 0L) 0f else (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * Master timeline playback controller synchronizing keyframe evaluation, video frames,
 * and multi-track audio playback against a single monotonic clock.
 */
class PlaybackEngine(
    context: Context,
    private val scope: CoroutineScope
) {
    private val audioMixer = AudioPlaybackMixer(context)

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var clockJob: Job? = null
    private var latestAudioTracks: List<AudioTrackItem> = emptyList()

    fun configureProject(durationMs: Long, fps: Int, audioTracks: List<AudioTrackItem>) {
        val wasPlaying = _state.value.isPlaying
        if (wasPlaying) {
            pause()
        }
        latestAudioTracks = audioTracks
        val safeDur = durationMs.coerceAtLeast(0L)
        val safeFps = fps.coerceIn(15, 60)
        _state.value = PlaybackState(
            isPlaying = false,
            currentPositionMs = PlaybackClockMath.clampPosition(_state.value.currentPositionMs, safeDur),
            durationMs = safeDur,
            fps = safeFps
        )
    }

    fun updateAudioTracks(audioTracks: List<AudioTrackItem>) {
        latestAudioTracks = audioTracks
        audioMixer.updateTracks(audioTracks)
    }

    fun play() {
        val current = _state.value
        if (current.durationMs <= 0L || current.isPlaying) return

        val startPos = if (current.currentPositionMs >= current.durationMs) 0L else current.currentPositionMs
        _state.value = current.copy(isPlaying = true, currentPositionMs = startPos)

        audioMixer.start(
            scope = scope,
            startProjectMs = startPos,
            projectDurationMs = current.durationMs,
            tracks = latestAudioTracks
        )

        clockJob?.cancel()
        clockJob = scope.launch(Dispatchers.Default) {
            val frameStepMs = (1000L / current.fps.coerceIn(15, 60)).coerceAtLeast(16L)
            var lastTickNs = System.nanoTime()

            while (isActive) {
                delay(frameStepMs)
                val nowNs = System.nanoTime()
                val elapsedMs = ((nowNs - lastTickNs) / 1_000_000L).coerceAtLeast(0L)
                lastTickNs = nowNs

                val snapshot = _state.value
                if (!snapshot.isPlaying) break

                val (steppedMs, reachedEnd) = PlaybackClockMath.stepDelta(
                    currentMs = snapshot.currentPositionMs,
                    deltaMs = elapsedMs,
                    durationMs = snapshot.durationMs
                )
                val syncedMs = PlaybackClockMath.resolveSyncedPosition(
                    visualClockMs = steppedMs,
                    audioClockMs = audioMixer.currentAudioClockMs(),
                    durationMs = snapshot.durationMs
                )

                if (reachedEnd || syncedMs >= snapshot.durationMs) {
                    _state.value = snapshot.copy(
                        isPlaying = false,
                        currentPositionMs = snapshot.durationMs
                    )
                    audioMixer.stop()
                    break
                } else {
                    _state.value = snapshot.copy(currentPositionMs = syncedMs)
                }
            }
        }
    }

    fun pause() {
        clockJob?.cancel()
        clockJob = null
        audioMixer.stop()
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val current = _state.value
        val clamped = PlaybackClockMath.clampPosition(positionMs, current.durationMs)
        val wasPlaying = current.isPlaying
        if (wasPlaying) {
            pause()
        }
        _state.value = _state.value.copy(currentPositionMs = clamped)
        if (wasPlaying && clamped < current.durationMs) {
            play()
        }
    }

    fun scrubTo(positionMs: Long) {
        val current = _state.value
        if (current.isPlaying) {
            pause()
        }
        val clamped = PlaybackClockMath.clampPosition(positionMs, current.durationMs)
        _state.value = _state.value.copy(currentPositionMs = clamped, isPlaying = false)
    }

    fun stepByFrames(deltaFrames: Int) {
        val current = _state.value
        val stepMs = (1000L / current.fps.coerceIn(15, 60)).coerceAtLeast(16L) * deltaFrames
        scrubTo(current.currentPositionMs + stepMs)
    }

    fun onAppBackgrounded() {
        if (_state.value.isPlaying) {
            pause()
        }
    }

    fun release() {
        clockJob?.cancel()
        clockJob = null
        audioMixer.stop()
    }
}
