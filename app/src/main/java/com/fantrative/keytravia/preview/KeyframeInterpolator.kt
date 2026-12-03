package com.fantrative.keytravia.preview

import com.fantrative.keytravia.media.MediaAvailabilityStatus
import com.fantrative.keytravia.media.MediaItemState
import com.fantrative.keytravia.model.CubicBezierControlPoints
import com.fantrative.keytravia.model.EasingType
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.model.TimelineKeyframe
import com.fantrative.keytravia.model.TimelineLayer
import com.fantrative.keytravia.model.Vector2D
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
 * Pre-indexed timeline representation to avoid rebuilding maps and sorting keyframe tracks
 * on every playback or export frame.
 */
data class PreparedLayerData(
    val layer: TimelineLayer,
    val startMs: Long,
    val endMs: Long,
    val mediaUri: String?,
    val mediaType: MediaType,
    val mediaStatus: MediaAvailabilityStatus?,
    val unsupportedEffectIds: List<String>,
    val isUnsupportedLayerType: Boolean,
    val defaultPos: Vector2D,
    val defaultScale: Vector2D,
    val defaultRot: Double,
    val defaultOpacity: Double,
    val defaultPivot: Vector2D,
    val posKfs: List<TimelineKeyframe>,
    val scaleKfs: List<TimelineKeyframe>,
    val rotKfs: List<TimelineKeyframe>,
    val opacityKfs: List<TimelineKeyframe>,
    val pivotKfs: List<TimelineKeyframe>,
    val hasExplicitPosition: Boolean,
    val hasAnimatedKeyframes: Boolean
)

data class PreparedTimeline(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val projectDurationMs: Long,
    val backgroundColorHex: String,
    val orderedLayers: List<PreparedLayerData>,
    val layersById: Map<String, PreparedLayerData>,
    val staticEffectNotices: List<UnsupportedFeatureNotice>,
    val staticUnsupportedLayerNotices: List<UnsupportedFeatureNotice>,
    val staticMissingMediaNotices: List<UnsupportedFeatureNotice>
)

/**
 * Pure Kotlin deterministic keyframe interpolation & parent-child transform evaluator.
 * Shared as the single source of truth by both Preview and Video Export.
 */
object KeyframeInterpolator {

    private const val DEFAULT_WIDTH = 1080
    private const val DEFAULT_HEIGHT = 1920
    private const val PREVIEW_VIDEO_BUCKET_MS = 66L

    fun prepare(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>
    ): PreparedTimeline {
        val canvasW = (timeline.canvasSize?.width ?: DEFAULT_WIDTH).coerceAtLeast(16)
        val canvasH = (timeline.canvasSize?.height ?: DEFAULT_HEIGHT).coerceAtLeast(16)
        val projectDuration = (timeline.durationMs ?: 0L).coerceAtLeast(0L)

        val mediaByLayerKey = HashMap<String, MediaItemState>()
        mediaItems.forEach { item ->
            item.layerKeys.forEach { key -> mediaByLayerKey[key] = item }
        }
        val mediaByRef = mediaItems.associateBy { it.originalRef?.trim()?.lowercase() }

        val effectNotices = mutableListOf<UnsupportedFeatureNotice>()
        val unsupportedLayerNotices = mutableListOf<UnsupportedFeatureNotice>()
        val missingMediaNotices = mutableListOf<UnsupportedFeatureNotice>()

        val preparedLayers = timeline.layers
            .sortedBy { it.zOrder }
            .map { layer ->
                val startMs = (layer.startTimeMs ?: 0L).coerceAtLeast(0L)
                val endMs = (layer.endTimeMs ?: projectDuration.takeIf { it > 0L } ?: startMs)
                    .coerceAtLeast(startMs)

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

                val posKfs = keyframesFor(layer, "location", "position", "pos")
                val scaleKfs = keyframesFor(layer, "scale")
                val rotKfs = keyframesFor(layer, "rotation", "rot")
                val opacityKfs = keyframesFor(layer, "opacity", "alpha")
                val pivotKfs = keyframesFor(layer, "pivot", "anchor")

                PreparedLayerData(
                    layer = layer,
                    startMs = startMs,
                    endMs = endMs,
                    mediaUri = resolvedUri,
                    mediaType = resolvedType,
                    mediaStatus = mediaStatus,
                    unsupportedEffectIds = unsupportedFx,
                    isUnsupportedLayerType = isUnsupportedLayer,
                    defaultPos = layer.transform.position ?: Vector2D(canvasW / 2.0, canvasH / 2.0),
                    defaultScale = layer.transform.scale ?: Vector2D(1.0, 1.0),
                    defaultRot = layer.transform.rotationDegrees ?: 0.0,
                    defaultOpacity = (layer.transform.opacity ?: layer.opacity ?: 1.0).coerceIn(0.0, 1.0),
                    defaultPivot = layer.transform.anchorPivot ?: Vector2D(0.0, 0.0),
                    posKfs = posKfs,
                    scaleKfs = scaleKfs,
                    rotKfs = rotKfs,
                    opacityKfs = opacityKfs,
                    pivotKfs = pivotKfs,
                    hasExplicitPosition = layer.transform.position != null || posKfs.isNotEmpty(),
                    hasAnimatedKeyframes = posKfs.isNotEmpty() || scaleKfs.isNotEmpty() ||
                        rotKfs.isNotEmpty() || opacityKfs.isNotEmpty() || pivotKfs.isNotEmpty()
                )
            }

        val layersById = preparedLayers
            .filter { !it.layer.layerId.isNullOrBlank() }
            .associateBy { it.layer.layerId!! }

        return PreparedTimeline(
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            projectDurationMs = projectDuration,
            backgroundColorHex = timeline.backgroundColorHex ?: "#FF0B0914",
            orderedLayers = preparedLayers,
            layersById = layersById,
            staticEffectNotices = effectNotices.distinctBy { "${it.layerName}|${it.message}" },
            staticUnsupportedLayerNotices = unsupportedLayerNotices.distinctBy { "${it.layerName}|${it.message}" },
            staticMissingMediaNotices = missingMediaNotices.distinctBy { "${it.layerName}|${it.message}" }
        )
    }

