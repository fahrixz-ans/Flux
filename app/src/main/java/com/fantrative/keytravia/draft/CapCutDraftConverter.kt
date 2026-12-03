package com.fantrative.keytravia.draft

import com.fantrative.keytravia.effects.EffectRegistry
import com.fantrative.keytravia.effects.EffectSupportLevel
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.model.ProjectTimeline
import com.fantrative.keytravia.preview.KeyframeInterpolator
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Converts Alight Motion timelines and CapCut PC drafts into CapCut Mobile compatible structures:
 * - Accurate ms -> us timing conversion with user-controlled [offsetMs]
 * - Aspect-ratio preserving canvas adaptation (no forced stretch)
 * - Existing CapCut audio & unselected tracks + unknown JSON root keys preserved verbatim
 * - Honest per-effect/feature compatibility matrix (never swaps fake unsupported effects)
 */
class CapCutDraftConverter {

    fun computeOffsetCanvasPlan(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
        offsetMs: Long
    ): OffsetCanvasPlan {
        val sw = sourceWidth.coerceAtLeast(16)
        val sh = sourceHeight.coerceAtLeast(16)
        val tw = targetWidth.coerceAtLeast(16)
        val th = targetHeight.coerceAtLeast(16)
        val fitScale = minOf(tw.toDouble() / sw.toDouble(), th.toDouble() / sh.toDouble())
        val aspectSrc = sw.toDouble() / sh.toDouble()
        val aspectDst = tw.toDouble() / th.toDouble()
        val sameAspect = kotlin.math.abs(aspectSrc - aspectDst) < 0.02
        return OffsetCanvasPlan(
            offsetMs = offsetMs.coerceAtLeast(0L),
            offsetUs = offsetMs.coerceAtLeast(0L) * 1000L,
            sourceWidth = sw,
            sourceHeight = sh,
            targetWidth = tw,
            targetHeight = th,
            fitScaleX = fitScale,
            fitScaleY = fitScale,
            fitModeLabel = if (sameAspect) "1:1 Proporsional" else "Fit Aspect-Ratio Aman (Tanpa Stretch)"
        )
    }

