package com.fantrative.am2dpc.fns.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.MovieCreation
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantrative.am2dpc.fns.audio.AudioTrackItem
import com.fantrative.am2dpc.fns.audio.WaveformStatus
import com.fantrative.am2dpc.fns.ui.theme.FluxAmber
import com.fantrative.am2dpc.fns.ui.theme.FluxAmberContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxBackground
import com.fantrative.am2dpc.fns.ui.theme.FluxEmerald
import com.fantrative.am2dpc.fns.ui.theme.FluxEmeraldContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxLavender
import com.fantrative.am2dpc.fns.ui.theme.FluxOutline
import com.fantrative.am2dpc.fns.ui.theme.FluxOutlineSubtle
import com.fantrative.am2dpc.fns.ui.theme.FluxRose
import com.fantrative.am2dpc.fns.ui.theme.FluxSurface
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceHigh
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceLow
import com.fantrative.am2dpc.fns.ui.theme.FluxTextMuted
import com.fantrative.am2dpc.fns.ui.theme.FluxTextPrimary
import com.fantrative.am2dpc.fns.ui.theme.FluxTextSecondary
import com.fantrative.am2dpc.fns.ui.theme.FluxViolet
import com.fantrative.am2dpc.fns.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt
import kotlin.math.roundToLong

