package com.fantrative.am2dpc.fns.ui

import android.content.Intent
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.fantrative.am2dpc.fns.audio.AudioTrackItem
import com.fantrative.am2dpc.fns.export.ExportFpsPreset
import com.fantrative.am2dpc.fns.export.ExportQualityPreset
import com.fantrative.am2dpc.fns.export.ExportResolutionPreset
import com.fantrative.am2dpc.fns.export.VideoExportPlanner
import com.fantrative.am2dpc.fns.export.VideoExportResult
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.ui.theme.FluxAmber
import com.fantrative.am2dpc.fns.ui.theme.FluxAmberContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxBackground
import com.fantrative.am2dpc.fns.ui.theme.FluxEmerald
import com.fantrative.am2dpc.fns.ui.theme.FluxEmeraldContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxLavender
import com.fantrative.am2dpc.fns.ui.theme.FluxOutlineSubtle
import com.fantrative.am2dpc.fns.ui.theme.FluxRose
import com.fantrative.am2dpc.fns.ui.theme.FluxRoseContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxSurface
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceHigh
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceLow
import com.fantrative.am2dpc.fns.ui.theme.FluxTextMuted
import com.fantrative.am2dpc.fns.ui.theme.FluxTextPrimary
import com.fantrative.am2dpc.fns.ui.theme.FluxTextSecondary
import com.fantrative.am2dpc.fns.ui.theme.FluxViolet
import com.fantrative.am2dpc.fns.ui.theme.FluxVioletContainer
import com.fantrative.am2dpc.fns.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportVideoDialog(
    state: VideoExportUiState,
    projectTitle: String?,
    audioTracks: List<AudioTrackItem>,
    onSelectResolution: (ExportResolutionPreset) -> Unit,
    onSelectFps: (ExportFpsPreset) -> Unit,
    onSelectQuality: (ExportQualityPreset) -> Unit,
    onStartExport: (Uri) -> Unit,
    onCancelExport: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var playingVideoUri by remember { mutableStateOf<Uri?>(null) }

    val createMp4Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("video/mp4")
    ) { uri ->
        if (uri != null) {
            onStartExport(uri)
        }
    }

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
                Icon(Icons.Default.MovieCreation, contentDescription = null, tint = FluxLavender)
                Text("Export Video MP4", style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Resolusi", style = MaterialTheme.typography.labelMedium, color = FluxTextPrimary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportResolutionPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = state.resolution == preset,
                            enabled = !state.isExporting,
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
                            enabled = !state.isExporting,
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
                            enabled = !state.isExporting,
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
                            listOf("Hasil export mengikuti renderer Basic Preview dan dapat berbeda dari render final Alight Motion.")
                    )
                }

                if (state.isExporting && state.progress != null) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = FluxSurfaceLow,
                        border = BorderStroke(1.dp, FluxLavender.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${state.progress.phase} (${(state.progress.fraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.titleSmall,
                                color = FluxLavender
                            )
                            LinearProgressIndicator(
                                progress = { state.progress.fraction.coerceIn(0f, 1f) },
                                color = FluxLavender,
                                trackColor = FluxSurfaceHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = state.progress.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextSecondary
                            )
                        }
                    }
                }

                when (val res = state.result) {
                    is VideoExportResult.Success -> {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = FluxEmeraldContainer.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, FluxEmerald.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FluxEmerald, modifier = Modifier.size(18.dp))
                                    Text("Export Video Berhasil", style = MaterialTheme.typography.titleSmall, color = FluxEmerald)
                                }
                                Text(
                                    text = "${res.fileName} · ${res.width}x${res.height} @ ${res.fps}fps · " +
                                        "${XmlFileMetadataReader.formatFileSize(res.sizeBytes)} · " +
                                        if (res.hasAudio) "Audio tersinkron" else "Video saja",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FluxTextPrimary
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { playingVideoUri = Uri.parse(res.outputUriString) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = FluxEmerald,
                                            contentColor = FluxBackground
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .minimumInteractiveComponentSize()
                                            .testTag("play_exported_video_button")
                                    ) {
                                        Icon(Icons.Default.PlayCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Putar Video", style = MaterialTheme.typography.labelMedium)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(Uri.parse(res.outputUriString), "video/mp4")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            runCatching { context.startActivity(intent) }
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Default.OpenInNew, contentDescription = "Buka eksternal", tint = FluxLavender, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    VideoExportResult.Cancelled -> {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = FluxAmberContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Export video dibatalkan.",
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

                    null -> Unit
                }
            }
        },
        confirmButton = {
            if (state.isExporting) {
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
            } else {
                Button(
                    onClick = {
                        createMp4Launcher.launch(VideoExportPlanner.sanitizeVideoFileName(projectTitle))
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FluxViolet,
                        contentColor = FluxTextPrimary
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("start_video_export_button")
                ) {
                    Text("Export & Simpan (SAF)")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isExporting,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Tutup", color = FluxTextSecondary)
            }
        }
    )

    playingVideoUri?.let { uri ->
        val aspectRatio = state.plan?.let {
            it.outputWidth.toFloat() / it.outputHeight.coerceAtLeast(1).toFloat()
        } ?: (9f / 16f)
        AlertDialog(
            onDismissRequest = { playingVideoUri = null },
            containerColor = FluxSurface,
            title = { Text("Putar Hasil Export", color = FluxTextPrimary) },
            text = {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoURI(uri)
                            setOnPreparedListener { mp ->
                                mp.isLooping = false
                                start()
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .aspectRatio(aspectRatio.coerceIn(0.4f, 2.2f))
                )
            },
            confirmButton = {
                TextButton(onClick = { playingVideoUri = null }) {
                    Text("Tutup", color = FluxLavender)
                }
            }
        )
    }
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
