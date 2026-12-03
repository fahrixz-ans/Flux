package com.fantrative.keytravia.effects

import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.model.TimelineEffect
import com.fantrative.keytravia.model.TimelineLayer

data class AnalyzedEffectUsage(
    val layerKey: String,
    val layerName: String,
    val effectId: String,
    val displayName: String,
    val category: String,
    val supportLevel: EffectSupportLevel,
    val backend: EffectRendererBackend,
    val isEnabled: Boolean,
    val parameterCount: Int,
    val keyframeCount: Int,
    val resolvedDefaultsCount: Int,
    val unknownParamNames: List<String>,
    val diagnosticNote: String
)

data class EffectDiagnosticReport(
    val totalEffects: Int,
    val fullSupportedCount: Int,
    val partialSupportedCount: Int,
    val metadataOrUnsupportedCount: Int,
    val animatedEffectParamCount: Int,
    val entries: List<AnalyzedEffectUsage>,
    val warnings: List<String>
)

/**
 * Inspects parsed XML project layers and produces a structured diagnostic report mapping every
 * effect against [EffectRegistry], preserving unknown/unsupported parameters cleanly.
 */
object EffectAnalyzer {

    fun analyzeProject(timeline: ProjectTimeline?): EffectDiagnosticReport {
        if (timeline == null) {
            return EffectDiagnosticReport(
                totalEffects = 0,
                fullSupportedCount = 0,
                partialSupportedCount = 0,
                metadataOrUnsupportedCount = 0,
                animatedEffectParamCount = 0,
                entries = emptyList(),
                warnings = emptyList()
            )
        }

        val entries = mutableListOf<AnalyzedEffectUsage>()
        val warnings = mutableListOf<String>()
        var animatedParams = 0

        for (layer in timeline.layers) {
            for (eff in layer.effects) {
                val analyzed = analyzeEffect(layer, eff)
                entries += analyzed
                animatedParams += eff.parameters.count { it.keyframes.isNotEmpty() }
                if (analyzed.supportLevel == EffectSupportLevel.UNSUPPORTED ||
                    analyzed.supportLevel == EffectSupportLevel.METADATA_ONLY
                ) {
                    warnings += "Layer \"${layer.name}\": efek ${eff.id} (${analyzed.supportLevel.label}) dipertahankan sebagai pass-through metadata."
                }
            }
        }

        return EffectDiagnosticReport(
            totalEffects = entries.size,
            fullSupportedCount = entries.count { it.supportLevel == EffectSupportLevel.FULL },
            partialSupportedCount = entries.count { it.supportLevel == EffectSupportLevel.PARTIAL },
            metadataOrUnsupportedCount = entries.count {
                it.supportLevel == EffectSupportLevel.METADATA_ONLY || it.supportLevel == EffectSupportLevel.UNSUPPORTED
            },
            animatedEffectParamCount = animatedParams,
            entries = entries,
            warnings = warnings.distinct()
        )
    }

    fun analyzeEffect(layer: TimelineLayer, effect: TimelineEffect): AnalyzedEffectUsage {
        val spec = EffectRegistry.find(effect.id)
        val supportLevel = spec?.supportLevel ?: EffectSupportLevel.UNSUPPORTED
        val backend = spec?.backend ?: EffectRendererBackend.NONE
        val category = EffectRegistry.resolveCategoryLabel(effect.id)
            ?: effect.category
            ?: spec?.category
            ?: "Tidak diketahui"

        val knownParamIds = spec?.params?.map { it.id.lowercase() }?.toSet().orEmpty()
        val unknownParams = if (spec == null) {
            effect.parameters.map { it.name }
        } else {
            effect.parameters.map { it.name }.filter { it.lowercase() !in knownParamIds }
        }

        val resolvedDefaults = spec?.params?.count { paramSpec ->
            effect.parameters.none { it.name.equals(paramSpec.id, ignoreCase = true) } &&
                paramSpec.defaultValue.isNotBlank()
        } ?: 0

        val note = when (supportLevel) {
            EffectSupportLevel.FULL -> "Dirender penuh via ${backend.label}."
            EffectSupportLevel.PARTIAL -> "Dirender via adaptasi ${backend.label}; sebagian parameter tingkat lanjut tetap disimpan."
            EffectSupportLevel.METADATA_ONLY -> "Efek berbasis skrip prosedural; metadata disimpan tanpa eksekusi skrip penuh."
            EffectSupportLevel.UNSUPPORTED -> if (spec == null) {
                "Effect ID tidak terdaftar di 314 skema AM; disimpan utuh sebagai pass-through."
            } else {
                "Efek kategori ${spec.category} belum didukung pada renderer; disimpan sebagai pass-through."
            }
        }

        return AnalyzedEffectUsage(
            layerKey = layer.internalKey,
            layerName = layer.name,
            effectId = effect.id,
            displayName = effect.displayName,
            category = category,
            supportLevel = supportLevel,
            backend = backend,
            isEnabled = effect.isEnabled,
            parameterCount = effect.parameterCount,
            keyframeCount = effect.keyframeCount,
            resolvedDefaultsCount = resolvedDefaults,
            unknownParamNames = unknownParams,
            diagnosticNote = note
        )
    }
}
