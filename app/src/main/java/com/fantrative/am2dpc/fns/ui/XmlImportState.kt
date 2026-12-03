package com.fantrative.am2dpc.fns.ui

import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.model.ActivityLogEntry
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MotionLayer
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.PipelineCapability
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.SelectedXmlFile
import com.fantrative.am2dpc.fns.shizuku.ShizukuManager
import com.fantrative.am2dpc.fns.shizuku.ShizukuStatusSnapshot
import com.fantrative.am2dpc.fns.validator.ProjectValidationReport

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
    val layerTypeCounts: Map<LayerType, Int> = emptyMap(),
    val unknownXmlNodeCount: Int = 0
)

data class XmlImportState(
    val selectedFile: SelectedXmlFile? = null,
    val status: XmlImportStatus = XmlImportStatus.NO_FILE,
    val statusDetail: String = "Pilih file XML Alight Motion melalui Storage Access Framework (SAF).",
    val errorMessage: String? = null,
    val isLoading: Boolean = false,
    val isMediaProcessing: Boolean = false,
    val hasAnalyzed: Boolean = false,
    val isRestoredFromSavedUri: Boolean = false,
    val projectInfo: ImportedProjectInfo? = null,
    val projectTimeline: ProjectTimeline? = null,
    val mediaItems: List<MediaItemState> = emptyList(),
    val relinkSummary: RelinkSummary = RelinkSummary(),
    val validationReport: ProjectValidationReport? = null,
    val activityLogs: List<ActivityLogEntry> = emptyList(),
    val capabilities: List<PipelineCapability> = emptyList(),
    val shizukuStatus: ShizukuStatusSnapshot = ShizukuManager().checkStatus()
) {
    val canAnalyzeXml: Boolean
        get() = !isLoading && selectedFile?.isValidXml == true

    val canOpenTimelineAnalyzer: Boolean
        get() = !isLoading && hasAnalyzed && projectTimeline != null

    val canOpenMediaRelinker: Boolean
        get() = !isLoading && hasAnalyzed && projectTimeline != null
}
