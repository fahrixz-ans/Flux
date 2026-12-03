package com.fantrative.keytravia.effects

import com.fantrative.keytravia.graph.EffectGraph
import com.fantrative.keytravia.graph.EffectGraphNode
import com.fantrative.keytravia.graph.EffectGraphNodeType
import com.fantrative.keytravia.graph.EffectGraphValidationIssue
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.ProjectTimeline

data class XmlToEffectTranslationResult(
    val graph: EffectGraph,
    val diagnosticReport: EffectDiagnosticReport,
    val orderedLayerCount: Int
)

/**
 * Translates a parsed Alight Motion [ProjectTimeline] into a deterministic [EffectGraph]
 * (Input -> Transform -> Effect chain -> Mask -> Compositing -> Output) with dependency validation,
 * hashable node state, and lossless pass-through tagging for unsupported effects.
 */
object XmlToEffectTranslator {

    fun translate(timeline: ProjectTimeline): XmlToEffectTranslationResult {
        val diagnostic = EffectAnalyzer.analyzeProject(timeline)
        val nodes = mutableListOf<EffectGraphNode>()
        val issues = mutableListOf<EffectGraphValidationIssue>()
        val compositeChainInputs = mutableListOf<String>()

        val canvasW = (timeline.canvasSize?.width ?: 1080).coerceAtLeast(16)
        val canvasH = (timeline.canvasSize?.height ?: 1920).coerceAtLeast(16)

        val orderedLayers = timeline.layers.sortedBy { it.zOrder }
        val layerOutputIds = HashMap<String, String>()

        orderedLayers.forEachIndexed { idx, layer ->
            if (layer.type == LayerType.AUDIO) return@forEachIndexed

            val safeKey = layer.internalKey
            val deps = listOfNotNull(layer.mediaReference?.sourceUriOrPath)
            val inputId = "in_$safeKey"
            nodes += EffectGraphNode(
                id = inputId,
                type = EffectGraphNodeType.INPUT,
                layerKey = safeKey,
                layerName = layer.name,
                resourceDependencies = deps,
                parameters = buildMap {
                    put("layerType", layer.type.name)
                    put("zOrder", layer.zOrder.toString())
                    layer.rawAttributes["s"]?.let { put("shape", it) }
                    layer.rawAttributes["fillType"]?.let { put("fillType", it) }
                },
                parameterHash = (safeKey + "|" + deps.joinToString()).hashCode().toLong()
            )

            var prevNodeId = inputId
            val parentOut = layer.parentLayerId?.let { layerOutputIds[it] }
            val transformInputs = listOfNotNull(prevNodeId, parentOut).distinct()

            val transformId = "tr_$safeKey"
            nodes += EffectGraphNode(
                id = transformId,
                type = EffectGraphNodeType.TRANSFORM,
                layerKey = safeKey,
                layerName = layer.name,
                backend = EffectRendererBackend.TRANSFORM_MODIFIER,
                inputNodeIds = transformInputs,
                parameters = buildMap {
                    layer.transform.position?.let { put("pos", "${it.x},${it.y}") }
                    layer.transform.scale?.let { put("scale", "${it.x},${it.y}") }
                    layer.transform.rotationDegrees?.let { put("rot", it.toString()) }
                    layer.transform.opacity?.let { put("opacity", it.toString()) }
                },
                parameterHash = (transformId + "|" + layer.keyframes.size).hashCode().toLong()
            )
            prevNodeId = transformId

            layer.effects.forEachIndexed { fxIdx, effect ->
                val spec = EffectRegistry.find(effect.id)
                val supportLevel = spec?.supportLevel ?: EffectSupportLevel.UNSUPPORTED
                val backend = spec?.backend ?: EffectRendererBackend.NONE
                val fxNodeId = "fx_${safeKey}_$fxIdx"
                val paramMap = effect.parameters.associate { p ->
                    p.name to (p.rawValue ?: p.keyframes.firstOrNull()?.rawValue.orEmpty())
                }
                nodes += EffectGraphNode(
                    id = fxNodeId,
                    type = EffectGraphNodeType.EFFECT,
                    layerKey = safeKey,
                    layerName = layer.name,
                    effectId = effect.id,
                    supportLevel = supportLevel,
                    backend = backend,
                    parameters = paramMap,
                    inputNodeIds = listOf(prevNodeId),
                    isEnabled = effect.isEnabled,
                    parameterHash = (effect.id + "|" + paramMap.entries.sortedBy { it.key }.joinToString()).hashCode().toLong()
                )
                if (supportLevel == EffectSupportLevel.UNSUPPORTED || supportLevel == EffectSupportLevel.METADATA_ONLY) {
                    issues += EffectGraphValidationIssue(
                        nodeId = fxNodeId,
                        isFatal = false,
                        message = "Efek ${effect.id} pada \"${layer.name}\" menggunakan mode pass-through aman."
                    )
                }
                prevNodeId = fxNodeId
            }

            if (layer.isMask) {
                val maskId = "mask_$safeKey"
                nodes += EffectGraphNode(
                    id = maskId,
                    type = EffectGraphNodeType.MASK,
                    layerKey = safeKey,
                    layerName = layer.name,
                    backend = EffectRendererBackend.COMPOSITE_MASK,
                    blendMode = layer.blendMode ?: "mask",
                    inputNodeIds = listOf(prevNodeId),
                    parameterHash = maskId.hashCode().toLong()
                )
                prevNodeId = maskId
            }

            layer.layerId?.let { layerOutputIds[it] = prevNodeId }
            compositeChainInputs += prevNodeId
        }

        val compositeId = "composite_main"
        nodes += EffectGraphNode(
            id = compositeId,
            type = EffectGraphNodeType.COMPOSITE,
            layerKey = null,
            layerName = "Master Compositor",
            backend = EffectRendererBackend.COMPOSITE_MASK,
            inputNodeIds = compositeChainInputs,
            parameterHash = compositeChainInputs.joinToString().hashCode().toLong()
        )

        val outputId = "output_frame"
        nodes += EffectGraphNode(
            id = outputId,
            type = EffectGraphNodeType.OUTPUT,
            layerKey = null,
            layerName = "Frame Output",
            parameters = mapOf("width" to canvasW.toString(), "height" to canvasH.toString()),
            inputNodeIds = listOf(compositeId),
            parameterHash = (canvasW * 31L + canvasH)
        )

        val topoOrder = computeTopologicalOrder(nodes, issues)
        val graph = EffectGraph(
            projectTitle = timeline.title ?: "Tanpa Judul",
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            nodes = nodes,
            topologicalOrderIds = topoOrder,
            validationIssues = issues
        )

        return XmlToEffectTranslationResult(
            graph = graph,
            diagnosticReport = diagnostic,
            orderedLayerCount = orderedLayers.count { it.type != LayerType.AUDIO }
        )
    }

