package com.fantrative.keytravia.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Scanner
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fantrative.keytravia.R
import com.fantrative.keytravia.assets.AssetConversionStatus
import com.fantrative.keytravia.draft.ConversionCompatibilityStatus
import com.fantrative.keytravia.draft.DiscoveredDraft
import com.fantrative.keytravia.draft.DraftDiscoveryStatus
import com.fantrative.keytravia.draft.DraftInjectionOperationState
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.ui.theme.FluxAmber
import com.fantrative.keytravia.ui.theme.FluxAmberContainer
import com.fantrative.keytravia.ui.theme.FluxBackground
import com.fantrative.keytravia.ui.theme.FluxEmerald
import com.fantrative.keytravia.ui.theme.FluxEmeraldContainer
import com.fantrative.keytravia.ui.theme.FluxLavender
import com.fantrative.keytravia.ui.theme.FluxLavenderContainer
import com.fantrative.keytravia.ui.theme.FluxOutline
import com.fantrative.keytravia.ui.theme.FluxOutlineSubtle
import com.fantrative.keytravia.ui.theme.FluxRose
import com.fantrative.keytravia.ui.theme.FluxRoseContainer
import com.fantrative.keytravia.ui.theme.FluxSurface
import com.fantrative.keytravia.ui.theme.FluxSurfaceHigh
import com.fantrative.keytravia.ui.theme.FluxSurfaceLow
import com.fantrative.keytravia.ui.theme.FluxTextMuted
import com.fantrative.keytravia.ui.theme.FluxTextPrimary
import com.fantrative.keytravia.ui.theme.FluxTextSecondary
import com.fantrative.keytravia.ui.theme.FluxViolet

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(
    activeTimeline: ProjectTimeline?,
    toolsViewModel: ToolsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by toolsViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(activeTimeline) {
        toolsViewModel.bindTimeline(activeTimeline)
    }

    val draftFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            toolsViewModel.onSafDraftFolderPicked(uri)
        }
    }

    val assetFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            toolsViewModel.scanAssetFolder(uri)
        }
    }

    if (state.showConfirmDialog && state.diffSummary != null) {
        val diff = state.diffSummary!!
        AlertDialog(
            onDismissRequest = toolsViewModel::dismissConfirmDialog,
            containerColor = FluxSurface,
            title = {
                Text(
                    text = "Konfirmasi Inject Draft CapCut",
                    color = FluxTextPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Target: ${diff.targetDraftTitle}",
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxLavender
                    )
                    Text(
                        text = "• Track baru ditambahkan: +${diff.addedTracksCount} (${diff.addedSegmentsCount} segmen)\n" +
                            "• Track audio asli dipertahankan: ${diff.preservedAudioTracksCount}\n" +
                            "• Offset waktu: ${diff.offsetAppliedMs} ms\n" +
                            "• Canvas: ${diff.canvasAdaptedLabel}\n" +
                            "• Backup SHA-256: ${diff.backupRecord.contentSha256.take(16)}...",
                        style = MaterialTheme.typography.bodySmall,
                        color = FluxTextPrimary
                    )
                    if (diff.warnings.isNotEmpty()) {
                        Text(
                            text = diff.warnings.joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxAmber
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = toolsViewModel::confirmAndInject,
                    colors = ButtonDefaults.buttonColors(containerColor = FluxEmerald, contentColor = FluxBackground),
                    modifier = Modifier.testTag("confirm_inject_dialog_button")
                ) {
                    Text("Setujui & Inject")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = toolsViewModel::dismissConfirmDialog,
                    modifier = Modifier.testTag("cancel_inject_dialog_button")
                ) {
                    Text("Batal", color = FluxTextSecondary)
                }
            }
        )
    }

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
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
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
                                .testTag("tools_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back_button),
                                tint = FluxTextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Tools & CapCut Studio",
                                style = MaterialTheme.typography.titleLarge,
                                color = FluxTextPrimary
                            )
                            Text(
                                text = "Asset Intelligence, Effect Graph, Shizuku, Discovery & Safe Draft Injector",
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextSecondary
                            )
                        }
                    }
                }

                SecondaryTabRow(
                    selectedTabIndex = state.selectedTab.ordinal,
                    containerColor = FluxSurface,
                    contentColor = FluxLavender
                ) {
                    ToolsTab.entries.forEach { tab ->
                        Tab(
                            selected = state.selectedTab == tab,
                            onClick = { toolsViewModel.selectTab(tab) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tools_tab_${tab.name.lowercase()}"),
                            text = {
                                Text(
                                    text = tab.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }

                state.statusNotice?.let { notice ->
                    Surface(
                        color = FluxLavenderContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, FluxOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            color = FluxTextPrimary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                when (state.selectedTab) {
                    ToolsTab.CAPCUT_STUDIO -> CapCutStudioTabContent(
                        state = state,
                        activeTimeline = activeTimeline,
                        onPickDraftFolder = { draftFolderLauncher.launch(null) },
                        onScanDrafts = toolsViewModel::scanCapCutDrafts,
                        onRefreshShizuku = toolsViewModel::refreshShizukuStatus,
                        onRequestShizukuPermission = toolsViewModel::requestShizukuPermission,
                        onSelectDraft = toolsViewModel::selectDraftTarget,
                        onOffsetChange = toolsViewModel::updateOffsetMs,
                        onCanvasChange = toolsViewModel::updateTargetCanvas,
                        onPrepareConversion = { toolsViewModel.prepareConversion(activeTimeline) },
                        onBackupAndConfirm = toolsViewModel::createBackupAndPreviewDiff,
                        onRestoreBackup = toolsViewModel::restoreFromBackup
                    )

                    ToolsTab.EFFECT_GRAPH -> EffectGraphTabContent(
                        state = state,
                        activeTimeline = activeTimeline
                    )

                    ToolsTab.ASSET_SCAN -> AssetScannerTabContent(
                        state = state,
                        onPickAssetFolder = { assetFolderLauncher.launch(null) },
                        onClearCache = toolsViewModel::clearAssetCache
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun CapCutStudioTabContent(
    state: ToolsUiState,
    activeTimeline: ProjectTimeline?,
    onPickDraftFolder: () -> Unit,
    onScanDrafts: () -> Unit,
    onRefreshShizuku: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onSelectDraft: (DiscoveredDraft) -> Unit,
    onOffsetChange: (String) -> Unit,
    onCanvasChange: (String, String) -> Unit,
    onPrepareConversion: () -> Unit,
    onBackupAndConfirm: () -> Unit,
    onRestoreBackup: (com.fantrative.keytravia.draft.DraftBackupRecord) -> Unit
) {
    // 1. Shizuku Status Card
    ToolsSectionCard(
        title = "Status Layanan Shizuku & Izin Sistem",
        icon = Icons.Default.AdminPanelSettings
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolsBadge(
                text = state.shizukuStatus.state.statusLabel,
                color = if (state.shizukuStatus.isReady) FluxEmerald else FluxAmber,
                container = if (state.shizukuStatus.isReady) FluxEmeraldContainer else FluxAmberContainer
            )
            TextButton(onClick = onRefreshShizuku, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Periksa")
            }
        }
        Text(
            text = state.shizukuStatus.detail,
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextSecondary
        )
        if (state.shizukuStatus.isBinderAlive && !state.shizukuStatus.hasPermission) {
            Button(
                onClick = onRequestShizukuPermission,
                colors = ButtonDefaults.buttonColors(containerColor = FluxViolet, contentColor = FluxTextPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("request_shizuku_permission_button")
            ) {
                Text("Minta Izin Shizuku")
            }
        }
    }

    // 2. Dynamic Draft Discovery Card
    ToolsSectionCard(
        title = "Draft Discovery CapCut Mobile / PC",
        icon = Icons.Default.FolderOpen
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPickDraftFolder,
                colors = ButtonDefaults.buttonColors(containerColor = FluxViolet, contentColor = FluxTextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("pick_draft_saf_folder_button")
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih Folder (SAF)", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = onScanDrafts,
                enabled = !state.isScanningDrafts,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("scan_drafts_button")
            ) {
                if (state.isScanningDrafts) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = "Pindai ulang draft", modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text("Pindai")
            }
        }

        val discovery = state.discoveryResult
        if (discovery != null) {
            val installedText = discovery.capCutPackages.filter { it.isInstalled }
                .joinToString { "${it.displayName} v${it.versionName ?: "?"}" }
                .ifBlank { "CapCut tidak terdeteksi langsung; gunakan folder SAF." }
            Text(
                text = "Android API ${discovery.androidApiLevel} · Folder SAF tersimpan: ${discovery.persistedSafFolderCount} · $installedText",
                style = MaterialTheme.typography.labelSmall,
                color = FluxTextSecondary
            )

            if (discovery.drafts.isEmpty()) {
                Text(
                    text = "Belum ada folder draft ditemukan. Pilih folder draft CapCut atau folder draft PC melalui SAF di atas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxAmber
                )
            } else {
                discovery.drafts.forEach { draft ->
                    val isSelected = state.selectedDraft?.rootPathOrUri == draft.rootPathOrUri
                    Surface(
                        color = if (isSelected) FluxLavenderContainer.copy(alpha = 0.45f) else FluxSurfaceLow,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (isSelected) FluxLavender else FluxOutlineSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectDraft(draft) }
                            .testTag("discovered_draft_${draft.draftId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isSelected, onClick = { onSelectDraft(draft) })
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = draft.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = FluxTextPrimary
                                )
                                Text(
                                    text = "${draft.platformFormat.label} · ${draft.statusDetail}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FluxTextSecondary
                                )
                            }
                            ToolsBadge(
                                text = draft.status.label,
                                color = if (draft.status == DraftDiscoveryStatus.PROCESSABLE) FluxEmerald else FluxAmber,
                                container = if (draft.status == DraftDiscoveryStatus.PROCESSABLE) FluxEmeraldContainer else FluxAmberContainer
                            )
                        }
                    }
                }
            }
        }
    }

    // 3. Target Analysis + Offset & Canvas Converter + Backup & Safe Injection
    if (state.draftAnalysis != null) {
        val analysis = state.draftAnalysis
        ToolsSectionCard(
            title = "Analisis Draft Target & Konverter",
            icon = Icons.Default.Transform
        ) {
            Text(
                text = "${analysis.draftTitle} (${analysis.platformFormat.label})",
                style = MaterialTheme.typography.titleSmall,
                color = FluxLavender
            )
            Text(
                text = "Durasi: ${FormatUtils.formatDurationMs(analysis.durationUs / 1000L)} · ${analysis.canvasWidth}×${analysis.canvasHeight} · " +
                    "Track Video: ${analysis.videoTrackCount} · Audio Dipertahankan: ${analysis.audioTrackCount} · Unknown Keys: ${analysis.unknownRootKeys.size}",
                style = MaterialTheme.typography.bodySmall,
                color = FluxTextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = state.offsetMsInput,
                    onValueChange = onOffsetChange,
                    label = { Text("Offset (ms)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("converter_offset_input")
                )
                OutlinedTextField(
                    value = state.targetWidthInput,
                    onValueChange = { onCanvasChange(it, state.targetHeightInput) },
                    label = { Text("Lebar") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = state.targetHeightInput,
                    onValueChange = { onCanvasChange(state.targetWidthInput, it) },
                    label = { Text("Tinggi") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Button(
                onClick = onPrepareConversion,
                colors = ButtonDefaults.buttonColors(containerColor = FluxLavender, contentColor = FluxBackground),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("prepare_conversion_button")
            ) {
                Text(
                    if (activeTimeline != null) "Konversi XML ke Target Draft & Cek Kompatibilitas"
                    else "Adaptasi Draft PC → Mobile & Cek Kompatibilitas"
                )
            }

            state.conversionReport?.let { report ->
                HorizontalDivider(color = FluxOutlineSubtle)
                Text(
                    text = "Hasil Konversi: ${report.convertedLayerCount} layer/segmen · ${report.convertedKeyframeCount} keyframe · " +
                        "Audio dipertahankan: ${report.preservedAudioTrackCount} · Canvas: ${report.offsetPlan.targetWidth}×${report.offsetPlan.targetHeight} (${report.offsetPlan.fitModeLabel})",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxEmerald
                )
                report.compatibilityEntries.take(8).forEach { entry ->
                    val badgeColor = when (entry.status) {
                        ConversionCompatibilityStatus.FULL -> FluxEmerald
                        ConversionCompatibilityStatus.PARTIAL -> FluxLavender
                        ConversionCompatibilityStatus.UNSUPPORTED -> FluxAmber
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${entry.sourceName} (${entry.category})",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = entry.status.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeColor
                        )
                    }
                }

                Button(
                    onClick = onBackupAndConfirm,
                    enabled = state.selectedDraft?.canWrite == true && report.isReadyToInject,
                    colors = ButtonDefaults.buttonColors(containerColor = FluxEmerald, contentColor = FluxBackground),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("backup_and_inject_button")
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Backup SHA-256 & Konfirmasi Inject")
                }
            }
        }
    }

    // 4. Operation State & Verified Backups Card
    RenderOperationStateBanner(state.operationState)

    if (state.savedBackups.isNotEmpty() && state.selectedDraft != null) {
        ToolsSectionCard(
            title = "Cadangan Draft Terverifikasi (${state.savedBackups.size})",
            icon = Icons.Default.Security
        ) {
            state.savedBackups.take(4).forEach { bak ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(bak.targetDraftTitle, style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                        Text(
                            "SHA-256: ${bak.contentSha256.take(14)}... · ${bak.totalBytes} B",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = { onRestoreBackup(bak) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Pulihkan")
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectGraphTabContent(
    state: ToolsUiState,
    activeTimeline: ProjectTimeline?
) {
    ToolsSectionCard(
        title = "Katalog Skema Efek Alight Motion (${state.effectStats.total} Definisi)",
        icon = Icons.Default.AutoAwesomeMotion
    ) {
        val stats = state.effectStats
        Text(
            text = "• Didukung Penuh: ${stats.fullSupported}\n" +
                "• Didukung Sebagian (Canvas/Shader): ${stats.partialSupported}\n" +
                "• Metadata / Pass-through Aman: ${stats.metadataOnly}\n" +
                "• Tidak Didukung (Shader/Script Khusus): ${stats.unsupported}",
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextPrimary
        )
    }

    ToolsSectionCard(
        title = "Effect Graph Project Aktif",
        icon = Icons.Default.Transform
    ) {
        val graphRes = state.effectGraphResult
        if (activeTimeline == null || graphRes == null) {
            Text(
                text = "Belum ada XML Alight Motion yang dianalisis. Impor & analisis XML terlebih dahulu di Beranda.",
                style = MaterialTheme.typography.bodySmall,
                color = FluxTextSecondary
            )
        } else {
            val g = graphRes.graph
            val diag = graphRes.diagnosticReport
            Text(
                text = "${g.projectTitle} · Validasi DAG: ${if (g.isValid) "Valid (${g.nodes.size} node)" else "Bermasalah"}",
                style = MaterialTheme.typography.titleSmall,
                color = if (g.isValid) FluxEmerald else FluxRose
            )
            Text(
                text = "Layer visual: ${graphRes.orderedLayerCount} · Node efek dirender: ${g.supportedEffectNodeCount} · " +
                    "Node pass-through: ${g.passThroughEffectNodeCount} · Total efek XML: ${diag.totalEffects}",
                style = MaterialTheme.typography.bodySmall,
                color = FluxTextSecondary
            )
            diag.entries.take(16).forEach { fx ->
                HorizontalDivider(color = FluxOutlineSubtle)
                Text(
                    text = "${fx.layerName} · ${fx.displayName} [${fx.supportLevel.label}]",
                    style = MaterialTheme.typography.labelMedium,
                    color = FluxTextPrimary
                )
                Text(
                    text = "  ${fx.diagnosticNote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextSecondary
                )
            }
        }
    }
}

@Composable
private fun AssetScannerTabContent(
    state: ToolsUiState,
    onPickAssetFolder: () -> Unit,
    onClearCache: () -> Unit
) {
    ToolsSectionCard(
        title = "Pemindai & Klasifikasi Asset (Magic Bytes + SHA-256)",
        icon = Icons.Default.Scanner
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPickAssetFolder,
                enabled = !state.isScanningAssets,
                colors = ButtonDefaults.buttonColors(containerColor = FluxViolet, contentColor = FluxTextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("scan_asset_folder_button")
            ) {
                if (state.isScanningAssets) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = FluxTextPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Pilih Folder Asset (SAF)")
            }
            OutlinedButton(
                onClick = onClearCache,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Reset Cache")
            }
        }

        val report = state.assetScanReport
        if (report == null) {
            Text(
                text = "Pilih folder aset XML, GLSL shader, JSON Lottie, atau media untuk memeriksa magic bytes, dependensi tersembunyi, AXML biner Android, dan file proprietary .IAP.",
                style = MaterialTheme.typography.bodySmall,
                color = FluxTextSecondary
            )
        } else {
            Text(
                text = "Total: ${report.totalCount} berkas · Cache Hit: ${report.cacheHits} · Waktu: ${report.scanDurationMs} ms",
                style = MaterialTheme.typography.titleSmall,
                color = FluxLavender
            )
            Text(
                text = "• Siap: ${report.readyCount} · Perlu Adaptasi: ${report.conversionNeededCount} · Perlu Relink: ${report.relinkRequiredCount} · Tidak Didukung/Rusak: ${report.unsupportedCount}",
                style = MaterialTheme.typography.labelSmall,
                color = FluxTextSecondary
            )
            HorizontalDivider(color = FluxOutlineSubtle)
            report.entries.take(25).forEach { entry ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${entry.relativePath} — ${entry.resourceType.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = FluxTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${entry.conversionStatus.label} · SHA-256: ${entry.sha256.take(12)}... · Dep: ${entry.dependencies.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = FluxTextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderOperationStateBanner(state: DraftInjectionOperationState) {
    when (state) {
        DraftInjectionOperationState.Idle -> Unit
        is DraftInjectionOperationState.Completed -> {
            Surface(
                color = FluxEmeraldContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FluxEmerald),
                modifier = Modifier.fillMaxWidth().testTag("injection_completed_banner")
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FluxEmerald)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(state.message, style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary)
                        Text("SHA-256: ${state.verifiedSha256.take(16)}... · Backup: ${state.backupId}", style = MaterialTheme.typography.labelSmall, color = FluxEmerald)
                    }
                }
            }
        }
        is DraftInjectionOperationState.Failed -> {
            Surface(
                color = FluxRoseContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FluxRose),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = FluxRose)
                    Spacer(Modifier.width(10.dp))
                    Text(state.reason, style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary)
                }
            }
        }
        is DraftInjectionOperationState.Unsupported,
        is DraftInjectionOperationState.WaitingForPermission -> {
            val msg = (state as? DraftInjectionOperationState.Unsupported)?.reason
                ?: (state as DraftInjectionOperationState.WaitingForPermission).message
            Surface(
                color = FluxAmberContainer,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FluxAmber),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary, modifier = Modifier.padding(12.dp))
            }
        }
        is DraftInjectionOperationState.Scanning,
        is DraftInjectionOperationState.Analyzing,
        is DraftInjectionOperationState.Preparing,
        is DraftInjectionOperationState.BackingUp,
        is DraftInjectionOperationState.Converting,
        is DraftInjectionOperationState.Injecting,
        is DraftInjectionOperationState.Validating -> {
            Surface(
                color = FluxSurfaceHigh,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FluxOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = FluxLavender)
                    Spacer(Modifier.width(10.dp))
                    Text(state.toString().substringAfter("message=").substringBefore(")"), style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary)
                }
            }
        }
    }
}

@Composable
private fun ToolsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, contentDescription = null, tint = FluxLavender, modifier = Modifier.size(18.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = FluxTextPrimary, fontWeight = FontWeight.SemiBold)
            }
            content()
        }
    }
}

@Composable
private fun ToolsBadge(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    container: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = container,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
