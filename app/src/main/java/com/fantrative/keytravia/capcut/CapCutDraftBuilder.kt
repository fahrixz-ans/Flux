package com.fantrative.keytravia.capcut

import com.fantrative.keytravia.draft.CapCutDraftAnalyzer
import com.fantrative.keytravia.draft.CapCutDraftConverter
import com.fantrative.keytravia.draft.CapCutDraftPlatformFormat
import com.fantrative.keytravia.draft.DraftConversionReport
import com.fantrative.keytravia.model.MotionLayer
import com.fantrative.keytravia.model.ProjectTimeline

data class CapCutDraftSpec(
    val draftName: String,
    val width: Int?,
    val height: Int?,
    val fps: Int?,
    val durationMs: Long?,
    val sourceLayerCount: Int
)

sealed interface DraftBuildResult {
    data class Success(
        val draftContentJson: String,
        val report: DraftConversionReport
    ) : DraftBuildResult

    data class Unsupported(
        val reason: String
    ) : DraftBuildResult
}

/**
 * Generates editable CapCut Mobile `draft_content.json` structures from Alight Motion
 * timelines or standalone specs, preserving compatibility diagnostics.
 */
class CapCutDraftBuilder(
    private val analyzer: CapCutDraftAnalyzer = CapCutDraftAnalyzer(),
    private val converter: CapCutDraftConverter = CapCutDraftConverter()
) {

    fun isAvailable(): Boolean = true

    fun buildDraftFromTimeline(
        timeline: ProjectTimeline,
        offsetMs: Long = 0L,
        targetWidth: Int = timeline.canvasSize?.width ?: 1080,
        targetHeight: Int = timeline.canvasSize?.height ?: 1920
    ): DraftBuildResult {
        val baseJson = CapCutDraftConverter.createBaseMobileDraftJson(
            title = timeline.title ?: "KeyTravia Draft",
            width = targetWidth,
            height = targetHeight
        ).toString(2)
        val baseAnalysis = analyzer.analyzeRawJson(
            draftId = "keytravia_new_${System.currentTimeMillis()}",
            fallbackTitle = timeline.title ?: "KeyTravia Draft",
            contentJson = baseJson,
            metaJson = null
        )
        val report = converter.convertTimelineIntoTargetDraft(
            timeline = timeline,
            targetAnalysis = baseAnalysis,
            offsetMs = offsetMs,
            targetCanvasWidth = targetWidth,
            targetCanvasHeight = targetHeight
        )
        return DraftBuildResult.Success(
            draftContentJson = report.generatedContentJson,
            report = report
        )
    }

    fun buildDraftStructure(
        spec: CapCutDraftSpec,
        layers: List<MotionLayer>
    ): DraftBuildResult {
        if (layers.isEmpty()) {
            return DraftBuildResult.Unsupported("Project belum memiliki layer untuk dibangun menjadi draft CapCut.")
        }
        val w = (spec.width ?: 1080).coerceAtLeast(16)
        val h = (spec.height ?: 1920).coerceAtLeast(16)
        val baseJson = CapCutDraftConverter.createBaseMobileDraftJson(spec.draftName, w, h)
        baseJson.put("duration", ((spec.durationMs ?: 3000L).coerceAtLeast(500L)) * 1000L)
        baseJson.put("fps", (spec.fps ?: 30).toDouble())
        val baseAnalysis = analyzer.analyzeRawJson(
            draftId = "spec_${System.currentTimeMillis()}",
            fallbackTitle = spec.draftName,
            contentJson = baseJson.toString(2),
            metaJson = null
        )
        val report = DraftConversionReport(
            sourceProjectTitle = spec.draftName,
            sourcePlatform = CapCutDraftPlatformFormat.MOBILE_DRAFT,
            targetDraftId = baseAnalysis.draftId,
            targetDraftTitle = spec.draftName,
            convertedLayerCount = layers.size,
            convertedKeyframeCount = layers.sumOf { it.keyframeCount },
            preservedAudioTrackCount = 0,
            preservedUnknownKeyCount = 0,
            offsetPlan = converter.computeOffsetCanvasPlan(w, h, w, h, 0L),
            compatibilityEntries = emptyList(),
            warnings = emptyList(),
            generatedContentJson = baseJson.toString(2),
            generatedMetaJson = null,
            isReadyToInject = true
        )
        return DraftBuildResult.Success(
            draftContentJson = baseJson.toString(2),
            report = report
        )
    }
}
