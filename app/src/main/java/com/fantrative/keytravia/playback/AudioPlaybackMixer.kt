package com.fantrative.keytravia.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.fantrative.keytravia.audio.AudioTrackItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Real-time synchronized multi-track audio playback mixer backed by Android [AudioTrack]
 * and [PcmTrackReader]. Synchronizes AudioTrack lifecycle safely across threads so pause,
 * seek, and screen disposal never trigger IllegalStateException.
 */
class AudioPlaybackMixer(
    context: Context
) {
    private val appContext = context.applicationContext
    private val tracksSnapshot = AtomicReference<List<AudioTrackItem>>(emptyList())
    private val trackLock = Any()

    private var mixerJob: Job? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    @Volatile
    private var audioAnchorProjectMs: Long = 0L

    fun updateTracks(tracks: List<AudioTrackItem>) {
        tracksSnapshot.set(tracks)
    }

    fun start(
        scope: CoroutineScope,
        startProjectMs: Long,
        projectDurationMs: Long,
        tracks: List<AudioTrackItem>
    ) {
        stop()
        tracksSnapshot.set(tracks)
        val playableTracks = tracks.filter { it.isAccessible && !it.sourceUri.isNullOrBlank() }
        if (playableTracks.isEmpty() || projectDurationMs <= 0L) {
            return
        }

        audioAnchorProjectMs = startProjectMs
        mixerJob = scope.launch(Dispatchers.IO) {
            val minBuffer = AudioTrack.getMinBufferSize(
                PcmTrackReader.TARGET_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_STEREO_SHORTS * 2 * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(PcmTrackReader.TARGET_SAMPLE_RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuffer)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            synchronized(trackLock) {
                activeAudioTrack = track
            }
            val readers = HashMap<String, PcmTrackReader>()
            val readerStartedAtPos = HashSet<String>()

            try {
                track.play()
                val mixBuffer = ShortArray(CHUNK_STEREO_SHORTS)
                val scratchAccum = IntArray(CHUNK_STEREO_SHORTS)
                val trackReadBuf = ShortArray(CHUNK_STEREO_SHORTS)

                var cursorFrame = 0L
                val chunkFrames = CHUNK_STEREO_SHORTS / 2
                val chunkMs = (chunkFrames * 1000L) / PcmTrackReader.TARGET_SAMPLE_RATE

                while (isActive) {
                    val currentPosMs = startProjectMs + ((cursorFrame * 1000L) / PcmTrackReader.TARGET_SAMPLE_RATE)
                    if (currentPosMs >= projectDurationMs) break

                    java.util.Arrays.fill(scratchAccum, 0)
                    val currentTracks = tracksSnapshot.get()
                    val activeIds = currentTracks.map { it.id }.toSet()

                    val iter = readers.entries.iterator()
                    while (iter.hasNext()) {
                        val entry = iter.next()
                        if (entry.key !in activeIds) {
                            entry.value.release()
                            readerStartedAtPos.remove(entry.key)
                            iter.remove()
                        }
                    }

                    currentTracks.forEach { item ->
                        if (!item.isAccessible || item.sourceUri.isNullOrBlank()) return@forEach
                        val gain = item.effectiveGain()
                        val endMs = item.effectiveEndMs(projectDurationMs)
                        val isWithinChunk = currentPosMs + chunkMs > item.startTimeMs && currentPosMs < endMs

                        if (!isWithinChunk) {
                            readerStartedAtPos.remove(item.id)
                            return@forEach
                        }

                        val reader = readers.getOrPut(item.id) {
                            PcmTrackReader.open(appContext, item.sourceUri) ?: return@forEach
                        }
                        if (item.id !in readerStartedAtPos) {
                            val srcPos = (currentPosMs - item.startTimeMs).coerceAtLeast(0L) + item.trimOffsetMs
                            reader.seekToSourceMs(srcPos)
                            readerStartedAtPos.add(item.id)
                        }

                        val read = reader.readStereoShorts(trackReadBuf)
                        if (gain > 0f && read > 0) {
                            for (i in 0 until read) {
                                scratchAccum[i] += (trackReadBuf[i] * gain).toInt()
                            }
                        }
                    }

                    for (i in mixBuffer.indices) {
                        mixBuffer[i] = scratchAccum[i]
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    }

                    val currentTrack = synchronized(trackLock) { activeAudioTrack }
                    if (currentTrack !== track) break
                    val written = track.write(mixBuffer, 0, mixBuffer.size, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) break
                    cursorFrame += chunkFrames
                }
            } catch (_: Throwable) {
                // Handled gracefully; video clock continues independently
            } finally {
                readers.values.forEach { it.release() }
                readers.clear()
                val shouldReleaseHere = synchronized(trackLock) {
                    if (activeAudioTrack === track) {
                        activeAudioTrack = null
                        true
                    } else {
                        false
                    }
                }
                if (shouldReleaseHere) {
                    runCatching { track.pause() }
                    runCatching { track.flush() }
                    runCatching { track.stop() }
                    runCatching { track.release() }
                }
            }
        }
    }

    /**
     * Returns actual hardware-played project position in ms if AudioTrack is actively advancing,
     * or null when no audio track is running or still warming up initial buffer.
     */
    fun currentAudioClockMs(): Long? {
        return synchronized(trackLock) {
            val track = activeAudioTrack ?: return null
            runCatching {
                if (track.state != AudioTrack.STATE_INITIALIZED) return null
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) return null
                val headFrames = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                val playedMs = (headFrames * 1000L) / PcmTrackReader.TARGET_SAMPLE_RATE
                if (playedMs < STARTUP_AUDIO_CLOCK_GRACE_MS) null else audioAnchorProjectMs + playedMs
            }.getOrNull()
        }
    }

    fun stop() {
        mixerJob?.cancel()
        mixerJob = null
        val trackToRelease = synchronized(trackLock) {
            val t = activeAudioTrack
            activeAudioTrack = null
            t
        }
        if (trackToRelease != null) {
            runCatching { trackToRelease.pause() }
            runCatching { trackToRelease.flush() }
            runCatching { trackToRelease.stop() }
            runCatching { trackToRelease.release() }
        }
    }

    companion object {
        // ~20 ms stereo chunk at 44100 Hz = 882 frames * 2 channels = 1764 shorts
        private const val CHUNK_STEREO_SHORTS = 1764
        private const val STARTUP_AUDIO_CLOCK_GRACE_MS = 30L
    }
}
