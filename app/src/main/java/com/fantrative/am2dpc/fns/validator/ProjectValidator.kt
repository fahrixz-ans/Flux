package com.fantrative.am2dpc.fns.validator

import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.ProjectTimeline

/**
 * Validates parsed Alight Motion timeline structure, timing, keyframes, metadata completeness,
 * unknown effects/layers, and actual media accessibility status.
 *
 * Unknown effects and unsupported layers never cause fatal [ProjectValidationStatus.INVALID];
 * they emit clear warnings ([ProjectValidationStatus.VALID_WITH_WARNINGS]).
 */
class ProjectValidator {

    fun validate(
        timeline: ProjectTimeline?,
        mediaItems: List<MediaItemState> = emptyList()
    ): ProjectValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        var seq = 1

        fun nextId(prefix: String): String = "$prefix-${seq++}"

        if (timeline == null) {
            issues += ValidationIssue(
                id = nextId("xml"),
                severity = ValidationSeverity.ERROR,
                category = ValidationCategory.XML_STRUCTURE,
                title = "Data project tidak tersedia",
                message = "Project XML belum diparsing atau gagal dimuat."
            )
            return buildReport(issues)
        }

        if (timeline.parseStatus == ParseStatus.FAILED) {
            issues += ValidationIssue(
                id = nextId("xml"),
                severity = ValidationSeverity.ERROR,
                category = ValidationCategory.XML_STRUCTURE,
                title = "Parsing XML gagal",
                message = "Struktur XML tidak dapat diparsing menjadi timeline yang valid."
            )
        }

        if (timeline.layers.isEmpty()) {
            issues += ValidationIssue(
                id = nextId("xml"),
                severity = ValidationSeverity.ERROR,
                category = ValidationCategory.XML_STRUCTURE,
                title = "Tidak ada layer ditemukan",
                message = "Project XML valid secara sintaks tetapi tidak memiliki layer timeline."
            )
        }

        // Metadata completeness checks (non-fatal warnings)
        val missingMetadataFields = buildList {
            if (timeline.title.isNullOrBlank()) add("nama project")
            if (timeline.canvasSize == null) add("resolusi canvas")
            if (timeline.fps == null || timeline.fps <= 0) add("FPS")
            if (timeline.durationMs == null || timeline.durationMs <= 0L) add("durasi project")
        }
        if (missingMetadataFields.isNotEmpty()) {
            issues += ValidationIssue(
                id = nextId("meta"),
                severity = ValidationSeverity.WARNING,
                category = ValidationCategory.INCOMPLETE_METADATA,
                title = "Metadata project belum lengkap",
                message = "Metadata berikut tidak ditemukan eksplisit di XML: ${missingMetadataFields.joinToString(", ")}."
            )
        }

        // Layer timing, keyframes, effects, and unsupported layer checks
        val projectDurationMs = timeline.durationMs
        timeline.layers.forEach { layer ->
            val start = layer.startTimeMs
            val end = layer.endTimeMs
            if (start != null && end != null && end < start) {
                issues += ValidationIssue(
                    id = nextId("timing"),
                    severity = ValidationSeverity.ERROR,
                    category = ValidationCategory.LAYER_TIMING,
                    title = "Timing layer tidak valid",
                    message = "Layer \"${layer.name}\" memiliki endTime (${end}ms) lebih kecil dari startTime (${start}ms).",
                    targetLayerKey = layer.internalKey
                )
            } else if ((start != null && start < 0L) || (end != null && end < 0L)) {
                issues += ValidationIssue(
                    id = nextId("timing"),
                    severity = ValidationSeverity.ERROR,
                    category = ValidationCategory.LAYER_TIMING,
                    title = "Timing layer negatif",
                    message = "Layer \"${layer.name}\" memiliki nilai waktu negatif (start=$start, end=$end).",
                    targetLayerKey = layer.internalKey
                )
            } else if (start == null || end == null) {
                issues += ValidationIssue(
                    id = nextId("timing"),
                    severity = ValidationSeverity.WARNING,
                    category = ValidationCategory.LAYER_TIMING,
                    title = "Timing layer tidak lengkap",
                    message = "Layer \"${layer.name}\" belum memiliki startTime/endTime eksplisit.",
                    targetLayerKey = layer.internalKey
                )
            }

            // Keyframe bounds checks
            val layerDuration = layer.durationMs
            layer.keyframes.forEach { kf ->
                val absMs = kf.absoluteTimeMs ?: return@forEach
                val outOfProject = absMs < 0L || (projectDurationMs != null && absMs > projectDurationMs)
                val outOfLayerWindow = when {
                    start != null && end != null -> absMs < start || absMs > end
                    layerDuration != null -> absMs < 0L || absMs > layerDuration
                    else -> false
                }
                if (outOfProject || outOfLayerWindow) {
                    issues += ValidationIssue(
                        id = nextId("kf"),
                        severity = ValidationSeverity.WARNING,
                        category = ValidationCategory.KEYFRAME_OUT_OF_RANGE,
                        title = "Keyframe di luar rentang durasi",
                        message = "Keyframe \"${kf.propertyName}\" pada layer \"${layer.name}\" berada di ${absMs}ms " +
                            "(rentang layer: ${start ?: 0L}..${end ?: projectDurationMs ?: 0L}ms).",
                        targetLayerKey = layer.internalKey
                    )
                }
            }

            // Unknown effects -> warning only, never fatal
            val unknownEffects = layer.effects.filter { !it.isKnownEffect }
            if (unknownEffects.isNotEmpty()) {
                val ids = unknownEffects.joinToString(", ") { it.id }
                issues += ValidationIssue(
                    id = nextId("eff"),
                    severity = ValidationSeverity.WARNING,
                    category = ValidationCategory.UNKNOWN_EFFECT,
                    title = "Efek belum dikenal (${unknownEffects.size})",
                    message = "Layer \"${layer.name}\" memuat efek belum dikenal ($ids). Data mentah tetap disimpan.",
                    targetLayerKey = layer.internalKey
                )
            }

            // Unsupported layers -> warning only, never fatal
            if (layer.type == LayerType.UNKNOWN || layer.parseStatus == ParseStatus.UNSUPPORTED) {
                issues += ValidationIssue(
                    id = nextId("layer"),
                    severity = ValidationSeverity.WARNING,
                    category = ValidationCategory.UNSUPPORTED_LAYER,
                    title = "Layer belum sepenuhnya didukung",
                    message = "Layer \"${layer.name}\" bertipe <${layer.rawTypeTag}> ditandai sebagai ${layer.type.displayLabel}.",
                    targetLayerKey = layer.internalKey
                )
            }
        }

