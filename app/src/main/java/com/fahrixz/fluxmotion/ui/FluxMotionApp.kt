package com.fahrixz.fluxmotion.ui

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
import com.fahrixz.fluxmotion.ui.theme.FluxMotionTheme

object FluxRoutes {
    const val HOME = "home"
    const val TIMELINE_ANALYSIS = "timeline_analysis"
    const val SETTINGS = "settings"
}

@Composable
fun FluxMotionApp(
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
            startDestination = FluxRoutes.HOME
        ) {
            composable(FluxRoutes.HOME) {
                HomeScreen(
                    viewModel = importViewModel,
                    onOpenTimelineAnalyzer = { layerKey ->
                        pendingLayerKey = layerKey
                        navController.navigate(FluxRoutes.TIMELINE_ANALYSIS) {
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = {
                        navController.navigate(FluxRoutes.SETTINGS) {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable(FluxRoutes.TIMELINE_ANALYSIS) {
                TimelineAnalysisScreen(
                    timeline = uiState.projectTimeline,
                    initialLayerKey = pendingLayerKey,
                    analysisViewModel = timelineAnalysisViewModel,
                    onNavigateBack = {
                        navController.popBackStack()
                    }
                )
            }
            composable(FluxRoutes.SETTINGS) {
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
