package com.fantrative.am2dpc.fns.timeline

import com.fantrative.am2dpc.fns.model.AudioSyncSummary
import com.fantrative.am2dpc.fns.model.EasingCurve
import com.fantrative.am2dpc.fns.model.KeyframeInfo
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MediaReference
import com.fantrative.am2dpc.fns.model.MediaReferenceStatus
import com.fantrative.am2dpc.fns.model.MotionEffect
import com.fantrative.am2dpc.fns.model.MotionLayer
import com.fantrative.am2dpc.fns.model.MotionProject
import com.fantrative.am2dpc.fns.model.ParseStatus
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.TimeUnitSource
import com.fantrative.am2dpc.fns.model.TimelineEffect
import com.fantrative.am2dpc.fns.model.TimelineKeyframe
import com.fantrative.am2dpc.fns.model.TimelineLayer
import com.fantrative.am2dpc.fns.model.TimelineOverlapGroup
import com.fantrative.am2dpc.fns.model.TimelineRange
import com.fantrative.am2dpc.fns.model.TimelineTrack
import com.fantrative.am2dpc.fns.parser.RawParsedEffect
import com.fantrative.am2dpc.fns.parser.RawParsedKeyframe
import com.fantrative.am2dpc.fns.parser.RawParsedLayer
import com.fantrative.am2dpc.fns.parser.RawParsedProject
import kotlin.math.roundToLong

data class ReconstructedProjectBundle(
    val motionProject: MotionProject,
    val timeline: ProjectTimeline
)

/**
 * Reconstructs structured timeline tracks, layer ordering, keyframe timing, overlaps,
 * audio synchronization, media references, unknown XML retention, and diagnostics
 * from raw parsed Alight Motion XML data using a single consistent timeline calculation.
 */
class TimelineReconstructionEngine {

