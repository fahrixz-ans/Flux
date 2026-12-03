package com.fantrative.am2dpc.fns.audio

import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.model.ProjectTimeline

/**
 * Pure Kotlin state manager for Audio Timeline operations.
 * Guarantees audio bounds respect [projectDurationMs] and keeps preview & export synchronized.
 */
object AudioTimelineController {

    private const val MIN_AUDIO_DURATION_MS = 100L

    fun buildInitialTracks(
        timeline: ProjectTimeline?,
        mediaItems: List<MediaItemState>
    ): List<AudioTrackItem> {
        if (timeline == null) return emptyList()
        val projectDurationMs = (timeline.durationMs ?: 0L).coerceAtLeast(0L)
        val mediaByLayerKey = buildMap<String, MediaItemState> {
            mediaItems.forEach { item ->
                item.layerKeys.forEach { key -> put(key, item) }
            }
        }
        val mediaByRef = mediaItems.associateBy { it.originalRef?.trim()?.lowercase() }

        val tracks = mutableListOf<AudioTrackItem>()
        timeline.layers
            .filter { it.type == LayerType.AUDIO }
            .forEachIndexed { index, layer ->
                val ref = layer.mediaReference
                val mediaItem = mediaByLayerKey[layer.internalKey]
                    ?: ref?.sourceUriOrPath?.trim()?.lowercase()?.let { mediaByRef[it] }

                val resolvedUri = mediaItem?.activeUri ?: ref?.sourceUriOrPath
                val isAccessible = mediaItem?.status?.isResolved
                    ?: (!resolvedUri.isNullOrBlank() &&
                        (resolvedUri.startsWith("content://") ||
                            resolvedUri.startsWith("file://") ||
                            resolvedUri.startsWith("/")))

                val rawStart = (layer.startTimeMs ?: 0L).coerceAtLeast(0L)
                val clampedStart = clampStartTime(rawStart, projectDurationMs)
                val sourceDuration = mediaItem?.durationMs
                val rawDur = layer.durationMs
                    ?: layer.endTimeMs?.let { (it - rawStart).coerceAtLeast(0L) }
                    ?: sourceDuration
                    ?: projectDurationMs
                val clampedDur = clampDuration(clampedStart, rawDur, projectDurationMs, sourceDuration)

                val note = when {
                    !isAccessible -> mediaItem?.statusDetail ?: ref?.statusDetail ?: "Audio belum terverifikasi atau perlu relink."
                    sourceDuration != null && sourceDuration > clampedDur ->
                        "Sumber audio (${sourceDuration}ms) dipangkas agar sesuai batas project (${clampedDur}ms)."
                    else -> null
                }

                tracks += AudioTrackItem(
                    id = "audio_layer_${layer.internalKey}_$index",
                    sourceLayerKey = layer.internalKey,
                    name = mediaItem?.relinkedFileName
                        ?: mediaItem?.displayName
                        ?: ref?.fileName
                        ?: layer.name,
                    sourceUri = resolvedUri,
                    mimeType = mediaItem?.mimeType ?: ref?.mimeType,
                    sourceDurationMs = sourceDuration,
                    startTimeMs = clampedStart,
                    durationMs = clampedDur,
                    trimOffsetMs = (layer.audioTrimOffsetMs ?: 0L).coerceAtLeast(0L),
                    volume = 1f,
                    isMuted = !layer.isVisible,
                    isAccessible = isAccessible,
                    availabilityNote = note,
                    waveformStatus = if (isAccessible) WaveformStatus.UNLOADED else WaveformStatus.UNAVAILABLE,
                    waveformNote = if (isAccessible) null else "Waveform tidak tersedia sebelum file audio dapat diakses."
                )
            }

        return tracks
    }

    fun addTrack(
        tracks: List<AudioTrackItem>,
        newTrack: AudioTrackItem,
        projectDurationMs: Long
    ): List<AudioTrackItem> {
        val clampedStart = clampStartTime(newTrack.startTimeMs, projectDurationMs)
        val rawDuration = if (newTrack.durationMs > 0L) {
            newTrack.durationMs
        } else {
            newTrack.sourceDurationMs ?: projectDurationMs
        }
        val clampedDuration = clampDuration(
            startTimeMs = clampedStart,
            requestedDurationMs = rawDuration,
            projectDurationMs = projectDurationMs,
            sourceDurationMs = newTrack.sourceDurationMs
        )
        val normalized = newTrack.copy(
            startTimeMs = clampedStart,
            durationMs = clampedDuration,
            volume = newTrack.volume.coerceIn(0f, 1f)
        )
        return tracks + normalized
    }

