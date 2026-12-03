package com.fantrative.am2dpc.fns.preview

import com.fantrative.am2dpc.fns.media.MediaAvailabilityStatus
import com.fantrative.am2dpc.fns.media.MediaItemState
import com.fantrative.am2dpc.fns.model.CubicBezierControlPoints
import com.fantrative.am2dpc.fns.model.EasingType
import com.fantrative.am2dpc.fns.model.LayerType
import com.fantrative.am2dpc.fns.model.MediaType
import com.fantrative.am2dpc.fns.model.ProjectTimeline
import com.fantrative.am2dpc.fns.model.TimelineKeyframe
import com.fantrative.am2dpc.fns.model.TimelineLayer
import com.fantrative.am2dpc.fns.model.Vector2D
import kotlin.math.abs

data class UnsupportedFeatureNotice(
    val category: String,
    val layerName: String,
    val message: String
)

data class EvaluatedTransform(
    val position: Vector2D,
    val scale: Vector2D,
    val rotationDegrees: Double,
    val opacity: Double,
    val anchorPivot: Vector2D,
    val hasExplicitPosition: Boolean,
    val hasAnimatedKeyframes: Boolean
)

data class EvaluatedLayerState(
    val layerKey: String,
    val layerId: String?,
    val name: String,
    val type: LayerType,
    val zOrder: Int,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isVisibleInXml: Boolean,
    val isActiveAtTime: Boolean,
    val isMask: Boolean,
    val localTimeMs: Long,
    val mediaTrimOffsetMs: Long,
    val mediaUri: String?,
    val mediaType: MediaType,
    val mediaStatus: MediaAvailabilityStatus?,
    val transform: EvaluatedTransform,
    val rawAttributes: Map<String, String>,
    val extraProperties: Map<String, String>,
    val unsupportedEffectIds: List<String>,
    val isUnsupportedLayerType: Boolean
)

data class EvaluatedProjectFrame(
    val timeMs: Long,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val backgroundColorHex: String,
    val activeLayers: List<EvaluatedLayerState>,
    val allLayers: List<EvaluatedLayerState>,
    val unsupportedEffects: List<UnsupportedFeatureNotice>,
    val unsupportedLayers: List<UnsupportedFeatureNotice>,
    val unsupportedEasings: List<UnsupportedFeatureNotice>,
    val missingMediaNotices: List<UnsupportedFeatureNotice>
) {
    val allWarnings: List<UnsupportedFeatureNotice>
        get() = unsupportedEffects + unsupportedLayers + unsupportedEasings + missingMediaNotices
}

/**
 * Pure Kotlin deterministic keyframe interpolation & parent-child transform evaluator.
 * Shared as the single source of truth by both Basic Preview and Video Export.
 */
object KeyframeInterpolator {

    private const val DEFAULT_WIDTH = 1080
    private const val DEFAULT_HEIGHT = 1920