    fun reconstruct(raw: RawParsedProject): ReconstructedProjectBundle {
        val projectWarnings = raw.warnings.toMutableList()

        if (raw.canvasSize == null) {
            projectWarnings.add("Dimensi canvas (width/height) tidak tercantum pada atribut scene.")
        }

        val idCounts = raw.layers.mapNotNull { it.id?.takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
        val duplicateIds = idCounts.filterValues { it > 1 }.keys
        duplicateIds.forEach { dupId ->
            projectWarnings.add("Duplicate layer ID terdeteksi: '$dupId'. Urutan internal tetap dipertahankan.")
        }

        val partialLayers = raw.layers.mapIndexed { index, rawLayer ->
            buildTimelineLayer(
                rawLayer = rawLayer,
                trackIndex = index,
                duplicateIds = duplicateIds
            )
        }

        val overlaps = detectOverlaps(partialLayers)
        val overlapMap = mutableMapOf<String, MutableSet<String>>()
        overlaps.forEach { group ->
            group.layerKeys.forEach { key ->
                val set = overlapMap.getOrPut(key) { linkedSetOf() }
                group.layerKeys.filter { it != key }.forEach { other -> set.add(other) }
            }
        }

        val finalLayers = partialLayers.map { layer ->
            val overlappingKeys = overlapMap[layer.internalKey]?.toList().orEmpty()
            layer.copy(overlappingLayerKeys = overlappingKeys)
        }

        finalLayers.forEach { layer ->
            layer.warnings.forEach { warning ->
                if (warning !in projectWarnings) {
                    projectWarnings.add(warning)
                }
            }
        }

        val tracks = finalLayers.map { layer ->
            TimelineTrack(
                trackIndex = layer.trackIndex,
                label = "Track ${layer.trackIndex + 1} · ${layer.name}",
                layerKeys = listOf(layer.internalKey)
            )
        }

        val declaredSpec = raw.declaredDurationSpec
        val declaredDurationMs = if (declaredSpec != null && declaredSpec.isValid) {
            declaredSpec.ms
        } else {
            if (declaredSpec != null && !declaredSpec.isValid) {
                projectWarnings.add("Nilai durasi project tidak valid ('${declaredSpec.rawValue}').")
            }
            null
        }

        val maxLayerEndMs = finalLayers.mapNotNull { it.endTimeMs }.maxOrNull()
        val effectiveDurationMs = declaredDurationMs ?: maxLayerEndMs
        val isDurationDerived = declaredDurationMs == null && maxLayerEndMs != null

        if (effectiveDurationMs == null) {
            projectWarnings.add("Durasi project tidak ditemukan pada atribut totalTime maupun timeline layer.")
        }
        if (finalLayers.isEmpty()) {
            projectWarnings.add("Scene tidak memiliki layer visual/audio yang terdeteksi.")
        }

        val audioSyncSummary = buildAudioSyncSummary(finalLayers, effectiveDurationMs)
        val mediaReferences = collectMediaReferences(finalLayers, raw.sceneAssets)

        val totalKeyframes = finalLayers.sumOf { it.keyframeCount }
        val totalEffects = finalLayers.sumOf { it.effectCount }
        val totalEasings = finalLayers.sumOf { layer -> layer.keyframes.count { it.easingType != null } }

        val projectStatus = when {
            projectWarnings.isNotEmpty() ||
                finalLayers.any { it.parseStatus == ParseStatus.PARSED_WITH_WARNINGS || it.parseStatus == ParseStatus.UNSUPPORTED } ->
                ParseStatus.PARSED_WITH_WARNINGS
            else -> ParseStatus.PARSED
        }

        val timeline = ProjectTimeline(
            title = raw.title,
            rootTagName = raw.rootTagName,
            sourceAppVersion = raw.sourceAppVersion,
            formatVersion = raw.formatVersion,
            canvasSize = raw.canvasSize,
            fps = raw.fps,
            durationMs = effectiveDurationMs,
            rawDuration = declaredSpec?.rawValue,
            durationTimeUnit = declaredSpec?.unit ?: TimeUnitSource.MILLISECONDS,
            isDurationDerived = isDurationDerived,
            backgroundColorHex = raw.backgroundColorHex,
            sceneInfo = raw.sceneInfo,
            layers = finalLayers,
            tracks = tracks,
            overlaps = overlaps,
            mediaReferences = mediaReferences,
            bookmarkTimesMs = raw.bookmarkTimesMs,
            unknownElements = raw.unknownElements,
            audioSyncSummary = audioSyncSummary,
            parseStatus = projectStatus,
            warnings = projectWarnings,
            totalKeyframes = totalKeyframes,
            totalEffects = totalEffects,
            totalEasings = totalEasings
        )

        val motionProject = MotionProject(
            title = raw.title,
            rootTagName = raw.rootTagName,
            canvasSize = raw.canvasSize,
            fps = raw.fps,
            durationMs = effectiveDurationMs,
            isDurationDerived = isDurationDerived,
            backgroundColorHex = raw.backgroundColorHex,
            layers = finalLayers.map(::toMotionLayer),
            bookmarkCount = raw.bookmarkTimesMs.size,
            totalKeyframes = totalKeyframes,
            totalEffects = totalEffects,
            totalEasings = totalEasings
        )

        return ReconstructedProjectBundle(motionProject = motionProject, timeline = timeline)
    }

    private fun buildAudioSyncSummary(
        layers: List<TimelineLayer>,
        projectDurationMs: Long?
    ): AudioSyncSummary {
        val audioLayers = layers.filter {
            it.type == LayerType.AUDIO || it.mediaReference?.mediaType == com.fantrative.am2dpc.fns.model.MediaType.AUDIO
        }
        if (audioLayers.isEmpty()) {
            return AudioSyncSummary(
                audioLayerCount = 0,
                summaryText = "Tidak ada layer audio"
            )
        }
        val earliestStart = audioLayers.mapNotNull { it.startTimeMs }.minOrNull()
        val latestEnd = audioLayers.mapNotNull { it.endTimeMs }.maxOrNull()
        val outOfBounds = projectDurationMs != null && latestEnd != null && latestEnd > projectDurationMs
        val summaryText = buildString {
            append("${audioLayers.size} track audio")
            if (earliestStart != null && latestEnd != null) {
                append(" (${earliestStart}ms–${latestEnd}ms)")
            }
            if (outOfBounds) {
                append(" · melebihi durasi project")
            }
        }
        return AudioSyncSummary(
            audioLayerCount = audioLayers.size,
            earliestAudioStartMs = earliestStart,
            latestAudioEndMs = latestEnd,
            hasOutOfBoundsAudio = outOfBounds,
            summaryText = summaryText
        )
    }

    private fun buildTimelineLayer(
        rawLayer: RawParsedLayer,
        trackIndex: Int,
        duplicateIds: Set<String>
    ): TimelineLayer {
        val layerWarnings = mutableListOf<String>()

        if (rawLayer.id != null && rawLayer.id in duplicateIds) {
            layerWarnings.add("Duplicate layer ID '${rawLayer.id}' pada '${rawLayer.name}'.")
        }
        if (rawLayer.missingAttributes.isNotEmpty()) {
            layerWarnings.add(
                "Atribut layer tidak lengkap (${rawLayer.missingAttributes.joinToString(", ")}) pada '${rawLayer.name}'."
            )
        }
        if (rawLayer.invalidAttributes.isNotEmpty()) {
            layerWarnings.add(
                "Nilai waktu tidak valid (${rawLayer.invalidAttributes.joinToString(", ")}) pada '${rawLayer.name}'."
            )
        }
        if (rawLayer.isUnknownType) {
            layerWarnings.add("Tipe layer tidak dikenal (<${rawLayer.rawTypeTag}>) pada '${rawLayer.name}'.")
        }

        val startMsRaw = rawLayer.startTimeSpec?.takeIf { it.isValid }?.ms
        val endMsRaw = rawLayer.endTimeSpec?.takeIf { it.isValid }?.ms
        val durMsRaw = rawLayer.durationSpec?.takeIf { it.isValid }?.ms

        val resolvedStartMs: Long?
        val resolvedEndMs: Long?
        val resolvedDurationMs: Long?

        when {
            startMsRaw != null && endMsRaw != null -> {
                if (endMsRaw < startMsRaw) {
                    layerWarnings.add("endTime ($endMsRaw ms) lebih kecil dari startTime ($startMsRaw ms) pada '${rawLayer.name}'.")
                    resolvedStartMs = startMsRaw
                    resolvedEndMs = endMsRaw
                    resolvedDurationMs = null
                } else {
                    resolvedStartMs = startMsRaw
                    resolvedEndMs = endMsRaw
                    resolvedDurationMs = endMsRaw - startMsRaw
                }
            }
            startMsRaw != null && durMsRaw != null -> {
                resolvedStartMs = startMsRaw
                resolvedDurationMs = durMsRaw
                resolvedEndMs = startMsRaw + durMsRaw
            }
            endMsRaw != null && durMsRaw != null -> {
                resolvedEndMs = endMsRaw
                resolvedDurationMs = durMsRaw
                resolvedStartMs = (endMsRaw - durMsRaw).coerceAtLeast(0L)
            }
            else -> {
                resolvedStartMs = startMsRaw
                resolvedEndMs = endMsRaw
                resolvedDurationMs = durMsRaw
            }
        }

        val resolvedEffects = rawLayer.effects.map { effect ->
            if (!effect.isKnownEffect) {
                layerWarnings.add("Effect ID belum dikenal '${effect.id}' pada layer '${rawLayer.name}'.")
            }
            convertEffect(effect, resolvedStartMs, resolvedDurationMs)
        }

        if (rawLayer.mediaReference?.status == MediaReferenceStatus.MISSING) {
            layerWarnings.add("Referensi media hilang pada layer '${rawLayer.name}'.")
        } else if (rawLayer.mediaReference?.status == MediaReferenceStatus.UNRESOLVED) {
            layerWarnings.add("Referensi media belum lengkap pada layer '${rawLayer.name}'.")
        }

        val resolvedKeyframes = rawLayer.keyframes
            .map { convertKeyframe(it, resolvedStartMs, resolvedDurationMs) }
            .sortedWith(
                compareBy<TimelineKeyframe>(
                    { it.absoluteTimeMs ?: Long.MAX_VALUE },
                    { it.normalizedTime ?: Double.MAX_VALUE },
                    { it.orderIndex }
                )
            )

        val internalKey = if (!rawLayer.id.isNullOrBlank()) {
            "${rawLayer.id}#z${rawLayer.zOrder}"
        } else {
            "layer#z${rawLayer.zOrder}"
        }

        val parseStatus = when {
            rawLayer.isUnknownType && layerWarnings.size == 1 && rawLayer.keyframes.isEmpty() && rawLayer.effects.isEmpty() ->
                ParseStatus.UNSUPPORTED
            layerWarnings.isNotEmpty() -> ParseStatus.PARSED_WITH_WARNINGS
            else -> ParseStatus.PARSED
        }

        val timeUnit = rawLayer.startTimeSpec?.unit
            ?: rawLayer.endTimeSpec?.unit
            ?: rawLayer.durationSpec?.unit
            ?: TimeUnitSource.UNKNOWN

        return TimelineLayer(
            layerId = rawLayer.id,
            internalKey = internalKey,
            name = rawLayer.name,
            type = rawLayer.type,
            rawTypeTag = rawLayer.rawTypeTag,
            zOrder = rawLayer.zOrder,
            depth = rawLayer.depth,
            parentLayerId = rawLayer.parentId,
            startTimeMs = resolvedStartMs,
            endTimeMs = resolvedEndMs,
            durationMs = resolvedDurationMs,
            rawStartTime = rawLayer.startTimeSpec?.rawValue,
            rawEndTime = rawLayer.endTimeSpec?.rawValue,
            rawDuration = rawLayer.durationSpec?.rawValue,
            audioTrimOffsetMs = rawLayer.audioTrimOffsetSpec?.takeIf { it.isValid }?.ms,
            timeUnit = timeUnit,
            isVisible = rawLayer.isVisible,
            isMask = rawLayer.isMask,
            blendMode = rawLayer.blendMode,
            opacity = rawLayer.opacity,
            transform = rawLayer.transform,
            mediaReference = rawLayer.mediaReference,
            effects = resolvedEffects,
            keyframes = resolvedKeyframes,
            pathElementCount = rawLayer.pathElementCount,
            trackIndex = trackIndex,
            overlappingLayerKeys = emptyList(),
            rawAttributes = rawLayer.rawAttributes,
            unknownChildren = rawLayer.unknownChildren,
            parseStatus = parseStatus,
            warnings = layerWarnings
        )
    }

    private fun convertEffect(
        rawEffect: RawParsedEffect,
        layerStartMs: Long?,
        layerDurationMs: Long?
    ): TimelineEffect {
        val convertedParams = rawEffect.parameters.map { param ->
            param.copy(
                keyframes = param.keyframes.map { kf ->
                    resolveKeyframeTiming(kf, layerStartMs, layerDurationMs)
                }
            )
        }
        val convertedKeyframes = rawEffect.keyframes.map { kf ->
            convertKeyframe(kf, layerStartMs, layerDurationMs)
        }

        return TimelineEffect(
            id = rawEffect.id,
            displayName = rawEffect.displayName,
            category = rawEffect.category,
            isKnownEffect = rawEffect.isKnownEffect,
            isEnabled = rawEffect.isEnabled,
            parameters = convertedParams,
            keyframes = convertedKeyframes,
            orderIndex = rawEffect.orderIndex,
            rawAttributes = rawEffect.rawAttributes,
            unknownChildren = rawEffect.unknownChildren
        )
    }

    private fun convertKeyframe(
        raw: RawParsedKeyframe,
        layerStartMs: Long?,
        layerDurationMs: Long?
    ): TimelineKeyframe {
        val base = TimelineKeyframe(
            id = "kf_${raw.orderIndex}",
            orderIndex = raw.orderIndex,
            propertyName = raw.propertyName,
            propertyCategory = raw.category,
            effectId = raw.effectId,
            rawTime = raw.rawTime,
            rawTimeNumeric = raw.rawTimeNumeric,
            timeUnit = raw.timeUnit,
            rawValue = raw.rawValue,
            numericValues = raw.numericValues,
            easingType = raw.easingType,
            rawEasing = raw.rawEasing,
            cubicBezier = raw.cubicBezier
        )
        return resolveKeyframeTiming(base, layerStartMs, layerDurationMs)
    }

    private fun resolveKeyframeTiming(
        kf: TimelineKeyframe,
        layerStartMs: Long?,
        layerDurationMs: Long?
    ): TimelineKeyframe {
        val num = kf.rawTimeNumeric ?: return kf

        return when (kf.timeUnit) {
            TimeUnitSource.NORMALIZED_LAYER_PROGRESS -> {
                val relMs = if (layerDurationMs != null && layerDurationMs > 0) {
                    (num * layerDurationMs).roundToLong()
                } else null
                val absMs = if (layerStartMs != null && relMs != null) layerStartMs + relMs else null
                kf.copy(
                    normalizedTime = num,
                    relativeTimeMs = relMs,
                    absoluteTimeMs = absMs
                )
            }
            TimeUnitSource.MILLISECONDS -> {
                val absMs = num.roundToLong()
                val relMs = if (layerStartMs != null && absMs >= layerStartMs) absMs - layerStartMs else absMs
                val norm = if (layerDurationMs != null && layerDurationMs > 0) {
                    (relMs.toDouble() / layerDurationMs.toDouble()).coerceIn(0.0, 1.0)
                } else null
                kf.copy(
                    normalizedTime = norm,
                    relativeTimeMs = relMs,
                    absoluteTimeMs = if (layerStartMs != null && absMs < layerStartMs) layerStartMs + absMs else absMs
                )
            }
            TimeUnitSource.SECONDS -> {
                val ms = (num * 1000.0).roundToLong()
                val absMs = if (layerStartMs != null) layerStartMs + ms else ms
                val norm = if (layerDurationMs != null && layerDurationMs > 0) {
                    (ms.toDouble() / layerDurationMs.toDouble()).coerceIn(0.0, 1.0)
                } else null
                kf.copy(
                    normalizedTime = norm,
                    relativeTimeMs = ms,
                    absoluteTimeMs = absMs
                )
            }
            TimeUnitSource.MICROSECONDS -> {
                val ms = (num / 1000.0).roundToLong()
                val absMs = if (layerStartMs != null) layerStartMs + ms else ms
                kf.copy(
                    relativeTimeMs = ms,
                    absoluteTimeMs = absMs
                )
            }
            TimeUnitSource.FRAMES, TimeUnitSource.UNKNOWN -> kf
        }
    }

    private fun detectOverlaps(layers: List<TimelineLayer>): List<TimelineOverlapGroup> {
        val ranged = layers.filter {
            it.startTimeMs != null && it.endTimeMs != null && it.endTimeMs > it.startTimeMs
        }
        if (ranged.size < 2) return emptyList()

        val boundaries = ranged
            .flatMap { listOf(it.startTimeMs!!, it.endTimeMs!!) }
            .distinct()
            .sorted()

        val groups = mutableListOf<TimelineOverlapGroup>()
        for (i in 0 until boundaries.size - 1) {
            val segStart = boundaries[i]
            val segEnd = boundaries[i + 1]
            if (segEnd <= segStart) continue

            val activeKeys = ranged.filter { layer ->
                layer.startTimeMs!! < segEnd && layer.endTimeMs!! > segStart
            }.map { it.internalKey }

            if (activeKeys.size >= 2) {
                val last = groups.lastOrNull()
                if (last != null && last.endMs == segStart && last.layerKeys == activeKeys) {
                    groups[groups.lastIndex] = last.copy(endMs = segEnd)
                } else {
                    groups.add(TimelineOverlapGroup(startMs = segStart, endMs = segEnd, layerKeys = activeKeys))
                }
            }
        }
        return groups
    }

    private fun collectMediaReferences(
        layers: List<TimelineLayer>,
        sceneAssets: Map<String, MediaReference>
    ): List<MediaReference> {
        val list = mutableListOf<MediaReference>()
        layers.mapNotNullTo(list) { it.mediaReference }
        val referencedIds = list.mapTo(mutableSetOf()) { it.id }
        sceneAssets.values.forEach { asset ->
            if (asset.id !in referencedIds) {
                list.add(asset)
            }
        }
        return list
    }

    private fun toMotionLayer(layer: TimelineLayer): MotionLayer {
        val timeline = if (layer.startTimeMs != null && layer.endTimeMs != null && layer.endTimeMs >= layer.startTimeMs) {
            TimelineRange(layer.startTimeMs, layer.endTimeMs)
        } else null

        return MotionLayer(
            id = layer.layerId,
            label = layer.name,
            type = layer.type,
            timeline = timeline,
            parentId = layer.parentLayerId,
            depth = layer.depth,
            isHidden = !layer.isVisible,
            isMask = layer.isMask,
            blendMode = layer.blendMode,
            transform = layer.transform.summary,
            keyframes = layer.keyframes.map { kf ->
                KeyframeInfo(
                    propertyName = kf.propertyName,
                    timeValue = kf.rawTimeNumeric,
                    rawValue = kf.rawValue,
                    easing = kf.easingType?.let { type ->
                        EasingCurve(
                            rawExpression = kf.rawEasing.orEmpty(),
                            type = type
                        )
                    }
                )
            },
            effects = layer.effects.map { eff ->
                MotionEffect(
                    id = eff.id,
                    displayName = eff.displayName,
                    propertyCount = eff.parameterCount
                )
            },
            pathElementCount = layer.pathElementCount
        )
    }
}