@Composable
fun AudioTimelineSection(
    tracks: List<AudioTrackItem>,
    projectDurationMs: Long,
    currentPositionMs: Long,
    onAddAudioSaf: (Uri) -> Unit,
    onOpenAudioExtractor: () -> Unit,
    onUpdateStartTime: (String, Long) -> Unit,
    onUpdateDuration: (String, Long) -> Unit,
    onUpdateVolume: (String, Float) -> Unit,
    onToggleMute: (String) -> Unit,
    onRemoveTrack: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeProjectDur = projectDurationMs.coerceAtLeast(1000L)
    val safAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onAddAudioSaf(uri)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("audio_timeline_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = FluxSurface),
            border = BorderStroke(1.dp, FluxOutlineSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Audiotrack,
                            contentDescription = null,
                            tint = FluxLavender,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Audio Timeline (${tracks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = FluxTextPrimary
                        )
                    }
                    Text(
                        text = "Batas Project: ${FormatUtils.formatDurationMs(safeProjectDur)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxLavender
                    )
                }

                AudioTimelineOverviewBar(
                    tracks = tracks,
                    projectDurationMs = safeProjectDur,
                    currentPositionMs = currentPositionMs
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { safAudioPicker.launch(arrayOf("audio/*")) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FluxViolet,
                            contentColor = FluxTextPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("add_audio_saf_button")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tambah Audio (SAF)", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = onOpenAudioExtractor,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, FluxOutline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("audio_section_extractor_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MovieCreation,
                            contentDescription = null,
                            tint = FluxLavender,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Ekstrak dari Video",
                            style = MaterialTheme.typography.labelMedium,
                            color = FluxTextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (tracks.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = FluxSurfaceLow,
                border = BorderStroke(1.dp, FluxOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Belum ada track audio di project. Tambahkan file audio via SAF atau ekstrak audio langsung dari file video.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextSecondary,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            tracks.forEachIndexed { index, track ->
                AudioTrackCard(
                    index = index,
                    track = track,
                    projectDurationMs = safeProjectDur,
                    onUpdateStartTime = { onUpdateStartTime(track.id, it) },
                    onUpdateDuration = { onUpdateDuration(track.id, it) },
                    onUpdateVolume = { onUpdateVolume(track.id, it) },
                    onToggleMute = { onToggleMute(track.id) },
                    onRemoveTrack = { onRemoveTrack(track.id) }
                )
            }
        }
    }
}

@Composable
private fun AudioTimelineOverviewBar(
    tracks: List<AudioTrackItem>,
    projectDurationMs: Long,
    currentPositionMs: Long
) {
    val safeDur = projectDurationMs.coerceAtLeast(1L).toFloat()
    val playheadFraction = (currentPositionMs.toFloat() / safeDur).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height((22 + tracks.size.coerceAtLeast(1) * 14).coerceAtMost(86).dp)
            .clip(RoundedCornerShape(10.dp))
            .background(FluxBackground)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        val trackHeight = 10.dp
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tracks.take(4).forEach { track ->
                val startFraction = (track.startTimeMs.toFloat() / safeDur).coerceIn(0f, 1f)
                val durFraction = (track.effectiveDurationMs(projectDurationMs).toFloat() / safeDur)
                    .coerceIn(0.02f, (1f - startFraction).coerceAtLeast(0.02f))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                ) {
                    drawRoundRect(
                        color = FluxSurfaceHigh,
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                    val left = size.width * startFraction
                    val barW = (size.width * durFraction).coerceAtLeast(6f)
                    drawRoundRect(
                        color = when {
                            !track.isAccessible -> FluxAmber.copy(alpha = 0.7f)
                            track.isMuted -> FluxTextMuted
                            else -> FluxViolet
                        },
                        topLeft = Offset(left, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(4f, 4f)
                    )
                }
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val x = size.width * playheadFraction
            drawLine(
                color = FluxLavender,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 3f
            )
        }
    }
}

@Composable
private fun AudioTrackCard(
    index: Int,
    track: AudioTrackItem,
    projectDurationMs: Long,
    onUpdateStartTime: (Long) -> Unit,
    onUpdateDuration: (Long) -> Unit,
    onUpdateVolume: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onRemoveTrack: () -> Unit
) {
    val maxStartMs = (projectDurationMs - 250L).coerceAtLeast(0L)
    val maxDurationForStart = (projectDurationMs - track.startTimeMs).coerceAtLeast(250L)
    val minDurationMs = 250L.coerceAtMost(maxDurationForStart)
    val clippedSourceNote = if (track.isSourceLongerThanTimeline(projectDurationMs) && track.sourceDurationMs != null) {
        "Sumber ${FormatUtils.formatDurationMs(track.sourceDurationMs)} melebihi batas timeline, otomatis berhenti saat project selesai."
    } else null

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(
            1.dp,
            if (track.isAccessible) FluxOutlineSubtle else FluxAmber.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("audio_track_card_$index")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AudioFile,
                    contentDescription = null,
                    tint = if (track.isAccessible) FluxLavender else FluxAmber,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${FormatUtils.formatTimelineShort(track.startTimeMs, track.effectiveEndMs(projectDurationMs))} · Vol ${(track.effectiveGain() * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxTextSecondary
                    )
                }

                Surface(
                    color = if (track.isAccessible) FluxEmeraldContainer else FluxAmberContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (track.isAccessible) "Siap" else "Tidak Ada Media",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (track.isAccessible) FluxEmerald else FluxAmber,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_mute_button_$index")
                ) {
                    Icon(
                        imageVector = if (track.isMuted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = if (track.isMuted) "Bunyikan track audio" else "Bisukan track audio",
                        tint = if (track.isMuted) FluxAmber else FluxLavender
                    )
                }

                IconButton(
                    onClick = onRemoveTrack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("audio_delete_button_$index")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Hapus track audio",
                        tint = FluxRose
                    )
                }
            }

            if (!track.availabilityNote.isNullOrBlank() || clippedSourceNote != null) {
                Text(
                    text = track.availabilityNote ?: clippedSourceNote.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxAmber
                )
            }

            // Real extracted waveform or honest status notice
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = FluxBackground,
                border = BorderStroke(1.dp, FluxOutlineSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                when (track.waveformStatus) {
                    WaveformStatus.LOADING -> {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Membaca sampel PCM waveform asli...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FluxLavender
                                )
                                LinearProgressIndicator(
                                    color = FluxViolet,
                                    trackColor = FluxSurfaceHigh,
                                    modifier = Modifier.fillMaxWidth().height(3.dp)
                                )
                            }
                        }
                    }

                    WaveformStatus.AVAILABLE -> {
                        if (track.waveformPeaks.isNotEmpty()) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("audio_waveform_canvas_$index")
                            ) {
                                val count = track.waveformPeaks.size
                                val step = size.width / count.coerceAtLeast(1)
                                val barW = (step * 0.65f).coerceAtLeast(2f)
                                val centerY = size.height / 2f
                                track.waveformPeaks.forEachIndexed { idx, amp ->
                                    val barH = (size.height * amp.coerceIn(0.08f, 1f)).coerceAtLeast(3f)
                                    val x = idx * step
                                    drawRoundRect(
                                        color = if (track.isMuted) FluxTextMuted else FluxLavender,
                                        topLeft = Offset(x, centerY - barH / 2f),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(2f, 2f)
                                    )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "Data puncak waveform kosong.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = FluxTextMuted
                                )
                            }
                        }
                    }

                    WaveformStatus.UNAVAILABLE,
                    WaveformStatus.UNLOADED -> {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = track.waveformNote
                                    ?: "Waveform belum tersedia untuk track ini (audio tetap diproses jika dapat dibaca).",
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxTextMuted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = FluxOutlineSubtle)

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Mulai pada Timeline", style = MaterialTheme.typography.labelSmall, color = FluxTextSecondary)
                    Text(
                        FormatUtils.formatDurationMs(track.startTimeMs),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxTextPrimary
                    )
                }
                Slider(
                    value = track.startTimeMs.toFloat().coerceIn(0f, maxStartMs.toFloat().coerceAtLeast(1f)),
                    onValueChange = { onUpdateStartTime(it.roundToLong()) },
                    valueRange = 0f..maxStartMs.toFloat().coerceAtLeast(1f),
                    enabled = maxStartMs > 0L,
                    colors = SliderDefaults.colors(
                        thumbColor = FluxLavender,
                        activeTrackColor = FluxViolet,
                        inactiveTrackColor = FluxSurfaceHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Durasi Klip Audio", style = MaterialTheme.typography.labelSmall, color = FluxTextSecondary)
                    Text(
                        FormatUtils.formatDurationMs(track.effectiveDurationMs(projectDurationMs)),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxTextPrimary
                    )
                }
                Slider(
                    value = track.effectiveDurationMs(projectDurationMs)
                        .toFloat()
                        .coerceIn(minDurationMs.toFloat(), maxDurationForStart.toFloat()),
                    onValueChange = { onUpdateDuration(it.roundToLong()) },
                    valueRange = minDurationMs.toFloat()..maxDurationForStart.toFloat().coerceAtLeast(minDurationMs.toFloat() + 1f),
                    enabled = maxDurationForStart > minDurationMs,
                    colors = SliderDefaults.colors(
                        thumbColor = FluxLavender,
                        activeTrackColor = FluxViolet,
                        inactiveTrackColor = FluxSurfaceHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Volume", style = MaterialTheme.typography.labelSmall, color = FluxTextSecondary)
                    Text(
                        text = if (track.isMuted) "Muted (0%)" else "${(track.volume * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = if (track.isMuted) FluxAmber else FluxTextPrimary
                    )
                }
                Slider(
                    value = track.volume.coerceIn(0f, 1f),
                    onValueChange = onUpdateVolume,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = FluxLavender,
                        activeTrackColor = FluxViolet,
                        inactiveTrackColor = FluxSurfaceHigh
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
