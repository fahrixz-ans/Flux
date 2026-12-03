package com.fantrative.am2dpc.fns.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantrative.am2dpc.fns.R
import com.fantrative.am2dpc.fns.audio.AudioExtractionHelper
import com.fantrative.am2dpc.fns.audio.AudioExtractionResult
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.ui.theme.FluxAmber
import com.fantrative.am2dpc.fns.ui.theme.FluxAmberContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxBackground
import com.fantrative.am2dpc.fns.ui.theme.FluxEmerald
import com.fantrative.am2dpc.fns.ui.theme.FluxEmeraldContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxLavender
import com.fantrative.am2dpc.fns.ui.theme.FluxLavenderContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxOutline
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
import com.fantrative.am2dpc.fns.ui.theme.JetBrainsMonoFontFamily

@Composable
fun AudioExtractorScreen(
    state: AudioExtractionUiState,
    hasActiveProject: Boolean,
    onPickVideo: (Uri) -> Unit,
    onOutputFileNameChange: (String) -> Unit,
    onStartExtraction: () -> Unit,
    onCancelExtraction: () -> Unit,
    onToggleAudioPlayback: () -> Unit,
    onStopAudioPlayback: () -> Unit,
    onSaveToSaf: (Uri) -> Unit,
    onAddToAudioTimeline: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        onStopAudioPlayback()
        onNavigateBack()
    }

    DisposableEffect(Unit) {
        onDispose { onStopAudioPlayback() }
    }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onPickVideo(uri)
    }

    val saveSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        if (uri != null) onSaveToSaf(uri)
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
                            onClick = {
                                onStopAudioPlayback()
                                onNavigateBack()
                            },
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.audio_extractor_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = FluxTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.audio_extractor_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = FluxSurface),
                    border = BorderStroke(1.dp, FluxOutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.VideoFile,
                                contentDescription = null,
                                tint = FluxLavender,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "1. Pilih Video Sumber (SAF)",
                                style = MaterialTheme.typography.titleMedium,
                                color = FluxTextPrimary
                            )
                        }

                        Button(
                            onClick = { pickVideoLauncher.launch(arrayOf("video/*")) },
                            enabled = !state.isExtracting,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FluxViolet,
                                contentColor = FluxTextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("pick_video_for_audio_button")
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Pilih File Video via SAF", style = MaterialTheme.typography.labelLarge)
                        }

                        if (state.sourceUri != null) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = FluxSurfaceLow,
                                border = BorderStroke(1.dp, FluxOutline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ExtractorMetaRow("Nama Video", state.sourceFileName ?: "Video terpilih")
                                    HorizontalDivider(color = FluxOutlineSubtle)
                                    ExtractorMetaRow(
                                        "Ukuran",
                                        XmlFileMetadataReader.formatFileSize(state.sourceSizeBytes)
                                    )
                                    HorizontalDivider(color = FluxOutlineSubtle)
                                    ExtractorMetaRow("MIME", state.sourceMimeType ?: "video/*")
                                    state.sourceDurationMs?.let { dur ->
                                        HorizontalDivider(color = FluxOutlineSubtle)
                                        ExtractorMetaRow("Durasi", FormatUtils.formatDurationMs(dur))
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = state.outputFileName,
                                onValueChange = onOutputFileNameChange,
                                enabled = !state.isExtracting,
                                label = { Text("Nama File Output (.m4a)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (!state.isExtracting) {
                                Button(
                                    onClick = onStartExtraction,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FluxLavender,
                                        contentColor = FluxBackground
                                    ),
                                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("start_audio_extract_button")
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Ekstrak Audio ke AAC (.m4a)", style = MaterialTheme.typography.labelLarge)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onCancelExtraction,
                                    border = BorderStroke(1.dp, FluxRose),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("cancel_audio_extract_button")
                                ) {
                                    Icon(Icons.Default.Cancel, contentDescription = null, tint = FluxRose, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Batalkan Ekstraksi", color = FluxRose)
                                }
                            }
                        }
                    }
                }

                if (state.isExtracting && state.progress != null) {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = FluxLavenderContainer.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, FluxLavender.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "${state.progress.phase} (${(state.progress.fraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.titleSmall,
                                color = FluxTextPrimary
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

                state.result?.let { result ->
                    ExtractionResultCard(
                        result = result,
                        isPlaying = state.isPreviewPlayingAudio,
                        hasActiveProject = hasActiveProject,
                        addedMessage = state.addedToTimelineMessage,
                        onTogglePlayback = onToggleAudioPlayback,
                        onSaveViaSaf = {
                            val safe = AudioExtractionHelper.sanitizeOutputFileName(state.outputFileName)
                            saveSafLauncher.launch(safe)
                        },
                        onAddToTimeline = onAddToAudioTimeline
                    )
                }
            }
        }
    }
}

