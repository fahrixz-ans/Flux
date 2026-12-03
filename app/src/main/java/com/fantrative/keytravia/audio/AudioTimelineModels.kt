package com.fantrative.keytravia.audio

/**
 * Availability status of a real extracted audio waveform.
 * Never faked if audio decoding fails or media is inaccessible.
 */
enum class WaveformStatus {
    UNLOADED,
    LOADING,
    AVAILABLE,
    UNAVAILABLE
}

/**
 * Single audio track bound to the project timeline, used consistently by
 * the Audio Timeline UI, Playback Mixer, Project Audio Persistence, and Video Export.
 */
data class AudioTrackItem(
    val id: String,
    val sourceLayerKey: String? = null,
    val name: String,
    val sourceUri: String?,
    val mimeType: String? = null,
    val sourceDurationMs: Long? = null,
    val startTimeMs: Long = 0L,
    val durationMs: Long = 0L,
    val trimOffsetMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val isAccessible: Boolean = false,
    val availabilityNote: String? = null,
    val waveformStatus: WaveformStatus = WaveformStatus.UNLOADED,
    val waveformPeaks: List<Float> = emptyList(),
    val waveformNote: String? = null,
    val isUserAdded: Boolean = false
) {
    fun effectiveEndMs(projectDurationMs: Long): Long {
        val safeProject = projectDurationMs.coerceAtLeast(0L)
        val safeStart = startTimeMs.coerceIn(0L, safeProject)
        return (safeStart + durationMs.coerceAtLeast(0L)).coerceIn(safeStart, safeProject)
    }

    fun effectiveDurationMs(projectDurationMs: Long): Long {
        val safeStart = startTimeMs.coerceIn(0L, projectDurationMs.coerceAtLeast(0L))
        return (effectiveEndMs(projectDurationMs) - safeStart).coerceAtLeast(0L)
    }

    fun exceedsProjectDuration(projectDurationMs: Long): Boolean {
        return projectDurationMs > 0L && (startTimeMs + durationMs) > projectDurationMs
    }

    fun isSourceLongerThanTimeline(projectDurationMs: Long): Boolean {
        val srcDur = sourceDurationMs ?: return false
        return srcDur > effectiveDurationMs(projectDurationMs)
    }

    fun effectiveGain(): Float = if (isMuted) 0f else volume.coerceIn(0f, 1f)

    /**
     * Returns the corresponding timestamp inside the source audio file for [projectTimeMs],
     * or null if this track is inactive, muted/inaccessible, or outside bounds.
     */
    fun sourcePositionAt(projectTimeMs: Long, projectDurationMs: Long): Long? {
        if (!isAccessible || sourceUri.isNullOrBlank()) return null
        val safeStart = startTimeMs.coerceAtLeast(0L)
        val safeEnd = effectiveEndMs(projectDurationMs)
        if (safeEnd <= safeStart) return null
        if (projectTimeMs < safeStart || projectTimeMs >= safeEnd) return null
        val offsetInClip = projectTimeMs - safeStart
        val pos = trimOffsetMs.coerceAtLeast(0L) + offsetInClip
        val maxSource = sourceDurationMs
        return if (maxSource != null && maxSource > 0L && pos >= maxSource) null else pos
    }
}

data class ActiveAudioSampleSlice(
    val track: AudioTrackItem,
    val sourcePositionMs: Long,
    val gain: Float
)
