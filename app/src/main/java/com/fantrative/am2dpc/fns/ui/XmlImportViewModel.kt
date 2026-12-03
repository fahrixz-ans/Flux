package com.fantrative.am2dpc.fns.ui

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fantrative.am2dpc.fns.converter.ConverterEngine
import com.fantrative.am2dpc.fns.importer.AlightMotionXmlValidator
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.importer.XmlUriStorageManager
import com.fantrative.am2dpc.fns.importer.XmlValidationResult
import com.fantrative.am2dpc.fns.media.AndroidMediaUriInspector
import com.fantrative.am2dpc.fns.media.MediaDiscoveryResolver
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.media.MediaMappingStore
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.media.SharedPreferencesMediaMappingRepository
import com.fantrative.am2dpc.fns.model.ActivityLogEntry
import com.fantrative.am2dpc.fns.model.LogLevel
import com.fantrative.am2dpc.fns.model.MediaReferenceStatus
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.SelectedXmlFile
import com.fantrative.am2dpc.fns.parser.AlightMotionXmlParser
import com.fantrative.am2dpc.fns.parser.DetailedXmlParseResult
import com.fantrative.am2dpc.fns.shizuku.ShizukuManager
import com.fantrative.am2dpc.fns.validator.ProjectValidator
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
    private val mediaMappingStore: MediaMappingStore,
    private val mediaDiscoveryResolver: MediaDiscoveryResolver,
    private val projectValidator: ProjectValidator,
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
        mediaMappingStore = SharedPreferencesMediaMappingRepository(application),
        mediaDiscoveryResolver = MediaDiscoveryResolver(
            uriInspector = AndroidMediaUriInspector(application)
        ),
        projectValidator = ProjectValidator(),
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
                    message = "AM2DPC Stage 5 siap. Impor XML SAF, Timeline Analyzer, Media Relinker, Audio Extractor, Basic Preview, dan Video Export MP4 aktif."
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
                    projectTimeline = null,
                    mediaItems = emptyList(),
                    relinkSummary = RelinkSummary(),
                    validationReport = null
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
                        projectTimeline = null,
                        mediaItems = emptyList(),
                        relinkSummary = RelinkSummary(),
                        validationReport = null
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
                        projectTimeline = null,
                        mediaItems = emptyList(),
                        relinkSummary = RelinkSummary(),
                        validationReport = null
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
                        projectTimeline = null,
                        mediaItems = emptyList(),
                        relinkSummary = RelinkSummary(),
                        validationReport = null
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
                        projectTimeline = null,
                        mediaItems = emptyList(),
                        relinkSummary = RelinkSummary(),
                        validationReport = null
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
                    statusDetail = "Memparsing XML, memeriksa aksesibilitas media, dan memvalidasi project...",
                    isLoading = true,
                    errorMessage = null
                )
            }
            appendLog(LogLevel.INFO, "Analyzer", "Memulai parsing penuh, media discovery, dan validasi untuk ${currentFile.name}.")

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
                    val parsedTimeline = parseOutcome.timeline

                    val (discoveredMedia, syncedTimeline, report) = withContext(ioDispatcher) {
                        val media = mediaDiscoveryResolver.discoverAndVerify(parsedTimeline, mediaMappingStore)
                        val timelineWithMedia = syncTimelineMediaStatus(parsedTimeline, media)
                        val validationReport = projectValidator.validate(timelineWithMedia, media)
                        Triple(media, timelineWithMedia, validationReport)
                    }

                    val relinkSummary = RelinkSummary.fromItems(discoveredMedia)
                    val info = ImportedProjectInfo(
                        projectName = syncedTimeline.title,
                        rootTagName = syncedTimeline.rootTagName,
                        layerCount = syncedTimeline.totalLayers,
                        durationMs = syncedTimeline.durationMs,
                        isDurationDerived = syncedTimeline.isDurationDerived,
                        canvasWidth = syncedTimeline.canvasSize?.width,
                        canvasHeight = syncedTimeline.canvasSize?.height,
                        fps = syncedTimeline.fps,
                        totalKeyframes = syncedTimeline.totalKeyframes,
                        totalEffects = syncedTimeline.totalEffects,
                        layers = project.layers,
                        warnings = syncedTimeline.warnings,
                        parseStatus = syncedTimeline.parseStatus,
                        sourceAppVersion = syncedTimeline.sourceAppVersion,
                        layerTypeCounts = syncedTimeline.layerTypeCounts(),
                        unknownXmlNodeCount = syncedTimeline.totalUnknownNodes
                    )

                    appendLog(
                        LogLevel.SUCCESS,
                        "Timeline",
                        "Rekonstruksi selesai (${syncedTimeline.parseStatus.label}): nama=${syncedTimeline.title ?: "Belum terdeteksi"}, " +
                            "layer=${syncedTimeline.totalLayers}, keyframe=${syncedTimeline.totalKeyframes}, " +
                            "efek=${syncedTimeline.totalEffects}, media=${discoveredMedia.size} " +
                            "(resolved=${relinkSummary.resolvedCount}, perlu relink=${relinkSummary.unresolvedCount}), " +
                            "validasi=${report.status.label}."
                    )
                    syncedTimeline.warnings.forEach { warning ->
                        appendLog(LogLevel.WARNING, "Analyzer", warning)
                    }

                    _uiState.update { state ->
                        state.copy(
                            status = XmlImportStatus.VALIDATION_SUCCESS,
                            statusDetail = "Analisis selesai (${syncedTimeline.totalLayers} layer · ${report.status.label}). " +
                                if (relinkSummary.unresolvedCount > 0) {
                                    "${relinkSummary.unresolvedCount} media perlu ditautkan ulang di Media Relinker."
                                } else {
                                    "Semua media terverifikasi."
                                },
                            isLoading = false,
                            hasAnalyzed = true,
                            errorMessage = null,
                            projectInfo = info,
                            projectTimeline = syncedTimeline,
                            mediaItems = discoveredMedia,
                            relinkSummary = relinkSummary,
                            validationReport = report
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
                            projectTimeline = null,
                            mediaItems = emptyList(),
                            relinkSummary = RelinkSummary(),
                            validationReport = null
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
                            projectTimeline = null,
                            mediaItems = emptyList(),
                            relinkSummary = RelinkSummary(),
                            validationReport = null
                        )
                    }
                }
            }
        }
    }

    fun relinkSingleMedia(mediaKey: String, selectedUri: Uri) {
        val currentState = _uiState.value
        val targetItem = currentState.mediaItems.firstOrNull { it.mediaKey == mediaKey } ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(isMediaProcessing = true) }

            val inspected = withContext(ioDispatcher) {
                mediaDiscoveryResolver.validateRelinkSelection(
                    uriString = selectedUri.toString(),
                    expectedType = targetItem.mediaType,
                    takePersistablePermission = true
                )
            }

            if (!inspected.isReadable) {
                appendLog(
                    LogLevel.WARNING,
                    "Relinker",
                    "Relink \"${targetItem.displayName}\" ditolak: ${inspected.detail}"
                )
                val updatedItems = withContext(ioDispatcher) {
                    currentState.mediaItems.map { item ->
                        if (item.mediaKey == mediaKey) {
                            mediaDiscoveryResolver.applyRelinkToItem(item, inspected, mediaMappingStore)
                        } else {
                            item
                        }
                    }
                }
                applyUpdatedMediaState(updatedItems, statusMessage = inspected.detail)
                return@launch
            }

            val updatedItems = withContext(ioDispatcher) {
                currentState.mediaItems.map { item ->
                    if (item.mediaKey == mediaKey) {
                        mediaDiscoveryResolver.applyRelinkToItem(item, inspected, mediaMappingStore)
                    } else {
                        item
                    }
                }
            }

            appendLog(
                LogLevel.SUCCESS,
                "Relinker",
                "Media \"${targetItem.displayName}\" ditautkan ulang ke \"${inspected.displayName ?: inspected.uriString}\"."
            )
            applyUpdatedMediaState(
                updatedItems,
                statusMessage = "Relink berhasil untuk ${targetItem.displayName}."
            )
        }
    }

    fun relinkMultipleMedia(selectedUris: List<Uri>) {
        if (selectedUris.isEmpty()) return
        val currentItems = _uiState.value.mediaItems
        if (currentItems.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isMediaProcessing = true) }

            val (matches, updatedItems) = withContext(ioDispatcher) {
                val uriStrings = selectedUris.map { it.toString() }
                val foundMatches = mediaDiscoveryResolver.findBatchMatches(currentItems, uriStrings)
                val matchByKey = foundMatches.associateBy { it.mediaItem.mediaKey }
                val nextList = currentItems.map { item ->
                    val candidate = matchByKey[item.mediaKey]
                    if (candidate != null) {
                        mediaDiscoveryResolver.applyRelinkToItem(
                            item = item,
                            inspected = candidate.inspectedUri,
                            mappingStore = mediaMappingStore
                        )
                    } else {
                        item
                    }
                }
                foundMatches to nextList
            }

            if (matches.isEmpty()) {
                appendLog(
                    LogLevel.WARNING,
                    "Relinker",
                    "Relink All: ${selectedUris.size} file dipilih, tetapi belum ada nama/tipe file yang cocok dengan media yang hilang."
                )
                _uiState.update { state ->
                    state.copy(
                        isMediaProcessing = false,
                        statusDetail = "Belum ada kecocokan otomatis dari ${selectedUris.size} file terpilih. Gunakan Relink manual per item."
                    )
                }
            } else {
                appendLog(
                    LogLevel.SUCCESS,
                    "Relinker",
                    "Relink All menautkan ulang ${matches.size} dari ${selectedUris.size} berkas terpilih."
                )
                applyUpdatedMediaState(
                    updatedItems,
                    statusMessage = "Relink All berhasil menautkan ${matches.size} media."
                )
            }
        }
    }

    fun clearMediaMapping(mediaKey: String) {
        val currentTimeline = _uiState.value.projectTimeline ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isMediaProcessing = true) }
            val updatedItems = withContext(ioDispatcher) {
                mediaMappingStore.removeMapping(mediaKey)
                mediaDiscoveryResolver.discoverAndVerify(currentTimeline, mediaMappingStore)
            }
            appendLog(LogLevel.INFO, "Relinker", "Mapping relink direset untuk $mediaKey.")
            applyUpdatedMediaState(updatedItems, statusMessage = "Mapping relink dihapus dan status media diverifikasi ulang.")
        }
    }

    fun refreshMediaStatuses() {
        val currentTimeline = _uiState.value.projectTimeline ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isMediaProcessing = true) }
            val updatedItems = withContext(ioDispatcher) {
                mediaDiscoveryResolver.discoverAndVerify(currentTimeline, mediaMappingStore)
            }
            appendLog(LogLevel.INFO, "Relinker", "Status aksesibilitas ${updatedItems.size} media diverifikasi ulang.")
            applyUpdatedMediaState(updatedItems, statusMessage = "Verifikasi ulang status media selesai.")
        }
    }

    private suspend fun applyUpdatedMediaState(
        updatedItems: List<MediaItemState>,
        statusMessage: String
    ) {
        val currentTimeline = _uiState.value.projectTimeline
        val (syncedTimeline, report) = withContext(ioDispatcher) {
            val timeline = currentTimeline?.let { syncTimelineMediaStatus(it, updatedItems) }
            val validation = projectValidator.validate(timeline, updatedItems)
            timeline to validation
        }
        val summary = RelinkSummary.fromItems(updatedItems)

        _uiState.update { state ->
            state.copy(
                isMediaProcessing = false,
                projectTimeline = syncedTimeline,
                mediaItems = updatedItems,
                relinkSummary = summary,
                validationReport = report,
                statusDetail = statusMessage
            )
        }
    }

    private fun syncTimelineMediaStatus(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>
    ): ProjectTimeline {
        if (mediaItems.isEmpty()) return timeline
        val byKey = mediaItems.associateBy { it.mediaKey }

        val updatedRefs = timeline.mediaReferences.map { ref ->
            val key = MediaDiscoveryResolver.buildStableMediaKey(ref)
            val state = byKey[key] ?: return@map ref
            val mappedStatus = when {
                state.status.isResolved -> MediaReferenceStatus.REFERENCED
                state.status.name == "UNSUPPORTED" -> MediaReferenceStatus.UNRESOLVED
                else -> MediaReferenceStatus.MISSING
            }
            ref.copy(
                sourceUriOrPath = state.activeUri ?: ref.sourceUriOrPath,
                fileName = state.relinkedFileName ?: state.originalFileName ?: ref.fileName,
                mimeType = state.mimeType ?: ref.mimeType,
                status = mappedStatus,
                statusDetail = state.statusDetail
            )
        }

        val updatedLayers = timeline.layers.map { layer ->
            val ref = layer.mediaReference ?: return@map layer
            val key = MediaDiscoveryResolver.buildStableMediaKey(ref)
            val state = byKey[key] ?: return@map layer
            val mappedStatus = when {
                state.status.isResolved -> MediaReferenceStatus.REFERENCED
                state.status.name == "UNSUPPORTED" -> MediaReferenceStatus.UNRESOLVED
                else -> MediaReferenceStatus.MISSING
            }
            layer.copy(
                mediaReference = ref.copy(
                    sourceUriOrPath = state.activeUri ?: ref.sourceUriOrPath,
                    fileName = state.relinkedFileName ?: state.originalFileName ?: ref.fileName,
                    mimeType = state.mimeType ?: ref.mimeType,
                    status = mappedStatus,
                    statusDetail = state.statusDetail
                )
            )
        }

        return timeline.copy(
            mediaReferences = updatedRefs,
            layers = updatedLayers
        )
    }

    fun onConvertNotSupportedClicked() {
        appendLog(
            LogLevel.WARNING,
            "Converter",
            "Convert ke CapCut belum didukung pada Stage 5 (AM2DPC). Gunakan Basic Project Preview & Export Video MP4 untuk meninjau hasil saat ini."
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