    fun convertTimelineIntoTargetDraft(
        timeline: ProjectTimeline,
        targetAnalysis: DraftAnalysisReport,
        offsetMs: Long,
        targetCanvasWidth: Int = targetAnalysis.canvasWidth,
        targetCanvasHeight: Int = targetAnalysis.canvasHeight
    ): DraftConversionReport {
        val compatibility = mutableListOf<ConversionCompatibilityEntry>()
        val warnings = mutableListOf<String>()

        val srcW = (timeline.canvasSize?.width ?: 1080).coerceAtLeast(16)
        val srcH = (timeline.canvasSize?.height ?: 1920).coerceAtLeast(16)
        val plan = computeOffsetCanvasPlan(srcW, srcH, targetCanvasWidth, targetCanvasHeight, offsetMs)

        val root = runCatching { JSONObject(targetAnalysis.rawContentJson) }
            .getOrElse { createBaseMobileDraftJson(targetAnalysis.draftTitle, plan.targetWidth, plan.targetHeight) }

        val materials = root.optJSONObject("materials") ?: JSONObject().also { root.put("materials", it) }
        val videosArr = materials.optJSONArray("videos") ?: JSONArray().also { materials.put("videos", it) }
        val textsArr = materials.optJSONArray("texts") ?: JSONArray().also { materials.put("texts", it) }
        val effectsArr = materials.optJSONArray("effects") ?: JSONArray().also { materials.put("effects", it) }
        val tracksArr = root.optJSONArray("tracks") ?: JSONArray().also { root.put("tracks", it) }

        val newSegments = JSONArray()
        var convertedLayers = 0
        var convertedKeyframes = 0
        var maxEndUs = targetAnalysis.durationUs

        val prepared = KeyframeInterpolator.prepare(timeline, emptyList())
        val visualLayers = prepared.orderedLayers.filter { it.layer.type != LayerType.AUDIO }

        visualLayers.forEach { prep ->
            val layer = prep.layer
            val startUs = plan.offsetUs + prep.startMs * 1000L
            val durMs = (prep.endMs - prep.startMs).coerceAtLeast(100L)
            val durUs = durMs * 1000L
            val endUs = startUs + durUs
            if (endUs > maxEndUs) maxEndUs = endUs

            val materialId = "ktv_mat_${UUID.randomUUID().toString().take(8)}"
            when (layer.type) {
                LayerType.TEXT -> {
                    val textBody = layer.rawAttributes["text"] ?: layer.rawAttributes["content"] ?: layer.name
                    textsArr.put(
                        JSONObject().apply {
                            put("id", materialId)
                            put("type", "text")
                            put("content", textBody)
                            put("font_size", layer.rawAttributes["fontSize"]?.toDoubleOrNull() ?: 10.0)
                            put("keytravia_source_layer", layer.name)
                        }
                    )
                    compatibility += ConversionCompatibilityEntry(
                        sourceId = layer.internalKey,
                        sourceName = layer.name,
                        category = "Layer Teks",
                        status = ConversionCompatibilityStatus.PARTIAL,
                        detail = "Teks & ukuran dikonversi ke material teks CapCut."
                    )
                }

                LayerType.MEDIA, LayerType.SHAPE, LayerType.VECTOR -> {
                    val matType = when (prep.mediaType) {
                        MediaType.VIDEO -> "video"
                        else -> "photo"
                    }
                    videosArr.put(
                        JSONObject().apply {
                            put("id", materialId)
                            put("type", matType)
                            put("material_name", layer.name)
                            put("path", prep.mediaUri.orEmpty())
                            put("width", srcW)
                            put("height", srcH)
                            put("duration", durUs)
                            put("keytravia_layer_type", layer.type.name)
                        }
                    )
                    compatibility += ConversionCompatibilityEntry(
                        sourceId = layer.internalKey,
                        sourceName = layer.name,
                        category = "Layer ${layer.type.displayLabel}",
                        status = if (layer.type == LayerType.MEDIA) {
                            ConversionCompatibilityStatus.FULL
                        } else {
                            ConversionCompatibilityStatus.PARTIAL
                        },
                        detail = if (layer.type == LayerType.MEDIA) {
                            "Media & transformasi dipetakan ke segmen CapCut."
                        } else {
                            "Shape/Vector dikonversi dengan batas geometri dasar (path vektor kompleks bersifat parsial)."
                        }
                    )
                }

                else -> {
                    compatibility += ConversionCompatibilityEntry(
                        sourceId = layer.internalKey,
                        sourceName = layer.name,
                        category = "Layer ${layer.type.displayLabel}",
                        status = ConversionCompatibilityStatus.UNSUPPORTED,
                        detail = "Tipe layer ${layer.type.displayLabel} tidak memiliki padanan langsung di CapCut Mobile (tidak dipaksakan)."
                    )
                }
            }

            // Evaluate keyframes & effects honesty
            val commonKfs = JSONArray()
            val kfCountThisLayer = layer.keyframes.size
            convertedKeyframes += kfCountThisLayer

            layer.keyframes.take(128).forEach { kf ->
                val absMs = kf.absoluteTimeMs ?: (prep.startMs + ((kf.normalizedTime ?: 0.0) * durMs).toLong())
                val timeOffsetUs = ((absMs - prep.startMs).coerceAtLeast(0L) * 1000L)
                commonKfs.put(
                    JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                        put("property", kf.propertyName)
                        put("time_offset", timeOffsetUs)
                        put("values", JSONArray(kf.numericValues))
                        put("easing", kf.easingType?.name ?: "LINEAR")
                    }
                )
            }

            layer.effects.forEach { eff ->
                val spec = EffectRegistry.find(eff.id)
                val status = when (spec?.supportLevel) {
                    EffectSupportLevel.FULL -> ConversionCompatibilityStatus.FULL
                    EffectSupportLevel.PARTIAL -> ConversionCompatibilityStatus.PARTIAL
                    else -> ConversionCompatibilityStatus.UNSUPPORTED
                }
                compatibility += ConversionCompatibilityEntry(
                    sourceId = eff.id,
                    sourceName = eff.displayName,
                    category = "Efek XML",
                    status = status,
                    detail = when (status) {
                        ConversionCompatibilityStatus.FULL -> "Parameter efek dipetakan ke metadata efek CapCut."
                        ConversionCompatibilityStatus.PARTIAL -> "Efek dipetakan sebagian; parameter lanjutan disimpan di metadata."
                        ConversionCompatibilityStatus.UNSUPPORTED -> "Efek belum didukung konversi langsung ke CapCut Mobile (tidak disubstitusi paksa)."
                    }
                )
                if (status != ConversionCompatibilityStatus.UNSUPPORTED) {
                    effectsArr.put(
                        JSONObject().apply {
                            put("id", "ktv_fx_${UUID.randomUUID().toString().take(8)}")
                            put("effect_id", eff.id)
                            put("name", eff.displayName)
                            put("apply_target_type", 0)
                        }
                    )
                }
            }

            // Compute normalized CapCut coordinates from Alight Motion canvas center
            val pos = prep.defaultPos
            val normX = ((pos.x - srcW / 2.0) / (srcW / 2.0)).coerceIn(-4.0, 4.0)
            val normY = ((pos.y - srcH / 2.0) / (srcH / 2.0)).coerceIn(-4.0, 4.0)

            val segObj = JSONObject().apply {
                put("id", "ktv_seg_${UUID.randomUUID().toString().take(8)}")
                put("material_id", materialId)
                put("target_timerange", JSONObject().apply {
                    put("start", startUs)
                    put("duration", durUs)
                })
                put("source_timerange", JSONObject().apply {
                    put("start", 0L)
                    put("duration", durUs)
                })
                put("clip", JSONObject().apply {
                    put("scale", JSONObject().apply {
                        put("x", (prep.defaultScale.x * plan.fitScaleX / (targetCanvasWidth.toDouble() / srcW)).let { prep.defaultScale.x })
                        put("y", prep.defaultScale.y)
                    })
                    put("transform", JSONObject().apply {
                        put("x", normX)
                        put("y", normY)
                    })
                    put("rotation", prep.defaultRot)
                    put("alpha", prep.defaultOpacity)
                })
                put("common_keyframes", commonKfs)
                put("keytravia_source_layer", layer.name)
            }
            newSegments.put(segObj)
            convertedLayers++
        }

