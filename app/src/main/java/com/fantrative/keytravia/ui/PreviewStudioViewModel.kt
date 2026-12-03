package com.fantrative.keytravia.ui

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
import com.fantrative.keytravia.audio.AndroidAudioExtractor
import com.fantrative.keytravia.audio.AudioExtractionHelper
import com.fantrative.keytravia.audio.AudioExtractionProgress
import com.fantrative.keytravia.audio.AudioExtractionResult
import com.fantrative.keytravia.audio.AudioFileStaging
import com.fantrative.keytravia.audio.AudioTimelineController
import com.fantrative.keytravia.audio.AudioTrackItem
import com.fantrative.keytravia.audio.PersistedAudioTrackRecord
import com.fantrative.keytravia.audio.PersistedProjectAudioConfig
import com.fantrative.keytravia.audio.SharedPreferencesProjectAudioRepository
import com.fantrative.keytravia.audio.WaveformExtractionResult
import com.fantrative.keytravia.audio.WaveformExtractor
import com.fantrative.keytravia.audio.WaveformStatus
import com.fantrative.keytravia.export.AndroidVideoExporter
import com.fantrative.keytravia.export.ExportFpsPreset
import com.fantrative.keytravia.export.ExportQualityPreset
import com.fantrative.keytravia.export.ExportResolutionPreset
import com.fantrative.keytravia.export.VideoEncoderCheck
import com.fantrative.keytravia.export.VideoExportPlan
import com.fantrative.keytravia.export.VideoExportPlanner
import com.fantrative.keytravia.export.VideoExportProgress
import com.fantrative.keytravia.export.VideoExportResult
import com.fantrative.keytravia.importer.XmlFileMetadataReader
import com.fantrative.keytravia.importer.XmlUriStorageManager
import com.fantrative.keytravia.media.AndroidMediaUriInspector
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.playback.PlaybackEngine
import com.fantrative.keytravia.playback.PlaybackState
import com.fantrative.keytravia.preview.AdaptiveQualityController
import com.fantrative.keytravia.preview.EvaluatedProjectFrame
import com.fantrative.keytravia.preview.FrameRenderStats
import com.fantrative.keytravia.preview.KeyframeInterpolator
import com.fantrative.keytravia.preview.MediaRenderCache
import com.fantrative.keytravia.preview.PreparedTimeline
import com.fantrative.keytravia.preview.RenderResolution
import com.fantrative.keytravia.preview.TimelineFrameRenderer
import com.fantrative.keytravia.preview.UnsupportedFeatureNotice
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class AudioExtractionUiState(
    val sourceUri: Uri? = null,
    val sourceFileName: String? = null,
    val sourceSizeBytes: Long? = null,
    val sourceMimeType: String? = null,
    val sourceDurationMs: Long? = null,
    val outputFileName: String = "keytravia_audio.m4a",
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
    val livePreviewBitmap: ImageBitmap? = null,
    val result: VideoExportResult? = null,
    val isSavingToSaf: Boolean = false,
    val safSaveMessage: String? = null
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
    private val audioRepository = SharedPreferencesProjectAudioRepository(appContext)
    private val videoExporter = AndroidVideoExporter(
        appContext,
        TimelineFrameRenderer(useGpuShaders = true)
    )
    private val frameRenderer = TimelineFrameRenderer(useGpuShaders = true)
    private val mediaCache = MediaRenderCache(appContext)
    private val qualityController = AdaptiveQualityController.fromContext(appContext)
    private val playbackEngine = PlaybackEngine(appContext, viewModelScope)

    private val _timeline = MutableStateFlow<ProjectTimeline?>(null)
    val timeline: StateFlow<ProjectTimeline?> = _timeline.asStateFlow()

    private val _mediaItems = MutableStateFlow<List<MediaItemState>>(emptyList())

    private val _audioTracks = MutableStateFlow<List<AudioTrackItem>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrackItem>> = _audioTracks.asStateFlow()

    private val _masterVolume = MutableStateFlow(1f)
    val masterVolume: StateFlow<Float> = _masterVolume.asStateFlow()

    private val _audioActionNotice = MutableStateFlow<String?>(null)
    val audioActionNotice: StateFlow<String?> = _audioActionNotice.asStateFlow()

    val playbackState: StateFlow<PlaybackState> = playbackEngine.state

    private val _selectedLayerKey = MutableStateFlow<String?>(null)
    val selectedLayerKey: StateFlow<String?> = _selectedLayerKey.asStateFlow()

    private val _evaluatedFrame = MutableStateFlow<EvaluatedProjectFrame?>(null)
    val evaluatedFrame: StateFlow<EvaluatedProjectFrame?> = _evaluatedFrame.asStateFlow()

    private val _previewBitmap = MutableStateFlow<ImageBitmap?>(null)
    val previewBitmap: StateFlow<ImageBitmap?> = _previewBitmap.asStateFlow()

    private val _renderResolution = MutableStateFlow(qualityController.computePreviewResolution(1080, 1920))
    val renderResolution: StateFlow<RenderResolution> = _renderResolution.asStateFlow()

    private val _renderStats = MutableStateFlow(FrameRenderStats())
    val renderStats: StateFlow<FrameRenderStats> = _renderStats.asStateFlow()

    private val _projectNotices = MutableStateFlow<List<UnsupportedFeatureNotice>>(emptyList())
    val projectNotices: StateFlow<List<UnsupportedFeatureNotice>> = _projectNotices.asStateFlow()

    private val _audioExtractionState = MutableStateFlow(AudioExtractionUiState())
    val audioExtractionState: StateFlow<AudioExtractionUiState> = _audioExtractionState.asStateFlow()

    private val _exportState = MutableStateFlow(VideoExportUiState())
    val exportState: StateFlow<VideoExportUiState> = _exportState.asStateFlow()

    private val _isPreviewActive = MutableStateFlow(false)

    private var loadedProjectFingerprint: String? = null
    private var preparedTimelineCache: PreparedTimeline? = null
    private var lastRenderedSignature: Long? = null

    private var extractionJob: Job? = null
    private var exportJob: Job? = null
    private var previewRenderJob: Job? = null
    private var previewAudioPlayer: MediaPlayer? = null

    private val renderMutex = Mutex()
    private var workerBitmap: Bitmap? = null

    init {
        observePlaybackRendering()
    }

    fun setPreviewActive(active: Boolean) {
        if (_isPreviewActive.value == active) return
        _isPreviewActive.value = active
        if (active) {
            lastRenderedSignature = null
            renderFrameAt(playbackState.value.currentPositionMs)
        } else {
            playbackEngine.pause()
            previewRenderJob?.cancel()
            previewRenderJob = null
            lastRenderedSignature = null
            _previewBitmap.value = null
            mediaCache.trimCache()
        }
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
            _previewBitmap.value = null
            preparedTimelineCache = null
            lastRenderedSignature = null
            loadedProjectFingerprint = null
            playbackEngine.configureProject(0L, 30, emptyList())
            return
        }

        val fingerprint = buildProjectFingerprint(newTimeline)
        val mediaFingerprintChanged = _mediaItems.value != newMediaItems
        val isNewProject = fingerprint != loadedProjectFingerprint

        _timeline.value = newTimeline
        _mediaItems.value = newMediaItems
        preparedTimelineCache = KeyframeInterpolator.prepare(newTimeline, newMediaItems)
        lastRenderedSignature = null
        _projectNotices.value = preparedTimelineCache?.let { prep ->
            KeyframeInterpolator.evaluatePreparedFrame(prep, 0L).allWarnings
        }.orEmpty()

        if (isNewProject) {
            loadedProjectFingerprint = fingerprint
            qualityController.resetToInitial()
            val canvasW = newTimeline.canvasSize?.width ?: 1080
            val canvasH = newTimeline.canvasSize?.height ?: 1920
            _renderResolution.value = qualityController.computePreviewResolution(canvasW, canvasH)
            _selectedLayerKey.value = newTimeline.layers.firstOrNull()?.internalKey
            _audioActionNotice.value = null

            val initialXmlTracks = AudioTimelineController.buildInitialTracks(newTimeline, newMediaItems)
            val projectDurationMs = (newTimeline.durationMs ?: 0L).coerceAtLeast(1000L)
            val restoredConfig = audioRepository.loadConfig(fingerprint)

            if (restoredConfig != null) {
                _masterVolume.value = restoredConfig.masterVolume.coerceIn(0f, 1f)
                val restoredUserTracks = restoredConfig.tracks.filter { it.isUserAdded }.mapNotNull { rec ->
                    val accessible = AudioFileStaging.isUriAccessible(appContext, rec.sourceUri)
                    if (!accessible) return@mapNotNull null
                    AudioTrackItem(
                        id = rec.id,
                        sourceLayerKey = rec.sourceLayerKey,
                        name = rec.name,
                        sourceUri = rec.sourceUri,
                        mimeType = rec.mimeType,
                        sourceDurationMs = rec.sourceDurationMs,
                        startTimeMs = rec.startTimeMs,
                        durationMs = rec.durationMs.takeIf { it > 0L } ?: projectDurationMs,
                        trimOffsetMs = rec.trimOffsetMs,
                        volume = rec.volume.coerceIn(0f, 1f),
                        isMuted = rec.isMuted,
                        isAccessible = true,
                        waveformStatus = WaveformStatus.UNLOADED,
                        isUserAdded = true
                    )
                }
                val savedXmlOverrides = restoredConfig.tracks
                    .filter { !it.isUserAdded && !it.sourceLayerKey.isNullOrBlank() }
                    .associateBy { it.sourceLayerKey!! }

                val mergedXmlTracks = initialXmlTracks.map { track ->
                    val ov = track.sourceLayerKey?.let { savedXmlOverrides[it] } ?: return@map track
                    track.copy(
                        startTimeMs = ov.startTimeMs,
                        durationMs = ov.durationMs.takeIf { it > 0L } ?: track.durationMs,
                        volume = ov.volume.coerceIn(0f, 1f),
                        isMuted = ov.isMuted
                    )
                }
                val mergedAll = AudioTimelineController.clampAllToProjectDuration(
                    tracks = mergedXmlTracks + restoredUserTracks,
                    projectDurationMs = projectDurationMs
                )
                _audioTracks.value = mergedAll
                playbackEngine.configureProject(
                    durationMs = projectDurationMs,
                    fps = (newTimeline.fps ?: 30).coerceIn(15, 60),
                    audioTracks = mergedAll
                )
                loadMissingWaveforms(mergedAll)
            } else {
                _masterVolume.value = 1f
                _audioTracks.value = initialXmlTracks
                playbackEngine.configureProject(
                    durationMs = projectDurationMs,
                    fps = (newTimeline.fps ?: 30).coerceIn(15, 60),
                    audioTracks = initialXmlTracks
                )
                loadMissingWaveforms(initialXmlTracks)
            }
        } else if (mediaFingerprintChanged) {
            val refreshed = syncAudioTrackMediaAvailability(_audioTracks.value, newTimeline, newMediaItems)
            _audioTracks.value = refreshed
            playbackEngine.updateAudioTracks(refreshed)
            loadMissingWaveforms(refreshed)
        }

        refreshExportPlan()
        if (_isPreviewActive.value) {
            renderFrameAt(playbackState.value.currentPositionMs)
        }
    }

    private fun buildProjectFingerprint(timeline: ProjectTimeline): String {
        return "${timeline.title}|${timeline.durationMs}|${timeline.layers.size}|${timeline.fps}"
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
                _renderResolution,
                _isPreviewActive
            ) { playState, tl, selKey, res, active ->
                RenderRequest(
                    isActive = active && tl != null,
                    timeline = tl,
                    positionMs = playState.currentPositionMs,
                    selectedLayerKey = selKey,
                    resolution = res
                )
            }
                .distinctUntilChanged()
                .collectLatest { req ->
                    if (req.isActive && req.timeline != null) {
                        renderFrameInternal(
                            timeline = req.timeline,
                            timeMs = req.positionMs,
                            selectedLayerKey = req.selectedLayerKey,
                            resolution = req.resolution
                        )
                    }
                }
        }
    }

    private data class RenderRequest(
        val isActive: Boolean,
        val timeline: ProjectTimeline?,
        val positionMs: Long,
        val selectedLayerKey: String?,
        val resolution: RenderResolution
    )

    fun renderFrameAt(positionMs: Long) {
        if (!_isPreviewActive.value) return
        val tl = _timeline.value ?: return
        val res = _renderResolution.value
        val sel = _selectedLayerKey.value
        previewRenderJob?.cancel()
        previewRenderJob = viewModelScope.launch {
            renderFrameInternal(tl, positionMs, sel, res)
        }
    }

    private suspend fun renderFrameInternal(
        timeline: ProjectTimeline,
        timeMs: Long,
        selectedLayerKey: String?,
        resolution: RenderResolution
    ) {
        if (!_isPreviewActive.value) return
        val items = _mediaItems.value
        val startNs = SystemClock.elapsedRealtimeNanos()
        val outcome = withContext(Dispatchers.Default) {
            renderMutex.withLock {
                if (!_isPreviewActive.value) return@withLock null
                val prep = preparedTimelineCache ?: KeyframeInterpolator.prepare(timeline, items).also {
                    preparedTimelineCache = it
                }
                val eval = KeyframeInterpolator.evaluatePreparedFrame(prep, timeMs)
                val signature = KeyframeInterpolator.computeVisualSignature(
                    frame = eval,
                    selectedLayerKey = selectedLayerKey,
                    resolutionWidth = resolution.width,
                    resolutionHeight = resolution.height
                )
                if (signature == lastRenderedSignature && _previewBitmap.value != null) {
                    return@withLock eval to null
                }

                val targetBmp = acquireWorkerBitmap(resolution.width, resolution.height)
                frameRenderer.renderFrame(
                    frame = eval,
                    targetBitmap = targetBmp,
                    mediaCache = mediaCache,
                    isExport = false,
                    selectedLayerKey = selectedLayerKey
                )
                lastRenderedSignature = signature
                val snapshot = targetBmp.copy(Bitmap.Config.ARGB_8888, false).asImageBitmap()
                eval to snapshot
            }
        } ?: return

        val (evaluated, snapshotBitmap) = outcome
        _evaluatedFrame.value = evaluated
        _renderStats.value = frameRenderer.lastRenderStats
        if (snapshotBitmap != null) {
            _previewBitmap.value = snapshotBitmap
        }

        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L
        if (snapshotBitmap != null && playbackState.value.isPlaying && qualityController.recordFrameRenderTime(elapsedMs)) {
            _renderResolution.value = qualityController.computePreviewResolution(
                evaluated.canvasWidth,
                evaluated.canvasHeight
            )
        }
    }

    private fun acquireWorkerBitmap(w: Int, h: Int): Bitmap {
        val safeW = w.coerceAtLeast(16)
        val safeH = h.coerceAtLeast(16)
        val existing = workerBitmap
        if (existing == null || existing.isRecycled || existing.width != safeW || existing.height != safeH) {
            existing?.recycle()
            val created = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
            workerBitmap = created
            return created
        }
        return existing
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

    fun clearAudioActionNotice() {
        _audioActionNotice.value = null
    }

    /**
     * Adds audio picked via SAF, stages a persistent private copy so preview/export/inject never fail
     * when temporary SAF grants expire, and places it automatically at 00:00 (0 ms).
     */
    fun addAudioFromSafUri(uri: Uri) {
        val tl = _timeline.value ?: return
        val projectDuration = (tl.durationMs ?: 0L).coerceAtLeast(1000L)
        viewModelScope.launch(Dispatchers.IO) {
            _audioActionNotice.value = "Menambahkan audio ke project..."
            val inspected = mediaInspector.inspect(uri.toString(), takePersistablePermission = true)
            if (!inspected.isReadable) {
                _audioActionNotice.value = "File audio tidak dapat dibaca: ${inspected.detail}"
                return@launch
            }

            val staged = AudioFileStaging.copyAudioUriToAppStorage(
                context = appContext,
                sourceUri = uri,
                displayNameHint = inspected.displayName,
                mimeTypeHint = inspected.mimeType,
                durationHintMs = inspected.durationMs
            )

            val trackId = "saf_audio_${System.currentTimeMillis()}"
            val finalUri = staged?.uriString ?: inspected.uriString
            val finalName = staged?.fileName ?: inspected.displayName ?: "Audio Perangkat"
            val finalMime = staged?.mimeType ?: inspected.mimeType
            val finalDuration = staged?.durationMs ?: inspected.durationMs

            val autoPlaced = AudioTimelineController.createAutoPlacedTrackAtStart(
                id = trackId,
                name = finalName,
                sourceUri = finalUri,
                mimeType = finalMime,
                sourceDurationMs = finalDuration,
                projectDurationMs = projectDuration
            ).copy(volume = _masterVolume.value.coerceIn(0f, 1f))

            updateAudioTracks { current ->
                AudioTimelineController.addTrack(current, autoPlaced, projectDuration)
            }
            extractWaveformForTrack(trackId, finalUri, finalDuration)
            _audioActionNotice.value = "Audio \"$finalName\" ditambahkan mulai 00:00."
        }
    }

    /**
     * Extracts audio directly from a picked video in Preview's Audio Navbar,
     * automatically places it at 00:00, persists it to the project, and makes it ready for Preview & Export.
     */
    fun extractAndAddAudioFromVideoUri(uri: Uri) {
        val tl = _timeline.value ?: return
        val projectDuration = (tl.durationMs ?: 0L).coerceAtLeast(1000L)
        if (_audioExtractionState.value.isExtracting) return

        stopExtractedAudioPreview()
        extractionJob?.cancel()
        extractionJob = viewModelScope.launch {
            val meta = withContext(Dispatchers.IO) {
                metadataReader.readMetadata(appContext.contentResolver, uri)
            }
            val cleanName = AudioExtractionHelper.sanitizeOutputFileName(meta.name)
            _audioExtractionState.value = AudioExtractionUiState(
                sourceUri = uri,
                sourceFileName = meta.name,
                sourceSizeBytes = meta.sizeBytes,
                sourceMimeType = meta.mimeType,
                outputFileName = cleanName,
                isExtracting = true,
                progress = AudioExtractionProgress(0.02f, "Memulai", "Menyiapkan ekstraksi audio video...")
            )
            _audioActionNotice.value = "Mengekstrak audio dari \"${meta.name ?: "video"}\"..."

            val result = try {
                audioExtractor.extractToAppStorage(
                    sourceUri = uri,
                    desiredFileName = cleanName,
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

            when (result) {
                is AudioExtractionResult.Success -> {
                    val trackId = "extracted_${System.currentTimeMillis()}"
                    val autoPlaced = AudioTimelineController.createAutoPlacedTrackAtStart(
                        id = trackId,
                        name = result.fileName,
                        sourceUri = result.outputUri.toString(),
                        mimeType = result.mimeType,
                        sourceDurationMs = result.durationMs,
                        projectDurationMs = projectDuration
                    ).copy(volume = _masterVolume.value.coerceIn(0f, 1f))

                    updateAudioTracks { AudioTimelineController.addTrack(it, autoPlaced, projectDuration) }
                    extractWaveformForTrack(trackId, result.outputUri.toString(), result.durationMs)
                    val msg = "Audio ekstrak \"${result.fileName}\" ditambahkan mulai 00:00."
                    _audioExtractionState.update { it.copy(addedToTimelineMessage = msg) }
                    _audioActionNotice.value = msg
                }
                is AudioExtractionResult.NoAudioTrack -> _audioActionNotice.value = result.message
                is AudioExtractionResult.AccessDenied -> _audioActionNotice.value = result.message
                is AudioExtractionResult.InvalidSource -> _audioActionNotice.value = result.message
                is AudioExtractionResult.UnsupportedFormat -> _audioActionNotice.value = result.message
                AudioExtractionResult.Cancelled -> _audioActionNotice.value = "Ekstraksi audio dibatalkan."
                is AudioExtractionResult.Error -> _audioActionNotice.value = result.message
            }
        }
    }

    fun setMasterVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _masterVolume.value = clamped
        updateAudioTracks { tracks ->
            tracks.map { it.copy(volume = clamped, isMuted = clamped <= 0.001f) }
        }
    }

    fun toggleMasterMute() {
        val currentTracks = _audioTracks.value
        val allMuted = currentTracks.isNotEmpty() && currentTracks.all { it.isMuted || it.volume <= 0.001f }
        if (allMuted) {
            val restoreVol = _masterVolume.value.takeIf { it > 0.05f } ?: 1f
            _masterVolume.value = restoreVol
            updateAudioTracks { tracks ->
                tracks.map { it.copy(isMuted = false, volume = restoreVol) }
            }
        } else {
            updateAudioTracks { tracks ->
                AudioTimelineController.setAllMuted(tracks, true)
            }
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
        val updated = _audioTracks.value
        playbackEngine.updateAudioTracks(updated)
        persistProjectAudioConfig(updated)
    }

    private fun persistProjectAudioConfig(tracks: List<AudioTrackItem>) {
        val fp = loadedProjectFingerprint ?: return
        val records = tracks.mapNotNull { t ->
            val uri = t.sourceUri?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PersistedAudioTrackRecord(
                id = t.id,
                sourceLayerKey = t.sourceLayerKey,
                name = t.name,
                sourceUri = uri,
                mimeType = t.mimeType,
                sourceDurationMs = t.sourceDurationMs,
                startTimeMs = t.startTimeMs,
                durationMs = t.durationMs,
                trimOffsetMs = t.trimOffsetMs,
                volume = t.volume,
                isMuted = t.isMuted,
                isUserAdded = t.isUserAdded
            )
        }
        audioRepository.saveConfig(
            PersistedProjectAudioConfig(
                projectFingerprint = fp,
                masterVolume = _masterVolume.value,
                tracks = records
            )
        )
    }

    private fun loadMissingWaveforms(tracks: List<AudioTrackItem>) {
        tracks.filter { it.isAccessible && !it.sourceUri.isNullOrBlank() && it.waveformStatus == WaveformStatus.UNLOADED }
            .forEach { track ->
                extractWaveformForTrack(track.id, track.sourceUri!!, track.sourceDurationMs)
            }
    }

    private fun extractWaveformForTrack(trackId: String, uriString: String, durationHintMs: Long?) {
        _audioTracks.update { list ->
            AudioTimelineController.updateWaveform(list, trackId, WaveformStatus.LOADING, emptyList())
        }
        viewModelScope.launch {
            when (val res = WaveformExtractor.extractPeaks(appContext, uriString, durationHintMs)) {
                is WaveformExtractionResult.Available -> {
                    _audioTracks.update { list ->
                        AudioTimelineController.updateWaveform(
                            tracks = list,
                            trackId = trackId,
                            status = WaveformStatus.AVAILABLE,
                            peaks = res.peaks
                        )
                    }
                }
                is WaveformExtractionResult.Unavailable -> {
                    _audioTracks.update { list ->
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

    // Standalone Audio Extractor Screen Operations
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
        runCatching { previewAudioPlayer?.stop() }
        runCatching { previewAudioPlayer?.release() }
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
        val autoPlaced = AudioTimelineController.createAutoPlacedTrackAtStart(
            id = trackId,
            name = success.fileName,
            sourceUri = success.outputUri.toString(),
            mimeType = success.mimeType,
            sourceDurationMs = success.durationMs,
            projectDurationMs = projectDuration
        ).copy(volume = _masterVolume.value.coerceIn(0f, 1f))

        updateAudioTracks { AudioTimelineController.addTrack(it, autoPlaced, projectDuration) }
        extractWaveformForTrack(trackId, success.outputUri.toString(), success.durationMs)
        _audioExtractionState.update {
            it.copy(addedToTimelineMessage = "Track \"${success.fileName}\" ditambahkan mulai 00:00 pada Audio Timeline project.")
        }
        return true
    }

    // Video Export Operations (Stage 5 CapCut-style Exporting + Alight-Motion-style Result)
    fun openExportSheet() {
        pausePlayback()
        _exportState.update {
            it.copy(
                isSheetVisible = true,
                result = null,
                livePreviewBitmap = null,
                safSaveMessage = null
            )
        }
        refreshExportPlan()
    }

    fun closeExportSheet() {
        if (!_exportState.value.isExporting) {
            _exportState.update {
                it.copy(
                    isSheetVisible = false,
                    livePreviewBitmap = null,
                    safSaveMessage = null
                )
            }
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

    fun startVideoExport() {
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
                    progress = VideoExportProgress(
                        fraction = 0f,
                        phase = "Menyiapkan Export",
                        detail = "Menginisialisasi encoder H.264 & MediaMuxer...",
                        totalFrames = plan.totalFrames
                    ),
                    livePreviewBitmap = _previewBitmap.value,
                    result = null,
                    safSaveMessage = null
                )
            }
            val result = try {
                videoExporter.exportToAppStorage(
                    timeline = tl,
                    mediaItems = _mediaItems.value,
                    audioTracks = _audioTracks.value,
                    plan = plan,
                    outputFileName = outputFileName,
                    onPreviewFrame = { bmp ->
                        _exportState.update { state ->
                            if (state.isExporting) {
                                state.copy(livePreviewBitmap = bmp.asImageBitmap())
                            } else {
                                state
                            }
                        }
                    },
                    onProgress = { prog ->
                        _exportState.update { state ->
                            if (state.isExporting) state.copy(progress = prog) else state
                        }
                    }
                )
            } catch (_: CancellationException) {
                VideoExportResult.Cancelled
            }

            _exportState.update {
                it.copy(
                    isExporting = false,
                    progress = if (result is VideoExportResult.Success) it.progress else null,
                    livePreviewBitmap = null,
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
                livePreviewBitmap = null,
                result = VideoExportResult.Cancelled
            )
        }
    }

    fun saveExportedVideoToSaf(destinationSafUri: Uri) {
        val success = _exportState.value.result as? VideoExportResult.Success ?: return
        if (_exportState.value.isSavingToSaf) return
        viewModelScope.launch {
            _exportState.update { it.copy(isSavingToSaf = true, safSaveMessage = null) }
            val copied = videoExporter.copyExportedFileToSaf(success.internalFilePath, destinationSafUri)
            _exportState.update { state ->
                val updatedResult = if (copied && state.result is VideoExportResult.Success) {
                    state.result.copy(savedSafUriString = destinationSafUri.toString())
                } else {
                    state.result
                }
                state.copy(
                    isSavingToSaf = false,
                    result = updatedResult,
                    safSaveMessage = if (copied) {
                        "Video berhasil disimpan ke penyimpanan perangkat."
                    } else {
                        "Gagal menyimpan salinan video ke lokasi tujuan."
                    }
                )
            }
        }
    }

    fun onAppBackgrounded() {
        playbackEngine.onAppBackgrounded()
        stopExtractedAudioPreview()
    }

    fun releasePreviewResources() {
        playbackEngine.pause()
        previewRenderJob?.cancel()
        previewRenderJob = null
        lastRenderedSignature = null
        _previewBitmap.value = null
        frameRenderer.release()
        mediaCache.trimCache()
    }

    override fun onCleared() {
        super.onCleared()
        extractionJob?.cancel()
        exportJob?.cancel()
        previewRenderJob?.cancel()
        playbackEngine.release()
        stopExtractedAudioPreview()
        frameRenderer.release()
        mediaCache.releaseAll()
        workerBitmap?.recycle()
        workerBitmap = null
    }
}
