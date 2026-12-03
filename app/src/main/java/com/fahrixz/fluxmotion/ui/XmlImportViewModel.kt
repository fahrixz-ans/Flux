package com.fahrixz.fluxmotion.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fahrixz.fluxmotion.converter.ConverterEngine
import com.fahrixz.fluxmotion.importer.AlightMotionXmlValidator
import com.fahrixz.fluxmotion.importer.XmlFileMetadataReader
import com.fahrixz.fluxmotion.importer.XmlUriStorageManager
import com.fahrixz.fluxmotion.importer.XmlValidationResult
import com.fahrixz.fluxmotion.model.ActivityLogEntry
import com.fahrixz.fluxmotion.model.LogLevel
import com.fahrixz.fluxmotion.model.SelectedXmlFile
import com.fahrixz.fluxmotion.parser.AlightMotionXmlParser
import com.fahrixz.fluxmotion.parser.DetailedXmlParseResult
import com.fahrixz.fluxmotion.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class XmlImportViewModel(
    application: Application,
    private val metadataReader: XmlFileMetadataReader,
    private val xmlValidator: AlightMotionXmlValidator,
    private val xmlParser: AlightMotionXmlParser,
    private val uriStorageManager: XmlUriStorageManager,
    private val converterEngine: ConverterEngine,
    private val shizukuManager: ShizukuManager,
    private val ioDispatcher: CoroutineDispatcher
) : AndroidViewModel(application) {

    constructor(application: Application) : this(
        application = application,
        metadataReader = XmlFileMetadataReader(),
        xmlValidator = AlightMotionXmlValidator(),
        xmlParser = AlightMotionXmlParser(),
        uriStorageManager = XmlUriStorageManager(application),
        converterEngine = ConverterEngine(),
        shizukuManager = ShizukuManager(),
        ioDispatcher = Dispatchers.IO
    )

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(XmlImportViewModel::class.java)) {
                return XmlImportViewModel(application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private var nextLogId = 1L
    private val contentResolver: ContentResolver
        get() = getApplication<Application>().contentResolver

    private var statusBeforePicker: XmlImportStatus = XmlImportStatus.NO_FILE
    private var detailBeforePicker: String = "Pilih file XML Alight Motion melalui Storage Access Framework (SAF)."

    private val _uiState = MutableStateFlow(
        XmlImportState(
            capabilities = converterEngine.getCapabilities(),
            shizukuStatus = shizukuManager.checkStatus(),
            activityLogs = listOf(
                createLog(
                    level = LogLevel.INFO,
                    source = "System",
                    message = "AM2DPC Stage 3 siap. Impor XML melalui SAF serta parser & rekonstruksi timeline lokal aktif."
                )
            )
        )
    )
    val uiState: StateFlow<XmlImportState> = _uiState.asStateFlow()

    init {
        restorePersistedFileIfAvailable()
    }

    fun restorePersistedFileIfAvailable() {
        val savedUri = uriStorageManager.getLastSelectedUri() ?: return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    status = XmlImportStatus.READING_FILE,
                    statusDetail = "Memeriksa kembali file XML yang tersimpan sebelumnya...",
                    isLoading = true,
                    errorMessage = null
                )
            }
            appendLog(LogLevel.INFO, "URIStore", "Mencoba memulihkan URI tersimpan: $savedUri")
            importAndValidateUri(uri = savedUri, isRestoreAttempt = true)
        }
    }

    fun onPickerLaunching() {
        val current = _uiState.value
        statusBeforePicker = current.status
        detailBeforePicker = current.statusDetail
        _uiState.update { state ->
            state.copy(
                status = XmlImportStatus.PICKING_FILE,
                statusDetail = "Membuka pemilih dokumen Android...",
                errorMessage = null
            )
        }
        appendLog(LogLevel.INFO, "SAF", "Membuka file picker Android (OpenDocument).")
    }

    fun onPickerCancelled() {
        _uiState.update { state ->
            state.copy(
                status = if (state.selectedFile == null) XmlImportStatus.NO_FILE else statusBeforePicker,
                statusDetail = if (state.selectedFile == null) {
                    "Pemilihan file dibatalkan. Belum ada file XML dipilih."
                } else {
                    detailBeforePicker
                }
            )
        }
        appendLog(LogLevel.INFO, "SAF", "Pemilihan file dibatalkan oleh pengguna.")
    }

    fun onDocumentPicked(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    status = XmlImportStatus.READING_FILE,
                    statusDetail = "Membaca metadata dan memvalidasi isi XML secara streaming...",
                    isLoading = true,
                    errorMessage = null,
                    hasAnalyzed = false,
                    projectInfo = null,
                    projectTimeline = null
                )
            }
            importAndValidateUri(uri = uri, isRestoreAttempt = false)
        }
    }

    private suspend fun importAndValidateUri(uri: Uri, isRestoreAttempt: Boolean) {
        val outcome = withContext(ioDispatcher) {
            val hasPersisted = if (isRestoreAttempt) {
                uriStorageManager.hasPersistedReadPermission(contentResolver, uri)
            } else {
                uriStorageManager.takePersistableReadPermission(contentResolver, uri)
            }

            if (!isRestoreAttempt) {
                uriStorageManager.saveLastSelectedUri(uri)
            }

            val metadata = metadataReader.readMetadata(contentResolver, uri)
            val validation = xmlValidator.validate(
                contentResolver = contentResolver,
                uri = uri,
                knownSizeBytes = metadata.sizeBytes
            )
            Triple(hasPersisted, metadata, validation)
        }

        val (hasPersisted, metadata, validation) = outcome

        when (validation) {
            is XmlValidationResult.ValidAlightMotion -> {
                val file = SelectedXmlFile(
                    uri = uri,
                    name = metadata.name,
                    sizeBytes = metadata.sizeBytes,
                    mimeType = metadata.mimeType,
                    lastModified = metadata.lastModified,
                    isValidXml = true,
                    validationMessage = validation.message,
                    isPersistedPermission = hasPersisted
                )

                val permissionLabel = if (hasPersisted) "izin persistable aktif" else "akses sementara"
                appendLog(
                    LogLevel.SUCCESS,
                    "Validator",
                    "${if (isRestoreAttempt) "Dipulihkan" else "Divalidasi"}: ${file.name} (${XmlFileMetadataReader.formatFileSize(file.sizeBytes)}, MIME: ${file.mimeType ?: "tidak diketahui"}, $permissionLabel). Root: <${validation.rootTag}>."
                )

                _uiState.update { state ->
                    state.copy(
                        selectedFile = file,
                        status = XmlImportStatus.VALIDATION_SUCCESS,
                        statusDetail = "XML Alight Motion tervalidasi. Tekan tombol \"Analisis XML\" untuk memeriksa struktur project.",
                        errorMessage = null,
                        isLoading = false,
                        hasAnalyzed = false,
                        isRestoredFromSavedUri = isRestoreAttempt,
                        projectInfo = null,
                        projectTimeline = null
                    )
                }
            }

            is XmlValidationResult.UnrecognizedFormat -> {
                val file = SelectedXmlFile(
                    uri = uri,
                    name = metadata.name,
                    sizeBytes = metadata.sizeBytes,
                    mimeType = metadata.mimeType,
                    lastModified = metadata.lastModified,
                    isValidXml = false,
                    validationMessage = validation.message,
                    isPersistedPermission = hasPersisted
                )
                appendLog(
                    LogLevel.WARNING,
                    "Validator",
                    "${validation.message} (root <${validation.rootTag}> pada ${file.name})."
                )

                _uiState.update { state ->
                    state.copy(
                        selectedFile = file,
                        status = XmlImportStatus.UNRECOGNIZED_FORMAT,
                        statusDetail = validation.message,
                        errorMessage = validation.message,
                        isLoading = false,
                        hasAnalyzed = false,
                        isRestoredFromSavedUri = isRestoreAttempt,
                        projectInfo = null,
                        projectTimeline = null
                    )
                }
            }

            is XmlValidationResult.InvalidXml -> {
                val file = SelectedXmlFile(
                    uri = uri,
                    name = metadata.name,
                    sizeBytes = metadata.sizeBytes,
                    mimeType = metadata.mimeType,
                    lastModified = metadata.lastModified,
                    isValidXml = false,
                    validationMessage = validation.userMessage,
                    isPersistedPermission = hasPersisted
                )
                appendLog(
                    LogLevel.ERROR,
                    "Validator",
                    "Validasi gagal (${file.name}): ${validation.debugDetail}"
                )

                _uiState.update { state ->
                    state.copy(
                        selectedFile = file,
                        status = XmlImportStatus.INVALID_XML,
                        statusDetail = validation.userMessage,
                        errorMessage = validation.userMessage,
                        isLoading = false,
                        hasAnalyzed = false,
                        isRestoredFromSavedUri = isRestoreAttempt,
                        projectInfo = null,
                        projectTimeline = null
                    )
                }
            }

            is XmlValidationResult.ReadFailure -> {
                if (isRestoreAttempt) {
                    uriStorageManager.clearLastSelectedUri()
                }
                val userMsg = if (isRestoreAttempt) {
                    "File atau izin URI yang tersimpan sebelumnya tidak lagi tersedia. Silakan pilih file XML kembali."
                } else {
                    validation.userMessage
                }

                appendLog(
                    LogLevel.ERROR,
                    if (isRestoreAttempt) "URIStore" else "FileReader",
                    "$userMsg Detail: ${validation.debugDetail}"
                )

                _uiState.update { state ->
                    state.copy(
                        selectedFile = if (isRestoreAttempt) null else SelectedXmlFile(
                            uri = uri,
                            name = metadata.name,
                            sizeBytes = metadata.sizeBytes,
                            mimeType = metadata.mimeType,
                            lastModified = metadata.lastModified,
                            isValidXml = false,
                            validationMessage = userMsg,
                            isPersistedPermission = hasPersisted
                        ),
                        status = XmlImportStatus.READ_FAILED,
                        statusDetail = userMsg,
                        errorMessage = userMsg,
                        isLoading = false,
                        hasAnalyzed = false,
                        isRestoredFromSavedUri = false,
                        projectInfo = null,
                        projectTimeline = null
                    )
                }
            }
        }
    }

    fun onAnalyzeXmlClicked() {
        val currentFile = _uiState.value.selectedFile
        if (currentFile == null || !currentFile.isValidXml) {
            appendLog(
                LogLevel.WARNING,
                "Analyzer",
                "Analisis dibatalkan: pilih file XML Alight Motion yang valid terlebih dahulu."
            )
            return
        }

        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    status = XmlImportStatus.READING_FILE,
                    statusDetail = "Memparsing XML Alight Motion & merekonstruksi struktur timeline...",
                    isLoading = true,
                    errorMessage = null
                )
            }
            appendLog(LogLevel.INFO, "Analyzer", "Memulai parsing penuh & rekonstruksi timeline untuk ${currentFile.name}.")

            val parseOutcome = withContext(ioDispatcher) {
                runCatching {
                    contentResolver.openInputStream(currentFile.uri)?.use { stream ->
                        xmlParser.parseDetailed(stream, fallbackTitle = null)
                    } ?: DetailedXmlParseResult.Error(
                        reason = "Gagal membuka berkas",
                        detail = "Aliran berkas tidak tersedia atau izin akses telah berakhir."
                    )
                }.getOrElse { throwable ->
                    DetailedXmlParseResult.Error(
                        reason = "Gagal membaca file XML",
                        detail = throwable.message ?: "Terjadi kesalahan saat membaca berkas."
                    )
                }
            }

            when (parseOutcome) {
                is DetailedXmlParseResult.Success -> {
                    val project = parseOutcome.project
                    val timeline = parseOutcome.timeline
                    val info = ImportedProjectInfo(
                        projectName = timeline.title,
                        rootTagName = timeline.rootTagName,
                        layerCount = timeline.totalLayers,
                        durationMs = timeline.durationMs,
                        isDurationDerived = timeline.isDurationDerived,
                        canvasWidth = timeline.canvasSize?.width,
                        canvasHeight = timeline.canvasSize?.height,
                        fps = timeline.fps,
                        totalKeyframes = timeline.totalKeyframes,
                        totalEffects = timeline.totalEffects,
                        layers = project.layers,
                        warnings = timeline.warnings,
                        parseStatus = timeline.parseStatus,
                        sourceAppVersion = timeline.sourceAppVersion,
                        layerTypeCounts = timeline.layerTypeCounts()
                    )

                    appendLog(
                        LogLevel.SUCCESS,
                        "Timeline",
                        "Rekonstruksi selesai (${timeline.parseStatus.label}): nama=${timeline.title ?: "Belum terdeteksi"}, " +
                            "layer=${timeline.totalLayers}, track=${timeline.tracks.size}, " +
                            "overlap=${timeline.overlaps.size}, keyframe=${timeline.totalKeyframes}, " +
                            "efek=${timeline.totalEffects}, media=${timeline.mediaReferences.size}."
                    )
                    timeline.warnings.forEach { warning ->
                        appendLog(LogLevel.WARNING, "Analyzer", warning)
                    }

                    _uiState.update { state ->
                        state.copy(
                            status = XmlImportStatus.VALIDATION_SUCCESS,
                            statusDetail = "Rekonstruksi timeline selesai (${timeline.totalLayers} layer, status: ${timeline.parseStatus.label}). Buka Timeline Analyzer untuk melihat detail.",
                            isLoading = false,
                            hasAnalyzed = true,
                            errorMessage = null,
                            projectInfo = info,
                            projectTimeline = timeline
                        )
                    }
                }

                is DetailedXmlParseResult.Unsupported -> {
                    appendLog(
                        LogLevel.WARNING,
                        "Analyzer",
                        "${parseOutcome.reason}: ${parseOutcome.detail}"
                    )
                    _uiState.update { state ->
                        state.copy(
                            status = XmlImportStatus.UNRECOGNIZED_FORMAT,
                            statusDetail = parseOutcome.detail,
                            errorMessage = parseOutcome.reason,
                            isLoading = false,
                            hasAnalyzed = false,
                            projectInfo = null,
                            projectTimeline = null
                        )
                    }
                }

                is DetailedXmlParseResult.Error -> {
                    appendLog(
                        LogLevel.ERROR,
                        "Analyzer",
                        "${parseOutcome.reason}: ${parseOutcome.detail}"
                    )
                    _uiState.update { state ->
                        state.copy(
                            status = XmlImportStatus.READ_FAILED,
                            statusDetail = "Gagal menganalisis berkas XML. Pastikan file valid dan masih tersedia.",
                            errorMessage = "${parseOutcome.reason}: ${parseOutcome.detail}",
                            isLoading = false,
                            hasAnalyzed = false,
                            projectInfo = null,
                            projectTimeline = null
                        )
                    }
                }
            }
        }
    }

    fun onConvertNotSupportedClicked() {
        appendLog(
            LogLevel.WARNING,
            "Converter",
            "Convert ke CapCut belum didukung pada Stage 3 (AM2DPC). Fokus tahap ini adalah XML Parser & Timeline Reconstruction."
        )
    }

    fun clearActivityLogs() {
        _uiState.update { state ->
            state.copy(
                activityLogs = listOf(
                    createLog(
                        level = LogLevel.INFO,
                        source = "System",
                        message = "Log aktivitas dibersihkan."
                    )
                )
            )
        }
    }

    private fun appendLog(level: LogLevel, source: String, message: String) {
        val entry = createLog(level, source, message)
        _uiState.update { state ->
            state.copy(activityLogs = (state.activityLogs + entry).takeLast(100))
        }
    }

    private fun createLog(level: LogLevel, source: String, message: String): ActivityLogEntry {
        return ActivityLogEntry(
            id = nextLogId++,
            timestamp = FormatUtils.currentTimestamp(),
            level = level,
            source = source,
            message = message
        )
    }
}
