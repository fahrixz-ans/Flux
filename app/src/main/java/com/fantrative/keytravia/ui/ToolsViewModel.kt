package com.fantrative.keytravia.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fantrative.keytravia.assets.AssetRegistry
import com.fantrative.keytravia.assets.AssetScanReport
import com.fantrative.keytravia.draft.CapCutDraftAnalyzer
import com.fantrative.keytravia.draft.CapCutDraftConverter
import com.fantrative.keytravia.draft.CapCutDraftPlatformFormat
import com.fantrative.keytravia.draft.DiscoveredDraft
import com.fantrative.keytravia.draft.DraftAnalysisReport
import com.fantrative.keytravia.draft.DraftBackupManager
import com.fantrative.keytravia.draft.DraftBackupRecord
import com.fantrative.keytravia.draft.DraftConversionReport
import com.fantrative.keytravia.draft.DraftDiscoveryEngine
import com.fantrative.keytravia.draft.DraftDiscoveryResult
import com.fantrative.keytravia.draft.DraftInjectionDiffSummary
import com.fantrative.keytravia.draft.DraftInjectionOperationState
import com.fantrative.keytravia.effects.EffectRegistry
import com.fantrative.keytravia.effects.XmlToEffectTranslationResult
import com.fantrative.keytravia.effects.XmlToEffectTranslator
import com.fantrative.keytravia.injector.DraftInjector
import com.fantrative.keytravia.injector.InjectionResult
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.shizuku.ShizukuManager
import com.fantrative.keytravia.shizuku.ShizukuStatusSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ToolsTab(val label: String) {
    CAPCUT_STUDIO("CapCut Studio"),
    EFFECT_GRAPH("Efek & Graph"),
    ASSET_SCAN("Asset Scanner")
}

data class ToolsUiState(
    val selectedTab: ToolsTab = ToolsTab.CAPCUT_STUDIO,
    val assetScanReport: AssetScanReport? = null,
    val isScanningAssets: Boolean = false,
    val effectStats: EffectRegistry.RegistryStats = EffectRegistry.summaryStats(),
    val effectGraphResult: XmlToEffectTranslationResult? = null,
    val shizukuStatus: ShizukuStatusSnapshot,
    val discoveryResult: DraftDiscoveryResult? = null,
    val isScanningDrafts: Boolean = false,
    val selectedDraft: DiscoveredDraft? = null,
    val draftAnalysis: DraftAnalysisReport? = null,
    val offsetMsInput: String = "0",
    val targetWidthInput: String = "1080",
    val targetHeightInput: String = "1920",
    val conversionReport: DraftConversionReport? = null,
    val activeBackup: DraftBackupRecord? = null,
    val savedBackups: List<DraftBackupRecord> = emptyList(),
    val diffSummary: DraftInjectionDiffSummary? = null,
    val showConfirmDialog: Boolean = false,
    val operationState: DraftInjectionOperationState = DraftInjectionOperationState.Idle,
    val statusNotice: String? = null
)

