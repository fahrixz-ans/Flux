package com.fantrative.keytravia.draft

import com.fantrative.keytravia.shizuku.ShizukuStatusSnapshot

enum class DraftDiscoveryStatus(val label: String) {
    FOUND("Ditemukan"),
    READABLE("Dapat Dibaca"),
    ANALYZABLE("Siap Dianalisis"),
    PROCESSABLE("Siap Diproses"),
    NEEDS_PERMISSION("Perlu Izin Folder"),
    INACCESSIBLE("Tidak Dapat Diakses"),
    UNSUPPORTED_FORMAT("Format Tidak Didukung")
}

enum class CapCutDraftPlatformFormat(val label: String) {
    MOBILE_DRAFT("CapCut Mobile Draft"),
    PC_DRAFT("CapCut PC Draft"),
    UNKNOWN("Format Belum Dikenal")
}

data class CapCutPackageInstallInfo(
    val packageName: String,
    val displayName: String,
    val isInstalled: Boolean,
    val versionName: String? = null
)

data class DiscoveredDraft(
    val draftId: String,
    val title: String,
    val locationLabel: String,
    val rootPathOrUri: String,
    val isSafTree: Boolean,
    val packageOrigin: String?,
    val status: DraftDiscoveryStatus,
    val platformFormat: CapCutDraftPlatformFormat,
    val draftContentPathOrUri: String? = null,
    val draftMetaPathOrUri: String? = null,
    val templatePathOrUri: String? = null,
    val lastModifiedMs: Long? = null,
    val sizeBytes: Long = 0L,
    val canWrite: Boolean = false,
    val statusDetail: String
)

data class DraftDiscoveryResult(
    val androidApiLevel: Int,
    val capCutPackages: List<CapCutPackageInstallInfo>,
    val shizukuStatus: ShizukuStatusSnapshot,
    val drafts: List<DiscoveredDraft>,
    val persistedSafFolderCount: Int,
    val permissionHints: List<String>,
    val scanTimestampMs: Long = System.currentTimeMillis()
)

data class DraftAnalysisReport(
    val draftId: String,
    val draftTitle: String,
    val platformFormat: CapCutDraftPlatformFormat,
    val isValidJson: Boolean,
    val durationUs: Long,
    val fps: Double,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val canvasRatio: String?,
    val videoTrackCount: Int,
    val audioTrackCount: Int,
    val effectTrackCount: Int,
    val materialVideoCount: Int,
    val materialAudioCount: Int,
    val existingAudioTrackNames: List<String>,
    val detectedRootKeys: List<String>,
    val unknownRootKeys: List<String>,
    val missingExpectedKeys: List<String>,
    val rawContentJson: String,
    val rawMetaJson: String?,
    val warnings: List<String>
)

data class OffsetCanvasPlan(
    val offsetMs: Long,
    val offsetUs: Long,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val targetWidth: Int,
    val targetHeight: Int,
    val fitScaleX: Double,
    val fitScaleY: Double,
    val fitModeLabel: String
)

enum class ConversionCompatibilityStatus(val label: String) {
    FULL("Kompatibel Penuh"),
    PARTIAL("Adaptasi Parsial"),
    UNSUPPORTED("Tidak Didukung (Pass-through / Skip)")
}

data class ConversionCompatibilityEntry(
    val sourceId: String,
    val sourceName: String,
    val category: String,
    val status: ConversionCompatibilityStatus,
    val detail: String
)

data class DraftConversionReport(
    val sourceProjectTitle: String,
    val sourcePlatform: CapCutDraftPlatformFormat,
    val targetDraftId: String,
    val targetDraftTitle: String,
    val convertedLayerCount: Int,
    val convertedKeyframeCount: Int,
    val preservedAudioTrackCount: Int,
    val preservedUnknownKeyCount: Int,
    val offsetPlan: OffsetCanvasPlan,
    val compatibilityEntries: List<ConversionCompatibilityEntry>,
    val warnings: List<String>,
    val generatedContentJson: String,
    val generatedMetaJson: String?,
    val isReadyToInject: Boolean
)

data class DraftBackupRecord(
    val backupId: String,
    val targetDraftTitle: String,
    val targetRootPathOrUri: String,
    val backupDirPath: String,
    val backedUpFiles: List<String>,
    val totalBytes: Long,
    val contentSha256: String,
    val metaSha256: String?,
    val createdAtMs: Long,
    val verified: Boolean
)

data class DraftInjectionDiffSummary(
    val targetDraftTitle: String,
    val addedTracksCount: Int,
    val addedMaterialsCount: Int,
    val addedSegmentsCount: Int,
    val preservedAudioTracksCount: Int,
    val offsetAppliedMs: Long,
    val canvasAdaptedLabel: String,
    val backupRecord: DraftBackupRecord,
    val warnings: List<String>
)

sealed interface DraftInjectionOperationState {
    data object Idle : DraftInjectionOperationState
    data class Scanning(val message: String) : DraftInjectionOperationState
    data class Analyzing(val message: String) : DraftInjectionOperationState
    data class WaitingForPermission(val message: String) : DraftInjectionOperationState
    data class Preparing(val message: String) : DraftInjectionOperationState
    data class BackingUp(val message: String) : DraftInjectionOperationState
    data class Converting(val message: String) : DraftInjectionOperationState
    data class Injecting(val message: String) : DraftInjectionOperationState
    data class Validating(val message: String) : DraftInjectionOperationState
    data class Completed(
        val message: String,
        val targetDraftTitle: String,
        val verifiedSha256: String,
        val backupId: String
    ) : DraftInjectionOperationState
    data class Failed(val reason: String, val rolledBack: Boolean) : DraftInjectionOperationState
    data class Unsupported(val reason: String) : DraftInjectionOperationState
}
