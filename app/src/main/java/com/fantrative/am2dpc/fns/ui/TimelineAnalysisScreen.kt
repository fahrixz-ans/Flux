package com.fantrative.am2dpc.fns.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fantrative.am2dpc.fns.R
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.TimelineLayer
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
import com.fantrative.am2dpc.fns.validator.ProjectValidationReport
import com.fantrative.am2dpc.fns.validator.ProjectValidationStatus
import com.fantrative.am2dpc.fns.validator.ValidationSeverity
import java.util.Locale

@Composable
fun TimelineAnalysisScreen(
    timeline: ProjectTimeline?,
    initialLayerKey: String?,
    onNavigateBack: () -> Unit,
    validationReport: ProjectValidationReport? = null,
    relinkSummary: RelinkSummary = RelinkSummary(),
    onOpenMediaRelinker: () -> Unit = {},
    analysisViewModel: TimelineAnalysisViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    LaunchedEffect(timeline, initialLayerKey) {
        analysisViewModel.loadTimeline(timeline, initialLayerKey)
    }

    val state by analysisViewModel.uiState.collectAsStateWithLifecycle()
    val currentTimeline = state.timeline

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = FluxBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 840.dp
            val sheetMaxHeight = (maxHeight * 0.85f).coerceAtLeast(260.dp)
            val selectedLayer = state.selectedLayer

            if (currentTimeline == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    TimelineTopBar(timeline = null, onNavigateBack = onNavigateBack)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = FluxSurface),
                        border = BorderStroke(1.dp, FluxOutlineSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Belum ada project XML yang dianalisis. Kembali ke beranda untuk memilih dan menganalisis XML Alight Motion.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = FluxTextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                return@BoxWithConstraints
            }

            if (isWide) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1.2f)
                            .testTag("timeline_lazy_column"),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        item {
                            TimelineTopBar(timeline = currentTimeline, onNavigateBack = onNavigateBack)
                        }
                        item {
                            ProjectOverviewCard(
                                timeline = currentTimeline,
                                relinkSummary = relinkSummary,
                                onOpenMediaRelinker = onOpenMediaRelinker
                            )
                        }
                        if (validationReport != null && validationReport.issues.isNotEmpty()) {
                            item {
                                ValidationReportCard(
                                    report = validationReport,
                                    expanded = state.showWarningsExpanded,
                                    onToggle = analysisViewModel::toggleWarningsExpanded
                                )
                            }
                        } else if (currentTimeline.warnings.isNotEmpty()) {
                            item {
                                WarningsCard(
                                    warnings = currentTimeline.warnings,
                                    expanded = state.showWarningsExpanded,
                                    onToggle = analysisViewModel::toggleWarningsExpanded
                                )
                            }
                        }
                        item {
                            TimelineVisualizationCard(
                                timeline = currentTimeline,
                                selectedLayerKey = state.selectedLayerKey,
                                zoom = state.timelineZoom,
                                onZoomChange = analysisViewModel::setZoom,
                                onSelectLayer = analysisViewModel::selectLayer
                            )
                        }
                        item {
                            LayerFilterRow(
                                activeFilter = state.activeFilter,
                                onSelectFilter = analysisViewModel::setFilter
                            )
                        }
                        items(state.filteredLayers, key = { it.internalKey }) { layer ->
                            TimelineLayerRowCard(
                                layer = layer,
                                isSelected = layer.internalKey == state.selectedLayerKey,
                                onClick = { analysisViewModel.selectLayer(layer.internalKey) }
                            )
                        }
                    }

                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = FluxSurface),
                        border = BorderStroke(1.dp, FluxOutlineSubtle),
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxSize()
                    ) {
                        val layerToShow = selectedLayer ?: currentTimeline.layers.firstOrNull()
                        if (layerToShow == null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Pilih layer untuk memeriksa detail transform, keyframe, efek, dan media.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = FluxTextSecondary
                                )
                            }
                        } else {
                            val overlapNames = layerToShow.overlappingLayerKeys.mapNotNull { key ->
                                currentTimeline.findLayerByKey(key)?.name
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(16.dp)
                            ) {
                                LayerDetailPanel(
                                    layer = layerToShow,
                                    overlappingLayerNames = overlapNames
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .testTag("timeline_lazy_column"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp)
                ) {
                    item {
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            TimelineTopBar(timeline = currentTimeline, onNavigateBack = onNavigateBack)
                        }
                    }
                    item {
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            ProjectOverviewCard(
                                timeline = currentTimeline,
                                relinkSummary = relinkSummary,
                                onOpenMediaRelinker = onOpenMediaRelinker
                            )
                        }
                    }
                    if (validationReport != null && validationReport.issues.isNotEmpty()) {
                        item {
                            Box(modifier = Modifier.widthIn(max = 680.dp)) {
                                ValidationReportCard(
                                    report = validationReport,
                                    expanded = state.showWarningsExpanded,
                                    onToggle = analysisViewModel::toggleWarningsExpanded
                                )
                            }
                        }
                    } else if (currentTimeline.warnings.isNotEmpty()) {
                        item {
                            Box(modifier = Modifier.widthIn(max = 680.dp)) {
                                WarningsCard(
                                    warnings = currentTimeline.warnings,
                                    expanded = state.showWarningsExpanded,
                                    onToggle = analysisViewModel::toggleWarningsExpanded
                                )
                            }
                        }
                    }
                    item {
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            TimelineVisualizationCard(
                                timeline = currentTimeline,
                                selectedLayerKey = state.selectedLayerKey,
                                zoom = state.timelineZoom,
                                onZoomChange = analysisViewModel::setZoom,
                                onSelectLayer = analysisViewModel::selectLayer
                            )
                        }
                    }
                    item {
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.section_layer_list) +
                                        " (${state.filteredLayers.size}/${currentTimeline.totalLayers})",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = FluxTextPrimary
                                )
                                LayerFilterRow(
                                    activeFilter = state.activeFilter,
                                    onSelectFilter = analysisViewModel::setFilter
                                )
                            }
                        }
                    }
                    items(state.filteredLayers, key = { it.internalKey }) { layer ->
                        Box(modifier = Modifier.widthIn(max = 680.dp)) {
                            TimelineLayerRowCard(
                                layer = layer,
                                isSelected = layer.internalKey == state.selectedLayerKey,
                                onClick = { analysisViewModel.selectLayer(layer.internalKey) }
                            )
                        }
                    }
                }

                BackHandler(enabled = selectedLayer != null) {
                    analysisViewModel.clearSelection()
                }

                AnimatedVisibility(
                    visible = selectedLayer != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val sheetLayer = selectedLayer ?: return@AnimatedVisibility
                    val overlapNames = sheetLayer.overlappingLayerKeys.mapNotNull { key ->
                        currentTimeline.findLayerByKey(key)?.name
                    }
                    val scrimInteraction = remember { MutableInteractionSource() }
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.62f))
                                .clickable(
                                    interactionSource = scrimInteraction,
                                    indication = null,
                                    onClick = analysisViewModel::clearSelection
                                )
                        )
                        Surface(
                            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            color = FluxSurface,
                            contentColor = FluxTextPrimary,
                            border = BorderStroke(1.dp, FluxOutline),
                            shadowElevation = 12.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .widthIn(max = 680.dp)
                                .heightIn(max = sheetMaxHeight)
                                .animateEnterExit(
                                    enter = slideInVertically { it },
                                    exit = slideOutVertically { it }
                                )
                                .testTag("layer_detail_sheet")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp, bottom = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(38.dp)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(FluxOutline)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState())
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    LayerDetailPanel(
                                        layer = sheetLayer,
                                        overlappingLayerNames = overlapNames,
                                        onClose = analysisViewModel::clearSelection
                                    )
                                    Spacer(modifier = Modifier.height(20.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineTopBar(
    timeline: ProjectTimeline?,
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
                    text = stringResource(R.string.timeline_analyzer_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = FluxTextPrimary
                )
                Text(
                    text = stringResource(R.string.timeline_analyzer_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (timeline != null) {
                val (statusColor, statusBg) = parseStatusColors(timeline.parseStatus)
                DetailBadge(
                    text = timeline.parseStatus.label,
                    textColor = statusColor,
                    containerColor = statusBg
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectOverviewCard(
    timeline: ProjectTimeline,
    relinkSummary: RelinkSummary,
    onOpenMediaRelinker: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_overview_card")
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
                    text = stringResource(R.string.section_project_overview),
                    style = MaterialTheme.typography.titleMedium,
                    color = FluxTextPrimary
                )
                DetailBadge(
                    text = "<${timeline.rootTagName}>",
                    textColor = FluxLavender,
                    containerColor = FluxLavenderContainer
                )
            }

            Text(
                text = timeline.title ?: stringResource(R.string.value_not_detected),
                style = MaterialTheme.typography.titleLarge,
                color = FluxLavender
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OverviewMetricChip(
                    icon = Icons.Default.AspectRatio,
                    label = "Canvas",
                    value = timeline.canvasSize?.formatted ?: "Tidak terdeteksi"
                )
                OverviewMetricChip(
                    icon = Icons.Default.Speed,
                    label = "FPS",
                    value = timeline.fps?.let { "$it fps" } ?: "-"
                )
                OverviewMetricChip(
                    icon = Icons.Default.Schedule,
                    label = "Durasi",
                    value = FormatUtils.formatDurationMs(timeline.durationMs)
                )
                OverviewMetricChip(
                    icon = Icons.Default.Layers,
                    label = "Total Layer",
                    value = "${timeline.totalLayers} layer"
                )
                OverviewMetricChip(
                    icon = Icons.Default.PermMedia,
                    label = "Media Ref",
                    value = if (relinkSummary.totalCount > 0) {
                        "${relinkSummary.resolvedCount}/${relinkSummary.totalCount}"
                    } else {
                        "${timeline.mediaReferences.size}"
                    }
                )
            }

            if (timeline.audioSyncSummary.audioLayerCount > 0) {
                Text(
                    text = "Audio Sync: ${timeline.audioSyncSummary.summaryText}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (timeline.audioSyncSummary.hasOutOfBoundsAudio) FluxAmber else FluxTextSecondary
                )
            }

            val counts = timeline.layerTypeCounts()
            if (counts.isNotEmpty()) {
                HorizontalDivider(color = FluxOutlineSubtle)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    counts.entries.forEach { (type, count) ->
                        DetailBadge(
                            text = "${type.displayLabel}: $count",
                            textColor = FluxTextSecondary,
                            containerColor = FluxSurfaceHigh
                        )
                    }
                    DetailBadge(
                        text = "Keyframe: ${timeline.totalKeyframes}",
                        textColor = FluxLavender,
                        containerColor = FluxLavenderContainer
                    )
                    DetailBadge(
                        text = "Efek: ${timeline.totalEffects}",
                        textColor = FluxEmerald,
                        containerColor = FluxEmeraldContainer
                    )
                    if (timeline.totalUnknownNodes > 0) {
                        DetailBadge(
                            text = "Unknown XML: ${timeline.totalUnknownNodes}",
                            textColor = FluxAmber,
                            containerColor = FluxAmberContainer
                        )
                    }
                }
            }

            if (relinkSummary.totalCount > 0) {
                TextButton(
                    onClick = onOpenMediaRelinker,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = null,
                        tint = FluxLavender,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (relinkSummary.unresolvedCount > 0) {
                            "Buka Media Relinker (${relinkSummary.unresolvedCount} hilang)"
                        } else {
                            "Kelola Media di Media Relinker"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = FluxLavender
                    )
                }
            }
        }
    }
}

@Composable
private fun ValidationReportCard(
    report: ProjectValidationReport,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val accent = when (report.status) {
        ProjectValidationStatus.VALID -> FluxEmerald
        ProjectValidationStatus.VALID_WITH_WARNINGS -> FluxAmber
        ProjectValidationStatus.INVALID -> FluxRose
    }
    val container = when (report.status) {
        ProjectValidationStatus.VALID -> FluxEmeraldContainer
        ProjectValidationStatus.VALID_WITH_WARNINGS -> FluxAmberContainer
        ProjectValidationStatus.INVALID -> FluxRoseContainer
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = container.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_warnings_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (report.errorCount > 0) Icons.Default.ErrorOutline else Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${report.status.label} (${report.issues.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary
                    )
                }
                TextButton(
                    onClick = onToggle,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = if (expanded) "Tutup" else "Lihat",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent
                    )
                }
            }
            if (expanded) {
                report.issues.take(12).forEach { issue ->
                    val prefix = if (issue.severity == ValidationSeverity.ERROR) "[ERROR]" else "[WARN]"
                    Text(
                        text = "• $prefix ${issue.message}",
                        style = MaterialTheme.typography.bodySmall,
                        color = FluxTextPrimary
                    )
                }
                if (report.issues.size > 12) {
                    Text(
                        text = "+${report.issues.size - 12} catatan validasi lainnya",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewMetricChip(
    icon: ImageVector,
    label: String,
    value: String
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = FluxLavender,
                modifier = Modifier.size(16.dp)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextMuted
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = FluxTextPrimary
                )
            }
        }
    }
}

@Composable
private fun WarningsCard(
    warnings: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = FluxAmberContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, FluxAmber.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_warnings_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        imageVector = Icons.Default.WarningAmber,
                        contentDescription = null,
                        tint = FluxAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.section_validation_warnings)} (${warnings.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary
                    )
                }
                TextButton(
                    onClick = onToggle,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = if (expanded) "Tutup" else "Lihat",
                        style = MaterialTheme.typography.labelMedium,
                        color = FluxAmber
                    )
                }
            }
            if (expanded) {
                warnings.take(12).forEach { warning ->
                    Text(
                        text = "• $warning",
                        style = MaterialTheme.typography.bodySmall,
                        color = FluxTextPrimary
                    )
                }
                if (warnings.size > 12) {
                    Text(
                        text = "+${warnings.size - 12} peringatan lainnya",
                        style = MaterialTheme.typography.labelSmall,
                        color = FluxAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineVisualizationCard(
    timeline: ProjectTimeline,
    selectedLayerKey: String?,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    onSelectLayer: (String) -> Unit
) {
    val totalMs = (timeline.durationMs ?: 1000L).coerceAtLeast(1L)
    val trackLaneWidth = (280f * zoom).dp

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timeline_visualization_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = null,
                        tint = FluxLavender,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.section_timeline_visualization),
                        style = MaterialTheme.typography.titleMedium,
                        color = FluxTextPrimary
                    )
                }
                DetailBadge(
                    text = "${timeline.overlaps.size} overlap",
                    textColor = FluxLavender,
                    containerColor = FluxLavenderContainer
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Zoom:",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextMuted
                )
                listOf(1f, 1.5f, 2f, 3f).forEach { level ->
                    val selected = zoom == level
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) FluxVioletContainer else FluxSurfaceLow,
                        border = BorderStroke(1.dp, if (selected) FluxViolet else FluxOutlineSubtle),
                        modifier = Modifier.clickable { onZoomChange(level) }
                    ) {
                        Text(
                            text = "${if (level % 1f == 0f) level.toInt() else level}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) FluxTextPrimary else FluxTextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            val hScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(hScroll),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.width(120.dp + trackLaneWidth),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Track",
                        style = MaterialTheme.typography.labelSmall,
                        color = FluxTextMuted,
                        modifier = Modifier.width(120.dp)
                    )
                    Row(
                        modifier = Modifier.width(trackLaneWidth),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "0.00s",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = FluxTextMuted
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fs", (totalMs / 2.0) / 1000.0),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = FluxTextMuted
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fs", totalMs / 1000.0),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = FluxTextMuted
                        )
                    }
                }
                HorizontalDivider(
                    color = FluxOutlineSubtle,
                    modifier = Modifier.width(120.dp + trackLaneWidth)
                )

                timeline.layers.forEach { layer ->
                    val startMs = (layer.startTimeMs ?: 0L).coerceIn(0L, totalMs)
                    val endMs = (layer.endTimeMs ?: totalMs).coerceIn(startMs, totalMs)
                    val durMs = (endMs - startMs).coerceAtLeast(0L)
                    val startFraction = startMs.toFloat() / totalMs.toFloat()
                    val widthFraction = (durMs.toFloat() / totalMs.toFloat()).coerceAtLeast(0.03f)
                    val barColor = layerAccentColor(layer.type)
                    val isSelected = layer.internalKey == selectedLayerKey

                    Row(
                        modifier = Modifier
                            .width(120.dp + trackLaneWidth)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectLayer(layer.internalKey) }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "T${layer.trackIndex + 1} ${layer.name}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) FluxLavender else FluxTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(120.dp)
                                .padding(end = 8.dp)
                        )
                        Box(
                            modifier = Modifier
                                .width(trackLaneWidth)
                                .height(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(FluxSurfaceLow)
                                .border(
                                    1.dp,
                                    if (isSelected) FluxLavender else FluxOutlineSubtle,
                                    RoundedCornerShape(6.dp)
                                )
                        ) {
                            val offsetDp = trackLaneWidth * startFraction
                            val barWidthDp = (trackLaneWidth * widthFraction).coerceAtLeast(8.dp)
                            Box(
                                modifier = Modifier
                                    .offset(x = offsetDp)
                                    .width(barWidthDp)
                                    .height(22.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(barColor.copy(alpha = if (layer.isVisible) 0.8f else 0.35f))
                                    .border(
                                        width = if (layer.overlappingLayerKeys.isNotEmpty()) 1.5.dp else 0.5.dp,
                                        color = if (layer.overlappingLayerKeys.isNotEmpty()) FluxLavender else barColor,
                                        shape = RoundedCornerShape(6.dp)
                                    ),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = "${durMs}ms",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = FluxTextPrimary,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayerFilterRow(
    activeFilter: TimelineLayerFilter,
    onSelectFilter: (TimelineLayerFilter) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(TimelineLayerFilter.entries) { filter ->
            FilterChip(
                selected = activeFilter == filter,
                onClick = { onSelectFilter(filter) },
                label = { Text(filter.label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = FluxVioletContainer,
                    selectedLabelColor = FluxTextPrimary,
                    containerColor = FluxSurfaceLow,
                    labelColor = FluxTextSecondary
                )
            )
        }
    }
}

@Composable
private fun TimelineLayerRowCard(
    layer: TimelineLayer,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val accent = layerAccentColor(layer.type)
    val (statusColor, statusBg) = parseStatusColors(layer.parseStatus)

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) FluxSurfaceHigh else FluxSurface
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) FluxLavender else FluxOutlineSubtle
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("timeline_layer_item_${layer.zOrder}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${layer.zOrder + 1} · ${layer.name}",
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${layer.type.displayLabel} · <${layer.rawTypeTag}>" +
                            if (!layer.isVisible) " · Tersembunyi" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent
                    )
                }
                DetailBadge(
                    text = layer.parseStatus.label,
                    textColor = statusColor,
                    containerColor = statusBg
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Start: ${layer.startTimeMs?.let { "${it}ms" } ?: "-"} · " +
                        "Durasi: ${layer.durationMs?.let { "${it}ms" } ?: "-"} · " +
                        "End: ${layer.endTimeMs?.let { "${it}ms" } ?: "-"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = FluxTextSecondary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailBadge(
                    text = "KF: ${layer.keyframeCount}",
                    textColor = FluxLavender,
                    containerColor = FluxLavenderContainer
                )
                DetailBadge(
                    text = "Efek: ${layer.effectCount}",
                    textColor = FluxEmerald,
                    containerColor = FluxSurfaceLow
                )
                if (layer.mediaReference != null) {
                    DetailBadge(
                        text = "Media: ${layer.mediaReference.status.label}",
                        textColor = if (layer.mediaReference.status.name == "MISSING") FluxRose else FluxTextSecondary,
                        containerColor = FluxSurfaceLow
                    )
                }
            }
        }
    }
}

private fun layerAccentColor(type: LayerType): Color = when (type) {
    LayerType.SHAPE -> FluxViolet
    LayerType.VECTOR -> FluxLavender
    LayerType.MEDIA -> FluxEmerald
    LayerType.AUDIO -> FluxAmber
    LayerType.TEXT -> Color(0xFF38BDF8)
    LayerType.NULL_OBJECT -> Color(0xFFF472B6)
    LayerType.CAMERA -> Color(0xFF818CF8)
    LayerType.EMBEDDED_SCENE -> Color(0xFF2DD4BF)
    LayerType.UNKNOWN -> FluxTextMuted
}