    private fun computeTopologicalOrder(
        nodes: List<EffectGraphNode>,
        issues: MutableList<EffectGraphValidationIssue>
    ): List<String> {
        val byId = nodes.associateBy { it.id }
        val inDegree = HashMap<String, Int>(nodes.size)
        val dependents = HashMap<String, MutableList<String>>(nodes.size)

        nodes.forEach { n -> inDegree[n.id] = 0 }
        nodes.forEach { node ->
            node.inputNodeIds.forEach { depId ->
                if (depId !in byId) {
                    issues += EffectGraphValidationIssue(
                        nodeId = node.id,
                        isFatal = true,
                        message = "Dependensi node tidak ditemukan: $depId -> ${node.id}"
                    )
                } else {
                    inDegree[node.id] = (inDegree[node.id] ?: 0) + 1
                    dependents.getOrPut(depId) { mutableListOf() }.add(node.id)
                }
            }
        }

        val queue = ArrayDeque<String>()
        inDegree.forEach { (id, deg) -> if (deg == 0) queue.addLast(id) }

        val order = ArrayList<String>(nodes.size)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            order += cur
            dependents[cur]?.forEach { nextId ->
                val nextDeg = (inDegree[nextId] ?: 1) - 1
                inDegree[nextId] = nextDeg
                if (nextDeg == 0) queue.addLast(nextId)
            }
        }

        if (order.size != nodes.size) {
            issues += EffectGraphValidationIssue(
                nodeId = null,
                isFatal = true,
                message = "Terdeteksi siklus dependensi pada Effect Graph."
            )
        }
        return order
    }
}
