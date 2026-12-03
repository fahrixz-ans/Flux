package com.fantrative.am2dpc.fns.model

/**
 * 2D vector used for position, scale, and anchor/pivot values.
 */
data class Vector2D(
    val x: Double,
    val y: Double
) {
    fun formatted(unitSuffix: String = ""): String {
        val xStr = formatCompact(x)
        val yStr = formatCompact(y)
        return if (unitSuffix.isNotEmpty()) "($xStr, $yStr) $unitSuffix" else "($xStr, $yStr)"
    }

    private fun formatCompact(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toLong().toString()
        } else {
            String.format(java.util.Locale.US, "%.2f", value)
        }
    }
}

/**
 * Full layer transform properties parsed from XML. Fields remain null when absent in source XML.
 */
data class LayerTransform(
    val position: Vector2D? = null,
    val positionZ: Double? = null,
    val scale: Vector2D? = null,
    val rotationDegrees: Double? = null,
    val anchorPivot: Vector2D? = null,
    val opacity: Double? = null,
    val extraProperties: Map<String, String> = emptyMap(),
    val summary: TransformSummary = TransformSummary()
) {
    val hasAnyData: Boolean
        get() = position != null ||
            positionZ != null ||
            scale != null ||
            rotationDegrees != null ||
            anchorPivot != null ||
            opacity != null ||
            extraProperties.isNotEmpty() ||
            summary.hasAnyTransform
}

/**
 * Parse status per layer or project.
 */
enum class ParseStatus(val label: String) {
    PARSED("Parsed"),
    PARSED_WITH_WARNINGS("Parsed with warnings"),
    UNSUPPORTED("Unsupported"),
    FAILED("Failed")
}

/**
 * Reconstructed timeline layer holding order, timing, visibility, transform, keyframes, effects,
 * media reference, raw XML attributes, and unknown child elements without discarding data.
 */
data class TimelineLayer(
    val layerId: String?,
    val internalKey: String,
    val name: String,
    val type: LayerType,
    val rawTypeTag: String,
    val zOrder: Int,
    val depth: Int,
    val parentLayerId: String? = null,
    val startTimeMs: Long? = null,
    val endTimeMs: Long? = null,
    val durationMs: Long? = null,
    val rawStartTime: String? = null,
    val rawEndTime: String? = null,
    val rawDuration: String? = null,
    val audioTrimOffsetMs: Long? = null,
    val timeUnit: TimeUnitSource = TimeUnitSource.UNKNOWN,
    val isVisible: Boolean = true,
    val isMask: Boolean = false,
    val blendMode: String? = null,
    val opacity: Double? = null,
    val transform: LayerTransform = LayerTransform(),
    val mediaReference: MediaReference? = null,
    val effects: List<TimelineEffect> = emptyList(),
    val keyframes: List<TimelineKeyframe> = emptyList(),
    val pathElementCount: Int = 0,
    val trackIndex: Int = 0,
    val overlappingLayerKeys: List<String> = emptyList(),
    val rawAttributes: Map<String, String> = emptyMap(),
    val unknownChildren: List<UnknownXmlNode> = emptyList(),
    val parseStatus: ParseStatus = ParseStatus.PARSED,
    val warnings: List<String> = emptyList()
) {
    val keyframeCount: Int get() = keyframes.size
    val effectCount: Int get() = effects.size
    val unknownNodeCount: Int get() = unknownChildren.sumOf { it.totalNodeCount }
    val hasValidTimeline: Boolean
        get() = startTimeMs != null && endTimeMs != null && endTimeMs >= startTimeMs
}
