package com.fantrative.am2dpc.fns.model

/**
 * Represents a logical track in the reconstructed timeline.
 */
data class TimelineTrack(
    val trackIndex: Int,
    val label: String,
    val layerKeys: List<String>
)

/**
 * Represents a contiguous timeline span where two or more layers overlap in time.
 */
data class TimelineOverlapGroup(
    val startMs: Long,
    val endMs: Long,
    val layerKeys: List<String>
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    val overlapCount: Int get() = layerKeys.size
}

/**
 * Audio synchronization summary across reconstructed audio tracks and scene timeline.
 */
data class AudioSyncSummary(
    val audioLayerCount: Int = 0,
    val earliestAudioStartMs: Long? = null,
    val latestAudioEndMs: Long? = null,
    val hasOutOfBoundsAudio: Boolean = false,
    val summaryText: String = "Tidak ada layer audio"
)

/**
 * Complete reconstructed timeline model produced from an Alight Motion XML project.
 */
data class ProjectTimeline(
    val title: String?,
    val rootTagName: String,
    val sourceAppVersion: String? = null,
    val formatVersion: String? = null,
    val canvasSize: CanvasSize? = null,
    val fps: Int? = null,
    val durationMs: Long? = null,
    val rawDuration: String? = null,
    val durationTimeUnit: TimeUnitSource = TimeUnitSource.UNKNOWN,
    val isDurationDerived: Boolean = false,
    val backgroundColorHex: String? = null,
    val sceneInfo: Map<String, String> = emptyMap(),
    val layers: List<TimelineLayer> = emptyList(),
    val tracks: List<TimelineTrack> = emptyList(),
    val overlaps: List<TimelineOverlapGroup> = emptyList(),
    val mediaReferences: List<MediaReference> = emptyList(),
    val bookmarkTimesMs: List<Long> = emptyList(),
    val unknownElements: List<UnknownXmlNode> = emptyList(),
    val audioSyncSummary: AudioSyncSummary = AudioSyncSummary(),
    val parseStatus: ParseStatus = ParseStatus.PARSED,
    val warnings: List<String> = emptyList(),
    val totalKeyframes: Int = 0,
    val totalEffects: Int = 0,
    val totalEasings: Int = 0
) {
    val totalLayers: Int get() = layers.size

    val totalUnknownNodes: Int
        get() = unknownElements.sumOf { it.totalNodeCount } +
            layers.sumOf { layer ->
                layer.unknownNodeCount + layer.effects.sumOf { eff ->
                    eff.unknownChildren.sumOf { it.totalNodeCount }
                }
            }

    fun layerTypeCounts(): Map<LayerType, Int> = layers.groupingBy { it.type }.eachCount()

    fun findLayerByKey(key: String?): TimelineLayer? {
        if (key == null) return null
        return layers.firstOrNull { it.internalKey == key }
    }
}
