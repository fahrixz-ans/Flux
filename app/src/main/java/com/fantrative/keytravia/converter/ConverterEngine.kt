package com.fantrative.keytravia.converter

import com.fantrative.keytravia.capcut.CapCutDraftBuilder
import com.fantrative.keytravia.capcut.CapCutDraftSpec
import com.fantrative.keytravia.capcut.DraftBuildResult
import com.fantrative.keytravia.model.FeatureSupportStatus
import com.fantrative.keytravia.model.MotionProject
import com.fantrative.keytravia.model.PipelineCapability

sealed interface ConversionResult {
    data class Unsupported(
        val headline: String,
        val detail: String,
        val analyzedLayerCount: Int,
        val analyzedKeyframeCount: Int,
        val pendingModules: List<String>
    ) : ConversionResult
}

/**
 * Modular conversion orchestrator for KeyTravia.
 * Reports active Stage 2–5 analysis, validation, media-relink, audio, preview, and export capabilities
 * while keeping CapCut draft export honestly "Belum didukung".
 */
class ConverterEngine(
    private val draftBuilder: CapCutDraftBuilder = CapCutDraftBuilder()
) {

    fun getCapabilities(): List<PipelineCapability> = listOf(
        PipelineCapability(
            id = "saf_xml_read",
            title = "Pemilihan & Pembacaan XML Lokal (SAF)",
            description = "Membaca berkas .xml secara baca-saja tanpa mengubah file asli.",
            status = FeatureSupportStatus.SUPPORTED_PHASE_1
        ),
        PipelineCapability(
            id = "xml_structural_analysis",
            title = "XML Parser & Rekonstruksi Timeline Alight Motion",
            description = "Membaca metadata scene, layer, urutan waktu, transformasi, keyframe, cubic-bezier, efek, media reference, serta unknown XML data.",
            status = FeatureSupportStatus.SUPPORTED_PHASE_1
        ),
        PipelineCapability(
            id = "media_relinker_validator",
            title = "Media Relinker & Project Validator",
            description = "Verifikasi aksesibilitas media nyata via ContentResolver, relink satu/banyak file via SAF, persistensi mapping, dan validasi project sebelum konversi.",
            status = FeatureSupportStatus.SUPPORTED_PHASE_1
        ),
        PipelineCapability(
            id = "audio_extraction_timeline",
            title = "Ekstraksi Audio Video & Audio Timeline (00:00)",
            description = "Ekstraksi audio dari video via MediaExtractor/MediaMuxer/MediaCodec, penambahan audio SAF otomatis di 00:00, kontrol volume persisten, dan sinkronisasi durasi project.",
            status = FeatureSupportStatus.SUPPORTED_PHASE_1
        ),
        PipelineCapability(
            id = "basic_preview_video_export",
            title = "KeyTravia Preview & Export Video MP4",
            description = "Pemutaran sinkron master clock + AudioTrack, evaluasi keyframe & transformasi Canvas adaptif dengan cache ringan, serta export MP4 (H.264 + AAC) dan penyimpanan SAF.",
            status = FeatureSupportStatus.SUPPORTED_PHASE_1
        ),
        PipelineCapability(
            id = "transform_mapping",
            title = "Konversi Posisi, Skala, Rotasi & Opacity",
            description = "Pemetaan koordinat dan transformasi dasar Alight Motion ke CapCut.",
            status = FeatureSupportStatus.UNSUPPORTED
        ),
        PipelineCapability(
            id = "keyframe_easing",
            title = "Konversi Keyframe & Kurva Easing",
            description = "Terjemahan keyframe dan cubic-bezier easing antar timeline.",
            status = FeatureSupportStatus.UNSUPPORTED
        ),
        PipelineCapability(
            id = "effects_masking",
            title = "Efek, Transisi, Animasi & Masking",
            description = "Pemetaan efek, transisi, serta layer masking yang kompatibel.",
            status = FeatureSupportStatus.UNSUPPORTED
        ),
        PipelineCapability(
            id = "vector_path",
            title = "Rekonstruksi Vector & Path",
            description = "Pembuatan ulang shape vector dan path menjadi aset yang dapat diedit.",
            status = FeatureSupportStatus.UNSUPPORTED
        ),
        PipelineCapability(
            id = "capcut_draft_export",
            title = "Pembuatan & Penyuntikan Draft CapCut",
            description = "Menulis struktur draft editable serta menyisipkan preset melalui SAF.",
            status = FeatureSupportStatus.UNSUPPORTED
        )
    )

    fun evaluateAndPrepareConversion(project: MotionProject): ConversionResult {
        val spec = CapCutDraftSpec(
            draftName = project.title ?: "Tanpa Nama",
            width = project.canvasSize?.width,
            height = project.canvasSize?.height,
            fps = project.fps,
            durationMs = project.durationMs,
            sourceLayerCount = project.layerCount
        )

        val draftResult = draftBuilder.buildDraftStructure(spec, project.layers)
        val pendingModules = mutableListOf(
            "Transformasi (Posisi, Skala, Rotasi, Opacity)",
            "Pembuat Draft CapCut Editable"
        )
        if (project.totalKeyframes > 0) {
            pendingModules.add("Konversi ${project.totalKeyframes} Keyframe & Easing")
        }
        if (project.totalEffects > 0) {
            pendingModules.add("Pemetaan ${project.totalEffects} Efek & Masking")
        }
        if (project.layers.any { it.pathElementCount > 0 }) {
            pendingModules.add("Rekonstruksi Vector & Path")
        }

        val builderReason = when (draftResult) {
            is DraftBuildResult.Unsupported -> draftResult.reason
        }

        return ConversionResult.Unsupported(
            headline = "Belum didukung",
            detail = "$builderReason Project \"${project.title}\" (${project.layerCount} layer) telah dianalisis secara lokal, namun ekspor draft CapCut belum aktif pada versi ini.",
            analyzedLayerCount = project.layerCount,
            analyzedKeyframeCount = project.totalKeyframes,
            pendingModules = pendingModules
        )
    }
}