    fun evaluateFrame(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>,
        projectTimeMs: Long
    ): EvaluatedProjectFrame {
        val canvasW = (timeline.canvasSize?.width ?: DEFAULT_WIDTH).coerceAtLeast(16)
        val canvasH = (timeline.canvasSize?.height ?: DEFAULT_HEIGHT).coerceAtLeast(16)
        val projectDuration = (timeline.durationMs ?: 0L).coerceAtLeast(0L)
        val safeTime = if (projectDuration > 0L) projectTimeMs.coerceIn(0L, projectDuration) else projectTimeMs.coerceAtLeast(0L)

        val mediaByLayerKey = HashMap<String, MediaItemState>()
        mediaItems.forEach { item ->
            item.layerKeys.forEach { key -> mediaByLayerKey[key] = item }
        }
        val mediaByRef = mediaItems.associateBy { it.originalRef?.trim()?.lowercase() }

        val layersById = timeline.layers
            .filter { !it.layerId.isNullOrBlank() }
            .associateBy { it.layerId!! }

        val easingNotices = mutableListOf<UnsupportedFeatureNotice>()
        val localCache = HashMap<String, EvaluatedTransform>()

        fun evalLocal(layer: TimelineLayer): EvaluatedTransform {
            return localCache.getOrPut(layer.internalKey) {
                evaluateLocalTransform(layer, canvasW, canvasH, safeTime, easingNotices)
            }
        }

        fun evalWorld(layer: TimelineLayer, visited: MutableSet<String>): EvaluatedTransform {
            val local = evalLocal(layer)
            val parentId = layer.parentLayerId?.takeIf { it.isNotBlank() } ?: return local
            val parentLayer = layersById[parentId] ?: return local
            if (!visited.add(layer.internalKey)) return local // Cycle guard
            val parentWorld = evalWorld(parentLayer, visited)
            val centerX = canvasW / 2.0
            val centerY = canvasH / 2.0
            val parentDeltaX = if (parentWorld.hasExplicitPosition) parentWorld.position.x - centerX else 0.0
            val parentDeltaY = if (parentWorld.hasExplicitPosition) parentWorld.position.y - centerY else 0.0

            return local.copy(
                position = Vector2D(
                    x = local.position.x + parentDeltaX,
                    y = local.position.y + parentDeltaY
                ),
                scale = Vector2D(
                    x = local.scale.x * parentWorld.scale.x,
                    y = local.scale.y * parentWorld.scale.y
                ),
                rotationDegrees = local.rotationDegrees + parentWorld.rotationDegrees,
                opacity = (local.opacity * parentWorld.opacity).coerceIn(0.0, 1.0)
            )
        }

        val effectNotices = mutableListOf<UnsupportedFeatureNotice>()
        val unsupportedLayerNotices = mutableListOf<UnsupportedFeatureNotice>()
        val missingMediaNotices = mutableListOf<UnsupportedFeatureNotice>()

        val evaluatedAll = timeline.layers
            .sortedBy { it.zOrder }
            .map { layer ->
                val startMs = (layer.startTimeMs ?: 0L).coerceAtLeast(0L)
                val endMs = (layer.endTimeMs ?: projectDuration.takeIf { it > 0L } ?: startMs).coerceAtLeast(startMs)
                val isActive = if (endMs == startMs) {
                    layer.isVisible && safeTime == startMs
                } else {
                    layer.isVisible && safeTime in startMs until endMs ||
                        (projectDuration > 0L && safeTime == projectDuration && endMs >= projectDuration && layer.isVisible)
                }

                val mediaItem = mediaByLayerKey[layer.internalKey]
                    ?: layer.mediaReference?.sourceUriOrPath?.trim()?.lowercase()?.let { mediaByRef[it] }
                val ref = layer.mediaReference
                val resolvedUri = mediaItem?.activeUri ?: ref?.sourceUriOrPath
                val resolvedType = mediaItem?.mediaType ?: ref?.mediaType ?: inferLayerMediaType(layer)
                val mediaStatus = mediaItem?.status ?: when {
                    layer.type != LayerType.MEDIA && layer.type != LayerType.AUDIO -> null
                    resolvedUri.isNullOrBlank() -> MediaAvailabilityStatus.MISSING
                    else -> MediaAvailabilityStatus.UNSUPPORTED
                }

                val unsupportedFx = layer.effects.filter { !it.isKnownEffect }.map { it.id }
                if (unsupportedFx.isNotEmpty()) {
                    effectNotices += UnsupportedFeatureNotice(
                        category = "Effect Belum Didukung",
                        layerName = layer.name,
                        message = "Effect ${unsupportedFx.joinToString()} pada \"${layer.name}\" tidak dirender (fallback aman digunakan)."
                    )
                }
                val isUnsupportedLayer = layer.type == LayerType.UNKNOWN || layer.type == LayerType.CAMERA
                if (isUnsupportedLayer) {
                    unsupportedLayerNotices += UnsupportedFeatureNotice(
                        category = "Tipe Layer Terbatas",
                        layerName = layer.name,
                        message = "Layer \"${layer.name}\" (${layer.type.displayLabel}) menggunakan fallback placeholder."
                    )
                }
                if ((layer.type == LayerType.MEDIA || layer.type == LayerType.AUDIO) &&
                    mediaStatus != null && !mediaStatus.isResolved
                ) {
                    missingMediaNotices += UnsupportedFeatureNotice(
                        category = "Media Belum Tersedia",
                        layerName = layer.name,
                        message = "Media pada \"${layer.name}\" berstatus ${mediaStatus.label}. Tautkan via Media Relinker."
                    )
                }

                val worldTransform = evalWorld(layer, hashSetOf())
                EvaluatedLayerState(
                    layerKey = layer.internalKey,
                    layerId = layer.layerId,
                    name = layer.name,
                    type = layer.type,
                    zOrder = layer.zOrder,
                    startTimeMs = startMs,
                    endTimeMs = endMs,
                    isVisibleInXml = layer.isVisible,
                    isActiveAtTime = isActive,
                    isMask = layer.isMask,
                    localTimeMs = (safeTime - startMs).coerceAtLeast(0L),
                    mediaTrimOffsetMs = (layer.audioTrimOffsetMs ?: 0L).coerceAtLeast(0L),
                    mediaUri = resolvedUri,
                    mediaType = resolvedType,
                    mediaStatus = mediaStatus,
                    transform = worldTransform,
                    rawAttributes = layer.rawAttributes,
                    extraProperties = layer.transform.extraProperties,
                    unsupportedEffectIds = unsupportedFx,
                    isUnsupportedLayerType = isUnsupportedLayer
                )
            }

        return EvaluatedProjectFrame(
            timeMs = safeTime,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            backgroundColorHex = timeline.backgroundColorHex ?: "#FF0B0914",
            activeLayers = evaluatedAll.filter { it.isActiveAtTime },
            allLayers = evaluatedAll,
            unsupportedEffects = effectNotices.distinctBy { "${it.layerName}|${it.message}" },
            unsupportedLayers = unsupportedLayerNotices.distinctBy { "${it.layerName}|${it.message}" },
            unsupportedEasings = easingNotices.distinctBy { "${it.layerName}|${it.message}" },
            missingMediaNotices = missingMediaNotices.distinctBy { "${it.layerName}|${it.message}" }
        )
    }

