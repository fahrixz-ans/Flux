package com.fantrative.am2dpc.fns.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.fantrative.am2dpc.fns.ui.theme.FluxMotionTheme

object Am2dpcRoutes {
    const val HOME = "home"
    const val TIMELINE_ANALYSIS = "timeline_analysis"
    const val MEDIA_RELINKER = "media_relinker"
    const val PREVIEW_STUDIO = "preview_studio"
    const val AUDIO_EXTRACTOR = "audio_extractor"
    const val SETTINGS = "settings"
}

@Composable
fun Am2dpcApp(
    importViewModel: XmlImportViewModel = viewModel(
        factory = XmlImportViewModel.Factory(
            LocalContext.current.applicationContext as Application
        )
    ),
    timelineAnalysisViewModel: TimelineAnalysisViewModel = viewModel(),
    previewStudioViewModel: PreviewStudioViewModel = viewModel(
        factory = PreviewStudioViewModel.Factory(
            LocalContext.current.applicationContext as Application
        )
    )
) {
    FluxMotionTheme {
        val navController = rememberNavController()
        val uiState by importViewModel.uiState.collectAsStateWithLifecycle()
        val extractionState by previewStudioViewModel.audioExtractionState.collectAsStateWithLifecycle()
        var pendingLayerKey by rememberSaveable { mutableStateOf<String?>(null) }

        LaunchedEffect(uiState.projectTimeline, uiState.mediaItems) {
            previewStudioViewModel.bindProject(uiState.projectTimeline, uiState.mediaItems)
        }

        NavHost(
            navController = navController,
            startDestination = Am2dpcRoutes.HOME
        ) {
            composable(Am2dpcRoutes.HOME) {
                HomeScreen(
                    viewModel = importViewModel,
                    onOpenTimelineAnalyzer = { layerKey ->
                        pendingLayerKey = layerKey
                        navController.navigate(Am2dpcRoutes.TIMELINE_ANALYSIS) {
                            launchSingleTop = true
                        }
                    },
                    onOpenMediaRelinker = {
                        navController.navigate(Am2dpcRoutes.MEDIA_RELINKER) {
                            launchSingleTop = true
                        }
                    },
                    onOpenPreviewStudio = {
                        navController.navigate(Am2dpcRoutes.PREVIEW_STUDIO) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAudioExtractor = {
                        navController.navigate(Am2dpcRoutes.AUDIO_EXTRACTOR) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = {
                        navController.navigate(Am2dpcRoutes.SETTINGS) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(Am2dpcRoutes.TIMELINE_ANALYSIS) {
                TimelineAnalysisScreen(
                    timeline = uiState.projectTimeline,
                    initialLayerKey = pendingLayerKey,
                    validationReport = uiState.validationReport,
                    relinkSummary = uiState.relinkSummary,
                    onOpenMediaRelinker = {
                        navController.navigate(Am2dpcRoutes.MEDIA_RELINKER) {
                            launchSingleTop = true
                        }
                    },
                    analysisViewModel = timelineAnalysisViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Am2dpcRoutes.MEDIA_RELINKER) {
                MediaRelinkerScreen(
                    mediaItems = uiState.mediaItems,
                    summary = uiState.relinkSummary,
                    isProcessing = uiState.isMediaProcessing,
                    statusDetail = uiState.statusDetail,
                    onRelinkSingleMedia = importViewModel::relinkSingleMedia,
                    onRelinkMultipleMedia = importViewModel::relinkMultipleMedia,
                    onClearMapping = importViewModel::clearMediaMapping,
                    onRefreshMedia = importViewModel::refreshMediaStatuses,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Am2dpcRoutes.PREVIEW_STUDIO) {
                PreviewStudioScreen(
                    timeline = uiState.projectTimeline,
                    mediaItems = uiState.mediaItems,
                    studioViewModel = previewStudioViewModel,
                    onOpenAudioExtractor = {
                        navController.navigate(Am2dpcRoutes.AUDIO_EXTRACTOR) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Am2dpcRoutes.AUDIO_EXTRACTOR) {
                AudioExtractorScreen(
                    state = extractionState,
                    hasActiveProject = uiState.projectTimeline != null,
                    onPickVideo = previewStudioViewModel::onVideoSelectedForExtraction,
                    onOutputFileNameChange = previewStudioViewModel::updateExtractionOutputFileName,
                    onStartExtraction = previewStudioViewModel::startAudioExtraction,
                    onCancelExtraction = previewStudioViewModel::cancelAudioExtraction,
                    onToggleAudioPlayback = previewStudioViewModel::toggleExtractedAudioPlayback,
                    onStopAudioPlayback = previewStudioViewModel::stopExtractedAudioPreview,
                    onSaveToSaf = previewStudioViewModel::saveExtractedAudioToSaf,
                    onAddToAudioTimeline = {
                        previewStudioViewModel.addExtractedAudioToTimeline()
                    },
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(Am2dpcRoutes.SETTINGS) {
                SettingsScreen(
                    capabilities = uiState.capabilities,
                    shizukuStatus = uiState.shizukuStatus,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
        }
    }
}
