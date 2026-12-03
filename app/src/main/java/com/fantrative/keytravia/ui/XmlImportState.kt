package com.fantrative.keytravia.ui

import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.media.RelinkSummary
import com.fantrative.keytravia.model.ActivityLogEntry
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MotionLayer
import com.fantrative.keytravia.model.ParseStatus
import com.fantrative.keytravia.model.PipelineCapability
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.model.SelectedXmlFile
import com.fantrative.keytravia.shizuku.ShizukuManager
import com.fantrative.keytravia.shizuku.ShizukuStatusSnapshot
import com.fantrative.keytravia.validator.ProjectValidationReport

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
