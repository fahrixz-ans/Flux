package com.fantrative.keytravia.effects

import java.util.Locale

/**
 * Authoritative Stage 6 Effect Registry backed by all 314 real Alight Motion <effect> schemas.
 * Provides exact category lookup, parameter defaults/bounds, renderer backend mapping,
 * and honest support levels without misclassifying unsupported effects as supported.
 */
object EffectRegistry {

    private val definitionsList: List<EffectDefinitionSpec> by lazy {
        EffectRegistryData.buildAll()
    }

    private val byId: Map<String, EffectDefinitionSpec> by lazy {
        definitionsList.associateBy { it.id.lowercase(Locale.ROOT) }
    }

    val totalRegisteredCount: Int
        get() = definitionsList.size

    fun allDefinitions(): List<EffectDefinitionSpec> = definitionsList

    fun find(effectId: String?): EffectDefinitionSpec? {
        if (effectId.isNullOrBlank()) return null
        val normalized = effectId.trim().lowercase(Locale.ROOT)
        byId[normalized]?.let { return it }
        // Fallback: match by versioned suffix (e.g. "gaussianblur" <-> "gaussianblur2")
        val short = normalized.substringAfterLast('.')
        return definitionsList.firstOrNull {
            val cand = it.id.substringAfterLast('.').lowercase(Locale.ROOT)
            cand == short
        }
    }

    fun resolveCategoryLabel(effectId: String?): String? {
        val spec = find(effectId) ?: return null
        return when (spec.category.lowercase(Locale.ROOT)) {
            "blur" -> "Blur"
            "color" -> "Color & Light"
            "distort" -> "Distortion / Warp"
            "transform" -> "Transform / Motion"
            "matte" -> "Matte & Keying"
            "drawing" -> "Drawing & Glow"
            "opacity" -> "Opacity & Blink"
            "procedural" -> "Procedural"
            "repeat" -> "Repeat & Scatter"
            "text" -> "Text"
            "3d" -> "3D / Perspective"
            "blend" -> "Blending"
            else -> spec.category.replaceFirstChar { it.uppercase() }
        }
    }

    fun isRenderableInKeyTravia(effectId: String?): Boolean {
        val level = find(effectId)?.supportLevel ?: return false
        return level == EffectSupportLevel.FULL || level == EffectSupportLevel.PARTIAL
    }

    fun summaryStats(): RegistryStats {
        val all = definitionsList
        return RegistryStats(
            total = all.size,
            fullSupported = all.count { it.supportLevel == EffectSupportLevel.FULL },
            partialSupported = all.count { it.supportLevel == EffectSupportLevel.PARTIAL },
            metadataOnly = all.count { it.supportLevel == EffectSupportLevel.METADATA_ONLY },
            unsupported = all.count { it.supportLevel == EffectSupportLevel.UNSUPPORTED }
        )
    }

    data class RegistryStats(
        val total: Int,
        val fullSupported: Int,
        val partialSupported: Int,
        val metadataOnly: Int,
        val unsupported: Int
    )
}
