package com.fantrative.am2dpc.fns.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantrative.am2dpc.fns.R
import com.fantrative.am2dpc.fns.importer.MediaPickerMimeTypes
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.importer.rememberBatchMediaPickerLauncher
import com.fantrative.am2dpc.fns.importer.rememberSingleMediaPickerLauncher
import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaFilterTab
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.media.rememberMediaThumbnail
import com.fantrative.am2dpc.fns.model.MediaType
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
import com.fantrative.am2dpc.fns.ui.theme.FluxVioletContainer
import com.fantrative.am2dpc.fns.ui.theme.JetBrainsMonoFontFamily

@Composable
fun MediaRelinkerScreen(
    mediaItems: List<MediaItemState>,
    summary: RelinkSummary,
    isProcessing: Boolean,
    statusDetail: String,
    onRelinkSingleMedia: (mediaKey: String, uri: Uri) -> Unit,
    onRelinkMultipleMedia: (uris: List<Uri>) -> Unit,
    onClearMapping: (mediaKey: String) -> Unit,
    onRefreshMedia: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeFilter by remember { mutableStateOf(MediaFilterTab.ALL) }
    var pendingSingleTargetKey by remember { mutableStateOf<String?>(null) }
    var confirmOverwriteItem by remember { mutableStateOf<MediaItemState?>(null) }

    val launchSingleMediaPicker = rememberSingleMediaPickerLauncher(
        onDocumentPicked = { uri ->
            val key = pendingSingleTargetKey
            pendingSingleTargetKey = null
            if (key != null) {
                onRelinkSingleMedia(key, uri)
            }
        },
        onCancelled = {
            pendingSingleTargetKey = null
        }
    )

    val launchBatchMediaPicker = rememberBatchMediaPickerLauncher(
        onDocumentsPicked = { uris ->
            onRelinkMultipleMedia(uris)
        }
    )

    val filteredItems = remember(mediaItems, activeFilter) {
        when (activeFilter) {
            MediaFilterTab.ALL -> mediaItems
            MediaFilterTab.MISSING -> mediaItems.filter { it.status.needsRelink }
            MediaFilterTab.FOUND -> mediaItems.filter { it.status == MediaAvailabilityStatus.FOUND }
            MediaFilterTab.RELINKED -> mediaItems.filter { it.status == MediaAvailabilityStatus.RELINKED }
        }
    }

    BackHandler(enabled = confirmOverwriteItem != null) {
        confirmOverwriteItem = null
    }

    if (confirmOverwriteItem != null) {
        val target = confirmOverwriteItem!!
        AlertDialog(
            onDismissRequest = { confirmOverwriteItem = null },
            containerColor = FluxSurface,
            titleContentColor = FluxTextPrimary,
            textContentColor = FluxTextSecondary,
            title = { Text("Ganti Mapping Media?") },
            text = {
                Text(
                    "Media \"${target.displayName}\" sudah ditautkan ke \"${target.relinkedFileName ?: target.relinkedUri}\". Apakah Anda yakin ingin menimpanya?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOverwriteItem = null
                        pendingSingleTargetKey = target.mediaKey
                        launchSingleMediaPicker(mimeTypesForMedia(target.mediaType))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = FluxViolet),
                    modifier = Modifier.testTag("confirm_relink_overwrite_button")
                ) {
                    Text("Pilih File Baru")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmOverwriteItem = null }) {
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
                .testTag("media_relinker_list"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp)
        ) {
            item {
                Box(modifier = Modifier.widthIn(max = 680.dp)) {
                    MediaRelinkerTopBar(
                        isProcessing = isProcessing,
                        onRefresh = onRefreshMedia,
                        onNavigateBack = onNavigateBack
                    )
                }
            }

            item {
                Box(modifier = Modifier.widthIn(max = 680.dp)) {
                    MediaSummaryCard(
                        summary = summary,
                        isProcessing = isProcessing,
                        statusDetail = statusDetail,
                        onRelinkAll = { launchBatchMediaPicker(MediaPickerMimeTypes.ALL_MEDIA) }
                    )
                }
            }

            item {
                Box(modifier = Modifier.widthIn(max = 680.dp)) {
                    MediaFilterChipRow(
                        activeFilter = activeFilter,
                        summary = summary,
                        onSelectFilter = { activeFilter = it }
                    )
                }
            }

            if (filteredItems.isEmpty()) {
                item {
                    Box(modifier = Modifier.widthIn(max = 680.dp)) {
                        EmptyMediaCard(hasAnyMedia = mediaItems.isNotEmpty(), filter = activeFilter)
                    }
                }
            } else {
                items(filteredItems, key = { it.mediaKey }) { item ->
                    Box(modifier = Modifier.widthIn(max = 680.dp)) {
                        MediaRelinkItemCard(
                            item = item,
                            isProcessing = isProcessing,
                            onRelinkClick = {
                                if (item.hasExistingMapping && item.status == MediaAvailabilityStatus.RELINKED) {
                                    confirmOverwriteItem = item
                                } else {
                                    pendingSingleTargetKey = item.mediaKey
                                    launchSingleMediaPicker(mimeTypesForMedia(item.mediaType))
                                }
                            },
                            onResetClick = { onClearMapping(item.mediaKey) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaRelinkerTopBar(
    isProcessing: Boolean,
    onRefresh: () -> Unit,
    onNavigateBack: () -> Unit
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.media_relinker_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = FluxTextPrimary
                )
                Text(
                    text = stringResource(R.string.media_relinker_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isProcessing,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("refresh_media_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Verifikasi ulang status media",
                    tint = FluxLavender
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaSummaryCard(
    summary: RelinkSummary,
    isProcessing: Boolean,
    statusDetail: String,
    onRelinkAll: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(
            1.dp,
            if (summary.unresolvedCount > 0) FluxAmber.copy(alpha = 0.5f) else FluxEmerald.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_relink_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${summary.resolvedCount}/${summary.totalCount} Media Siap",
                    style = MaterialTheme.typography.titleMedium,
                    color = FluxTextPrimary
                )
                DetailBadge(
                    text = if (summary.unresolvedCount > 0) "${summary.unresolvedCount} Perlu Relink" else "Lengkap",
                    textColor = if (summary.unresolvedCount > 0) FluxAmber else FluxEmerald,
                    containerColor = if (summary.unresolvedCount > 0) FluxAmberContainer else FluxEmeraldContainer
                )
            }

            if (isProcessing) {
                LinearProgressIndicator(
                    color = FluxViolet,
                    trackColor = FluxSurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            } else {
                LinearProgressIndicator(
                    progress = { summary.completionFraction },
                    color = if (summary.unresolvedCount > 0) FluxAmber else FluxEmerald,
                    trackColor = FluxSurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .testTag("relink_progress_bar")
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailBadge("Found: ${summary.foundCount}", FluxEmerald, FluxEmeraldContainer)
                DetailBadge("Relinked: ${summary.relinkedCount}", FluxLavender, FluxLavenderContainer)
                DetailBadge("Missing/Error: ${summary.unresolvedCount}", FluxRose, FluxRoseContainer)
            }

            if (statusDetail.isNotBlank()) {
                Text(
                    text = statusDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextSecondary
                )
            }

            Button(
                onClick = onRelinkAll,
                enabled = !isProcessing && summary.unresolvedCount > 0,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FluxViolet,
                    contentColor = FluxTextPrimary,
                    disabledContainerColor = FluxSurfaceHigh,
                    disabledContentColor = FluxTextMuted
                ),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("relink_all_button")
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Relink All (Pilih Beberapa Media SAF)",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun MediaFilterChipRow(
    activeFilter: MediaFilterTab,
    summary: RelinkSummary,
    onSelectFilter: (MediaFilterTab) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(MediaFilterTab.entries) { tab ->
            val count = when (tab) {
                MediaFilterTab.ALL -> summary.totalCount
                MediaFilterTab.MISSING -> summary.unresolvedCount
                MediaFilterTab.FOUND -> summary.foundCount
                MediaFilterTab.RELINKED -> summary.relinkedCount
            }
            FilterChip(
                selected = activeFilter == tab,
                onClick = { onSelectFilter(tab) },
                label = { Text("${tab.label} ($count)") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = FluxVioletContainer,
                    selectedLabelColor = FluxTextPrimary,
                    containerColor = FluxSurfaceLow,
                    labelColor = FluxTextSecondary
                ),
                modifier = Modifier.testTag("media_filter_${tab.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun EmptyMediaCard(
    hasAnyMedia: Boolean,
    filter: MediaFilterTab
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.PermMedia,
                contentDescription = null,
                tint = FluxLavender,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = if (!hasAnyMedia) {
                    "Tidak ada referensi media eksternal pada XML ini."
                } else {
                    "Tidak ada item media pada filter ${filter.label}."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = FluxTextSecondary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaRelinkItemCard(
    item: MediaItemState,
    isProcessing: Boolean,
    onRelinkClick: () -> Unit,
    onResetClick: () -> Unit
) {
    val (statusColor, statusBg, statusIcon) = mediaStatusVisuals(item.status)
    val thumb = rememberMediaThumbnail(
        uriString = item.activeUri,
        mediaType = item.mediaType,
        mimeType = item.mimeType,
        isReadable = item.status.isResolved
    )

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_item_card_${item.mediaId}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(FluxSurfaceLow)
                        .border(1.dp, FluxOutline, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = when (item.mediaType) {
                                MediaType.AUDIO -> Icons.Default.Audiotrack
                                MediaType.VIDEO -> Icons.Default.Videocam
                                MediaType.IMAGE -> if (item.status.isResolved) Icons.Default.Image else Icons.Default.BrokenImage
                                else -> Icons.Default.PermMedia
                            },
                            contentDescription = item.mediaType.label,
                            tint = if (item.status.isResolved) FluxLavender else statusColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = FluxTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        DetailBadge(
                            text = item.status.label,
                            textColor = statusColor,
                            containerColor = statusBg
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DetailBadge(item.mediaType.label, FluxLavender, FluxLavenderContainer)
                        item.durationMs?.let { dur ->
                            DetailBadge(FormatUtils.formatDurationMs(dur), FluxTextSecondary, FluxSurfaceHigh)
                        }
                        item.fileSizeBytes?.let { bytes ->
                            DetailBadge(
                                XmlFileMetadataReader.formatFileSize(bytes),
                                FluxTextSecondary,
                                FluxSurfaceHigh
                            )
                        }
                        if (item.widthPx != null && item.heightPx != null && item.widthPx > 0) {
                            DetailBadge("${item.widthPx}×${item.heightPx}", FluxTextSecondary, FluxSurfaceHigh)
                        }
                    }

                    if (item.layerNames.isNotEmpty()) {
                        Text(
                            text = "Layer: ${item.layerNames.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(color = FluxOutlineSubtle)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Ref Asal: ${item.originalRef ?: "Tidak tercantum di XML"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = FluxTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.relinkedUri.isNullOrBlank()) {
                    Text(
                        text = "Ref Baru: ${item.relinkedFileName ?: ""} (${item.relinkedUri})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxEmerald,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(14.dp)
                    )
                    Text(
                        text = item.statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = FluxTextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRelinkClick,
                    enabled = !isProcessing,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (item.status.needsRelink) FluxViolet else FluxSurfaceHigh,
                        contentColor = FluxTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("relink_button_${item.mediaId}")
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (item.hasExistingMapping) "Ganti File" else "Relink",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                if (item.hasExistingMapping) {
                    OutlinedButton(
                        onClick = onResetClick,
                        enabled = !isProcessing,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, FluxOutline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reset_relink_button_${item.mediaId}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = "Hapus relink",
                            tint = FluxRose,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun mimeTypesForMedia(type: MediaType): Array<String> = when (type) {
    MediaType.IMAGE, MediaType.VECTOR -> MediaPickerMimeTypes.IMAGE
    MediaType.VIDEO -> MediaPickerMimeTypes.VIDEO
    MediaType.AUDIO -> MediaPickerMimeTypes.AUDIO
    MediaType.FONT, MediaType.UNKNOWN -> MediaPickerMimeTypes.ALL_MEDIA
}

private fun mediaStatusVisuals(status: MediaAvailabilityStatus): Triple<Color, Color, androidx.compose.ui.graphics.vector.ImageVector> {
    return when (status) {
        MediaAvailabilityStatus.FOUND -> Triple(FluxEmerald, FluxEmeraldContainer, Icons.Default.CheckCircle)
        MediaAvailabilityStatus.RELINKED -> Triple(FluxLavender, FluxLavenderContainer, Icons.Default.Link)
        MediaAvailabilityStatus.MISSING -> Triple(FluxRose, FluxRoseContainer, Icons.Default.ErrorOutline)
        MediaAvailabilityStatus.ACCESS_DENIED -> Triple(FluxAmber, FluxAmberContainer, Icons.Default.WarningAmber)
        MediaAvailabilityStatus.UNSUPPORTED -> Triple(FluxAmber, FluxAmberContainer, Icons.Default.WarningAmber)
        MediaAvailabilityStatus.INVALID_MEDIA -> Triple(FluxRose, FluxRoseContainer, Icons.Default.ErrorOutline)
    }
}