    fun collectProjectNotices(
        timeline: ProjectTimeline?,
        mediaItems: List<MediaItemState>
    ): List<UnsupportedFeatureNotice> {
        if (timeline == null) return emptyList()
        return evaluateFrame(timeline, mediaItems, 0L).allWarnings
    }

    private fun evaluateLocalTransform(
        layer: TimelineLayer,
        canvasW: Int,
        canvasH: Int,
        timeMs: Long,
        easingNotices: MutableList<UnsupportedFeatureNotice>
    ): EvaluatedTransform {
        val defaultPos = layer.transform.position ?: Vector2D(canvasW / 2.0, canvasH / 2.0)
        val defaultScale = layer.transform.scale ?: Vector2D(1.0, 1.0)
        val defaultRot = layer.transform.rotationDegrees ?: 0.0
        val defaultOpacity = (layer.transform.opacity ?: layer.opacity ?: 1.0).coerceIn(0.0, 1.0)
        val defaultPivot = layer.transform.anchorPivot ?: Vector2D(0.0, 0.0)

        val posKfs = keyframesFor(layer, "location", "position", "pos")
        val scaleKfs = keyframesFor(layer, "scale")
        val rotKfs = keyframesFor(layer, "rotation", "rot")
        val opacityKfs = keyframesFor(layer, "opacity", "alpha")
        val pivotKfs = keyframesFor(layer, "pivot", "anchor")

        val pos = interpolateVec2(posKfs, defaultPos, timeMs, layer.name, easingNotices)
        val scale = interpolateVec2(scaleKfs, defaultScale, timeMs, layer.name, easingNotices)
        val rot = interpolateScalar(rotKfs, defaultRot, timeMs, layer.name, easingNotices)
        val opacity = interpolateScalar(opacityKfs, defaultOpacity, timeMs, layer.name, easingNotices)
            .let { if (it > 1.0 && it <= 100.0) it / 100.0 else it }
            .coerceIn(0.0, 1.0)
        val pivot = interpolateVec2(pivotKfs, defaultPivot, timeMs, layer.name, easingNotices)

        return EvaluatedTransform(
            position = pos,
            scale = scale,
            rotationDegrees = rot,
            opacity = opacity,
            anchorPivot = pivot,
            hasExplicitPosition = layer.transform.position != null || posKfs.isNotEmpty(),
            hasAnimatedKeyframes = posKfs.isNotEmpty() || scaleKfs.isNotEmpty() ||
                rotKfs.isNotEmpty() || opacityKfs.isNotEmpty() || pivotKfs.isNotEmpty()
        )
    }

    private fun keyframesFor(layer: TimelineLayer, vararg names: String): List<TimelineKeyframe> {
        return layer.keyframes
            .filter { kf ->
                val prop = kf.propertyName.lowercase()
                names.any { prop.contains(it) } && kf.absoluteTimeMs != null && kf.numericValues.isNotEmpty()
            }
            .sortedBy { it.absoluteTimeMs!! }
    }