class ToolsViewModel(
    application: Application
) : AndroidViewModel(application) {

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ToolsViewModel::class.java)) {
                return ToolsViewModel(application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private val appContext = application.applicationContext
    private val shizukuManager = ShizukuManager(appContext)
    private val assetRegistry = AssetRegistry(appContext)
    private val discoveryEngine = DraftDiscoveryEngine(appContext, shizukuManager)
    private val draftAnalyzer = CapCutDraftAnalyzer(appContext)
    private val draftConverter = CapCutDraftConverter()
    private val backupManager = DraftBackupManager(appContext)
    private val draftInjector = DraftInjector(appContext, backupManager)

    private val _uiState = MutableStateFlow(
        ToolsUiState(
            shizukuStatus = shizukuManager.checkStatus(),
            savedBackups = backupManager.listBackups()
        )
    )
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    init {
        shizukuManager.registerListeners { updated ->
            _uiState.update { it.copy(shizukuStatus = updated) }
        }
        scanCapCutDrafts()
    }

    fun selectTab(tab: ToolsTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun bindTimeline(timeline: ProjectTimeline?) {
        viewModelScope.launch(Dispatchers.Default) {
            val translated = timeline?.let { XmlToEffectTranslator.translate(it) }
            _uiState.update { it.copy(effectGraphResult = translated) }
        }
    }

    fun scanAssetFolder(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningAssets = true, statusNotice = "Memindai folder aset via SAF...") }
            discoveryEngine.persistSafFolderPermission(treeUri)
            val report = withContext(Dispatchers.IO) {
                assetRegistry.scanSafTree(treeUri)
            }
            _uiState.update {
                it.copy(
                    isScanningAssets = false,
                    assetScanReport = report,
                    statusNotice = "Asset scan selesai: ${report.totalCount} berkas (${report.cacheHits} hit cache)."
                )
            }
        }
    }

    fun clearAssetCache() {
        assetRegistry.clearCache()
        _uiState.update { it.copy(statusNotice = "Cache hash SHA-256 Asset Intelligence dibersihkan.") }
    }

    fun refreshShizukuStatus() {
        val status = shizukuManager.checkStatus()
        _uiState.update { it.copy(shizukuStatus = status) }
    }

    fun requestShizukuPermission() {
        val started = shizukuManager.requestPermission()
        val msg = if (started) {
            "Permintaan izin Shizuku dikirim ke pengelola Shizuku."
        } else {
            "Layanan Shizuku belum berjalan. Aktifkan Shizuku terlebih dahulu."
        }
        _uiState.update { it.copy(statusNotice = msg, shizukuStatus = shizukuManager.checkStatus()) }
    }

    fun onSafDraftFolderPicked(treeUri: Uri) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                discoveryEngine.persistSafFolderPermission(treeUri)
            }
            scanCapCutDrafts()
        }
    }

    fun scanCapCutDrafts() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanningDrafts = true,
                    operationState = DraftInjectionOperationState.Scanning("Memindai draft CapCut & izin SAF...")
                )
            }
            val result = withContext(Dispatchers.IO) {
                discoveryEngine.discoverDrafts()
            }
            val stillPresent = _uiState.value.selectedDraft?.let { cur ->
                result.drafts.firstOrNull { it.rootPathOrUri == cur.rootPathOrUri }
            }
            _uiState.update {
                it.copy(
                    isScanningDrafts = false,
                    discoveryResult = result,
                    shizukuStatus = result.shizukuStatus,
                    selectedDraft = stillPresent,
                    savedBackups = backupManager.listBackups(),
                    operationState = DraftInjectionOperationState.Idle
                )
            }
        }
    }

    fun selectDraftTarget(draft: DiscoveredDraft) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedDraft = draft,
                    draftAnalysis = null,
                    conversionReport = null,
                    activeBackup = null,
                    diffSummary = null,
                    operationState = DraftInjectionOperationState.Analyzing("Menganalisis ${draft.title}...")
                )
            }
            val analysis = withContext(Dispatchers.IO) {
                draftAnalyzer.analyzeDiscoveredDraft(draft)
            }
            _uiState.update {
                it.copy(
                    draftAnalysis = analysis,
                    targetWidthInput = (analysis?.canvasWidth ?: 1080).toString(),
                    targetHeightInput = (analysis?.canvasHeight ?: 1920).toString(),
                    operationState = if (analysis != null) {
                        DraftInjectionOperationState.Idle
                    } else {
                        DraftInjectionOperationState.Failed("Gagal membaca/memparsing JSON pada draft terpilih.", rolledBack = false)
                    }
                )
            }
        }
    }

    fun updateOffsetMs(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(8)
        _uiState.update { it.copy(offsetMsInput = cleaned) }
    }

    fun updateTargetCanvas(widthRaw: String, heightRaw: String) {
        _uiState.update {
            it.copy(
                targetWidthInput = widthRaw.filter { ch -> ch.isDigit() }.take(5),
                targetHeightInput = heightRaw.filter { ch -> ch.isDigit() }.take(5)
            )
        }
    }

    fun prepareConversion(activeTimeline: ProjectTimeline?) {
        val current = _uiState.value
        val analysis = current.draftAnalysis
        val targetDraft = current.selectedDraft
        if (targetDraft == null || analysis == null || !analysis.isValidJson) {
            _uiState.update {
                it.copy(
                    operationState = DraftInjectionOperationState.WaitingForPermission(
                        "Pilih dan analisis target draft CapCut terlebih dahulu sebelum konversi."
                    )
                )
            }
            return
        }

        val offsetMs = current.offsetMsInput.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val targetW = current.targetWidthInput.toIntOrNull()?.coerceIn(64, 4096) ?: analysis.canvasWidth
        val targetH = current.targetHeightInput.toIntOrNull()?.coerceIn(64, 4096) ?: analysis.canvasHeight

        viewModelScope.launch {
            _uiState.update {
                it.copy(operationState = DraftInjectionOperationState.Converting("Menghitung offset, canvas & kompatibilitas..."))
            }
            val report = withContext(Dispatchers.Default) {
                when {
                    activeTimeline != null -> draftConverter.convertTimelineIntoTargetDraft(
                        timeline = activeTimeline,
                        targetAnalysis = analysis,
                        offsetMs = offsetMs,
                        targetCanvasWidth = targetW,
                        targetCanvasHeight = targetH
                    )
                    analysis.platformFormat == CapCutDraftPlatformFormat.PC_DRAFT -> draftConverter.convertPcDraftToMobile(
                        pcAnalysis = analysis,
                        offsetMs = offsetMs,
                        targetWidth = targetW,
                        targetHeight = targetH
                    )
                    else -> null
                }
            }

            if (report == null) {
                _uiState.update {
                    it.copy(
                        operationState = DraftInjectionOperationState.Unsupported(
                            "Impor & analisis XML Alight Motion terlebih dahulu, atau pilih draft CapCut PC untuk diadaptasi ke Mobile."
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        conversionReport = report,
                        operationState = DraftInjectionOperationState.Idle,
                        statusNotice = "Konversi siap: ${report.convertedLayerCount} layer/segmen · Offset ${offsetMs} ms."
                    )
                }
            }
        }
    }

    fun createBackupAndPreviewDiff() {
        val current = _uiState.value
        val draft = current.selectedDraft ?: return
        val conversion = current.conversionReport ?: return

        viewModelScope.launch {
            _uiState.update {
                it.copy(operationState = DraftInjectionOperationState.BackingUp("Membuat backup terverifikasi SHA-256..."))
            }
            val backup = withContext(Dispatchers.IO) {
                backupManager.createVerifiedBackup(draft)
            }
            if (backup == null || !backup.verified) {
                _uiState.update {
                    it.copy(
                        operationState = DraftInjectionOperationState.Failed(
                            "Gagal membuat atau memverifikasi backup SHA-256 sebelum injection.",
                            rolledBack = false
                        )
                    )
                }
                return@launch
            }
            val diff = draftInjector.buildDiffSummary(draft, conversion, backup)
            _uiState.update {
                it.copy(
                    activeBackup = backup,
                    savedBackups = backupManager.listBackups(),
                    diffSummary = diff,
                    showConfirmDialog = true,
                    operationState = DraftInjectionOperationState.Idle
                )
            }
        }
    }

    fun openConfirmDialog() {
        if (_uiState.value.diffSummary != null) {
            _uiState.update { it.copy(showConfirmDialog = true) }
        }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(showConfirmDialog = false) }
    }

    fun confirmAndInject() {
        val current = _uiState.value
        val draft = current.selectedDraft ?: return
        val conversion = current.conversionReport ?: return
        val backup = current.activeBackup ?: return

        _uiState.update {
            it.copy(
                showConfirmDialog = false,
                operationState = DraftInjectionOperationState.Injecting("Menulis JSON konversi & memverifikasi integritas...")
            )
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                draftInjector.injectIntoDraftVerified(
                    targetDraft = draft,
                    conversion = conversion,
                    backupRecord = backup,
                    userConfirmed = true
                )
            }
            when (result) {
                is InjectionResult.Success -> {
                    val reAnalysis = withContext(Dispatchers.IO) { draftAnalyzer.analyzeDiscoveredDraft(draft) }
                    _uiState.update {
                        it.copy(
                            draftAnalysis = reAnalysis ?: it.draftAnalysis,
                            operationState = DraftInjectionOperationState.Completed(
                                message = "Draft \"${result.targetDraftTitle}\" berhasil diperbarui dan terverifikasi (${result.writtenBytes} B).",
                                targetDraftTitle = result.targetDraftTitle,
                                verifiedSha256 = result.sha256,
                                backupId = result.backupRecord.backupId
                            ),
                            statusNotice = "Injection terverifikasi SHA-256 selesai."
                        )
                    }
                }
                is InjectionResult.RolledBack -> {
                    _uiState.update {
                        it.copy(
                            operationState = DraftInjectionOperationState.Failed(
                                reason = result.reason,
                                rolledBack = true
                            )
                        )
                    }
                }
                is InjectionResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            operationState = DraftInjectionOperationState.Failed(
                                reason = result.reason,
                                rolledBack = false
                            )
                        )
                    }
                }
                is InjectionResult.Unsupported -> {
                    _uiState.update {
                        it.copy(operationState = DraftInjectionOperationState.Unsupported(result.reason))
                    }
                }
            }
        }
    }

    fun restoreFromBackup(backup: DraftBackupRecord) {
        val target = _uiState.value.selectedDraft ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(operationState = DraftInjectionOperationState.Validating("Memulihkan draft dari backup ${backup.backupId}..."))
            }
            val ok = withContext(Dispatchers.IO) {
                draftInjector.restoreBackupIntoTarget(backup, target)
            }
            if (ok) {
                val refreshed = withContext(Dispatchers.IO) { draftAnalyzer.analyzeDiscoveredDraft(target) }
                _uiState.update {
                    it.copy(
                        draftAnalysis = refreshed ?: it.draftAnalysis,
                        operationState = DraftInjectionOperationState.Completed(
                            message = "Draft \"${target.title}\" dipulihkan ke snapshot backup ${backup.backupId}.",
                            targetDraftTitle = target.title,
                            verifiedSha256 = backup.contentSha256,
                            backupId = backup.backupId
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        operationState = DraftInjectionOperationState.Failed(
                            "Gagal memulihkan backup ke draft terpilih (pastikan folder memiliki izin tulis SAF).",
                            rolledBack = false
                        )
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        shizukuManager.unregisterListeners()
    }
}
