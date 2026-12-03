package com.fahrixz.fluxmotion.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.fahrixz.fluxmotion.model.FeatureSupportStatus
import com.fahrixz.fluxmotion.model.PipelineCapability
import com.fahrixz.fluxmotion.shizuku.ShizukuStatusSnapshot
import com.fahrixz.fluxmotion.ui.theme.FluxAmber
import com.fahrixz.fluxmotion.ui.theme.FluxAmberContainer
import com.fahrixz.fluxmotion.ui.theme.FluxBackground
import com.fahrixz.fluxmotion.ui.theme.FluxEmerald
import com.fahrixz.fluxmotion.ui.theme.FluxEmeraldContainer
import com.fahrixz.fluxmotion.ui.theme.FluxLavender
import com.fahrixz.fluxmotion.ui.theme.FluxOutline
import com.fahrixz.fluxmotion.ui.theme.FluxOutlineSubtle
import com.fahrixz.fluxmotion.ui.theme.FluxSurface
import com.fahrixz.fluxmotion.ui.theme.FluxSurfaceLow
import com.fahrixz.fluxmotion.ui.theme.FluxTextMuted
import com.fahrixz.fluxmotion.ui.theme.FluxTextPrimary
import com.fahrixz.fluxmotion.ui.theme.FluxTextSecondary

@Composable
fun SettingsScreen(
    capabilities: List<PipelineCapability>,
    shizukuStatus: ShizukuStatusSnapshot,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = FluxBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Top Bar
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
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.settings_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = FluxTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.settings_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextSecondary
                            )
                        }
                    }
                }

                // Storage & Security Section
                SettingsGroupCard(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.settings_section_storage)
                ) {
                    SettingsOptionItem(
                        title = "Android Storage Access Framework (SAF)",
                        description = "Pembacaan XML dilakukan lokal secara baca-saja tanpa izin penyimpanan luas dan tanpa mengubah file XML asli.",
                        badgeText = stringResource(R.string.badge_phase1_ready),
                        isSupported = true
                    )
                }

                // CapCut Integration Section
                SettingsGroupCard(
                    icon = Icons.Default.FolderShared,
                    title = stringResource(R.string.settings_section_capcut)
                ) {
                    SettingsOptionItem(
                        title = "Pemilihan Draft CapCut Tujuan (SAF)",
                        description = "Menentukan folder draft CapCut sasaran melalui pemilih folder resmi Android.",
                        badgeText = stringResource(R.string.badge_unsupported),
                        isSupported = false
                    )
                    HorizontalDivider(color = FluxOutlineSubtle)
                    SettingsOptionItem(
                        title = "Penyuntikan Preset sebagai Layer Tambahan",
                        description = "Menyisipkan layer Alight Motion ke draft CapCut yang sudah ada tanpa menimpa timeline utama.",
                        badgeText = stringResource(R.string.badge_unsupported),
                        isSupported = false
                    )
                    HorizontalDivider(color = FluxOutlineSubtle)
                    SettingsOptionItem(
                        title = "Backup Draft Otomatis Sebelum Perubahan",
                        description = "Menyalin cadangan draft sebelum modifikasi dilakukan.",
                        badgeText = stringResource(R.string.badge_unsupported),
                        isSupported = false
                    )
                }

                // Shizuku Integration Section
                SettingsGroupCard(
                    icon = Icons.Default.AdminPanelSettings,
                    title = stringResource(R.string.settings_section_shizuku)
                ) {
                    SettingsOptionItem(
                        title = "Status Layanan & Izin Shizuku",
                        description = shizukuStatus.detail,
                        badgeText = shizukuStatus.state.statusLabel,
                        isSupported = false
                    )
                }

                // Modular Pipeline Roadmap
                SettingsGroupCard(
                    icon = Icons.Default.Route,
                    title = stringResource(R.string.settings_section_pipeline)
                ) {
                    capabilities.forEachIndexed { index, capability ->
                        if (index > 0) {
                            HorizontalDivider(color = FluxOutlineSubtle)
                        }
                        SettingsOptionItem(
                            title = capability.title,
                            description = capability.description,
                            badgeText = capability.status.label,
                            isSupported = capability.status == FeatureSupportStatus.SUPPORTED_PHASE_1
                        )
                    }
                }

                // About Card
                SettingsGroupCard(
                    icon = Icons.Default.Info,
                    title = stringResource(R.string.settings_section_about)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "${stringResource(R.string.app_name)} · ${stringResource(R.string.app_full_name)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = FluxTextPrimary
                        )
                        Text(
                            text = stringResource(R.string.app_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = FluxLavender
                        )
                        Text(
                            text = "Stage 3 (XML Parser & Timeline Reconstruction) · Package: com.fahrixz.fluxmotion · Minimum SDK: Android 8.0 (API 26)",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextMuted
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = FluxLavender,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = FluxTextPrimary
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsOptionItem(
    title: String,
    description: String,
    badgeText: String,
    isSupported: Boolean
) {
    val badgeColor = if (isSupported) FluxEmerald else FluxAmber
    val badgeBg = if (isSupported) FluxEmeraldContainer else FluxAmberContainer

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = FluxTextPrimary,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = badgeBg,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextSecondary
        )
    }
}