@Composable
private fun ExtractionResultCard(
    result: AudioExtractionResult,
    isPlaying: Boolean,
    hasActiveProject: Boolean,
    addedMessage: String?,
    onTogglePlayback: () -> Unit,
    onSaveViaSaf: () -> Unit,
    onAddToTimeline: () -> Unit
) {
    when (result) {
        is AudioExtractionResult.Success -> {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = FluxSurface),
                border = BorderStroke(1.dp, FluxEmerald.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audio_extraction_success_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = FluxEmerald)
                        Text(
                            text = "Ekstraksi Audio Berhasil",
                            style = MaterialTheme.typography.titleMedium,
                            color = FluxEmerald
                        )
                    }

                    ExtractorMetaRow("File Output", result.fileName)
                    ExtractorMetaRow("Durasi", FormatUtils.formatDurationMs(result.durationMs))
                    ExtractorMetaRow(
                        "Format Audio",
                        "${result.sampleRateHz} Hz · ${result.channelCount} ch · " +
                            if (result.transcodedToAac) "AAC M4A (Transcoded)" else "AAC M4A (Direct Mux)"
                    )
                    ExtractorMetaRow("Ukuran", XmlFileMetadataReader.formatFileSize(result.sizeBytes))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onTogglePlayback,
                            border = BorderStroke(1.dp, FluxLavender),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("play_extracted_audio_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = FluxLavender,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isPlaying) "Stop" else "Putar Audio", color = FluxTextPrimary)
                        }

                        OutlinedButton(
                            onClick = onSaveViaSaf,
                            border = BorderStroke(1.dp, FluxOutline),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("save_extracted_audio_saf_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Save,
                                contentDescription = null,
                                tint = FluxLavender,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Simpan (SAF)", color = FluxTextPrimary)
                        }
                    }

                    if (hasActiveProject) {
                        Button(
                            onClick = onAddToTimeline,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = FluxViolet,
                                contentColor = FluxTextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("add_extracted_to_timeline_button")
                        ) {
                            Icon(Icons.Default.LibraryAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Tambahkan ke Audio Timeline Project")
                        }
                    }

                    if (!addedMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = FluxEmeraldContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.AudioFile, contentDescription = null, tint = FluxEmerald, modifier = Modifier.size(16.dp))
                                Text(addedMessage, style = MaterialTheme.typography.bodySmall, color = FluxTextPrimary)
                            }
                        }
                    }
                }
            }
        }

        is AudioExtractionResult.NoAudioTrack -> {
            ExtractionMessageCard("Video Tidak Memiliki Audio", result.message, isWarning = true)
        }
        is AudioExtractionResult.AccessDenied -> {
            ExtractionMessageCard("Izin Berkas Ditolak", result.message, isWarning = false)
        }
        is AudioExtractionResult.InvalidSource -> {
            ExtractionMessageCard("Berkas Video Tidak Valid", result.message, isWarning = false)
        }
        is AudioExtractionResult.UnsupportedFormat -> {
            ExtractionMessageCard("Format Tidak Didukung", result.message, isWarning = true)
        }
        AudioExtractionResult.Cancelled -> {
            ExtractionMessageCard("Ekstraksi Dibatalkan", "Proses ekstraksi dihentikan atas permintaan Anda.", isWarning = true)
        }
        is AudioExtractionResult.Error -> {
            ExtractionMessageCard("Ekstraksi Gagal", "${result.message}${result.detail?.let { " ($it)" } ?: ""}", isWarning = false)
        }
    }
}

@Composable
private fun ExtractionMessageCard(title: String, message: String, isWarning: Boolean) {
    val accent = if (isWarning) FluxAmber else FluxRose
    val bg = if (isWarning) FluxAmberContainer.copy(alpha = 0.45f) else FluxRoseContainer.copy(alpha = 0.45f)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = bg,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = FluxTextPrimary)
                Text(message, style = MaterialTheme.typography.bodySmall, color = FluxTextSecondary)
            }
        }
    }
}

@Composable
private fun ExtractorMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = FluxTextMuted)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = FluxTextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
