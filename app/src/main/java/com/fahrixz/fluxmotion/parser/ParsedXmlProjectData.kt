package com.fahrixz.fluxmotion.parser

import com.fahrixz.fluxmotion.model.CanvasSize
import com.fahrixz.fluxmotion.model.CubicBezierControlPoints
import com.fahrixz.fluxmotion.model.EasingType
import com.fahrixz.fluxmotion.model.EffectParameter
import com.fahrixz.fluxmotion.model.KeyframePropertyCategory
import com.fahrixz.fluxmotion.model.LayerTransform
import com.fahrixz.fluxmotion.model.LayerType
import com.fahrixz.fluxmotion.model.MediaReference
import com.fahrixz.fluxmotion.model.MotionProject
import com.fahrixz.fluxmotion.model.ProjectTimeline
import com.fahrixz.fluxmotion.model.TimeUnitSource

sealed interface XmlParseResult {
    data class Success(
        val project: MotionProject,
        val warnings: List<String> = emptyList()
    ) : XmlParseResult

    data class Error(
        val reason: String,
        val detail: String,
        val lineNumber: Int? = null
    ) : XmlParseResult
}

sealed interface DetailedXmlParseResult {
    data class Success(
        val project: MotionProject,
        val timeline: ProjectTimeline,
        val warnings: List<String> = emptyList()
    ) : DetailedXmlParseResult

    data class Unsupported(
        val rootTag: String,
        val reason: String,
        val detail: String,
        val lineNumber: Int? = null
    ) : DetailedXmlParseResult

    data class Error(
        val reason: String,
        val detail: String,
        val lineNumber: Int? = null
    ) : DetailedXmlParseResult
}

data class ParsedTimeSpec(
    val ms: Long?,
    val rawValue: String?,
    val numericValue: Double?,
    val unit: TimeUnitSource,
    val isValid: Boolean
)

data class RawParsedKeyframe(
    val orderIndex: Int,
    val propertyName: String,
    val category: KeyframePropertyCategory,
    val effectId: String?,
    val rawTime: String?,
    val rawTimeNumeric: Double?,
    val timeUnit: TimeUnitSource,
    val rawValue: String,
    val numericValues: List<Double>,
    val easingType: EasingType?,
    val rawEasing: String?,
    val cubicBezier: CubicBezierControlPoints?
)

data class RawParsedEffect(
    val id: String,
    val displayName: String,
    val category: String?,
    val isKnownEffect: Boolean,
    val isEnabled: Boolean,
    val parameters: List<EffectParameter>,
    val keyframes: List<RawParsedKeyframe>,
    val orderIndex: Int
)

data class RawParsedLayer(
    val id: String?,
    val zOrder: Int,
    val name: String,
    val type: LayerType,
    val rawTypeTag: String,
    val isUnknownType: Boolean,
    val depth: Int,
    val parentId: String?,
    val startTimeSpec: ParsedTimeSpec?,
    val endTimeSpec: ParsedTimeSpec?,
    val durationSpec: ParsedTimeSpec?,
    val isVisible: Boolean,
    val isMask: Boolean,
    val blendMode: String?,
    val opacity: Double?,
    val transform: LayerTransform,
    val mediaReference: MediaReference?,
    val effects: List<RawParsedEffect>,
    val keyframes: List<RawParsedKeyframe>,
    val pathElementCount: Int,
    val missingAttributes: List<String>,
    val invalidAttributes: List<String>
)

data class RawParsedProject(
    val title: String?,
    val rootTagName: String,
    val sourceAppVersion: String?,
    val formatVersion: String?,
    val canvasSize: CanvasSize?,
    val fps: Int?,
    val declaredDurationSpec: ParsedTimeSpec?,
    val backgroundColorHex: String?,
    val sceneInfo: Map<String, String>,
    val layers: List<RawParsedLayer>,
    val sceneAssets: Map<String, MediaReference>,
    val bookmarkTimesMs: List<Long>,
    val warnings: List<String>
)
