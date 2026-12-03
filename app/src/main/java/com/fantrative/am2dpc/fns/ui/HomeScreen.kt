package com.fantrative.am2dpc.fns.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.AutoAwesomeMotion
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Polyline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShapeLine
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fantrative.am2dpc.fns.R
import com.fantrative.am2dpc.fns.importer.XmlFileMetadataReader
import com.fantrative.am2dpc.fns.importer.rememberXmlFilePickerLauncher
import com.fantrative.am2dpc.fns.media.RelinkSummary
import com.fantrative.am2dpc.fns.model.ActivityLogEntry
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.LogLevel
import com.fantrative.am2dpc.fns.model.MotionLayer
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.SelectedXmlFile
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
import com.fantrative.am2dpc.fns.validator.ProjectValidationReport
import com.fantrative.am2dpc.fns.validator.ProjectValidationStatus

@Composable
fun HomeScreen(
    viewModel: XmlImportViewModel,
    onOpenTimelineAnalyzer: (String?) -> Unit,
    onOpenMediaRelinker: () -> Unit,
    onOpenPreviewStudio: () -> Unit = {},
    onOpenAudioExtractor: () -> Unit = {},
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val launchXmlPicker = rememberXmlFilePickerLauncher(
        onBeforeLaunch = viewModel::onPickerLaunching,
        onDocumentPicked = viewModel::onDocumentPicked,
        onCancelled = viewModel::onPickerCancelled
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = FluxBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FluxViolet.copy(alpha = 0.14f),
                            FluxBackground
                        ),
                        radius = 1200f
                    )
                )
                .padding(innerPadding)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isWideLayout = maxWidth >= 840.dp

                if (isWideLayout) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            BrandHeader(onOpenSettings = onOpenSettings)
                            XmlImportCard(
                                selectedFile = uiState.selectedFile,
                                isLoading = uiState.isLoading,
                                isRestoredFromSavedUri = uiState.isRestoredFromSavedUri,
                                onPickXml = launchXmlPicker
                            )
                            ActionButtonsCard(
                                canAnalyzeXml = uiState.canAnalyzeXml,
                                canOpenTimelineAnalyzer = uiState.canOpenTimelineAnalyzer,
                                canOpenMediaRelinker = uiState.canOpenMediaRelinker,
                                relinkSummary = uiState.relinkSummary,
                                isLoading = uiState.isLoading,
                                onAnalyzeXml = viewModel::onAnalyzeXmlClicked,
                                onOpenTimelineAnalyzer = { onOpenTimelineAnalyzer(null) },
                                onOpenMediaRelinker = onOpenMediaRelinker,
                                onOpenPreviewStudio = onOpenPreviewStudio,
                                onOpenAudioExtractor = onOpenAudioExtractor,
                                onConvertNotSupported = viewModel::onConvertNotSupportedClicked
                            )
                            StatusPanelCard(state = uiState)
                        }

                        Column(
                            modifier = Modifier
                                .weight(1.1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            ProjectInformationCard(
                                selectedFile = uiState.selectedFile,
                                status = uiState.status,
                                projectInfo = uiState.projectInfo,
                                projectTimeline = uiState.projectTimeline,
                                relinkSummary = uiState.relinkSummary,
                                validationReport = uiState.validationReport,
                                hasAnalyzed = uiState.hasAnalyzed,
                                onOpenTimelineAnalyzer = onOpenTimelineAnalyzer,
                                onOpenMediaRelinker = onOpenMediaRelinker
                            )
                            ActivityLogCard(
                                logs = uiState.activityLogs,
                                onClearLogs = viewModel::clearActivityLogs
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier.widthIn(max = 640.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            BrandHeader(onOpenSettings = onOpenSettings)

                            XmlImportCard(
                                selectedFile = uiState.selectedFile,
                                isLoading = uiState.isLoading,
                                isRestoredFromSavedUri = uiState.isRestoredFromSavedUri,
                                onPickXml = launchXmlPicker
                            )

                            ActionButtonsCard(
                                canAnalyzeXml = uiState.canAnalyzeXml,
                                canOpenTimelineAnalyzer = uiState.canOpenTimelineAnalyzer,
                                canOpenMediaRelinker = uiState.canOpenMediaRelinker,
                                relinkSummary = uiState.relinkSummary,
                                isLoading = uiState.isLoading,
                                onAnalyzeXml = viewModel::onAnalyzeXmlClicked,
                                onOpenTimelineAnalyzer = { onOpenTimelineAnalyzer(null) },
                                onOpenMediaRelinker = onOpenMediaRelinker,
                                onOpenPreviewStudio = onOpenPreviewStudio,
                                onOpenAudioExtractor = onOpenAudioExtractor,
                                onConvertNotSupported = viewModel::onConvertNotSupportedClicked
                            )

                            StatusPanelCard(state = uiState)

                            ProjectInformationCard(
                                selectedFile = uiState.selectedFile,
                                status = uiState.status,
                                projectInfo = uiState.projectInfo,
                                projectTimeline = uiState.projectTimeline,
                                relinkSummary = uiState.relinkSummary,
                                validationReport = uiState.validationReport,
                                hasAnalyzed = uiState.hasAnalyzed,
                                onOpenTimelineAnalyzer = onOpenTimelineAnalyzer,
                                onOpenMediaRelinker = onOpenMediaRelinker
                            )

                            ActivityLogCard(
                                logs = uiState.activityLogs,
                                onClearLogs = viewModel::clearActivityLogs
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandHeader(
    onOpenSettings: () -> Unit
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
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.flux_motion_icon_1796196627926),
                contentDescription = stringResource(R.string.cd_app_logo),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, FluxLavender.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            )

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = FluxTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = FluxLavenderContainer,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, FluxOutline)
                    ) {
                        Text(
                            text = "Stage 5",
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxLavender,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = stringResource(R.string.app_full_name),
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxLavender,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, FluxOutline),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.cd_settings_button),
                    tint = FluxLavender,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.btn_settings),
                    style = MaterialTheme.typography.labelMedium,
                    color = FluxTextPrimary
                )
            }
        }
    }
}

