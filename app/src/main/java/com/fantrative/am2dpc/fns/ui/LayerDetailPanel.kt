package com.fantrative.am2dpc.fns.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fantrative.am2dpc.fns.model.MediaReference
import com.fantrative.am2dpc.fns.model.MediaReferenceStatus
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.TimelineEffect
import com.fantrative.am2dpc.fns.model.TimelineKeyframe
import com.fantrative.am2dpc.fns.model.TimelineLayer
import com.fantrative.am2dpc.fns.ui.theme.FluxAmber
import com.fantrative.am2dpc.fns.ui.theme.FluxAmberContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxEmerald
import com.fantrative.am2dpc.fns.ui.theme.FluxEmeraldContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxLavender
import com.fantrative.am2dpc.fns.ui.theme.FluxLavenderContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxOutline
import com.fantrative.am2dpc.fns.ui.theme.FluxOutlineSubtle
import com.fantrative.am2dpc.fns.ui.theme.FluxRose
import com.fantrative.am2dpc.fns.ui.theme.FluxRoseContainer
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceHigh
import com.fantrative.am2dpc.fns.ui.theme.FluxSurfaceLow
import com.fantrative.am2dpc.fns.ui.theme.FluxTextMuted
import com.fantrative.am2dpc.fns.ui.theme.FluxTextPrimary
import com.fantrative.am2dpc.fns.ui.theme.FluxTextSecondary
import com.fantrative.am2dpc.fns.ui.theme.JetBrainsMonoFontFamily
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LayerDetailPanel(
    layer: TimelineLayer,
    overlappingLayerNames: List<String>,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("layer_detail_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = layer.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = FluxTextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DetailBadge(
                        text = layer.type.displayLabel,
                        textColor = FluxLavender,
                        containerColor = FluxLavenderContainer
                    )
                    DetailBadge(
                        text = "<${layer.rawTypeTag}>",
                        textColor = FluxTextSecondary,
                        containerColor = FluxSurfaceHigh
                    )
                    val (statusColor, statusBg) = parseStatusColors(layer.parseStatus)
                    DetailBadge(
                        text = layer.parseStatus.label,
                        textColor = statusColor,
                        containerColor = statusBg
                    )
                }
            }
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("close_layer_detail_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Tutup detail layer",
                        tint = FluxTextSecondary
                    )
                }
            }
        }

        if (layer.warnings.isNotEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = FluxAmberContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, FluxAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    layer.warnings.forEach { warning ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = FluxAmber,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = FluxTextPrimary
                            )
                        }
                    }
                }
            }
        }

        DetailSectionCard(
            icon = Icons.Default.Schedule,
            title = "Timeline Timing & Struktur"
        ) {
            DetailKeyValue("Layer ID", layer.layerId ?: "Tidak tercantum", mono = true)
            DetailKeyValue("Z-Order / Track", "#${layer.zOrder} · Track ${layer.trackIndex + 1}", mono = true)
            DetailKeyValue(
                "Start Time",
                layer.startTimeMs?.let { FormatUtils.formatDurationMs(it) } ?: "Tidak tercantum",
                mono = true
            )
            DetailKeyValue(
                "Duration",
                layer.durationMs?.let { FormatUtils.formatDurationMs(it) } ?: "Tidak tercantum",
                mono = true
            )
            DetailKeyValue(
                "End Time",
                layer.endTimeMs?.let { FormatUtils.formatDurationMs(it) } ?: "Tidak tercantum",
                mono = true
            )
            layer.audioTrimOffsetMs?.let { trimMs ->
                DetailKeyValue("Audio Trim Offset", FormatUtils.formatDurationMs(trimMs), mono = true)
            }
            DetailKeyValue("Visibilitas", if (layer.isVisible) "Terlihat" else "Disembunyikan")
            DetailKeyValue("Mask / Blend", "${if (layer.isMask) "Mask" else "Normal"} · ${layer.blendMode ?: "-"}")
            if (layer.parentLayerId != null) {
                DetailKeyValue("Parent Layer ID", layer.parentLayerId, mono = true)
            }
            if (overlappingLayerNames.isNotEmpty()) {
                DetailKeyValue(
                    "Overlap (${overlappingLayerNames.size})",
                    overlappingLayerNames.take(4).joinToString(", ") +
                        if (overlappingLayerNames.size > 4) " +${overlappingLayerNames.size - 4} lainnya" else ""
                )
            }
        }

        DetailSectionCard(
            icon = Icons.Default.Transform,
            title = "Transform Properties"
        ) {
            val t = layer.transform
            if (!t.hasAnyData) {
                Text(
                    text = "Tidak ada properti transform eksplisit pada XML untuk layer ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextMuted
                )
            } else {
                DetailKeyValue(
                    "Position",
                    t.position?.let { pos ->
                        val zPart = t.positionZ?.let { z -> ", Z=${formatNumber(z)}" }.orEmpty()
                        "${pos.formatted()}$zPart"
                    } ?: if (t.summary.hasPosition) "Dianimasikan oleh keyframe" else "Tidak ditemukan di XML",
                    mono = true
                )
                DetailKeyValue(
                    "Scale",
                    t.scale?.formatted()
                        ?: if (t.summary.hasScale) "Dianimasikan oleh keyframe" else "Tidak ditemukan di XML",
                    mono = true
                )
                DetailKeyValue(
                    "Rotation",
                    t.rotationDegrees?.let { "${formatNumber(it)}°" }
                        ?: if (t.summary.hasRotation) "Dianimasikan oleh keyframe" else "Tidak ditemukan di XML",
                    mono = true
                )
                DetailKeyValue(
                    "Anchor / Pivot",
                    t.anchorPivot?.formatted()
                        ?: if (t.summary.hasPivot) "Dianimasikan oleh keyframe" else "Tidak ditemukan di XML",
                    mono = true
                )
                DetailKeyValue(
                    "Opacity",
                    (layer.opacity ?: t.opacity)?.let { formatNumber(it) }
                        ?: if (t.summary.hasOpacity) "Dianimasikan oleh keyframe" else "Tidak ditemukan di XML",
                    mono = true
                )
                t.extraProperties.forEach { (key, value) ->
                    DetailKeyValue(key, value, mono = true)
                }
            }
        }

        if (layer.mediaReference != null) {
            DetailSectionCard(
                icon = Icons.Default.PermMedia,
                title = "Media Reference"
            ) {
                MediaReferenceContent(media = layer.mediaReference)
            }
        }

        DetailSectionCard(
            icon = Icons.Default.Timeline,
            title = "Keyframe List (${layer.keyframeCount})"
        ) {
            if (layer.keyframes.isEmpty()) {
                Text(
                    text = "Layer ini tidak memiliki keyframe animasi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    layer.keyframes.forEach { kf ->
                        KeyframeItemRow(kf)
                    }
                }
            }
        }

        DetailSectionCard(
            icon = Icons.Default.AutoFixHigh,
            title = "Effect List (${layer.effectCount})"
        ) {
            if (layer.effects.isEmpty()) {
                Text(
                    text = "Tidak ada efek pada layer ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = FluxTextMuted
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    layer.effects.forEach { effect ->
                        EffectItemRow(effect)
                    }
                }
            }
        }

        if (layer.rawAttributes.isNotEmpty() || layer.unknownChildren.isNotEmpty()) {
            DetailSectionCard(
                icon = Icons.Default.Code,
                title = "Raw XML & Unknown Nodes (${layer.unknownNodeCount})"
            ) {
                if (layer.rawAttributes.isNotEmpty()) {
                    layer.rawAttributes.entries.take(8).forEach { (k, v) ->
                        DetailKeyValue(label = "@$k", value = v, mono = true)
                    }
                }
                if (layer.unknownChildren.isNotEmpty()) {
                    Text(
                        text = "Tag belum dikenal tersimpan: " +
                            layer.unknownChildren.joinToString(", ") { "<${it.tagName}>" },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailSectionCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = FluxSurfaceLow,
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = FluxLavender,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = FluxTextPrimary
                )
            }
            HorizontalDivider(color = FluxOutlineSubtle)
            content()
        }
    }
}

