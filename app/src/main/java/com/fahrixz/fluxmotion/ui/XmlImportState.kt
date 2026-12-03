package com.fahrixz.fluxmotion.ui

import com.fahrixz.fluxmotion.model.ActivityLogEntry
import com.fahrixz.fluxmotion.model.LayerType
import com.fahrixz.fluxmotion.model.MotionLayer
import com.fahrixz.fluxmotion.model.ParseStatus
import com.fahrixz.fluxmotion.model.PipelineCapability
import com.fahrixz.fluxmotion.model.ProjectTimeline
import com.fahrixz.fluxmotion.model.SelectedXmlFile
import com.fahrixz.fluxmotion.shizuku.ShizukuManager
import com.fahrixz.fluxmotion.shizuku.ShizukuStatusSnapshot

enum class XmlImportStatus(val label: String) {
    NO_FILE("Belum ada file"),
    PICKING_FILE("Memilih file"),
    READING_FILE("Membaca file"),
    VALIDATION_SUCCESS("Validasi berhasil"),
    INVALID_XML("XML tidak valid"),
    UNRECOGNIZED_FORMAT("Format project belum dikenali"),
    READ_FAILED("Gagal membaca file")
}

data class ImportedProjectInfo(
    val projectName: String?,
    val rootTagName: String?,
    val layerCount: Int?,
    val durationMs: Long?,
    val isDurationDerived: Boolean,
    val canvasWidth: Int?,
    val canvasHeight: Int?,
    val fps: Int?,
    val totalKeyframes: Int?,
    val totalEffects: Int?,
    val layers: List<MotionLayer>,
    val warnings: List<String>,
    val parseStatus: ParseStatus = ParseStatus.PARSED,
    val sourceAppVersion: String? = null,
    val layerTypeCounts: Map<LayerType, Int> = emptyMap()
)

data class XmlImportState(
    val selectedFile: SelectedXmlFile? = null,
    val status: XmlImportStatus = XmlImportStatus.NO_FILE,
    val statusDetail: String = "Pilih file XML Alight Motion melalui Storage Access Framework (SAF).",
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
    val hasAnalyzed: Boolean = false,
    val isRestoredFromSavedUri: Boolean = false,
    val projectInfo: ImportedProjectInfo? = null,
    val projectTimeline: ProjectTimeline? = null,
    val activityLogs: List<ActivityLogEntry> = emptyList(),
    val capabilities: List<PipelineCapability> = emptyList(),
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuManager().checkStatus()
) {
    val canAnalyzeXml: Boolean
        get() = !isLoading && selectedFile?.isValidXml == true

    val canOpenTimelineAnalyzer: Boolean
        get() = !isLoading && hasAnalyzed && projectTimeline != null
}
