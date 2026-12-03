package com.fantrative.keytravia.model

import kotlin.math.abs

/**
 * Domain model representing a parsed Alight Motion XML project.
 */
data class MotionProject(
    val title: String?,
    val rootTagName: String,
    val canvasSize: CanvasSize?,
    val fps: Int?,
    val durationMs: Long?,
    val isDurationDerived: Boolean,
    val backgroundColorHex: String?,
    val layers: List<MotionLayer>,
    val bookmarkCount: Int,
    val totalKeyframes: Int,
    val totalEffects: Int,
    val totalEasings: Int
) {
    val layerCount: Int get() = layers.size

    fun layerTypeCounts(): Map<LayerType, Int> {
        return layers.groupingBy { it.type }.eachCount()
    }
}

data class CanvasSize(
    val width: Int,
    val height: Int
) {
    val formatted: String get() = "${width} × ${height} px"

    val aspectRatioLabel: String
        get() {
            if (width <= 0 || height <= 0) return "-"
            val gcd = greatestCommonDivisor(width, height)
            val w = width / gcd
            val h = height / gcd
            return if (w <= 32 && h <= 32) {
                "$w:$h"
            } else {
                val ratio = width.toDouble() / height.toDouble()
                when {
                    abs(ratio - 9.0 / 16.0) < 0.02 -> "9:16"
                    abs(ratio - 16.0 / 9.0) < 0.02 -> "16:9"
                    abs(ratio - 4.0 / 5.0) < 0.02 -> "4:5"
                    abs(ratio - 3.0 / 4.0) < 0.02 -> "3:4"
                    abs(ratio - 1.0) < 0.02 -> "1:1"
                    else -> String.format(java.util.Locale.US, "%.2f:1", ratio)
                }
            }
        }

    private fun greatestCommonDivisor(a: Int, b: Int): Int {
        var x = a
        var y = b
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}

data class TimelineRange(
    val startMs: Long,
    val endMs: Long
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

enum class LayerType(val displayLabel: String) {
    SHAPE("Shape"),
    VECTOR("Vector / Path"),
    MEDIA("Media"),
    TEXT("Teks"),
    AUDIO("Audio"),
    NULL_OBJECT("Null Object"),
    CAMERA("Kamera"),
    EMBEDDED_SCENE("Group / Scene"),
    UNKNOWN("Lainnya")
}

data class TransformSummary(
    val hasPosition: Boolean = false,
    val hasScale: Boolean = false,
    val hasRotation: Boolean = false,
    val hasOpacity: Boolean = false,
    val hasPivot: Boolean = false
) {
    val hasAnyTransform: Boolean
        get() = hasPosition || hasScale || hasRotation || hasOpacity || hasPivot
}

enum class EasingType {
    LINEAR,
    CUBIC_BEZIER,
    STEP,
    ELASTIC,
    REVERSE_ELASTIC,
    BOUNCE,
    CYCLIC,
    RANDOM,
    CUSTOM
}

data class EasingCurve(
    val rawExpression: String,
    val type: EasingType
)

data class KeyframeInfo(
    val propertyName: String,
    val timeValue: Double?,
    val rawValue: String,
    val easing: EasingCurve?
)

data class MotionEffect(
    val id: String,
    val displayName: String,
    val propertyCount: Int
)

data class MotionLayer(
    val id: String?,
    val label: String,
    val type: LayerType,
    val timeline: TimelineRange?,
    val parentId: String?,
    val depth: Int,
    val isHidden: Boolean,
    val isMask: Boolean,
    val blendMode: String?,
    val transform: TransformSummary,
    val keyframes: List<KeyframeInfo>,
    val effects: List<MotionEffect>,
    val pathElementCount: Int
) {
    val keyframeCount: Int get() = keyframes.size
    val effectCount: Int get() = effects.size
}
