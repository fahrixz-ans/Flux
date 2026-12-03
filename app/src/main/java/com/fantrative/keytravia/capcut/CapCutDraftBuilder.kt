package com.fantrative.keytravia.capcut

import com.fantrative.keytravia.model.MotionLayer

data class CapCutDraftSpec(
    val draftName: String,
    val width: Int?,
    val height: Int?,
    val fps: Int?,
    val durationMs: Long?,
    val sourceLayerCount: Int
)

sealed interface DraftBuildResult {
    data class Unsupported(
        val reason: String
    ) : DraftBuildResult
}

/**
 * Module reserved for generating editable CapCut draft structures
 * (draft_content.json & draft_meta_info.json) in future stages.
 */
class CapCutDraftBuilder {

    fun isAvailable(): Boolean = false

    fun buildDraftStructure(
        spec: CapCutDraftSpec,
        layers: List<MotionLayer>
    ): DraftBuildResult {
        return DraftBuildResult.Unsupported(
            reason = "CapCut Draft Builder belum didukung (tahap ini menyediakan analisis XML, validasi project, relink media, preview, dan export MP4)."
        )
    }
}
