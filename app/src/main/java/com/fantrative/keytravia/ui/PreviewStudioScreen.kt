package com.fantrative.keytravia.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fantrative.keytravia.R
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.playback.PlaybackState
import com.fantrative.keytravia.preview.EvaluatedLayerState
import com.fantrative.keytravia.preview.EvaluatedProjectFrame
import com.fantrative.keytravia.preview.RenderResolution
import com.fantrative.keytravia.preview.UnsupportedFeatureNotice
import com.fantrative.keytravia.ui.theme.FluxAmber
import com.fantrative.keytravia.ui.theme.FluxAmberContainer
import com.fantrative.keytravia.ui.theme.FluxBackground
import com.fantrative.keytravia.ui.theme.FluxEmerald
import com.fantrative.keytravia.ui.theme.FluxLavender
import com.fantrative.keytravia.ui.theme.FluxOutline
import com.fantrative.keytravia.ui.theme.FluxOutlineSubtle
import com.fantrative.keytravia.ui.theme.FluxSurface
import com.fantrative.keytravia.ui.theme.FluxSurfaceHigh
import com.fantrative.keytravia.ui.theme.FluxSurfaceLow
import com.fantrative.keytravia.ui.theme.FluxTextMuted
import com.fantrative.keytravia.ui.theme.FluxTextPrimary
import com.fantrative.keytravia.ui.theme.FluxTextSecondary
import com.fantrative.keytravia.ui.theme.FluxViolet
import com.fantrative.keytravia.ui.theme.FluxVioletContainer
import com.fantrative.keytravia.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun PreviewStudioScreen(
    timeline: ProjectTimeline?,
    mediaItems: List<MediaItemState>,
    studioViewModel: PreviewStudioViewModel,
    onOpenAudioExtractor: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(timeline, mediaItems) {
        studioViewModel.bindProject(timeline, mediaItems)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        studioViewModel.setPreviewActive(true)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> studioViewModel.setPreviewActive(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    studioViewModel.setPreviewActive(false)
                    studioViewModel.onAppBackgrounded()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            studioViewModel.setPreviewActive(false)
            studioViewModel.releasePreviewResources()
        }
    }

    var isAudioNavbarOpen by rememberSaveable { mutableStateOf(false) }
    var isVolumePanelOpen by rememberSaveable { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    BackHandler {
        when {
            isVolumePanelOpen -> isVolumePanelOpen = false
            isAudioNavbarOpen -> isAudioNavbarOpen = false
            else -> {
                studioViewModel.setPreviewActive(false)
                onNavigateBack()
            }
        }
    }

    val playbackState by studioViewModel.playbackState.collectAsStateWithLifecycle()
    val previewBitmap by studioViewModel.previewBitmap.collectAsStateWithLifecycle()
    val evaluatedFrame by studioViewModel.evaluatedFrame.collectAsStateWithLifecycle()
    val renderRes by studioViewModel.renderResolution.collectAsStateWithLifecycle()
    val selectedLayerKey by studioViewModel.selectedLayerKey.collectAsStateWithLifecycle()
    val audioTracks by studioViewModel.audioTracks.collectAsStateWithLifecycle()
    val projectNotices by studioViewModel.projectNotices.collectAsStateWithLifecycle()
    val exportState by studioViewModel.exportState.collectAsStateWithLifecycle()
    val extractionState by studioViewModel.audioExtractionState.collectAsStateWithLifecycle()
    val masterVolume by studioViewModel.masterVolume.collectAsStateWithLifecycle()
    val audioActionNotice by studioViewModel.audioActionNotice.collectAsStateWithLifecycle()

    val safAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            studioViewModel.addAudioFromSafUri(uri)
        }
    }

    val safVideoExtractPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            studioViewModel.extractAndAddAudioFromVideoUri(uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = FluxBackground,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (timeline != null) {
                val allMuted = audioTracks.isNotEmpty() && audioTracks.all { it.isMuted || it.volume <= 0.001f }
                PreviewBottomAudioBar(
                    isAudioNavbarOpen = isAudioNavbarOpen,
                    isVolumePanelOpen = isVolumePanelOpen,
                    audioCount = audioTracks.size,
                    masterVolume = masterVolume,
                    isAllMuted = allMuted,
                    isExtracting = extractionState.isExtracting,
                    extractionProgressFraction = extractionState.progress?.fraction ?: 0f,
                    audioNotice = audioActionNotice,
                    onSelectLayers = {
                        isVolumePanelOpen = false
                        isAudioNavbarOpen = false
                        selectedTab = 0
                    },
                    onOpenAudioNavbar = {
                        isAudioNavbarOpen = true
                        selectedTab = 1
                    },
                    onCloseAudioNavbar = {
                        isVolumePanelOpen = false
                        isAudioNavbarOpen = false
                    },
                    onOpenExport = studioViewModel::openExportSheet,
                    onPickDeviceAudio = { safAudioPicker.launch(arrayOf("audio/*")) },
                    onPickVideoToExtract = { safVideoExtractPicker.launch(arrayOf("video/*")) },
                    onToggleVolumePanel = { isVolumePanelOpen = !isVolumePanelOpen },
                    onMasterVolumeChange = studioViewModel::setMasterVolume,
                    onToggleMasterMute = studioViewModel::toggleMasterMute,
                    onCancelExtraction = studioViewModel::cancelAudioExtraction,
                    onDismissNotice = studioViewModel::clearAudioActionNotice
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 840.dp

            if (timeline == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PreviewTopBar(
                        title = "Project Preview",
                        renderRes = renderRes,
                        canExport = false,
                        onOpenExport = {},
                        onNavigateBack = onNavigateBack
                    )
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = FluxSurface,
                        border = BorderStroke(1.dp, FluxOutlineSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Pilih dan analisis file XML Alight Motion terlebih dahulu untuk membuka KeyTravia Project Preview.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FluxTextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                return@BoxWithConstraints
            }

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PreviewTopBar(
                            title = timeline.title ?: "Project Preview",
                            renderRes = renderRes,
                            canExport = true,
                            onOpenExport = studioViewModel::openExportSheet,
                            onNavigateBack = {
                                studioViewModel.setPreviewActive(false)
                                onNavigateBack()
                            }
                        )
                        PreviewViewportCard(
                            timeline = timeline,
                            bitmap = previewBitmap,
                            renderRes = renderRes,
                            notices = projectNotices
                        )
                        PlaybackControlsCard(
                            state = playbackState,
                            onTogglePlayPause = studioViewModel::togglePlayPause,
                            onJumpStart = { studioViewModel.seekTo(0L) },
                            onStepFrames = studioViewModel::stepByFrames,
                            onScrubTo = studioViewModel::scrubTo
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1.1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PreviewStudioTabs(
                            selectedTab = selectedTab,
                            layerCount = timeline.totalLayers,
                            audioCount = audioTracks.size,
                            onSelectTab = { selectedTab = it }
                        )
                        if (selectedTab == 0) {
                            LayersAndInspectorPanel(
                                timeline = timeline,
                                evaluatedFrame = evaluatedFrame,
                                selectedLayerKey = selectedLayerKey,
                                onSelectLayer = studioViewModel::selectLayer
                            )
                        } else {
                            AudioTimelineSection(
                                tracks = audioTracks,
                                projectDurationMs = (timeline.durationMs ?: 1000L).coerceAtLeast(1000L),
                                currentPositionMs = playbackState.currentPositionMs,
                                onAddAudioSaf = studioViewModel::addAudioFromSafUri,
                                onOpenAudioExtractor = {
                                    studioViewModel.pausePlayback()
                                    onOpenAudioExtractor()
                                },
                                onUpdateStartTime = studioViewModel::updateAudioStartTime,
                                onUpdateDuration = studioViewModel::updateAudioDuration,
                                onUpdateVolume = studioViewModel::updateAudioVolume,
                                onToggleMute = studioViewModel::toggleAudioMute,
                                onRemoveTrack = studioViewModel::removeAudioTrack
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PreviewTopBar(
                        title = timeline.title ?: "Project Preview",
                        renderRes = renderRes,
                        canExport = true,
                        onOpenExport = studioViewModel::openExportSheet,
                        onNavigateBack = {
                            studioViewModel.setPreviewActive(false)
                            onNavigateBack()
                        }
                    )

                    PreviewViewportCard(
                        timeline = timeline,
                        bitmap = previewBitmap,
                        renderRes = renderRes,
                        notices = projectNotices
                    )

                    PlaybackControlsCard(
                        state = playbackState,
                        onTogglePlayPause = studioViewModel::togglePlayPause,
                        onJumpStart = { studioViewModel.seekTo(0L) },
                        onStepFrames = studioViewModel::stepByFrames,
                        onScrubTo = studioViewModel::scrubTo
                    )

                    PreviewStudioTabs(
                        selectedTab = selectedTab,
                        layerCount = timeline.totalLayers,
                        audioCount = audioTracks.size,
                        onSelectTab = { selectedTab = it }
                    )

                    if (selectedTab == 0) {
                        LayersAndInspectorPanel(
                            timeline = timeline,
                            evaluatedFrame = evaluatedFrame,
                            selectedLayerKey = selectedLayerKey,
                            onSelectLayer = studioViewModel::selectLayer
                        )
                    } else {
                        AudioTimelineSection(
                            tracks = audioTracks,
                            projectDurationMs = (timeline.durationMs ?: 1000L).coerceAtLeast(1000L),
                            currentPositionMs = playbackState.currentPositionMs,
                            onAddAudioSaf = studioViewModel::addAudioFromSafUri,
                            onOpenAudioExtractor = {
                                studioViewModel.pausePlayback()
                                onOpenAudioExtractor()
                            },
                            onUpdateStartTime = studioViewModel::updateAudioStartTime,
                            onUpdateDuration = studioViewModel::updateAudioDuration,
                            onUpdateVolume = studioViewModel::updateAudioVolume,
                            onToggleMute = studioViewModel::toggleAudioMute,
                            onRemoveTrack = studioViewModel::removeAudioTrack
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (exportState.isSheetVisible && timeline != null) {
        ExportVideoDialog(
            state = exportState,
            projectTitle = timeline.title,
            audioTracks = audioTracks,
            onSelectResolution = studioViewModel::setExportResolution,
            onSelectFps = studioViewModel::setExportFps,
            onSelectQuality = studioViewModel::setExportQuality,
            onStartExport = studioViewModel::startVideoExport,
            onCancelExport = studioViewModel::cancelVideoExport,
            onSaveExportedToSaf = studioViewModel::saveExportedVideoToSaf,
            onDismiss = studioViewModel::closeExportSheet
        )
    }
}

@Composable
private fun PreviewBottomAudioBar(
    isAudioNavbarOpen: Boolean,
    isVolumePanelOpen: Boolean,
    audioCount: Int,
    masterVolume: Float,
    isAllMuted: Boolean,
    isExtracting: Boolean,
    extractionProgressFraction: Float,
    audioNotice: String?,
    onSelectLayers: () -> Unit,
    onOpenAudioNavbar: () -> Unit,
    onCloseAudioNavbar: () -> Unit,
    onOpenExport: () -> Unit,
    onPickDeviceAudio: () -> Unit,
    onPickVideoToExtract: () -> Unit,
    onToggleVolumePanel: () -> Unit,
    onMasterVolumeChange: (Float) -> Unit,
    onToggleMasterMute: () -> Unit,
    onCancelExtraction: () -> Unit,
    onDismissNotice: () -> Unit
) {
    Surface(
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            AnimatedVisibility(visible = isExtracting || !audioNotice.isNullOrBlank()) {
                Surface(
                    color = FluxSurfaceHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = audioNotice ?: "Mengekstrak audio dari video...",
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxLavender,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isExtracting) {
                                TextButton(
                                    onClick = onCancelExtraction,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Batal", style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                IconButton(
                                    onClick = onDismissNotice,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Tutup notifikasi audio",
                                        tint = FluxTextMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        if (isExtracting) {
                            LinearProgressIndicator(
                                progress = { extractionProgressFraction.coerceIn(0f, 1f) },
                                color = FluxLavender,
                                trackColor = FluxBackground,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isAudioNavbarOpen && isVolumePanelOpen) {
                Surface(
                    color = FluxSurface,
                    border = BorderStroke(1.dp, FluxOutline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("audio_volume_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isAllMuted) {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    },
                                    contentDescription = null,
                                    tint = if (isAllMuted) FluxAmber else FluxLavender,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Volume Audio Project ($audioCount track)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FluxTextPrimary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isAllMuted) "Mute" else "${(masterVolume * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = if (isAllMuted) FluxAmber else FluxLavender
                                )
                                TextButton(
                                    onClick = onToggleMasterMute,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("audio_master_mute_button")
                                ) {
                                    Text(if (isAllMuted) "Bunyikan" else "Mute")
                                }
                            }
                        }

                        Slider(
                            value = if (isAllMuted) 0f else masterVolume.coerceIn(0f, 1f),
                            onValueChange = onMasterVolumeChange,
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = FluxLavender,
                                activeTrackColor = FluxViolet,
                                inactiveTrackColor = FluxSurfaceHigh
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("audio_master_volume_slider")
                        )
                    }
                }
            }

            AnimatedContent(targetState = isAudioNavbarOpen, label = "PreviewBottomNavbarMode") { audioMode ->
                if (!audioMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("preview_main_navbar"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PreviewNavItem(
                            label = "Layer",
                            icon = Icons.Default.Layers,
                            isHighlighted = false,
                            onClick = onSelectLayers,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("nav_layers_button")
                        )
                        PreviewNavItem(
                            label = if (audioCount > 0) "Audio ($audioCount)" else "Audio",
                            icon = Icons.Default.Audiotrack,
                            isHighlighted = true,
                            onClick = onOpenAudioNavbar,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("nav_audio_toggle_button")
                        )
                        PreviewNavItem(
                            label = "Export",
                            icon = Icons.Default.MovieCreation,
                            isHighlighted = false,
                            onClick = onOpenExport,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("nav_export_button")
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("preview_audio_navbar"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PreviewNavItem(
                            label = "Kembali",
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            isHighlighted = false,
                            onClick = onCloseAudioNavbar,
                            modifier = Modifier
                                .weight(0.85f)
                                .testTag("audio_nav_back_button")
                        )
                        PreviewNavItem(
                            label = "Tambah Audio",
                            icon = Icons.Default.AudioFile,
                            isHighlighted = true,
                            enabled = !isExtracting,
                            onClick = onPickDeviceAudio,
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("audio_nav_add_button")
                        )
                        PreviewNavItem(
                            label = "Ekstrak Video",
                            icon = Icons.Default.VideoFile,
                            isHighlighted = false,
                            enabled = !isExtracting,
                            onClick = onPickVideoToExtract,
                            modifier = Modifier
                                .weight(1.1f)
                                .testTag("audio_nav_extract_button")
                        )
                        PreviewNavItem(
                            label = "Volume",
                            icon = Icons.Default.Tune,
                            isHighlighted = isVolumePanelOpen,
                            onClick = onToggleVolumePanel,
                            modifier = Modifier
                                .weight(0.95f)
                                .testTag("audio_nav_volume_button")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewNavItem(
    label: String,
    icon: ImageVector,
    isHighlighted: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isHighlighted) FluxVioletContainer else FluxSurface,
        border = BorderStroke(1.dp, if (isHighlighted) FluxLavender else FluxOutlineSubtle),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> FluxTextMuted
                    isHighlighted -> FluxLavender
                    else -> FluxTextPrimary
                },
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = when {
                    !enabled -> FluxTextMuted
                    isHighlighted -> FluxLavender
                    else -> FluxTextPrimary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PreviewTopBar(
    title: String,
    renderRes: RenderResolution,
    canExport: Boolean,
    onOpenExport: () -> Unit,
    onNavigateBack: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back_button),
                    tint = FluxTextPrimary
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = FluxTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${renderRes.tier.label} (${renderRes.width}×${renderRes.height})",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxLavender
                )
            }
            if (canExport) {
                Button(
                    onClick = onOpenExport,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FluxViolet,
                        contentColor = FluxTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_export_dialog_button")
                ) {
                    Icon(Icons.Default.MovieCreation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun PreviewViewportCard(
    timeline: ProjectTimeline,
    bitmap: ImageBitmap?,
    renderRes: RenderResolution,
    notices: List<UnsupportedFeatureNotice>
) {
    val canvasW = (timeline.canvasSize?.width ?: 1080).toFloat()
    val canvasH = (timeline.canvasSize?.height ?: 1920).toFloat()
    val ratio = (canvasW / canvasH.coerceAtLeast(1f)).coerceIn(0.4f, 2.4f)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_viewport_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 310.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .aspectRatio(ratio)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FluxBackground)
                        .border(1.dp, FluxOutline, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "Frame preview project Alight Motion",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = "Merender frame preview...",
                            style = MaterialTheme.typography.bodySmall,
                            color = FluxTextMuted
                        )
                    }
                }
            }

            if (notices.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = FluxAmberContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, FluxAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = FluxAmber, modifier = Modifier.size(16.dp))
                        Text(
                            text = "${notices.size} catatan fallback (${notices.first().category}): ${notices.first().message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    text = "Canvas XML: ${canvasW.toInt()}×${canvasH.toInt()} · Render Adaptif: ${renderRes.width}×${renderRes.height}",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextMuted
                )
            }
        }
    }
}

@Composable
private fun PlaybackControlsCard(
    state: PlaybackState,
    onTogglePlayPause: () -> Unit,
    onJumpStart: () -> Unit,
    onStepFrames: (Int) -> Unit,
    onScrubTo: (Long) -> Unit
) {
    val maxDur = state.durationMs.coerceAtLeast(1L).toFloat()
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_playback_controls")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = FormatUtils.formatDurationMs(state.currentPositionMs),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = FluxLavender
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = onJumpStart, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Ke awal project", tint = FluxTextSecondary)
                    }
                    IconButton(onClick = { onStepFrames(-1) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "Mundur 1 frame", tint = FluxTextSecondary)
                    }
                    Button(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluxViolet,
                            contentColor = FluxTextPrimary
                        ),
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("preview_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (state.isPlaying) "Pause preview" else "Putar preview"
                        )
                    }
                    IconButton(onClick = { onStepFrames(1) }, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "Maju 1 frame", tint = FluxTextSecondary)
                    }
                }
                Text(
                    text = FormatUtils.formatDurationMs(state.durationMs),
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = FluxTextSecondary
                )
            }

            Slider(
                value = state.currentPositionMs.toFloat().coerceIn(0f, maxDur),
                onValueChange = { onScrubTo(it.roundToLong()) },
                valueRange = 0f..maxDur,
                colors = SliderDefaults.colors(
                    thumbColor = FluxLavender,
                    activeTrackColor = FluxViolet,
                    inactiveTrackColor = FluxSurfaceHigh
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("preview_scrub_slider")
            )
        }
    }
}

@Composable
private fun PreviewStudioTabs(
    selectedTab: Int,
    layerCount: Int,
    audioCount: Int,
    onSelectTab: (Int) -> Unit
) {
    TabRow(
        selectedTabIndex = selectedTab,
        containerColor = FluxSurfaceLow,
        contentColor = FluxLavender,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, FluxOutlineSubtle, RoundedCornerShape(12.dp))
    ) {
        Tab(
            selected = selectedTab == 0,
            onClick = { onSelectTab(0) },
            modifier = Modifier.testTag("preview_tab_layers"),
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Layer ($layerCount)", maxLines = 1)
                }
            }
        )
        Tab(
            selected = selectedTab == 1,
            onClick = { onSelectTab(1) },
            modifier = Modifier.testTag("preview_tab_audio"),
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Audiotrack, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Audio Timeline ($audioCount)", maxLines = 1)
                }
            }
        )
    }
}