@Composable
private fun DetailKeyValue(
    label: String,
    value: String,
    mono: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextMuted
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (mono) {
                MaterialTheme.typography.labelSmall.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    color = FluxTextPrimary
                )
            } else {
                MaterialTheme.typography.bodySmall.copy(color = FluxTextPrimary)
            },
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun MediaReferenceContent(media: MediaReference) {
    val (statusColor, statusBg) = when (media.status) {
        MediaReferenceStatus.REFERENCED -> FluxEmerald to FluxEmeraldContainer
        MediaReferenceStatus.EMBEDDED -> FluxLavender to FluxLavenderContainer
        MediaReferenceStatus.UNRESOLVED -> FluxAmber to FluxAmberContainer
        MediaReferenceStatus.MISSING -> FluxRose to FluxRoseContainer
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Status Referensi",
            style = MaterialTheme.typography.bodySmall,
            color = FluxTextMuted
        )
        DetailBadge(text = media.status.label, textColor = statusColor, containerColor = statusBg)
    }
    DetailKeyValue("Media ID", media.id, mono = true)
    DetailKeyValue("Tipe Media", media.mediaType.label)
    DetailKeyValue("Nama File", media.fileName ?: "Tidak ditemukan")
    DetailKeyValue("URI / Path", media.sourceUriOrPath ?: "Tidak ditemukan", mono = true)
    media.mimeType?.let { DetailKeyValue("MIME Type", it, mono = true) }
    Text(
        text = media.statusDetail,
        style = MaterialTheme.typography.labelSmall,
        color = FluxTextSecondary
    )
}

