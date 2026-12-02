package com.fahrixz.fluxmotion.ui

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.fahrixz.fluxmotion.ui.theme.FluxMotionTheme

object FluxRoutes {
    const val HOME = "home"
    const val SETTINGS = "settings"
}

@Composable
fun FluxMotionApp(
    importViewModel: XmlImportViewModel = viewModel(
        factory = XmlImportViewModel.Factory(
            LocalContext.current.applicationContext as Application
        )
    )
) {
    FluxMotionTheme {
        val navController = rememberNavController()
        val uiState by importViewModel.uiState.collectAsStateWithLifecycle()

        NavHost(
            navController = navController,
            startDestination = FluxRoutes.HOME
        ) {
            composable(FluxRoutes.HOME) {
                HomeScreen(
                    viewModel = importViewModel,
                    onOpenSettings = {
                        navController.navigate(FluxRoutes.SETTINGS) {
                            launchSingleTop = true
                        }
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