    private fun interpolateVec2(
        keyframes: List<TimelineKeyframe>,
        fallback: Vector2D,
        timeMs: Long,
        layerName: String,
        notices: MutableList<UnsupportedFeatureNotice>
    ): Vector2D {
        if (keyframes.isEmpty()) return fallback
        if (keyframes.size == 1 || timeMs <= keyframes.first().absoluteTimeMs!!) {
            val vals = keyframes.first().numericValues
            return Vector2D(vals.getOrElse(0) { fallback.x }, vals.getOrElse(1) { fallback.y })
        }
        if (timeMs >= keyframes.last().absoluteTimeMs!!) {
            val vals = keyframes.last().numericValues
            return Vector2D(vals.getOrElse(0) { fallback.x }, vals.getOrElse(1) { fallback.y })
        }

        val (left, right) = findBracketingPair(keyframes, timeMs)
        val t0 = left.absoluteTimeMs!!.toDouble()
        val t1 = right.absoluteTimeMs!!.toDouble()
        val linearT = if (t1 <= t0) 1.0 else ((timeMs - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
        val easedT = applyEasing(left, linearT, layerName, notices)

        val x0 = left.numericValues.getOrElse(0) { fallback.x }
        val y0 = left.numericValues.getOrElse(1) { fallback.y }
        val x1 = right.numericValues.getOrElse(0) { x0 }
        val y1 = right.numericValues.getOrElse(1) { y0 }

        return Vector2D(
            x = lerp(x0, x1, easedT),
            y = lerp(y0, y1, easedT)
        )
    }

    private fun interpolateScalar(
        keyframes: List<TimelineKeyframe>,
        fallback: Double,
        timeMs: Long,
        layerName: String,
        notices: MutableList<UnsupportedFeatureNotice>
    ): Double {
        if (keyframes.isEmpty()) return fallback
        if (keyframes.size == 1 || timeMs <= keyframes.first().absoluteTimeMs!!) {
            return keyframes.first().numericValues.firstOrNull() ?: fallback
        }
        if (timeMs >= keyframes.last().absoluteTimeMs!!) {
            return keyframes.last().numericValues.firstOrNull() ?: fallback
        }

        val (left, right) = findBracketingPair(keyframes, timeMs)
        val t0 = left.absoluteTimeMs!!.toDouble()
        val t1 = right.absoluteTimeMs!!.toDouble()
        val linearT = if (t1 <= t0) 1.0 else ((timeMs - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
        val easedT = applyEasing(left, linearT, layerName, notices)

        val v0 = left.numericValues.firstOrNull() ?: fallback
        val v1 = right.numericValues.firstOrNull() ?: v0
        return lerp(v0, v1, easedT)
    }

    private fun findBracketingPair(
        keyframes: List<TimelineKeyframe>,
        timeMs: Long
    ): Pair<TimelineKeyframe, TimelineKeyframe> {
        for (i in 0 until keyframes.size - 1) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            if (timeMs >= a.absoluteTimeMs!! && timeMs <= b.absoluteTimeMs!!) {
                return a to b
            }
        }
        return keyframes[keyframes.size - 2] to keyframes.last()
    }

    private fun applyEasing(
        kf: TimelineKeyframe,
        linearT: Double,
        layerName: String,
        notices: MutableList<UnsupportedFeatureNotice>
    ): Double {
        return when (kf.easingType) {
            null, EasingType.LINEAR -> linearT
            EasingType.STEP -> if (linearT >= 1.0) 1.0 else 0.0
            EasingType.CUBIC_BEZIER -> {
                val bz = kf.cubicBezier
                if (bz != null) {
                    solveCubicBezierYForX(linearT, bz)
                } else {
                    notices += UnsupportedFeatureNotice(
                        category = "Easing Fallback",
                        layerName = layerName,
                        message = "Kurva bezier tanpa titik kontrol pada \"${kf.propertyName}\" menggunakan interpolasi linear."
                    )
                    linearT
                }
            }
            EasingType.CUSTOM -> {
                notices += UnsupportedFeatureNotice(
                    category = "Easing Belum Didukung",
                    layerName = layerName,
                    message = "Easing kustom (${kf.rawEasing ?: "custom"}) pada \"${kf.propertyName}\" memakai fallback linear."
                )
                linearT
            }
        }
    }

    /**
     * Evaluates Y(t) for cubic-bezier(x1, y1, x2, y2) at progress x using binary search
     * over u in [0, 1] (robust against steep curves where Newton-Raphson can diverge).
     */
    fun solveCubicBezierYForX(xTarget: Double, points: CubicBezierControlPoints): Double {
        val x = xTarget.coerceIn(0.0, 1.0)
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0

        val x1 = points.x1.coerceIn(0.0, 1.0)
        val x2 = points.x2.coerceIn(0.0, 1.0)

        var lo = 0.0
        var hi = 1.0
        var mid = x
        repeat(22) {
            mid = (lo + hi) * 0.5
            val estX = cubicSample(mid, x1, x2)
            if (abs(estX - x) < 1e-5) return cubicSample(mid, points.y1, points.y2)
            if (estX < x) lo = mid else hi = mid
        }
        return cubicSample(mid, points.y1, points.y2)
    }

    private fun cubicSample(u: Double, p1: Double, p2: Double): Double {
        val inv = 1.0 - u
        return (3.0 * inv * inv * u * p1) + (3.0 * inv * u * u * p2) + (u * u * u)
    }

    private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

    private fun inferLayerMediaType(layer: TimelineLayer): MediaType {
        return when (layer.type) {
            LayerType.AUDIO -> MediaType.AUDIO
            LayerType.MEDIA -> {
                val tag = layer.rawTypeTag.lowercase()
                when {
                    tag.contains("video") -> MediaType.VIDEO
                    tag.contains("image") -> MediaType.IMAGE
                    else -> MediaType.IMAGE
                }
            }
            else -> MediaType.UNKNOWN
        }
    }
}
