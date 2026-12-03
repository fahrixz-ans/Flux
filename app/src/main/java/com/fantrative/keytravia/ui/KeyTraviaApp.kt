package com.fantrative.keytravia.ui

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
import com.fantrative.keytravia.ui.theme.FluxMotionTheme

object KeyTraviaRoutes {
    const val HOME = "home"
    const val TIMELINE_ANALYSIS = "timeline_analysis"
    const val MEDIA_RELINKER = "media_relinker"
    const val PREVIEW_STUDIO = "preview_studio"
    const val AUDIO_EXTRACTOR = "audio_extractor"
    const val TOOLS = "tools"
    const val SETTINGS = "settings"
}

@Composable
fun KeyTraviaApp(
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
    ),
    toolsViewModel: ToolsViewModel = viewModel(
        factory = ToolsViewModel.Factory(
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
            startDestination = KeyTraviaRoutes.HOME
        ) {
            composable(KeyTraviaRoutes.HOME) {
                HomeScreen(
                    viewModel = importViewModel,
                    onOpenTimelineAnalyzer = { layerKey ->
                        pendingLayerKey = layerKey
                        navController.navigate(KeyTraviaRoutes.TIMELINE_ANALYSIS) {
                            launchSingleTop = true
                        }
                    },
                    onOpenMediaRelinker = {
                        navController.navigate(KeyTraviaRoutes.MEDIA_RELINKER) {
                            launchSingleTop = true
                        }
                    },
                    onOpenPreviewStudio = {
                        navController.navigate(KeyTraviaRoutes.PREVIEW_STUDIO) {
                            launchSingleTop = true
                        }
                    },
                    onOpenAudioExtractor = {
                        navController.navigate(KeyTraviaRoutes.AUDIO_EXTRACTOR) {
                            launchSingleTop = true
                        }
                    },
                    onOpenTools = {
                        navController.navigate(KeyTraviaRoutes.TOOLS) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = {
                        navController.navigate(KeyTraviaRoutes.SETTINGS) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(KeyTraviaRoutes.TIMELINE_ANALYSIS) {
                TimelineAnalysisScreen(
                    timeline = uiState.projectTimeline,
                    initialLayerKey = pendingLayerKey,
                    validationReport = uiState.validationReport,
                    relinkSummary = uiState.relinkSummary,
                    onOpenMediaRelinker = {
                        navController.navigate(KeyTraviaRoutes.MEDIA_RELINKER) {
                            launchSingleTop = true
                        }
                    },
                    analysisViewModel = timelineAnalysisViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(KeyTraviaRoutes.MEDIA_RELINKER) {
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
            composable(KeyTraviaRoutes.PREVIEW_STUDIO) {
                PreviewStudioScreen(
                    timeline = uiState.projectTimeline,
                    mediaItems = uiState.mediaItems,
                    studioViewModel = previewStudioViewModel,
                    onOpenAudioExtractor = {
                        navController.navigate(KeyTraviaRoutes.AUDIO_EXTRACTOR) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(KeyTraviaRoutes.AUDIO_EXTRACTOR) {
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
            composable(KeyTraviaRoutes.TOOLS) {
                ToolsScreen(
                    activeTimeline = uiState.projectTimeline,
                    toolsViewModel = toolsViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(KeyTraviaRoutes.SETTINGS) {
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
