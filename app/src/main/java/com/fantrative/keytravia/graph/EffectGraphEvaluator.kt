package com.fantrative.keytravia.graph

import com.fantrative.keytravia.effects.EffectRendererBackend
import com.fantrative.keytravia.effects.EffectSupportLevel
import com.fantrative.keytravia.effects.XmlToEffectTranslator
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.preview.EvaluatedEffectState
import com.fantrative.keytravia.preview.EvaluatedLayerState
import java.util.Collections

data class EvaluatedGraphNodeResult(
    val nodeId: String,
    val layerKey: String?,
    val effectId: String?,
    val backendUsed: EffectRendererBackend,
    val cacheHit: Boolean,
    val passedThrough: Boolean,
    val reason: String? = null
)

data class GraphEvaluationStats(
    val totalNodesEvaluated: Int = 0,
    val cacheHits: Int = 0,
    val cacheMisses: Int = 0,
    val passedThroughCount: Int = 0,
    val nodeResults: List<EvaluatedGraphNodeResult> = emptyList()
)

/**
 * Evaluates per-layer effect chains with deterministic parameter hashing, LRU caching,
 * dependency integrity checks, and safe pass-through error propagation.
 */
class EffectGraphEvaluator(
    private val maxCacheEntries: Int = 192
) {
    private val cacheLock = Any()
    private val nodeHashCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, Long>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
                return size > maxCacheEntries
            }
        }
    )

    @Volatile
    var lastGraph: EffectGraph? = null
        private set

    fun buildAndValidateGraph(timeline: ProjectTimeline): EffectGraph {
        val result = XmlToEffectTranslator.translate(timeline)
        lastGraph = result.graph
        return result.graph
    }

    fun computeLayerEffectSignature(
        layer: EvaluatedLayerState,
        targetWidth: Int,
        targetHeight: Int
    ): Long {
        var hash = 17L
        hash = 31L * hash + layer.layerKey.hashCode()
        hash = 31L * hash + targetWidth
        hash = 31L * hash + targetHeight
        hash = 31L * hash + (layer.blendMode?.hashCode() ?: 0)
        hash = 31L * hash + layer.isMask.hashCode()
        for (eff in layer.evaluatedEffects) {
            if (!eff.isEnabled) continue
            hash = 31L * hash + eff.id.hashCode()
            val short = eff.id.substringAfterLast('.').lowercase()
            if (isTimeVaryingEffect(short)) {
                hash = 31L * hash + (layer.localTimeMs / 16L)
            }
            for (param in eff.params.values) {
                hash = 31L * hash + param.name.hashCode()
                for (v in param.numericValues) {
                    hash = 31L * hash + (v * 1000.0).toLong()
                }
            }
        }
        return hash
    }

    fun evaluateLayerPlan(
        layer: EvaluatedLayerState,
        targetWidth: Int,
        targetHeight: Int,
        gpuShaderAvailable: Boolean
    ): Pair<List<EvaluatedEffectState>, GraphEvaluationStats> {
        val enabledEffects = layer.evaluatedEffects.filter { it.isEnabled }
        if (enabledEffects.isEmpty()) {
            return emptyList<EvaluatedEffectState>() to GraphEvaluationStats()
        }

        val cacheKey = "${layer.layerKey}|${targetWidth}x${targetHeight}"
        val signature = computeLayerEffectSignature(layer, targetWidth, targetHeight)
        val isCacheHit = synchronized(cacheLock) {
            val prev = nodeHashCache[cacheKey]
            val hit = prev == signature
            nodeHashCache[cacheKey] = signature
            hit
        }

        val activeToApply = ArrayList<EvaluatedEffectState>(enabledEffects.size)
        val nodeResults = ArrayList<EvaluatedGraphNodeResult>(enabledEffects.size)
        var passThroughCount = 0

        enabledEffects.forEachIndexed { idx, eff ->
            val short = eff.id.substringAfterLast('.').lowercase()
            val supportedInEngine = when (eff.supportLevel) {
                EffectSupportLevel.FULL,
                EffectSupportLevel.PARTIAL -> true
                EffectSupportLevel.METADATA_ONLY,
                EffectSupportLevel.UNSUPPORTED -> false
            }

            val preferredBackend = when {
                !supportedInEngine -> EffectRendererBackend.NONE
                isShaderPreferredEffect(short) && gpuShaderAvailable -> EffectRendererBackend.GLES_SHADER
                else -> EffectRendererBackend.CANVAS_FILTER
            }

            if (supportedInEngine) {
                activeToApply += eff
                nodeResults += EvaluatedGraphNodeResult(
                    nodeId = "${layer.layerKey}_fx_$idx",
                    layerKey = layer.layerKey,
                    effectId = eff.id,
                    backendUsed = preferredBackend,
                    cacheHit = isCacheHit,
                    passedThrough = false
                )
            } else {
                passThroughCount++
                nodeResults += EvaluatedGraphNodeResult(
                    nodeId = "${layer.layerKey}_fx_$idx",
                    layerKey = layer.layerKey,
                    effectId = eff.id,
                    backendUsed = EffectRendererBackend.NONE,
                    cacheHit = isCacheHit,
                    passedThrough = true,
                    reason = "Effect '${eff.displayName}' belum memiliki implementasi pixel renderer penuh (pass-through aman)"
                )
            }
        }

        val stats = GraphEvaluationStats(
            totalNodesEvaluated = nodeResults.size,
            cacheHits = if (isCacheHit) 1 else 0,
            cacheMisses = if (isCacheHit) 0 else 1,
            passedThroughCount = passThroughCount,
            nodeResults = nodeResults
        )
        return activeToApply to stats
    }

    fun clearCache() {
        synchronized(cacheLock) {
            nodeHashCache.clear()
        }
    }

    private fun isTimeVaryingEffect(shortId: String): Boolean {
        return shortId.contains("oscillate") ||
            shortId.contains("swing") ||
            shortId.contains("shake") ||
            shortId.contains("blink") ||
            shortId.contains("fade") ||
            shortId.contains("wave") ||
            shortId.contains("pulse")
    }

    private fun isShaderPreferredEffect(shortId: String): Boolean {
        return shortId.contains("rgbsep") ||
            shortId.contains("wavewarp") ||
            shortId.contains("vignette") ||
            shortId.contains("gaussianblur") ||
            shortId.contains("zoomblur") ||
            shortId.contains("sharpen") ||
            shortId.contains("squeeze") ||
            shortId.contains("exposure") ||
            shortId.contains("brightcont") ||
            shortId.contains("satvib") ||
            shortId.contains("hueshift") ||
            shortId.contains("invert") ||
            shortId.contains("tile") ||
            shortId.contains("mirror")
    }
}