@Composable
private fun KeyframeItemRow(kf: TimelineKeyframe) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = FluxSurfaceHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, FluxOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${kf.propertyName} (${kf.propertyCategory.label})",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = FluxLavender
                )
                val timeDisplay = buildString {
                    if (kf.absoluteTimeMs != null) append("${kf.absoluteTimeMs} ms")
                    else if (kf.rawTime != null) append("${kf.rawTime} (${kf.timeUnit.label})")
                    else append("t=?")
                    if (kf.normalizedTime != null && kf.absoluteTimeMs != null) {
                        append(" · t=${formatNumber(kf.normalizedTime)}")
                    }
                }
                Text(
                    text = timeDisplay,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    color = FluxTextPrimary
                )
            }

            DetailKeyValue("Nilai", kf.rawValue.ifBlank { "-" }, mono = true)

            val easingDisplay = kf.cubicBezier?.formatted()
                ?: kf.rawEasing
                ?: kf.easingType?.name
                ?: "Default"
            DetailKeyValue("Easing", easingDisplay, mono = true)
        }
    }
}

@Composable
private fun EffectItemRow(effect: TimelineEffect) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = FluxSurfaceHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, if (effect.isKnownEffect) FluxOutline else FluxAmber.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = effect.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = FluxTextPrimary
                    )
                    Text(
                        text = effect.id,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = FluxTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DetailBadge(
                    text = if (effect.isKnownEffect) (effect.category ?: "Dikenal") else "Unknown ID",
                    textColor = if (effect.isKnownEffect) FluxEmerald else FluxAmber,
                    containerColor = if (effect.isKnownEffect) FluxEmeraldContainer else FluxAmberContainer
                )
            }

            if (effect.parameters.isEmpty()) {
                Text(
                    text = "Tidak ada parameter tercatat.",
                    style = MaterialTheme.typography.labelSmall,
                    color = FluxTextMuted
                )
            } else {
                effect.parameters.forEach { param ->
                    val kfInfo = if (param.keyframes.isNotEmpty()) " (${param.keyframes.size} KF)" else ""
                    DetailKeyValue(
                        label = "${param.name}${param.type?.let { " [$it]" }.orEmpty()}$kfInfo",
                        value = param.rawValue ?: "-",
                        mono = true
                    )
                }
            }
        }
    }
}

@Composable
fun DetailBadge(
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

fun parseStatusColors(status: ParseStatus): Pair<Color, Color> = when (status) {
    ParseStatus.PARSED -> FluxEmerald to FluxEmeraldContainer
    ParseStatus.PARSED_WITH_WARNINGS -> FluxAmber to FluxAmberContainer
    ParseStatus.UNSUPPORTED -> FluxAmber to FluxAmberContainer
    ParseStatus.FAILED -> FluxRose to FluxRoseContainer
}

private fun formatNumber(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", value)
    }
}
