package com.fahrixz.fluxmotion.model

/**
 * Single parameter inside an Alight Motion layer effect, including optional parameter keyframes.
 */
data class EffectParameter(
    val name: String,
    val type: String? = null,
    val rawValue: String? = null,
    val keyframes: List<TimelineKeyframe> = emptyList()
)

/**
 * Structured effect attached to a timeline layer.
 */
data class TimelineEffect(
    val id: String,
    val displayName: String,
    val category: String? = null,
    val isKnownEffect: Boolean = true,
    val isEnabled: Boolean = true,
    val parameters: List<EffectParameter> = emptyList(),
    val keyframes: List<TimelineKeyframe> = emptyList(),
    val orderIndex: Int = 0
) {
    val parameterCount: Int get() = parameters.size
    val keyframeCount: Int get() = keyframes.size
}