    fun evaluateFrame(
        timeline: ProjectTimeline,
        mediaItems: List<MediaItemState>,
        projectTimeMs: Long
    ): EvaluatedProjectFrame {
        return evaluatePreparedFrame(prepare(timeline, mediaItems), projectTimeMs)
    }

    fun evaluatePreparedFrame(
        prepared: PreparedTimeline,
        projectTimeMs: Long
    ): EvaluatedProjectFrame {
        val canvasW = prepared.canvasWidth
        val canvasH = prepared.canvasHeight
        val projectDuration = prepared.projectDurationMs
        val safeTime = if (projectDuration > 0L) {
            projectTimeMs.coerceIn(0L, projectDuration)
        } else {
            projectTimeMs.coerceAtLeast(0L)
        }

        val easingNotices = mutableListOf<UnsupportedFeatureNotice>()
        val localCache = HashMap<String, EvaluatedTransform>(prepared.orderedLayers.size.coerceAtLeast(4))
        val worldCache = HashMap<String, EvaluatedTransform>(prepared.orderedLayers.size.coerceAtLeast(4))

        fun evalLocal(prep: PreparedLayerData): EvaluatedTransform {
            return localCache.getOrPut(prep.layer.internalKey) {
                evaluateLocalPreparedTransform(prep, safeTime, easingNotices)
            }
        }

        fun evalWorld(prep: PreparedLayerData, visited: MutableSet<String>): EvaluatedTransform {
            worldCache[prep.layer.internalKey]?.let { return it }
            val local = evalLocal(prep)
            val parentId = prep.layer.parentLayerId?.takeIf { it.isNotBlank() } ?: return local
            val parentPrep = prepared.layersById[parentId] ?: return local
            if (!visited.add(prep.layer.internalKey)) return local // Cycle guard
            val parentWorld = evalWorld(parentPrep, visited)
            val centerX = canvasW / 2.0
            val centerY = canvasH / 2.0
            val parentDeltaX = if (parentWorld.hasExplicitPosition) parentWorld.position.x - centerX else 0.0
            val parentDeltaY = if (parentWorld.hasExplicitPosition) parentWorld.position.y - centerY else 0.0

            val computed = local.copy(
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
            worldCache[prep.layer.internalKey] = computed
            return computed
        }

        val evaluatedAll = ArrayList<EvaluatedLayerState>(prepared.orderedLayers.size)
        val activeLayers = ArrayList<EvaluatedLayerState>(prepared.orderedLayers.size)

        for (prep in prepared.orderedLayers) {
            val layer = prep.layer
            val startMs = prep.startMs
            val endMs = prep.endMs
            val isActive = if (endMs == startMs) {
                layer.isVisible && safeTime == startMs
            } else {
                (layer.isVisible && safeTime in startMs until endMs) ||
                    (projectDuration > 0L && safeTime == projectDuration && endMs >= projectDuration && layer.isVisible)
            }

            val worldTransform = evalWorld(prep, hashSetOf())
            val state = EvaluatedLayerState(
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
                mediaUri = prep.mediaUri,
                mediaType = prep.mediaType,
                mediaStatus = prep.mediaStatus,
                transform = worldTransform,
                rawAttributes = layer.rawAttributes,
                extraProperties = layer.transform.extraProperties,
                unsupportedEffectIds = prep.unsupportedEffectIds,
                isUnsupportedLayerType = prep.isUnsupportedLayerType
            )
            evaluatedAll.add(state)
            if (isActive) {
                activeLayers.add(state)
            }
        }

        return EvaluatedProjectFrame(
            timeMs = safeTime,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            backgroundColorHex = prepared.backgroundColorHex,
            activeLayers = activeLayers,
            allLayers = evaluatedAll,
            unsupportedEffects = prepared.staticEffectNotices,
            unsupportedLayers = prepared.staticUnsupportedLayerNotices,
            unsupportedEasings = if (easingNotices.isEmpty()) {
                emptyList()
            } else {
                easingNotices.distinctBy { "${it.layerName}|${it.message}" }
            },
            missingMediaNotices = prepared.staticMissingMediaNotices
        )
    }

    /**
     * Computes a deterministic visual signature for Preview redraw skipping.
     * Two frames with identical signatures produce identical pixels at [resolutionWidth]x[resolutionHeight].
     */
    fun computeVisualSignature(
        frame: EvaluatedProjectFrame,
        selectedLayerKey: String?,
        resolutionWidth: Int,
        resolutionHeight: Int
    ): Long {
        var hash = 17L
        hash = 31L * hash + resolutionWidth
        hash = 31L * hash + resolutionHeight
        hash = 31L * hash + frame.canvasWidth
        hash = 31L * hash + frame.canvasHeight
        hash = 31L * hash + frame.backgroundColorHex.hashCode()
        hash = 31L * hash + (selectedLayerKey?.hashCode() ?: 0)
        hash = 31L * hash + frame.activeLayers.size

        for (layer in frame.activeLayers) {
            if (layer.type == LayerType.AUDIO) continue
            hash = 31L * hash + layer.layerKey.hashCode()
            val tr = layer.transform
            hash = 31L * hash + (tr.position.x * 100.0).toLong()
            hash = 31L * hash + (tr.position.y * 100.0).toLong()
            hash = 31L * hash + (tr.scale.x * 1000.0).toLong()
            hash = 31L * hash + (tr.scale.y * 1000.0).toLong()
            hash = 31L * hash + (tr.rotationDegrees * 100.0).toLong()
            hash = 31L * hash + (tr.opacity * 1000.0).toLong()
            hash = 31L * hash + (tr.anchorPivot.x * 100.0).toLong()
            hash = 31L * hash + (tr.anchorPivot.y * 100.0).toLong()
            hash = 31L * hash + (layer.mediaUri?.hashCode() ?: 0)
            if (layer.type == LayerType.MEDIA && layer.mediaType == MediaType.VIDEO) {
                val videoBucket = (layer.localTimeMs + layer.mediaTrimOffsetMs).coerceAtLeast(0L) / PREVIEW_VIDEO_BUCKET_MS
                hash = 31L * hash + videoBucket
            }
        }
        return hash
    }

    fun collectProjectNotices(
        timeline: ProjectTimeline?,
        mediaItems: List<MediaItemState>
    ): List<UnsupportedFeatureNotice> {
        if (timeline == null) return emptyList()
        return evaluateFrame(timeline, mediaItems, 0L).allWarnings
    }

    private fun evaluateLocalPreparedTransform(
        prep: PreparedLayerData,
        timeMs: Long,
        easingNotices: MutableList<UnsupportedFeatureNotice>
    ): EvaluatedTransform {
        val layerName = prep.layer.name
        val pos = interpolateVec2(prep.posKfs, prep.defaultPos, timeMs, layerName, easingNotices)
        val scale = interpolateVec2(prep.scaleKfs, prep.defaultScale, timeMs, layerName, easingNotices)
        val rot = interpolateScalar(prep.rotKfs, prep.defaultRot, timeMs, layerName, easingNotices)
        val opacity = interpolateScalar(prep.opacityKfs, prep.defaultOpacity, timeMs, layerName, easingNotices)
            .let { if (it > 1.0 && it <= 100.0) it / 100.0 else it }
            .coerceIn(0.0, 1.0)
        val pivot = interpolateVec2(prep.pivotKfs, prep.defaultPivot, timeMs, layerName, easingNotices)

        return EvaluatedTransform(
            position = pos,
            scale = scale,
            rotationDegrees = rot,
            opacity = opacity,
            anchorPivot = pivot,
            hasExplicitPosition = prep.hasExplicitPosition,
            hasAnimatedKeyframes = prep.hasAnimatedKeyframes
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