@Composable
private fun LayersAndInspectorPanel(
    timeline: ProjectTimeline,
    evaluatedFrame: EvaluatedProjectFrame?,
    selectedLayerKey: String?,
    onSelectLayer: (String?) -> Unit
) {
    val evalByKey = evaluatedFrame?.allLayers?.associateBy { it.layerKey }.orEmpty()
    val selectedEval = selectedLayerKey?.let { evalByKey[it] }
    val selectedRaw = timeline.findLayerByKey(selectedLayerKey)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (selectedEval != null && selectedRaw != null) {
            SelectedLayerPreviewCard(evalLayer = selectedEval)
        }

        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = FluxSurface),
            border = BorderStroke(1.dp, FluxOutlineSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Daftar Layer (${timeline.layers.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = FluxTextPrimary
                )
                timeline.layers.forEach { layer ->
                    val eval = evalByKey[layer.internalKey]
                    val isSelected = layer.internalKey == selectedLayerKey
                    val isActiveNow = eval?.isActiveAtTime == true
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) FluxVioletContainer else FluxSurfaceLow,
                        border = BorderStroke(1.dp, if (isSelected) FluxLavender else FluxOutlineSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectLayer(layer.internalKey) }
                            .testTag("preview_layer_item_${layer.zOrder}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (isActiveNow) FluxEmerald else FluxTextMuted)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = layer.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = FluxTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${layer.type.displayLabel} · z=${layer.zOrder} · " +
                                        FormatUtils.formatTimelineShort(
                                            layer.startTimeMs ?: 0L,
                                            layer.endTimeMs ?: (timeline.durationMs ?: 0L)
                                        ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FluxTextSecondary
                                )
                            }
                            if (layer.effects.any { !it.isKnownEffect }) {
                                Text(
                                    text = "FX?",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FluxAmber
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectedLayerPreviewCard(
    evalLayer: EvaluatedLayerState
) {
    val tr = evalLayer.transform
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurfaceLow),
        border = BorderStroke(1.dp, FluxLavender.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("preview_selected_layer_detail")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Detail Layer: ${evalLayer.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = FluxLavender
                )
                Text(
                    text = if (evalLayer.isActiveAtTime) "Aktif" else "Di luar waktu",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (evalLayer.isActiveAtTime) FluxEmerald else FluxTextMuted
                )
            }
            HorizontalDivider(color = FluxOutlineSubtle)
            Text(
                text = "Pos: ${tr.position.formatted("px")} · Scale: ${tr.scale.formatted()} · Rot: ${String.format(java.util.Locale.US, "%.1f°", tr.rotationDegrees)} · Opacity: ${(tr.opacity * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                color = FluxTextPrimary
            )
            if (evalLayer.unsupportedEffectIds.isNotEmpty()) {
                Text(
                    text = "Effect belum didukung: ${evalLayer.unsupportedEffectIds.joinToString()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxAmber
                )
            }
        }
    }
}