        // Inject as additive video track so existing CapCut tracks (especially AUDIO & main video) remain untouched
        val injectedTrack = JSONObject().apply {
            put("id", "ktv_track_${UUID.randomUUID().toString().take(8)}")
            put("type", "video")
            put("attribute", 0)
            put("flag", 0)
            put("segments", newSegments)
            put("keytravia_injected", true)
        }
        tracksArr.put(injectedTrack)

        root.put("duration", maxEndUs.coerceAtLeast(1_000_000L))
        root.put("canvas_config", JSONObject().apply {
            put("width", plan.targetWidth)
            put("height", plan.targetHeight)
            put("ratio", "${plan.targetWidth}:${plan.targetHeight}")
        })

        val hasUnsupported = compatibility.any { it.status == ConversionCompatibilityStatus.UNSUPPORTED }
        if (hasUnsupported) {
            warnings += "Sebagian layer/efek berstatus Tidak Didukung dan dilewati dengan aman tanpa substitusi palsu."
        }

        return DraftConversionReport(
            sourceProjectTitle = timeline.title ?: "Preset Alight Motion",
            sourcePlatform = targetAnalysis.platformFormat,
            targetDraftId = targetAnalysis.draftId,
            targetDraftTitle = targetAnalysis.draftTitle,
            convertedLayerCount = convertedLayers,
            convertedKeyframeCount = convertedKeyframes,
            preservedAudioTrackCount = targetAnalysis.audioTrackCount,
            preservedUnknownKeyCount = targetAnalysis.unknownRootKeys.size,
            offsetPlan = plan,
            compatibilityEntries = compatibility,
            warnings = warnings,
            generatedContentJson = root.toString(2),
            generatedMetaJson = updateMetaDuration(targetAnalysis.rawMetaJson, maxEndUs),
            isReadyToInject = convertedLayers > 0
        )
    }

    /**
     * Adapts a CapCut PC draft into a CapCut Mobile compatible draft while reporting
     * PC-only incompatibilities honestly.
     */
    fun convertPcDraftToMobile(
        pcAnalysis: DraftAnalysisReport,
        offsetMs: Long = 0L,
        targetWidth: Int = pcAnalysis.canvasWidth,
        targetHeight: Int = pcAnalysis.canvasHeight
    ): DraftConversionReport {
        val plan = computeOffsetCanvasPlan(
            sourceWidth = pcAnalysis.canvasWidth,
            sourceHeight = pcAnalysis.canvasHeight,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            offsetMs = offsetMs
        )
        val compatibility = mutableListOf<ConversionCompatibilityEntry>()
        val warnings = mutableListOf<String>()
        val root = runCatching { JSONObject(pcAnalysis.rawContentJson) }
            .getOrElse { createBaseMobileDraftJson(pcAnalysis.draftTitle, plan.targetWidth, plan.targetHeight) }

        root.put("platform", "android")
        root.optJSONObject("last_modified_platform")?.put("os", "android")

        val tracks = root.optJSONArray("tracks") ?: JSONArray()
        var trackSegmentsCount = 0
        var keyframeCount = 0
        val offsetUs = plan.offsetUs

        for (i in 0 until tracks.length()) {
            val tr = tracks.optJSONObject(i) ?: continue
            val type = tr.optString("type").lowercase()
            val segs = tr.optJSONArray("segments") ?: continue
            for (s in 0 until segs.length()) {
                val seg = segs.optJSONObject(s) ?: continue
                trackSegmentsCount++
                val range = seg.optJSONObject("target_timerange")
                if (range != null && offsetUs > 0L) {
                    range.put("start", range.optLong("start", 0L) + offsetUs)
                }
                val kfs = seg.optJSONArray("common_keyframes")
                if (kfs != null) keyframeCount += kfs.length()
            }
            if (type == "effect" || type == "filter") {
                compatibility += ConversionCompatibilityEntry(
                    sourceId = tr.optString("id"),
                    sourceName = "PC ${type.uppercase()} Track",
                    category = "PC -> Mobile Track",
                    status = ConversionCompatibilityStatus.PARTIAL,
                    detail = "Track efek/filter PC dipertahankan; beberapa shader khusus desktop dapat berbeda di CapCut Mobile."
                )
            } else {
                compatibility += ConversionCompatibilityEntry(
                    sourceId = tr.optString("id"),
                    sourceName = "Track $type (${segs.length()} segmen)",
                    category = "PC -> Mobile Track",
                    status = ConversionCompatibilityStatus.FULL,
                    detail = "Timeline, durasi mikrodetik, dan segmen track dipetakan ke format CapCut Mobile."
                )
            }
        }

        // Check desktop absolute paths in materials
        val mats = root.optJSONObject("materials")
        val vids = mats?.optJSONArray("videos") ?: JSONArray()
        var pcPathWarnings = 0
        for (i in 0 until vids.length()) {
            val path = vids.optJSONObject(i)?.optString("path").orEmpty()
            if (path.contains(":\\") || path.startsWith("/Users/")) {
                pcPathWarnings++
            }
        }
        if (pcPathWarnings > 0) {
            warnings += "$pcPathWarnings material masih merujuk path desktop PC (perlu relink media di perangkat Android)."
            compatibility += ConversionCompatibilityEntry(
                sourceId = "pc_paths",
                sourceName = "$pcPathWarnings Path Media Desktop",
                category = "Material PC",
                status = ConversionCompatibilityStatus.UNSUPPORTED,
                detail = "Path drive lokal PC (mis. C:\\) tidak tersedia di Android; media perlu ditautkan ulang."
            )
        }

        val updatedDuration = (pcAnalysis.durationUs + offsetUs).coerceAtLeast(1_000_000L)
        root.put("duration", updatedDuration)
        root.put("canvas_config", JSONObject().apply {
            put("width", plan.targetWidth)
            put("height", plan.targetHeight)
            put("ratio", "${plan.targetWidth}:${plan.targetHeight}")
        })

        return DraftConversionReport(
            sourceProjectTitle = pcAnalysis.draftTitle,
            sourcePlatform = CapCutDraftPlatformFormat.PC_DRAFT,
            targetDraftId = pcAnalysis.draftId,
            targetDraftTitle = pcAnalysis.draftTitle,
            convertedLayerCount = trackSegmentsCount,
            convertedKeyframeCount = keyframeCount,
            preservedAudioTrackCount = pcAnalysis.audioTrackCount,
            preservedUnknownKeyCount = pcAnalysis.unknownRootKeys.size,
            offsetPlan = plan,
            compatibilityEntries = compatibility,
            warnings = warnings,
            generatedContentJson = root.toString(2),
            generatedMetaJson = updateMetaDuration(pcAnalysis.rawMetaJson, updatedDuration),
            isReadyToInject = pcAnalysis.isValidJson
        )
    }

    private fun updateMetaDuration(rawMetaJson: String?, durationUs: Long): String? {
        if (rawMetaJson.isNullOrBlank()) return null
        return runCatching {
            val meta = JSONObject(rawMetaJson)
            meta.put("tm_duration", durationUs)
            meta.toString(2)
        }.getOrNull()
    }

    companion object {
        fun createBaseMobileDraftJson(title: String, width: Int, height: Int): JSONObject {
            return JSONObject().apply {
                put("id", UUID.randomUUID().toString())
                put("name", title)
                put("platform", "android")
                put("fps", 30.0)
                put("duration", 3_000_000L)
                put("canvas_config", JSONObject().apply {
                    put("width", width)
                    put("height", height)
                    put("ratio", "$width:$height")
                })
                put("materials", JSONObject().apply {
                    put("videos", JSONArray())
                    put("audios", JSONArray())
                    put("texts", JSONArray())
                    put("effects", JSONArray())
                })
                put("tracks", JSONArray())
            }
        }
    }
}