    fun updateStartTime(
        tracks: List<AudioTrackItem>,
        trackId: String,
        newStartTimeMs: Long,
        projectDurationMs: Long
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        val clampedStart = clampStartTime(newStartTimeMs, projectDurationMs)
        val clampedDuration = clampDuration(
            startTimeMs = clampedStart,
            requestedDurationMs = track.durationMs,
            projectDurationMs = projectDurationMs,
            sourceDurationMs = track.sourceDurationMs
        )
        track.copy(
            startTimeMs = clampedStart,
            durationMs = clampedDuration
        )
    }

    fun updateDuration(
        tracks: List<AudioTrackItem>,
        trackId: String,
        newDurationMs: Long,
        projectDurationMs: Long
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        val clampedDuration = clampDuration(
            startTimeMs = track.startTimeMs,
            requestedDurationMs = newDurationMs,
            projectDurationMs = projectDurationMs,
            sourceDurationMs = track.sourceDurationMs
        )
        track.copy(durationMs = clampedDuration)
    }

    fun updateTrimOffset(
        tracks: List<AudioTrackItem>,
        trackId: String,
        newTrimOffsetMs: Long
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        val maxTrim = ((track.sourceDurationMs ?: Long.MAX_VALUE) - MIN_AUDIO_DURATION_MS).coerceAtLeast(0L)
        track.copy(trimOffsetMs = newTrimOffsetMs.coerceIn(0L, maxTrim))
    }

    fun updateVolume(
        tracks: List<AudioTrackItem>,
        trackId: String,
        volume: Float
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        track.copy(volume = volume.coerceIn(0f, 1f))
    }

    fun setMuted(
        tracks: List<AudioTrackItem>,
        trackId: String,
        muted: Boolean
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        track.copy(isMuted = muted)
    }

    fun toggleMute(
        tracks: List<AudioTrackItem>,
        trackId: String
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        track.copy(isMuted = !track.isMuted)
    }

    fun removeTrack(
        tracks: List<AudioTrackItem>,
        trackId: String
    ): List<AudioTrackItem> = tracks.filterNot { it.id == trackId }

    fun updateWaveform(
        tracks: List<AudioTrackItem>,
        trackId: String,
        status: WaveformStatus,
        peaks: List<Float>,
        note: String? = null
    ): List<AudioTrackItem> = tracks.map { track ->
        if (track.id != trackId) return@map track
        track.copy(
            waveformStatus = status,
            waveformPeaks = peaks,
            waveformNote = note
        )
    }

    fun clampAllToProjectDuration(
        tracks: List<AudioTrackItem>,
        projectDurationMs: Long
    ): List<AudioTrackItem> = tracks.map { track ->
        val start = clampStartTime(track.startTimeMs, projectDurationMs)
        val dur = clampDuration(start, track.durationMs, projectDurationMs, track.sourceDurationMs)
        track.copy(startTimeMs = start, durationMs = dur)
    }

    fun activeSlicesAt(
        tracks: List<AudioTrackItem>,
        projectTimeMs: Long,
        projectDurationMs: Long
    ): List<ActiveAudioSampleSlice> {
        return tracks.mapNotNull { track ->
            val gain = track.effectiveGain()
            if (gain <= 0f) return@mapNotNull null
            val sourcePos = track.sourcePositionAt(projectTimeMs, projectDurationMs) ?: return@mapNotNull null
            ActiveAudioSampleSlice(
                track = track,
                sourcePositionMs = sourcePos,
                gain = gain
            )
        }
    }

    fun clampStartTime(requestedStartMs: Long, projectDurationMs: Long): Long {
        if (projectDurationMs <= 0L) return requestedStartMs.coerceAtLeast(0L)
        val maxStart = (projectDurationMs - MIN_AUDIO_DURATION_MS).coerceAtLeast(0L)
        return requestedStartMs.coerceIn(0L, maxStart)
    }

    fun clampDuration(
        startTimeMs: Long,
        requestedDurationMs: Long,
        projectDurationMs: Long,
        sourceDurationMs: Long?
    ): Long {
        val safeRequested = requestedDurationMs.coerceAtLeast(0L)
        val sourceCap = sourceDurationMs?.takeIf { it > 0L } ?: Long.MAX_VALUE
        if (projectDurationMs <= 0L) {
            return safeRequested.coerceAtMost(sourceCap)
        }
        val remainingProject = (projectDurationMs - startTimeMs.coerceAtLeast(0L)).coerceAtLeast(0L)
        val upperBound = minOf(remainingProject, sourceCap)
        val minBound = minOf(MIN_AUDIO_DURATION_MS, upperBound)
        return safeRequested.coerceIn(minBound, upperBound)
    }
}