@Composable
private fun XmlImportCard(
    selectedFile: SelectedXmlFile?,
    isLoading: Boolean,
    isRestoredFromSavedUri: Boolean,
    onPickXml: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("xml_import_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionTitleRow(
                    icon = Icons.Default.Code,
                    title = stringResource(R.string.section_xml_import)
                )
                if (selectedFile != null) {
                    StatusPill(
                        text = if (selectedFile.isPersistedPermission) {
                            stringResource(R.string.value_uri_persisted)
                        } else {
                            stringResource(R.string.value_uri_temporary)
                        },
                        textColor = if (selectedFile.isPersistedPermission) FluxEmerald else FluxLavender,
                        containerColor = if (selectedFile.isPersistedPermission) FluxEmeraldContainer else FluxLavenderContainer
                    )
                }
            }

            Button(
                onClick = onPickXml,
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FluxViolet,
                    contentColor = FluxTextPrimary,
                    disabledContainerColor = FluxViolet.copy(alpha = 0.4f)
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 15.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("pick_xml_button")
            ) {
                Icon(
                    imageVector = Icons.Default.FileOpen,
                    contentDescription = stringResource(R.string.cd_pick_xml_icon),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_pick_xml),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (selectedFile == null) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = FluxSurfaceLow,
                    border = BorderStroke(1.dp, FluxOutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(FluxLavenderContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = FluxLavender,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.label_no_file_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = FluxTextPrimary
                            )
                            Text(
                                text = stringResource(R.string.label_no_file_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextSecondary
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = FluxSurfaceLow,
                    border = BorderStroke(1.dp, FluxOutline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetadataRow(
                            label = stringResource(R.string.label_file_name),
                            value = selectedFile.name,
                            isMono = true
                        )
                        HorizontalDivider(color = FluxOutlineSubtle)
                        MetadataRow(
                            label = stringResource(R.string.label_file_size),
                            value = XmlFileMetadataReader.formatFileSize(selectedFile.sizeBytes),
                            isMono = true
                        )
                        HorizontalDivider(color = FluxOutlineSubtle)
                        MetadataRow(
                            label = stringResource(R.string.label_mime_type),
                            value = selectedFile.mimeType ?: stringResource(R.string.value_mime_unknown),
                            isMono = true
                        )
                        val modifiedLabel = XmlFileMetadataReader.formatLastModified(selectedFile.lastModified)
                        if (modifiedLabel != null) {
                            HorizontalDivider(color = FluxOutlineSubtle)
                            MetadataRow(
                                label = "Terakhir Diubah",
                                value = modifiedLabel,
                                isMono = true
                            )
                        }
                        if (isRestoredFromSavedUri) {
                            HorizontalDivider(color = FluxOutlineSubtle)
                            Text(
                                text = "Dipulihkan otomatis dari izin URI tersimpan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxLavender
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionButtonsCard(
    canAnalyzeXml: Boolean,
    canOpenTimelineAnalyzer: Boolean,
    canOpenMediaRelinker: Boolean,
    relinkSummary: RelinkSummary,
    isLoading: Boolean,
    onAnalyzeXml: () -> Unit,
    onOpenTimelineAnalyzer: () -> Unit,
    onOpenMediaRelinker: () -> Unit,
    onOpenPreviewStudio: () -> Unit,
    onOpenAudioExtractor: () -> Unit,
    onConvertNotSupported: () -> Unit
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
            Button(
                onClick = onAnalyzeXml,
                enabled = canAnalyzeXml,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FluxLavender,
                    contentColor = FluxBackground,
                    disabledContainerColor = FluxSurfaceHigh,
                    disabledContentColor = FluxTextMuted
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("analyze_xml_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = FluxLavender,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Analytics,
                        contentDescription = stringResource(R.string.cd_analyze_xml_icon),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_analyze_xml),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (canOpenTimelineAnalyzer) {
                Button(
                    onClick = onOpenTimelineAnalyzer,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FluxViolet,
                        contentColor = FluxTextPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_timeline_analyzer_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Timeline,
                        contentDescription = stringResource(R.string.cd_timeline_icon),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.btn_open_timeline_analyzer),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = onOpenPreviewStudio,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FluxEmerald,
                        contentColor = FluxBackground
                    ),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_preview_studio_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayCircle,
                        contentDescription = stringResource(R.string.cd_preview_studio_icon),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.btn_open_preview_studio),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            if (canOpenMediaRelinker) {
                OutlinedButton(
                    onClick = onOpenMediaRelinker,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (relinkSummary.unresolvedCount > 0) FluxAmber else FluxOutline
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("open_media_relinker_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Link,
                        contentDescription = stringResource(R.string.cd_relinker_icon),
                        tint = if (relinkSummary.unresolvedCount > 0) FluxAmber else FluxLavender,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.btn_open_media_relinker),
                        style = MaterialTheme.typography.labelLarge,
                        color = FluxTextPrimary
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    StatusPill(
                        text = if (relinkSummary.totalCount == 0) {
                            "0 Media"
                        } else if (relinkSummary.unresolvedCount > 0) {
                            "${relinkSummary.unresolvedCount} Missing"
                        } else {
                            "${relinkSummary.resolvedCount}/${relinkSummary.totalCount} Siap"
                        },
                        textColor = if (relinkSummary.unresolvedCount > 0) FluxAmber else FluxEmerald,
                        containerColor = if (relinkSummary.unresolvedCount > 0) FluxAmberContainer else FluxEmeraldContainer
                    )
                }
            }

            OutlinedButton(
                onClick = onOpenAudioExtractor,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FluxOutline),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("open_audio_extractor_button")
            ) {
                Icon(
                    imageVector = Icons.Default.AudioFile,
                    contentDescription = stringResource(R.string.cd_audio_extractor_icon),
                    tint = FluxLavender,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_open_audio_extractor),
                    style = MaterialTheme.typography.labelLarge,
                    color = FluxTextPrimary
                )
                Spacer(modifier = Modifier.weight(1f))
                StatusPill(
                    text = stringResource(R.string.badge_phase1_ready),
                    textColor = FluxEmerald,
                    containerColor = FluxEmeraldContainer
                )
            }

            OutlinedButton(
                onClick = onConvertNotSupported,
                enabled = false,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, FluxOutlineSubtle),
                colors = ButtonDefaults.outlinedButtonColors(
                    disabledContainerColor = FluxSurfaceLow,
                    disabledContentColor = FluxTextMuted
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("convert_button")
            ) {
                Icon(
                    imageVector = Icons.Default.MovieCreation,
                    contentDescription = stringResource(R.string.cd_convert_icon),
                    tint = FluxTextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.btn_convert_capcut),
                    style = MaterialTheme.typography.labelLarge,
                    color = FluxTextMuted
                )
                Spacer(modifier = Modifier.weight(1f))
                StatusPill(
                    text = stringResource(R.string.badge_unsupported),
                    textColor = FluxAmber,
                    containerColor = FluxAmberContainer
                )
            }
        }
    }
}

@Composable
private fun StatusPanelCard(
    state: XmlImportState
) {
    val (accentColor, containerColor, statusIcon) = when (state.status) {
        XmlImportStatus.NO_FILE -> Triple(FluxTextSecondary, FluxSurfaceHigh, Icons.Default.Info)
        XmlImportStatus.PICKING_FILE,
        XmlImportStatus.READING_FILE -> Triple(FluxLavender, FluxLavenderContainer, Icons.Default.HourglassTop)
        XmlImportStatus.VALIDATION_SUCCESS -> Triple(FluxEmerald, FluxEmeraldContainer, Icons.Default.CheckCircle)
        XmlImportStatus.UNRECOGNIZED_FORMAT -> Triple(FluxAmber, FluxAmberContainer, Icons.Default.WarningAmber)
        XmlImportStatus.INVALID_XML,
        XmlImportStatus.READ_FAILED -> Triple(FluxRose, FluxRoseContainer, Icons.Default.ErrorOutline)
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("status_panel_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionTitleRow(
                    icon = statusIcon,
                    title = stringResource(R.string.section_status_panel),
                    iconTint = accentColor
                )

                StatusPill(
                    text = state.status.label,
                    textColor = accentColor,
                    containerColor = containerColor
                )
            }

            if (state.isLoading) {
                LinearProgressIndicator(
                    color = FluxViolet,
                    trackColor = FluxSurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .testTag("loading_indicator")
                )
            } else {
                val progressValue = when (state.status) {
                    XmlImportStatus.VALIDATION_SUCCESS -> 1f
                    else -> 0f
                }
                LinearProgressIndicator(
                    progress = { progressValue },
                    color = accentColor,
                    trackColor = FluxSurfaceHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = containerColor.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Text(
                        text = state.errorMessage ?: state.statusDetail,
                        style = MaterialTheme.typography.bodySmall,
                        color = FluxTextPrimary
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectInformationCard(
    selectedFile: SelectedXmlFile?,
    status: XmlImportStatus,
    projectInfo: ImportedProjectInfo?,
    projectTimeline: ProjectTimeline?,
    relinkSummary: RelinkSummary,
    validationReport: ProjectValidationReport?,
    hasAnalyzed: Boolean,
    onOpenTimelineAnalyzer: (String?) -> Unit,
    onOpenMediaRelinker: () -> Unit
) {
    val notDetected = stringResource(R.string.value_not_detected)
    val validationDisplay = when {
        hasAnalyzed && validationReport != null -> validationReport.status.label
        hasAnalyzed && projectTimeline != null -> projectTimeline.parseStatus.label
        else -> selectedFile?.validationMessage ?: status.label
    }

    val validationAccent = when {
        hasAnalyzed && validationReport != null -> validationStatusColors(validationReport.status).first
        hasAnalyzed && projectTimeline != null -> parseStatusColors(projectTimeline.parseStatus).first
        status == XmlImportStatus.VALIDATION_SUCCESS -> FluxEmerald
        status == XmlImportStatus.UNRECOGNIZED_FORMAT -> FluxAmber
        status == XmlImportStatus.INVALID_XML || status == XmlImportStatus.READ_FAILED -> FluxRose
        else -> FluxTextSecondary
    }

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_info_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionTitleRow(
                    icon = Icons.Default.AutoAwesomeMotion,
                    title = stringResource(R.string.section_project_info)
                )
                projectInfo?.rootTagName?.let { rootTag ->
                    StatusPill(
                        text = "<$rootTag>",
                        textColor = FluxLavender,
                        containerColor = FluxLavenderContainer
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = FluxSurfaceLow,
                border = BorderStroke(1.dp, FluxOutlineSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetadataRow(
                        label = stringResource(R.string.label_project_name),
                        value = projectInfo?.projectName ?: notDetected,
                        isMono = false
                    )
                    HorizontalDivider(color = FluxOutlineSubtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.label_validation_status),
                            style = MaterialTheme.typography.bodySmall,
                            color = FluxTextMuted
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = validationDisplay,
                            style = MaterialTheme.typography.labelMedium,
                            color = validationAccent,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasAnalyzed && validationReport != null) {
                        Text(
                            text = validationReport.summaryMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = FluxTextSecondary
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        icon = Icons.Default.Layers,
                        label = stringResource(R.string.metric_layers),
                        value = projectInfo?.layerCount?.toString() ?: notDetected,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("metric_layers")
                    )
                    MetricTile(
                        icon = Icons.Default.Schedule,
                        label = stringResource(R.string.metric_duration),
                        value = projectInfo?.durationMs?.let { FormatUtils.formatDurationMs(it) }
                            ?: notDetected,
                        footnote = if (projectInfo?.isDurationDerived == true) {
                            stringResource(R.string.label_duration_derived)
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("metric_duration")
                    )
                }

                val canvasValue = if (projectInfo?.canvasWidth != null && projectInfo.canvasHeight != null) {
                    "${projectInfo.canvasWidth} × ${projectInfo.canvasHeight} px"
                } else {
                    notDetected
                }

                MetricTile(
                    icon = Icons.Default.AspectRatio,
                    label = stringResource(R.string.metric_canvas),
                    value = canvasValue,
                    footnote = buildList {
                        projectInfo?.fps?.let { add("$it fps") }
                        if (hasAnalyzed && relinkSummary.totalCount > 0) {
                            add("Media: ${relinkSummary.resolvedCount}/${relinkSummary.totalCount}")
                        }
                        if (hasAnalyzed && (projectInfo?.unknownXmlNodeCount ?: 0) > 0) {
                            add("Unknown XML: ${projectInfo?.unknownXmlNodeCount}")
                        }
                    }.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("metric_canvas")
                )
            }

            AnimatedVisibility(visible = hasAnalyzed && (validationReport?.issues?.isNotEmpty() == true)) {
                val report = validationReport ?: return@AnimatedVisibility
                val accent = if (report.errorCount > 0) FluxRose else FluxAmber
                val bg = if (report.errorCount > 0) FluxRoseContainer.copy(alpha = 0.55f) else FluxAmberContainer.copy(alpha = 0.55f)
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = bg,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        report.issues.take(5).forEach { issue ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (issue.severity.name == "ERROR") {
                                        Icons.Default.ErrorOutline
                                    } else {
                                        Icons.Default.WarningAmber
                                    },
                                    contentDescription = null,
                                    tint = if (issue.severity.name == "ERROR") FluxRose else FluxAmber,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(15.dp)
                                )
                                Text(
                                    text = issue.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FluxTextPrimary
                                )
                            }
                        }
                        if (relinkSummary.unresolvedCount > 0) {
                            TextButton(
                                onClick = onOpenMediaRelinker,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = "Tautkan Ulang ${relinkSummary.unresolvedCount} Media Hilang",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FluxLavender
                                )
                            }
                        }
                    }
                }
            }

            if (hasAnalyzed && projectInfo != null && projectInfo.layers.isNotEmpty()) {
                val typeCounts = projectInfo.layers.groupingBy { it.type }.eachCount()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    typeCounts.entries.forEach { (type, count) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = FluxSurfaceHigh,
                            border = BorderStroke(1.dp, FluxOutlineSubtle)
                        ) {
                            Text(
                                text = "${type.displayLabel}: $count",
                                style = MaterialTheme.typography.labelSmall,
                                color = FluxTextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = FluxOutlineSubtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.section_layer_breakdown)} (${projectInfo.layers.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextSecondary
                    )
                    TextButton(
                        onClick = { onOpenTimelineAnalyzer(null) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "Timeline View",
                            style = MaterialTheme.typography.labelMedium,
                            color = FluxLavender
                        )
                    }
                }

                val timelineLayers = projectTimeline?.layers.orEmpty()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (timelineLayers.isNotEmpty()) {
                        timelineLayers.forEach { tLayer ->
                            val matchingMotionLayer = projectInfo.layers.getOrNull(tLayer.zOrder)
                            if (matchingMotionLayer != null) {
                                LayerItemRow(
                                    layer = matchingMotionLayer,
                                    onClick = { onOpenTimelineAnalyzer(tLayer.internalKey) }
                                )
                            }
                        }
                    } else {
                        projectInfo.layers.forEach { layer ->
                            LayerItemRow(
                                layer = layer,
                                onClick = { onOpenTimelineAnalyzer(null) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    footnote: String? = null
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = FluxLavender,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = FluxTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = FluxTextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (footnote != null) {
                Text(
                    text = footnote,
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxLavender,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LayerItemRow(
    layer: MotionLayer,
    onClick: () -> Unit = {}
) {
    val indentDp = (layer.depth.coerceAtMost(3) * 12).dp
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = indentDp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(FluxLavenderContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = layerTypeIcon(layer.type),
                    contentDescription = layer.type.displayLabel,
                    tint = FluxLavender,
                    modifier = Modifier.size(17.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = layer.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (layer.isHidden) {
                        Icon(
                            imageVector = Icons.Default.VisibilityOff,
                            contentDescription = "Disembunyikan",
                            tint = FluxTextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (layer.isMask) {
                        StatusPill(
                            text = "Mask",
                            textColor = FluxAmber,
                            containerColor = FluxAmberContainer
                        )
                    }
                }

                val detailParts = buildList {
                    add(layer.type.displayLabel)
                    layer.timeline?.let {
                        add(FormatUtils.formatTimelineShort(it.startMs, it.endMs))
                    }
                    if (layer.keyframeCount > 0) add("${layer.keyframeCount} KF")
                    if (layer.effectCount > 0) add("${layer.effectCount} Efek")
                }

                Text(
                    text = detailParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActivityLogCard(
    logs: List<ActivityLogEntry>,
    onClearLogs: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = FluxSurface),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activity_log_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionTitleRow(
                    icon = Icons.Default.Terminal,
                    title = stringResource(R.string.section_activity_log)
                )
                TextButton(
                    onClick = onClearLogs,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("clear_log_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        tint = FluxLavender,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_clear_log),
                        style = MaterialTheme.typography.labelMedium,
                        color = FluxLavender
                    )
                }
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = FluxBackground,
                border = BorderStroke(1.dp, FluxOutlineSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp, max = 230.dp)
            ) {
                if (logs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = stringResource(R.string.label_empty_log),
                            style = MaterialTheme.typography.bodySmall,
                            color = FluxTextMuted
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        logs.asReversed().forEach { entry ->
                            LogEntryLine(entry = entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntryLine(entry: ActivityLogEntry) {
    val levelColor = when (entry.level) {
        LogLevel.INFO -> FluxLavender
        LogLevel.SUCCESS -> FluxEmerald
        LogLevel.WARNING -> FluxAmber
        LogLevel.ERROR -> FluxRose
    }
    val levelTag = when (entry.level) {
        LogLevel.INFO -> "INFO"
        LogLevel.SUCCESS -> "OK"
        LogLevel.WARNING -> "WARN"
        LogLevel.ERROR -> "ERR"
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = entry.timestamp,
            style = MaterialTheme.typography.labelSmall,
            color = FluxTextMuted
        )
        Text(
            text = "[$levelTag]",
            style = MaterialTheme.typography.labelSmall,
            color = levelColor
        )
        Text(
            text = "${entry.source}: ${entry.message}",
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
            color = FluxTextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SectionTitleRow(
    icon: ImageVector,
    title: String,
    iconTint: Color = FluxLavender
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = FluxTextPrimary
        )
    }
}

@Composable
private fun MetadataRow(
    label: String,
    value: String,
    isMono: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextMuted
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (isMono) {
                MaterialTheme.typography.labelSmall.copy(color = FluxTextPrimary)
            } else {
                MaterialTheme.typography.bodySmall.copy(color = FluxTextPrimary)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    textColor: Color,
    containerColor: Color
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, textColor.copy(alpha = 0.35f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun validationStatusColors(status: ProjectValidationStatus): Pair<Color, Color> = when (status) {
    ProjectValidationStatus.VALID -> FluxEmerald to FluxEmeraldContainer
    ProjectValidationStatus.VALID_WITH_WARNINGS -> FluxAmber to FluxAmberContainer
    ProjectValidationStatus.INVALID -> FluxRose to FluxRoseContainer
}

private fun layerTypeIcon(type: LayerType): ImageVector {
    return when (type) {
        LayerType.SHAPE -> Icons.Default.ShapeLine
        LayerType.VECTOR -> Icons.Default.Polyline
        LayerType.MEDIA -> Icons.Default.PhotoLibrary
        LayerType.TEXT -> Icons.AutoMirrored.Filled.TextSnippet
        LayerType.AUDIO -> Icons.Default.Audiotrack
        LayerType.NULL_OBJECT -> Icons.Default.Transform
        LayerType.CAMERA -> Icons.Default.Videocam
        LayerType.EMBEDDED_SCENE -> Icons.Default.Layers
        LayerType.UNKNOWN -> Icons.Default.AutoAwesomeMotion
    }
}
