package com.fantrative.keytravia.ui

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
import com.fantrative.keytravia.BuildConfig
import com.fantrative.keytravia.R
import com.fantrative.keytravia.model.FeatureSupportStatus
import com.fantrative.keytravia.model.PipelineCapability
import com.fantrative.keytravia.shizuku.ShizukuStatusSnapshot
import com.fantrative.keytravia.ui.theme.FluxAmber
import com.fantrative.keytravia.ui.theme.FluxAmberContainer
import com.fantrative.keytravia.ui.theme.FluxBackground
import com.fantrative.keytravia.ui.theme.FluxEmerald
import com.fantrative.keytravia.ui.theme.FluxEmeraldContainer
import com.fantrative.keytravia.ui.theme.FluxLavender
import com.fantrative.keytravia.ui.theme.FluxOutlineSubtle
import com.fantrative.keytravia.ui.theme.FluxSurface
import com.fantrative.keytravia.ui.theme.FluxSurfaceLow
import com.fantrative.keytravia.ui.theme.FluxTextMuted
import com.fantrative.keytravia.ui.theme.FluxTextPrimary
import com.fantrative.keytravia.ui.theme.FluxTextSecondary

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

                SettingsGroupCard(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.settings_section_storage)
                ) {
                    SettingsOptionItem(
                        title = "Android Storage Access Framework (SAF)",
                        description = "Pembacaan XML, penambahan audio, dan penyimpanan hasil export dilakukan lokal melalui SAF tanpa izin penyimpanan luas.",
                        badgeText = stringResource(R.string.badge_phase1_ready),
                        status = FeatureSupportStatus.SUPPORTED_PHASE_1
                    )
                }

                SettingsGroupCard(
                    icon = Icons.Default.FolderShared,
                    title = stringResource(R.string.settings_section_capcut)
                ) {
                    SettingsOptionItem(
                        title = "Pemilihan Draft CapCut Tujuan (SAF)",
                        description = "Menelusuri dan memilih folder draft CapCut Mobile atau PC secara dinamis melalui Storage Access Framework di menu Tools.",
                        badgeText = stringResource(R.string.badge_phase1_ready),
                        status = FeatureSupportStatus.SUPPORTED_PHASE_1
                    )
                    HorizontalDivider(color = FluxOutlineSubtle)
                    SettingsOptionItem(
                        title = "Penyuntikan Preset & Konversi PC→Mobile Aman",
                        description = "Menyisipkan layer Alight Motion atau mengadaptasi draft CapCut PC dengan mempertahankan audio dan field JSON asli.",
                        badgeText = stringResource(R.string.badge_phase1_ready),
                        status = FeatureSupportStatus.SUPPORTED_PHASE_1
                    )
                    HorizontalDivider(color = FluxOutlineSubtle)
                    SettingsOptionItem(
                        title = "Backup Terverifikasi SHA-256 & Rollback Otomatis",
                        description = "Membuat cadangan terverifikasi di penyimpanan internal sebelum menulis, meminta konfirmasi pengguna, serta mendukung pemulihan.",
                        badgeText = stringResource(R.string.badge_phase1_ready),
                        status = FeatureSupportStatus.SUPPORTED_PHASE_1
                    )
                }

                SettingsGroupCard(
                    icon = Icons.Default.AdminPanelSettings,
                    title = stringResource(R.string.settings_section_shizuku)
                ) {
                    SettingsOptionItem(
                        title = "Status Layanan & Izin Shizuku",
                        description = shizukuStatus.detail,
                        badgeText = shizukuStatus.state.statusLabel,
                        status = when {
                            shizukuStatus.isReady -> FeatureSupportStatus.SUPPORTED_PHASE_1
                            shizukuStatus.isBinderAlive -> FeatureSupportStatus.PARTIAL
                            else -> FeatureSupportStatus.UNSUPPORTED
                        }
                    )
                }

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
                            status = capability.status
                        )
                    }
                }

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
                            text = "Dikembangkan oleh Fantrative · Stage 6 (Asset Intelligence, 314 Effect Schemas, Effect Graph, Hybrid GLES/Canvas Renderer, Shizuku Discovery & Safe CapCut Injector) · Package: ${BuildConfig.APPLICATION_ID} · Min SDK: Android 8.0 (API 26)",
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
    status: FeatureSupportStatus
) {
    val (badgeColor, badgeBg) = when (status) {
        FeatureSupportStatus.SUPPORTED_PHASE_1 -> FluxEmerald to FluxEmeraldContainer
        FeatureSupportStatus.PARTIAL -> FluxLavender to FluxSurfaceLow
        FeatureSupportStatus.UNSUPPORTED -> FluxAmber to FluxAmberContainer
    }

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
