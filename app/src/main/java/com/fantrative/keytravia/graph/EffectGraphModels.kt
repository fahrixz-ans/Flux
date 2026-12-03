package com.fantrative.keytravia.graph

import com.fantrative.keytravia.effects.EffectRendererBackend
import com.fantrative.keytravia.effects.EffectSupportLevel
import com.fantrative.keytravia.model.LayerType

enum class EffectGraphNodeType(val label: String) {
    INPUT("Input"),
    TRANSFORM("Transform"),
    EFFECT("Effect"),
    MASK("Mask"),
    COMPOSITE("Compositing"),
    OUTPUT("Output")
}

data class EffectGraphNode(
    val id: String,
    val type: EffectGraphNodeType,
    val layerKey: String?,
    val layerName: String?,
    val effectId: String? = null,
    val supportLevel: EffectSupportLevel = EffectSupportLevel.FULL,
    val backend: EffectRendererBackend = EffectRendererBackend.CANVAS_FILTER,
    val blendMode: String? = null,
    val parameters: Map<String, String> = emptyMap(),
    val resourceDependencies: List<String> = emptyList(),
    val inputNodeIds: List<String> = emptyList(),
    val isEnabled: Boolean = true,
    val parameterHash: Long = 0L
)

data class EffectGraphValidationIssue(
    val nodeId: String?,
    val isFatal: Boolean,
    val message: String
)

data class EffectGraph(
    val projectTitle: String,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val nodes: List<EffectGraphNode>,
    val topologicalOrderIds: List<String>,
    val validationIssues: List<EffectGraphValidationIssue>
) {
    val isValid: Boolean
        get() = validationIssues.none { it.isFatal }

    val supportedEffectNodeCount: Int
        get() = nodes.count {
            it.type == EffectGraphNodeType.EFFECT &&
                (it.supportLevel == EffectSupportLevel.FULL || it.supportLevel == EffectSupportLevel.PARTIAL)
        }

    val passThroughEffectNodeCount: Int
        get() = nodes.count {
            it.type == EffectGraphNodeType.EFFECT &&
                (it.supportLevel == EffectSupportLevel.UNSUPPORTED || it.supportLevel == EffectSupportLevel.METADATA_ONLY)
        }
}
