package com.fantrative.am2dpc.fns.model

/**
 * Single parameter inside an Alight Motion layer effect, including optional parameter keyframes.
 */
data class EffectParameter(
    val name: String,
    val type: String? = null,
    val rawValue: String? = null,
    val keyframes: List<TimelineKeyframe> = emptyList(),
    val rawAttributes: Map<String, String> = emptyMap()
)

/**
 * Structured effect attached to a timeline layer, preserving raw attributes and unknown children.
 */
data class TimelineEffect(
    val id: String,
    val displayName: String,
    val category: String? = null,
    val isKnownEffect: Boolean = true,
    val isEnabled: Boolean = true,
    val parameters: List<EffectParameter> = emptyList(),
    val keyframes: List<TimelineKeyframe> = emptyList(),
    val orderIndex: Int = 0,
    val rawAttributes: Map<String, String> = emptyMap(),
    val unknownChildren: List<UnknownXmlNode> = emptyList()
) {
    val parameterCount: Int get() = parameters.size
    val keyframeCount: Int get() = keyframes.size
}
