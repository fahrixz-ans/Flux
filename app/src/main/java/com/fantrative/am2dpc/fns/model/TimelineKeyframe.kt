package com.fantrative.am2dpc.fns.model

/**
 * Represents the detected time unit of a raw timestamp in the source XML.
 */
enum class TimeUnitSource(val label: String) {
    MILLISECONDS("ms"),
    SECONDS("detik"),
    MICROSECONDS("µs"),
    NORMALIZED_LAYER_PROGRESS("progres ternormalisasi (0..1)"),
    FRAMES("frame"),
    UNKNOWN("tidak diketahui")
}

/**
 * Classifies which category of property a keyframe animates.
 */
enum class KeyframePropertyCategory(val label: String) {
    TRANSFORM("Transform"),
    EFFECT("Efek"),
    OTHER("Properti Lain")
}

/**
 * Parsed Cubic Bezier easing control points (x1, y1, x2, y2).
 */
data class CubicBezierControlPoints(
    val x1: Double,
    val y1: Double,
    val x2: Double,
    val y2: Double
) {
    fun formatted(): String = String.format(
        java.util.Locale.US,
        "cubicBezier(%.3f, %.3f, %.3f, %.3f)",
        x1,
        y1,
        x2,
        y2
    )
}

/**
 * Structured timeline keyframe preserving both normalized/resolved timing in milliseconds
 * and raw source time/value strings so no precision is lost.
 */
data class TimelineKeyframe(
    val id: String,
    val orderIndex: Int,
    val propertyName: String,
    val propertyCategory: KeyframePropertyCategory,
    val effectId: String? = null,
    val rawTime: String? = null,
    val rawTimeNumeric: Double? = null,
    val timeUnit: TimeUnitSource = TimeUnitSource.UNKNOWN,
    val normalizedTime: Double? = null,
    val relativeTimeMs: Long? = null,
    val absoluteTimeMs: Long? = null,
    val rawValue: String = "",
    val numericValues: List<Double> = emptyList(),
    val easingType: EasingType? = null,
    val rawEasing: String? = null,
    val cubicBezier: CubicBezierControlPoints? = null
)
