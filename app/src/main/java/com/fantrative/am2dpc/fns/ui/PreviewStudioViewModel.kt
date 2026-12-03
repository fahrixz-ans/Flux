package com.fantrative.am2dpc.fns.ui

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fantrative.am2dpc.fns.audio.AndroidAudioExtractor
import com.fantrative.am2dpc.fns.audio.AudioExtractionHelper
import com.fantrative.am2dpc.fns.audio.AudioExtractionProgress
import com.fantrative.am2dpc.fns.audio.AudioExtractionResult
import com.fantrative.am2dpc.fns.audio.AudioTimelineController
import com.fantrative.am2dpc.fns.audio.AudioTrackItem
import com.fantrative.am2dpc.fns.audio.WaveformExtractionResult
import com.fantrative.am2dpc.fns.audio.WaveformExtractor
import com.fantrative.am2dpc.fns.audio.WaveformStatus
import com.fantrative.am2dpc.fns.export.AndroidVideoExporter
import com.fantrative.am2dpc.fns.export.ExportFpsPreset
import com.fantrative.am2dpc.fns.export.ExportQualityPreset
import com.fantrative.am2dpc.fns.export.ExportResolutionPreset
import com.fantrative.am2dpc.fns.export.VideoEncoderCheck
import com.fantrative.am2dpc.fns.export.VideoExportPlan
import com.fantrative.am2dpc.fns.export.VideoExportPlanner
import com.fantrative.am2dpc.fns.export.VideoExportProgress
import com.fantrative.am2dpc.fns.export.VideoExportResult
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.importer.XmlUriStorageManager
import com.fantrative.am2dpc.fns.media.AndroidMediaUriInspector
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.playback.PlaybackEngine
import com.fantrative.am2dpc.fns.playback.PlaybackState
import com.fantrative.am2dpc.fns.preview.AdaptiveQualityController
import com.fantrative.am2dpc.fns.preview.EvaluatedProjectFrame
import com.fantrative.am2dpc.fns.preview.KeyframeInterpolator
import com.fantrative.am2dpc.fns.preview.MediaRenderCache
import com.fantrative.am2dpc.fns.preview.RenderResolution
import com.fantrative.am2dpc.fns.preview.TimelineFrameRenderer
import com.fantrative.am2dpc.fns.preview.UnsupportedFeatureNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AudioExtractionUiState(
    val sourceUri: Uri? = null,
    val sourceFileName: String? = null,
    val sourceSizeBytes: Long? = null,
    val sourceMimeType: String? = null,
    val sourceDurationMs: Long? = null,
    val outputFileName: String = "am2dpc_audio.m4a",
    val isExtracting: Boolean = false,
    val progress: AudioExtractionProgress? = null,
    val result: AudioExtractionResult? = null,
    val isPreviewPlayingAudio: Boolean = false,
    val addedToTimelineMessage: String? = null
)

data class VideoExportUiState(
    val isSheetVisible: Boolean = false,
    val resolution: ExportResolutionPreset = ExportResolutionPreset.P720,
    val fps: ExportFpsPreset = ExportFpsPreset.FPS_30,
    val quality: ExportQualityPreset = ExportQualityPreset.MEDIUM,
    val plan: VideoExportPlan? = null,
    val encoderCheck: VideoEncoderCheck? = null,
    val preExportWarnings: List<UnsupportedFeatureNotice> = emptyList(),
    val isExporting: Boolean = false,
    val progress: VideoExportProgress? = null,
    val result: VideoExportResult? = null
)

