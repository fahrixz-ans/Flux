package com.fantrative.keytravia.ui

import android.content.Intent
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fantrative.keytravia.audio.AudioTrackItem
import com.fantrative.keytravia.export.ExportFpsPreset
import com.fantrative.keytravia.export.ExportQualityPreset
import com.fantrative.keytravia.export.ExportResolutionPreset
import com.fantrative.keytravia.export.VideoExportPlanner
import com.fantrative.keytravia.export.VideoExportResult
import com.fantrative.keytravia.importer.XmlFileMetadataReader
import com.fantrative.keytravia.ui.theme.FluxAmber
import com.fantrative.keytravia.ui.theme.FluxAmberContainer
import com.fantrative.keytravia.ui.theme.FluxBackground
import com.fantrative.keytravia.ui.theme.FluxEmerald
import com.fantrative.keytravia.ui.theme.FluxEmeraldContainer
import com.fantrative.keytravia.ui.theme.FluxLavender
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
import com.fantrative.keytravia.ui.theme.FluxVioletContainer
import com.fantrative.keytravia.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportVideoDialog(
    state: VideoExportUiState,
    projectTitle: String?,
    audioTracks: List<AudioTrackItem>,
    onSelectResolution: (ExportResolutionPreset) -> Unit,
    onSelectFps: (ExportFpsPreset) -> Unit,
    onSelectQuality: (ExportQualityPreset) -> Unit,
    onStartExport: () -> Unit,
    onCancelExport: () -> Unit,
    onSaveExportedToSaf: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var externalOpenError by remember { mutableStateOf<String?>(null) }

    val saveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) {
            onSaveExportedToSaf(uri)
        }
    }

    val successResult = state.result as? VideoExportResult.Success

    AlertDialog(
        onDismissRequest = { if (!state.isExporting) onDismiss() },
        containerColor = FluxSurface,
        titleContentColor = FluxTextPrimary,
        textContentColor = FluxTextSecondary,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (successResult != null) Icons.Default.CheckCircle else Icons.Default.MovieCreation,
                    contentDescription = null,
                    tint = if (successResult != null) FluxEmerald else FluxLavender
                )
                Text(
                    text = when {
                        state.isExporting -> "Mengekspor Video..."
                        successResult != null -> "Export Berhasil"
                        else -> "Export Video MP4"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    // Phase 2: CapCut-inspired active export experience in KeyTravia styling
                    state.isExporting -> {
                        val aspectRatio = state.plan?.let {
                            it.outputWidth.toFloat() / it.outputHeight.coerceAtLeast(1).toFloat()
                        } ?: (9f / 16f)
                        val prog = state.progress
                        val percent = ((prog?.fraction ?: 0f) * 100f).toInt().coerceIn(0, 100)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(aspectRatio.coerceIn(0.45f, 2.2f))
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(FluxBackground)
                                    .border(1.dp, FluxLavender.copy(alpha = 0.65f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (state.livePreviewBitmap != null) {
                                    Image(
                                        bitmap = state.livePreviewBitmap,
                                        contentDescription = "Preview frame sedang dirender",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = "Menyiapkan frame...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FluxTextMuted
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = FluxSurfaceLow,
                            border = BorderStroke(1.dp, FluxLavender.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_progress_panel")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = prog?.phase ?: "Menyiapkan Export",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = FluxLavender
                                    )
                                    Text(
                                        text = "$percent%",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = FluxTextPrimary,
                                        modifier = Modifier.testTag("export_percentage_text")
                                    )
                                }

                                LinearProgressIndicator(
                                    progress = { (prog?.fraction ?: 0f).coerceIn(0f, 1f) },
                                    color = FluxLavender,
                                    trackColor = FluxSurfaceHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = prog?.detail ?: "Menginisialisasi...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FluxTextSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = VideoExportPlanner.formatEtaText(prog?.estimatedRemainingMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                        color = FluxLavender,
                                        modifier = Modifier.testTag("export_eta_text")
                                    )
                                }
                            }
                        }
                    }

                    // Phase 3: Alight Motion-inspired completion page in KeyTravia styling
                    successResult != null -> {
                        val aspectRatio = successResult.width.toFloat() / successResult.height.coerceAtLeast(1).toFloat()
                        val videoUri = remember(successResult.outputUriString) {
                            Uri.parse(successResult.outputUriString)
                        }
                        var attachedVideoView by remember { mutableStateOf<VideoView?>(null) }

                        DisposableEffect(videoUri) {
                            onDispose {
                                runCatching { attachedVideoView?.stopPlayback() }
                                attachedVideoView = null
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        val controller = MediaController(ctx)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setVideoURI(videoUri)
                                        setOnPreparedListener { mp ->
                                            mp.isLooping = true
                                            start()
                                        }
                                        attachedVideoView = this
                                    }
                                },
                                modifier = Modifier
                                    .aspectRatio(aspectRatio.coerceIn(0.45f, 2.2f))
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, FluxOutline, RoundedCornerShape(12.dp))
                                    .testTag("exported_video_player")
                            )
                        }

                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = FluxEmeraldContainer.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, FluxEmerald.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("export_success_panel")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Export Video Berhasil",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = FluxEmerald
                                )
                                ExportInfoRow("Nama File", successResult.fileName)
                                ExportInfoRow("Resolusi", "${successResult.width} × ${successResult.height} @ ${successResult.fps} FPS")
                                ExportInfoRow("Durasi", FormatUtils.formatDurationMs(successResult.durationMs))
                                ExportInfoRow("Ukuran File", XmlFileMetadataReader.formatFileSize(successResult.sizeBytes))
                                ExportInfoRow("Audio", if (successResult.hasAudio) "AAC Tersinkronisasi" else "Video saja")
                            }
                        }

                        if (!state.safSaveMessage.isNullOrBlank()) {
                            Text(
                                text = state.safSaveMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxEmerald
                            )
                        }
                        if (!externalOpenError.isNullOrBlank()) {
                            Text(
                                text = externalOpenError!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxAmber
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    saveSafLauncher.launch(successResult.fileName)
                                },
                                enabled = !state.isSavingToSaf,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FluxViolet,
                                    contentColor = FluxTextPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("save_exported_video_saf_button")
                            ) {
                                Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (state.isSavingToSaf) "Menyimpan..." else "Simpan Video",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    externalOpenError = null
                                    val openUri = successResult.savedSafUriString?.let { Uri.parse(it) } ?: videoUri
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(openUri, "video/mp4")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "Buka Video Hasil Export"))
                                    }.onFailure {
                                        externalOpenError = "Tidak ada pemutar video eksternal ditemukan di perangkat."
                                    }
                                },
                                border = BorderStroke(1.dp, FluxOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("open_exported_video_button")
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, tint = FluxLavender, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Buka Video", style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                            }
                        }
                    }

                    // Phase 1: Preset & Summary Configuration
                    else -> {
                        Text("Resolusi", style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ExportResolutionPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.resolution == preset,
                                    onClick = { onSelectResolution(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = FluxVioletContainer,
                                        selectedLabelColor = FluxTextPrimary
                                    )
                                )
                            }
                        }

                        Text("Frame Rate", style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportFpsPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.fps == preset,
                                    onClick = { onSelectFps(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = FluxVioletContainer,
                                        selectedLabelColor = FluxTextPrimary
                                    )
                                )
                            }
                        }

                        Text("Preset Kualitas", style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ExportQualityPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = state.quality == preset,
                                    onClick = { onSelectQuality(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = FluxVioletContainer,
                                        selectedLabelColor = FluxTextPrimary
                                    )
                                )
                            }
                        }

                        state.plan?.let { plan ->
                            val activeAudioCount = audioTracks.count {
                                it.isAccessible && !it.sourceUri.isNullOrBlank() && it.effectiveGain() > 0f
                            }
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = FluxSurfaceLow,
                                border = BorderStroke(1.dp, FluxOutlineSubtle),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    ExportInfoRow("Output", "${plan.outputWidth} × ${plan.outputHeight} px · ${plan.fps} FPS")
                                    ExportInfoRow("Durasi & Frame", "${FormatUtils.formatDurationMs(plan.durationMs)} · ${plan.totalFrames} frame")
                                    ExportInfoRow("Audio Aktif", if (activeAudioCount > 0) "$activeAudioCount track AAC" else "Tanpa audio aktif")
                                    ExportInfoRow("Perkiraan Ukuran", XmlFileMetadataReader.formatFileSize(plan.estimatedSizeBytes))
                                }
                            }
                        }

                        val encWarn = state.encoderCheck?.warningMessage
                        if (!encWarn.isNullOrBlank()) {
                            ExportWarningBox(title = "Kompatibilitas Encoder", messages = listOf(encWarn))
                        }

                        if (state.preExportWarnings.isNotEmpty()) {
                            ExportWarningBox(
                                title = "Catatan Fallback Sebelum Export (${state.preExportWarnings.size})",
                                messages = state.preExportWarnings.take(4).map { it.message } +
                                    listOf("Hasil export mengikuti renderer KeyTravia Preview dan dapat berbeda dari render final Alight Motion.")
                            )
                        }

                        when (val res = state.result) {
                            VideoExportResult.Cancelled -> {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = FluxAmberContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Export video dibatalkan. Tidak ada file rusak disimpan.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FluxAmber,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            is VideoExportResult.Failed -> {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = FluxRoseContainer.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, FluxRose.copy(alpha = 0.5f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = FluxRose, modifier = Modifier.size(18.dp))
                                        Column {
                                            Text(res.reason, style = MaterialTheme.typography.labelMedium, color = FluxRose)
                                            res.detail?.let {
                                                Text(it, style = MaterialTheme.typography.bodySmall, color = FluxTextSecondary)
                                            }
                                        }
                                    }
                                }
                            }

                            else -> Unit
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                state.isExporting -> {
                    OutlinedButton(
                        onClick = onCancelExport,
                        border = BorderStroke(1.dp, FluxRose),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("cancel_video_export_button")
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, tint = FluxRose, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Batalkan Export", color = FluxRose)
                    }
                }

                successResult != null -> {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluxEmerald,
                            contentColor = FluxBackground
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("back_to_preview_button")
                    ) {
                        Text("Kembali ke Preview")
                    }
                }

                else -> {
                    Button(
                        onClick = onStartExport,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluxViolet,
                            contentColor = FluxTextPrimary
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("start_video_export_button")
                    ) {
                        Text("Mulai Export MP4")
                    }
                }
            }
        },
        dismissButton = {
            if (!state.isExporting && successResult == null) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Tutup", color = FluxTextSecondary)
                }
            }
        }
    )
}

@Composable
private fun ExportInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = FluxTextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = FluxTextPrimary
        )
    }
}

@Composable
private fun ExportWarningBox(title: String, messages: List<String>) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = FluxAmberContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, FluxAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = FluxAmber, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.labelMedium, color = FluxAmber)
            }
            messages.forEach { msg ->
                Text("• $msg", style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary)
            }
        }
    }
}
