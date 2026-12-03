package com.fantrative.am2dpc.fns.ui

import android.app.Application
import androidx.compose.runtime.Composable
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
    const val SETTINGS = "settings"
}

@Composable
fun Am2dpcApp(
    importViewModel: XmlImportViewModel = viewModel(
        factory = XmlImportViewModel.Factory(
            LocalContext.current.applicationContext as Application
        )
    ),
    timelineAnalysisViewModel: TimelineAnalysisViewModel = viewModel()
) {
    FluxMotionTheme {
        val navController = rememberNavController()
        val uiState by importViewModel.uiState.collectAsStateWithLifecycle()
        var pendingLayerKey by rememberSaveable { mutableStateOf<String?>(null) }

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