class PreviewStudioViewModel(
    application: Application
) : AndroidViewModel(application) {

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(PreviewStudioViewModel::class.java)) {
                return PreviewStudioViewModel(application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }

    private val appContext = application.applicationContext
    private val metadataReader = XmlFileMetadataReader()
    private val uriStorageManager = XmlUriStorageManager(appContext)
    private val mediaInspector = AndroidMediaUriInspector(appContext, metadataReader, uriStorageManager)
    private val audioExtractor = AndroidAudioExtractor(appContext, metadataReader)
    private val videoExporter = AndroidVideoExporter(appContext)
    private val frameRenderer = TimelineFrameRenderer()
    private val mediaCache = MediaRenderCache(appContext)
    private val qualityController = AdaptiveQualityController.fromContext(appContext)
    private val playbackEngine = PlaybackEngine(appContext, viewModelScope)

    private val _timeline = MutableStateFlow<ProjectTimeline?>(null)
    val timeline: StateFlow<ProjectTimeline?> = _timeline.asStateFlow()

    private val _mediaItems = MutableStateFlow<List<MediaItemState>>(emptyList())

    private val _audioTracks = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrackItem>> = _audioTracks.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = playbackEngine.state

    private val _selectedLayerKey = MutableStateFlow<String?>(null)
    val selectedLayerKey: StateFlow<String?> = _selectedLayerKey.asStateFlow()

    private val _evaluatedFrame = MutableStateFlow<EvaluatedProjectFrame?>(null)
    val evaluatedFrame: StateFlow<EvaluatedProjectFrame?> = _evaluatedFrame.asStateFlow()

    private val _previewBitmap = MutableStateFlow<ImageBitmap?>(null)
    val previewBitmap: StateFlow<ImageBitmap?> = _previewBitmap.asStateFlow()

    private val _renderResolution = MutableStateFlow(qualityController.computePreviewResolution(1080, 1920))
    val renderResolution: StateFlow<RenderResolution> = _renderResolution.asStateFlow()

    private val _projectNotices = MutableStateFlow<List<UnsupportedFeatureNotice>>(emptyList())
    val projectNotices: StateFlow<List<UnsupportedFeatureNotice>> = _projectNotices.asStateFlow()

    private val _audioExtractionState = MutableStateFlow(AudioExtractionUiState())
    val audioExtractionState: StateFlow<AudioExtractionUiState> = _audioExtractionState.asStateFlow()

    private val _exportState = MutableStateFlow(VideoExportUiState())
    val exportState: StateFlow<VideoExportUiState> = _exportState.asStateFlow()

    private var loadedProjectFingerprint: String? = null
    private var extractionJob: Job? = null
    private var exportJob: Job? = null
    private var previewAudioPlayer: MediaPlayer? = null

    // Double-buffered preview Bitmaps so Compose detects frame changes without per-frame allocation
    private var backBitmapA: Bitmap? = null
    private var backBitmapB: Bitmap? = null
    private var useBufferA = true

    init {
        observePlaybackRendering()
    }

    fun bindProject(
        newTimeline: ProjectTimeline?,
        newMediaItems: List<MediaItemState>
    ) {
        if (newTimeline == null) {
            _timeline.value = null
            _mediaItems.value = emptyList()
            _audioTracks.value = emptyList()
            _evaluatedFrame.value = null
            _projectNotices.value = emptyList()
            loadedProjectFingerprint = null
            playbackEngine.configureProject(0L, 30, emptyList())
            return
        }

        val fingerprint = "${newTimeline.title}|${newTimeline.durationMs}|${newTimeline.layers.size}|${newTimeline.fps}"
        val mediaFingerprintChanged = _mediaItems.value != newMediaItems
        val isNewProject = fingerprint != loadedProjectFingerprint

        _timeline.value = newTimeline
        _mediaItems.value = newMediaItems
        _projectNotices.value = KeyframeInterpolator.collectProjectNotices(newTimeline, newMediaItems)

        if (isNewProject) {
            loadedProjectFingerprint = fingerprint
            qualityController.resetToInitial()
            val canvasW = newTimeline.canvasSize?.width ?: 1080
            val canvasH = newTimeline.canvasSize?.height ?: 1920
            _renderResolution.value = qualityController.computePreviewResolution(canvasW, canvasH)
            _selectedLayerKey.value = newTimeline.layers.firstOrNull()?.internalKey

            val initialTracks = AudioTimelineController.buildInitialTracks(newTimeline, newMediaItems)
            _audioTracks.value = initialTracks
            playbackEngine.configureProject(
                durationMs = (newTimeline.durationMs ?: 0L).coerceAtLeast(1000L),
                fps = (newTimeline.fps ?: 30).coerceIn(15, 60),
                audioTracks = initialTracks
            )
            loadMissingWaveforms(initialTracks)
        } else if (mediaFingerprintChanged) {
            val refreshed = syncAudioTrackMediaAvailability(_audioTracks.value, newTimeline, newMediaItems)
            _audioTracks.value = refreshed
            playbackEngine.updateAudioTracks(refreshed)
            loadMissingWaveforms(refreshed)
        }

        refreshExportPlan()
        renderFrameAt(playbackState.value.currentPositionMs)
    }

    private fun syncAudioTrackMediaAvailability(
        existing: List<AudioTrackItem>,
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>
    ): List<AudioTrackItem> {
        val rebuiltByLayer = AudioTimelineController.buildInitialTracks(timeline, mediaItems)
            .associateBy { it.sourceLayerKey }
        return existing.map { track ->
            val updatedFromXml = track.sourceLayerKey?.let { rebuiltByLayer[it] } ?: return@map track
            val becameAccessible = !track.isAccessible && updatedFromXml.isAccessible
            track.copy(
                sourceUri = updatedFromXml.sourceUri,
                mimeType = updatedFromXml.mimeType,
                sourceDurationMs = updatedFromXml.sourceDurationMs ?: track.sourceDurationMs,
                isAccessible = updatedFromXml.isAccessible,
                availabilityNote = updatedFromXml.availabilityNote,
                waveformStatus = when {
                    !updatedFromXml.isAccessible -> WaveformStatus.UNAVAILABLE
                    becameAccessible -> WaveformStatus.UNLOADED
                    else -> track.waveformStatus
                },
                waveformPeaks = if (updatedFromXml.isAccessible) track.waveformPeaks else emptyList(),
                waveformNote = if (becameAccessible) null else updatedFromXml.waveformNote
            )
        }
    }

    private fun observePlaybackRendering() {
        viewModelScope.launch {
            combine(
                playbackEngine.state,
                _timeline,
                _selectedLayerKey,
                _renderResolution
            ) { playState, tl, selKey, res ->
                Triple(playState.currentPositionMs, tl, selKey to res)
            }
                .distinctUntilChanged()
                .collectLatest { (posMs, tl, selAndRes) ->
                    if (tl != null) {
                        renderFrameInternal(tl, posMs, selAndRes.first, selAndRes.second)
                    }
                }
        }
    }

    fun renderFrameAt(positionMs: Long) {
        val tl = _timeline.value ?: return
        val res = _renderResolution.value
        val sel = _selectedLayerKey.value
        viewModelScope.launch {
            renderFrameInternal(tl, positionMs, sel, res)
        }
    }

    private suspend fun renderFrameInternal(
        timeline: ProjectTimeline,
        timeMs: Long,
        selectedLayerKey: String?,
        resolution: RenderResolution
    ) {
        val items = _mediaItems.value
        val startNs = SystemClock.elapsedRealtimeNanos()
        val (evaluated, renderedBitmap) = withContext(Dispatchers.Default) {
            val eval = KeyframeInterpolator.evaluateFrame(timeline, items, timeMs)
            val targetBmp = acquireBackBuffer(resolution.width, resolution.height)
            frameRenderer.renderFrame(
                frame = eval,
                targetBitmap = targetBmp,
                mediaCache = mediaCache,
                isExport = false,
                selectedLayerKey = selectedLayerKey
            )
            eval to targetBmp.asImageBitmap()
        }
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
        _evaluatedFrame.value = evaluated
        _previewBitmap.value = renderedBitmap

        if (playbackState.value.isPlaying && qualityController.recordFrameRenderTime(elapsedMs)) {
            _renderResolution.value = qualityController.computePreviewResolution(
                evaluated.canvasWidth,
                evaluated.canvasHeight
            )
        }
    }

    @Synchronized
    private fun acquireBackBuffer(w: Int, h: Int): Bitmap {
        val safeW = w.coerceAtLeast(16)
        val safeH = h.coerceAtLeast(16)
        if (backBitmapA?.width != safeW || backBitmapA?.height != safeH || backBitmapA?.isRecycled == true) {
            backBitmapA?.recycle()
            backBitmapA = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        }
        if (backBitmapB?.width != safeW || backBitmapB?.height != safeH || backBitmapB?.isRecycled == true) {
            backBitmapB?.recycle()
            backBitmapB = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        }
        val chosen = if (useBufferA) backBitmapA!! else backBitmapB!!
        useBufferA = !useBufferA
        return chosen
    }

    // Playback Controls
    fun togglePlayPause() = playbackEngine.togglePlayPause()
    fun pausePlayback() = playbackEngine.pause()
    fun seekTo(positionMs: Long) = playbackEngine.seekTo(positionMs)
    fun scrubTo(positionMs: Long) = playbackEngine.scrubTo(positionMs)
    fun stepByFrames(deltaFrames: Int) = playbackEngine.stepByFrames(deltaFrames)
    fun selectLayer(layerKey: String?) {
        _selectedLayerKey.value = layerKey
    }

    // Audio Timeline Operations
    fun addAudioFromSafUri(uri: Uri) {
        val tl = _timeline.value ?: return
        val projectDuration = (tl.durationMs ?: 0L).coerceAtLeast(1000L)
        viewModelScope.launch(Dispatchers.IO) {
            val inspected = mediaInspector.inspect(uri.toString(), takePersistablePermission = true)
            if (!inspected.isReadable) {
                return@launch
            }
            val trackId = "saf_audio_${System.currentTimeMillis()}"
            val newTrack = AudioTrackItem(
                id = trackId,
                sourceLayerKey = null,
                name = inspected.displayName ?: "Audio SAF",
                sourceUri = inspected.uriString,
                mimeType = inspected.mimeType,
                sourceDurationMs = inspected.durationMs,
                startTimeMs = playbackState.value.currentPositionMs.coerceIn(0L, (projectDuration - 100L).coerceAtLeast(0L)),
                durationMs = inspected.durationMs ?: projectDuration,
                trimOffsetMs = 0L,
                volume = 1f,
                isMuted = false,
                isAccessible = true,
                waveformStatus = WaveformStatus.LOADING
            )
            updateAudioTracks { current ->
                AudioTimelineController.addTrack(current, newTrack, projectDuration)
            }
            extractWaveformForTrack(trackId, inspected.uriString, inspected.durationMs)
        }
    }

    fun updateAudioStartTime(trackId: String, startMs: Long) {
        val projectDur = (_timeline.value?.durationMs ?: 0L).coerceAtLeast(1000L)
        updateAudioTracks { AudioTimelineController.updateStartTime(it, trackId, startMs, projectDur) }
    }

    fun updateAudioDuration(trackId: String, durationMs: Long) {
        val projectDur = (_timeline.value?.durationMs ?: 0L).coerceAtLeast(1000L)
        updateAudioTracks { AudioTimelineController.updateDuration(it, trackId, durationMs, projectDur) }
    }

    fun updateAudioVolume(trackId: String, volume: Float) {
        updateAudioTracks { AudioTimelineController.updateVolume(it, trackId, volume) }
    }

    fun toggleAudioMute(trackId: String) {
        updateAudioTracks { AudioTimelineController.toggleMute(it, trackId) }
    }

    fun removeAudioTrack(trackId: String) {
        updateAudioTracks { AudioTimelineController.removeTrack(it, trackId) }
    }

    private fun updateAudioTracks(transform: (List<AudioTrackItem>) -> List<AudioTrackItem>) {
        _audioTracks.update(transform)
        playbackEngine.updateAudioTracks(_audioTracks.value)
    }

    private fun loadMissingWaveforms(tracks: List<AudioTrackItem>) {
        tracks.filter { it.isAccessible && !it.sourceUri.isNullOrBlank() && it.waveformStatus == WaveformStatus.UNLOADED }
            .forEach { track ->
                extractWaveformForTrack(track.id, track.sourceUri!!, track.sourceDurationMs)
            }
    }

    private fun extractWaveformForTrack(trackId: String, uriString: String, durationHintMs: Long?) {
        updateAudioTracks { list ->
            AudioTimelineController.updateWaveform(list, trackId, WaveformStatus.LOADING, emptyList())
        }
        viewModelScope.launch {
            when (val res = WaveformExtractor.extractPeaks(appContext, uriString, durationHintMs)) {
                is WaveformExtractionResult.Available -> {
                    updateAudioTracks { list ->
                        AudioTimelineController.updateWaveform(
                            tracks = list,
                            trackId = trackId,
                            status = WaveformStatus.AVAILABLE,
                            peaks = res.peaks
                        )
                    }
                }
                is WaveformExtractionResult.Unavailable -> {
                    updateAudioTracks { list ->
                        AudioTimelineController.updateWaveform(
                            tracks = list,
                            trackId = trackId,
                            status = WaveformStatus.UNAVAILABLE,
                            peaks = emptyList(),
                            note = res.reason
                        )
                    }
                }
            }
        }
    }

    // Audio Extraction Operations
    fun onVideoSelectedForExtraction(uri: Uri) {
        stopExtractedAudioPreview()
        viewModelScope.launch(Dispatchers.IO) {
            val meta = metadataReader.readMetadata(appContext.contentResolver, uri)
            val durationMs = runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(appContext, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrNull()

            _audioExtractionState.value = AudioExtractionUiState(
                sourceUri = uri,
                sourceFileName = meta.name,
                sourceSizeBytes = meta.sizeBytes,
                sourceMimeType = meta.mimeType,
                sourceDurationMs = durationMs,
                outputFileName = AudioExtractionHelper.sanitizeOutputFileName(meta.name)
            )
        }
    }

    fun updateExtractionOutputFileName(name: String) {
        _audioExtractionState.update { it.copy(outputFileName = name) }
    }

    fun startAudioExtraction() {
        val current = _audioExtractionState.value
        val source = current.sourceUri ?: return
        if (current.isExtracting) return

        stopExtractedAudioPreview()
        extractionJob?.cancel()
        extractionJob = viewModelScope.launch {
            _audioExtractionState.update {
                it.copy(
                    isExtracting = true,
                    progress = AudioExtractionProgress(0f, "Memulai", "Menyiapkan ekstraksi audio..."),
                    result = null,
                    addedToTimelineMessage = null
                )
            }
            val result = try {
                audioExtractor.extractToAppStorage(
                    sourceUri = source,
                    desiredFileName = current.outputFileName,
                    onProgress = { prog ->
                        _audioExtractionState.update { it.copy(progress = prog) }
                    }
                )
            } catch (_: CancellationException) {
                AudioExtractionResult.Cancelled
            }

            _audioExtractionState.update {
                it.copy(
                    isExtracting = false,
                    progress = if (result is AudioExtractionResult.Success) it.progress else null,
                    result = result
                )
            }
        }
    }

    fun cancelAudioExtraction() {
        extractionJob?.cancel()
        extractionJob = null
        _audioExtractionState.update {
            it.copy(
                isExtracting = false,
                progress = null,
                result = AudioExtractionResult.Cancelled
            )
        }
    }

    fun toggleExtractedAudioPlayback() {
        val success = _audioExtractionState.value.result as? AudioExtractionResult.Success ?: return
        val existing = previewAudioPlayer
        if (existing != null && existing.isPlaying) {
            stopExtractedAudioPreview()
            return
        }
        stopExtractedAudioPreview()
        runCatching {
            val player = MediaPlayer().apply {
                setDataSource(appContext, success.outputUri)
                setOnCompletionListener {
                    stopExtractedAudioPreview()
                }
                prepare()
                start()
            }
            previewAudioPlayer = player
            _audioExtractionState.update { it.copy(isPreviewPlayingAudio = true) }
        }.onFailure {
            stopExtractedAudioPreview()
        }
    }

    fun stopExtractedAudioPreview() {
        runCatching {
            previewAudioPlayer?.stop()
        }
        runCatching {
            previewAudioPlayer?.release()
        }
        previewAudioPlayer = null
        _audioExtractionState.update { it.copy(isPreviewPlayingAudio = false) }
    }

    fun saveExtractedAudioToSaf(destinationSafUri: Uri) {
        val success = _audioExtractionState.value.result as? AudioExtractionResult.Success ?: return
        viewModelScope.launch {
            val ok = audioExtractor.copyToSafUri(success.outputUri, destinationSafUri)
            _audioExtractionState.update {
                it.copy(
                    addedToTimelineMessage = if (ok) {
                        "Salinan audio berhasil disimpan ke lokasi SAF pilihan Anda."
                    } else {
                        "Gagal menyimpan salinan audio ke lokasi SAF tujuan."
                    }
                )
            }
        }
    }

    fun addExtractedAudioToTimeline(): Boolean {
        val tl = _timeline.value ?: return false
        val success = _audioExtractionState.value.result as? AudioExtractionResult.Success ?: return false
        val projectDuration = (tl.durationMs ?: 0L).coerceAtLeast(1000L)
        val trackId = "extracted_${System.currentTimeMillis()}"
        val newTrack = AudioTrackItem(
            id = trackId,
            sourceLayerKey = null,
            name = success.fileName,
            sourceUri = success.outputUri.toString(),
            mimeType = success.mimeType,
            sourceDurationMs = success.durationMs,
            startTimeMs = 0L,
            durationMs = success.durationMs.coerceAtLeast(500L),
            trimOffsetMs = 0L,
            volume = 1f,
            isMuted = false,
            isAccessible = true,
            availabilityNote = if (success.durationMs > projectDuration) {
                "Durasi audio melebihi project dan otomatis disesuaikan."
            } else null,
            waveformStatus = WaveformStatus.LOADING
        )
        updateAudioTracks { AudioTimelineController.addTrack(it, newTrack, projectDuration) }
        extractWaveformForTrack(trackId, success.outputUri.toString(), success.durationMs)
        _audioExtractionState.update {
            it.copy(addedToTimelineMessage = "Track \"${success.fileName}\" ditambahkan ke Audio Timeline project.")
        }
        return true
    }

    // Video Export Operations
    fun openExportSheet() {
        pausePlayback()
        _exportState.update { it.copy(isSheetVisible = true, result = null) }
        refreshExportPlan()
    }

    fun closeExportSheet() {
        if (!_exportState.value.isExporting) {
            _exportState.update { it.copy(isSheetVisible = false) }
        }
    }

    fun setExportResolution(preset: ExportResolutionPreset) {
        _exportState.update { it.copy(resolution = preset) }
        refreshExportPlan()
    }

    fun setExportFps(fpsPreset: ExportFpsPreset) {
        _exportState.update { it.copy(fps = fpsPreset) }
        refreshExportPlan()
    }

    fun setExportQuality(qualityPreset: ExportQualityPreset) {
        _exportState.update { it.copy(quality = qualityPreset) }
        refreshExportPlan()
    }

    private fun refreshExportPlan() {
        val tl = _timeline.value ?: return
        val current = _exportState.value
        val plan = VideoExportPlanner.createPlan(
            canvasWidth = tl.canvasSize?.width ?: 1080,
            canvasHeight = tl.canvasSize?.height ?: 1920,
            durationMs = (tl.durationMs ?: 1000L).coerceAtLeast(500L),
            resolution = current.resolution,
            fpsPreset = current.fps,
            quality = current.quality
        )
        val check = videoExporter.checkEncoderSupport(plan)
        val warnings = KeyframeInterpolator.collectProjectNotices(tl, _mediaItems.value)
        _exportState.update {
            it.copy(plan = plan, encoderCheck = check, preExportWarnings = warnings)
        }
    }

    fun startVideoExport(destinationSafUri: Uri) {
        val tl = _timeline.value ?: return
        val current = _exportState.value
        val plan = current.plan ?: return
        if (current.isExporting) return

        pausePlayback()
        val outputFileName = VideoExportPlanner.sanitizeVideoFileName(tl.title)
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            _exportState.update {
                it.copy(
                    isExporting = true,
                    progress = VideoExportProgress(0f, "Menyiapkan Export", "Menginisialisasi encoder H.264 & MediaMuxer..."),
                    result = null
                )
            }
            val result = try {
                videoExporter.exportToSafUri(
                    timeline = tl,
                    mediaItems = _mediaItems.value,
                    audioTracks = _audioTracks.value,
                    plan = plan,
                    destinationSafUri = destinationSafUri,
                    outputFileName = outputFileName,
                    onProgress = { prog ->
                        _exportState.update { it.copy(progress = prog) }
                    }
                )
            } catch (_: CancellationException) {
                VideoExportResult.Cancelled
            }

            _exportState.update {
                it.copy(
                    isExporting = false,
                    progress = if (result is VideoExportResult.Success) it.progress else null,
                    result = result
                )
            }
        }
    }

    fun cancelVideoExport() {
        exportJob?.cancel()
        exportJob = null
        _exportState.update {
            it.copy(
                isExporting = false,
                progress = null,
                result = VideoExportResult.Cancelled
            )
        }
    }

    fun onAppBackgrounded() {
        playbackEngine.onAppBackgrounded()
        stopExtractedAudioPreview()
    }

    fun releasePreviewResources() {
        playbackEngine.pause()
        mediaCache.trimCache()
    }

    override fun onCleared() {
        super.onCleared()
        extractionJob?.cancel()
        exportJob?.cancel()
        playbackEngine.release()
        stopExtractedAudioPreview()
        mediaCache.releaseAll()
        backBitmapA?.recycle()
        backBitmapB?.recycle()
        backBitmapA = null
        backBitmapB = null
    }
}
