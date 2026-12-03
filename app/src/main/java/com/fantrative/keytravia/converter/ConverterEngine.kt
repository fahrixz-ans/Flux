package com.fantrative.keytravia.converter

import com.fantrative.keytravia.capcut.CapCutDraftBuilder
import com.fantrative.keytravia.capcut.CapCutDraftSpec
import com.fantrative.keytravia.capcut.DraftBuildResult
import com.fantrative.keytravia.draft.DraftConversionReport
import com.fantrative.keytravia.effects.EffectRegistry
import com.fantrative.keytravia.model.FeatureSupportStatus
import com.fantrative.keytravia.model.MotionProject
import com.fantrative.keytravia.model.PipelineCapability
import com.fantrative.keytravia.model.ProjectTimeline

sealed interface ConversionResult {
    data class Ready(
        val draftContentJson: String,
        val report: DraftConversionReport
    ) : ConversionResult

    data class Unsupported(
        val headline: String,
        val detail: String,
        val analyzedLayerCount: Int,
        val analyzedKeyframeCount: Int,
        val pendingModules: List<String>
    ) : ConversionResult
}

/**
 * Modular conversion & capability orchestrator for KeyTravia Stage 6.
 * Reports exact active, partial, and unsupported capabilities without inflating coverage.
 */
class ConverterEngine(
    private val draftBuilder: CapCutDraftBuilder = CapCutDraftBuilder()
) {

    fun getCapabilities(): List<PipelineCapability> {
        val fxStats = EffectRegistry.summaryStats()
        return listOf(
            PipelineCapability(
                id = "saf_xml_read",
                title = "Pemilihan & Pembacaan XML Lokal (SAF)",
                description = "Membaca berkas .xml secara baca-saja tanpa mengubah file asli.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "xml_structural_analysis",
                title = "XML Parser, Media Pool & Effect Graph",
                description = "Membaca scene, layer, keyframe, media pool, shape fillImage, dan membangun Effect Graph tervalidasi (${fxStats.total} definisi efek terindeks).",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "asset_intelligence",
                title = "Asset Intelligence & Deteksi Magic Bytes",
                description = "Mengklasifikasikan XML, AXML biner Android, shader GLSL, JSON Lottie, media, dan arsip proprietary IAP dengan cache hash SHA-256.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "media_relinker_validator",
                title = "Media Relinker & Project Validator",
                description = "Verifikasi aksesibilitas media nyata via ContentResolver, relink satu/banyak file via SAF, persistensi mapping, dan validasi project.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "audio_extraction_timeline",
                title = "Ekstraksi Audio Video & Audio Timeline (00:00)",
                description = "Ekstraksi audio dari video, penambahan audio SAF otomatis di 00:00, kontrol volume persisten, dan sinkronisasi durasi.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "hybrid_preview_export",
                title = "Hybrid GLES + Canvas Preview & Export Video MP4",
                description = "Rendering sinkron untuk media, media-in-shape, gradasi, teks, mask, blend mode, shader GPU/Skia (${fxStats.fullSupported + fxStats.partialSupported} efek render aktif), dan export H.264/AAC.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "transform_keyframe_mapping",
                title = "Konversi Transformasi, Keyframe & Offset/Canvas ke CapCut",
                description = "Pemetaan posisi, skala, rotasi, opacity, kurva easing, konversi ms→µs dengan offset, dan adaptasi rasio canvas.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            ),
            PipelineCapability(
                id = "effects_masking",
                title = "Pemetaan Efek Kompleks, Masking & Draft PC→Mobile",
                description = "${fxStats.fullSupported + fxStats.partialSupported} efek didukung penuh/sebagian; efek script/kompleks (${fxStats.metadataOnly + fxStats.unsupported}) ditandai Tidak Didukung secara jujur (pass-through aman).",
                status = FeatureSupportStatus.PARTIAL
            ),
            PipelineCapability(
                id = "vector_path",
                title = "Rekonstruksi Shape & SVG Path",
                description = "Shape geometris (.rect, .circle, .star, .arc, .plus) dan SVG path dasar dirender langsung; vektor kompleks di CapCut bersifat parsial.",
                status = FeatureSupportStatus.PARTIAL
            ),
            PipelineCapability(
                id = "capcut_draft_discovery_injection",
                title = "Draft Discovery, Backup SHA-256 & Safe Injection",
                description = "Deteksi dinamis draft CapCut via SAF/Shizuku, analisis JSON dengan retensi unknown keys, backup terverifikasi, diff preview, dan rollback otomatis.",
                status = FeatureSupportStatus.SUPPORTED_PHASE_1
            )
        )
    }

    fun buildStandaloneDraft(timeline: ProjectTimeline, offsetMs: Long = 0L): ConversionResult {
        return when (val result = draftBuilder.buildDraftFromTimeline(timeline, offsetMs = offsetMs)) {
            is DraftBuildResult.Success -> ConversionResult.Ready(
                draftContentJson = result.draftContentJson,
                report = result.report
            )
            is DraftBuildResult.Unsupported -> ConversionResult.Unsupported(
                headline = "Belum dapat dikonversi",
                detail = result.reason,
                analyzedLayerCount = timeline.totalLayers,
                analyzedKeyframeCount = timeline.totalKeyframes,
                pendingModules = emptyList()
            )
        }
    }

    fun evaluateAndPrepareConversion(project: MotionProject): ConversionResult {
        val spec = CapCutDraftSpec(
            draftName = project.title ?: "Tanpa Nama",
            width = project.canvasSize?.width,
            height = project.canvasSize?.height,
            fps = project.fps,
            durationMs = project.durationMs,
            sourceLayerCount = project.layerCount
        )

        return when (val draftResult = draftBuilder.buildDraftStructure(spec, project.layers)) {
            is DraftBuildResult.Success -> ConversionResult.Ready(
                draftContentJson = draftResult.draftContentJson,
                report = draftResult.report
            )
            is DraftBuildResult.Unsupported -> ConversionResult.Unsupported(
                headline = "Perlu penyesuaian project",
                detail = draftResult.reason,
                analyzedLayerCount = project.layerCount,
                analyzedKeyframeCount = project.totalKeyframes,
                pendingModules = listOf("Minimal 1 layer aktif untuk konversi ke Tools Studio")
            )
        }
    }
}