        // Media accessibility & integrity checks
        mediaItems.forEach { item ->
            when (item.status) {
                MediaAvailabilityStatus.MISSING -> {
                    issues += ValidationIssue(
                        id = nextId("media"),
                        severity = ValidationSeverity.WARNING,
                        category = ValidationCategory.MEDIA_MISSING,
                        title = "Media hilang: ${item.displayName}",
                        message = "Referensi ${item.mediaType.label} \"${item.displayName}\" tidak ditemukan di lokasi sumber (${item.originalRef ?: "tanpa URI"}). Gunakan Media Relinker untuk menautkan ulang.",
                        targetMediaKey = item.mediaKey
                    )
                }
                MediaAvailabilityStatus.ACCESS_DENIED -> {
                    issues += ValidationIssue(
                        id = nextId("media"),
                        severity = ValidationSeverity.WARNING,
                        category = ValidationCategory.MEDIA_ACCESS_DENIED,
                        title = "Akses media ditolak: ${item.displayName}",
                        message = "Izin baca URI untuk \"${item.displayName}\" sudah tidak berlaku atau ditolak sistem. Relink ulang via SAF.",
                        targetMediaKey = item.mediaKey
                    )
                }
                MediaAvailabilityStatus.UNSUPPORTED -> {
                    issues += ValidationIssue(
                        id = nextId("media"),
                        severity = ValidationSeverity.WARNING,
                        category = ValidationCategory.MEDIA_MISSING,
                        title = "Media perlu relink: ${item.displayName}",
                        message = item.statusDetail.ifBlank {
                            "URI media \"${item.displayName}\" menggunakan skema internal/non-SAF yang tidak dapat dibaca langsung."
                        },
                        targetMediaKey = item.mediaKey
                    )
                }
                MediaAvailabilityStatus.INVALID_MEDIA -> {
                    issues += ValidationIssue(
                        id = nextId("media"),
                        severity = ValidationSeverity.ERROR,
                        category = ValidationCategory.MEDIA_INVALID_URI,
                        title = "Media tidak valid: ${item.displayName}",
                        message = item.statusDetail.ifBlank {
                            "Berkas media \"${item.displayName}\" korup, kosong (0 byte), atau tipe file tidak valid."
                        },
                        targetMediaKey = item.mediaKey
                    )
                }
                MediaAvailabilityStatus.FOUND,
                MediaAvailabilityStatus.RELINKED -> Unit
            }
        }

        return buildReport(issues)
    }

    private fun buildReport(issues: List<ValidationIssue>): ProjectValidationReport {
        val errorCount = issues.count { it.severity == ValidationSeverity.ERROR }
        val warningCount = issues.count { it.severity == ValidationSeverity.WARNING }
        val status = when {
            errorCount > 0 -> ProjectValidationStatus.INVALID
            warningCount > 0 -> ProjectValidationStatus.VALID_WITH_WARNINGS
            else -> ProjectValidationStatus.VALID
        }
        val summary = when (status) {
            ProjectValidationStatus.VALID -> "Project valid. Tidak ditemukan error atau peringatan kritis."
            ProjectValidationStatus.VALID_WITH_WARNINGS -> "Project valid dengan $warningCount peringatan. Periksa media yang hilang atau properti opsional."
            ProjectValidationStatus.INVALID -> "Project tidak valid ($errorCount error, $warningCount peringatan)."
        }
        return ProjectValidationReport(
            status = status,
            issues = issues,
            summaryMessage = summary
        )
    }
}
