package com.fantrative.keytravia.draft

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Parses real CapCut `draft_content.json` and `draft_meta_info.json` documents
 * via `org.json.JSONObject` while inspecting tracks, materials, canvas config, audio presence,
 * PC-vs-Mobile schema traits, and preserving all unknown JSON root/nested fields.
 */
class CapCutDraftAnalyzer(
    private val context: Context? = null
) {

    fun analyzeDiscoveredDraft(draft: DiscoveredDraft): DraftAnalysisReport? {
        val contentJson = readTextTarget(draft.draftContentPathOrUri)
            ?: readTextTarget(draft.templatePathOrUri)
            ?: return null
        val metaJson = readTextTarget(draft.draftMetaPathOrUri)
        return analyzeRawJson(
            draftId = draft.draftId,
            fallbackTitle = draft.title,
            contentJson = contentJson,
            metaJson = metaJson
        )
    }

    fun analyzeRawJson(
        draftId: String,
        fallbackTitle: String,
        contentJson: String,
        metaJson: String? = null
    ): DraftAnalysisReport {
        val warnings = mutableListOf<String>()
        val root = runCatching { JSONObject(contentJson) }.getOrElse { err ->
            return DraftAnalysisReport(
                draftId = draftId,
                draftTitle = fallbackTitle,
                platformFormat = CapCutDraftPlatformFormat.UNKNOWN,
                isValidJson = false,
                durationUs = 0L,
                fps = 30.0,
                canvasWidth = 1080,
                canvasHeight = 1920,
                canvasRatio = null,
                videoTrackCount = 0,
                audioTrackCount = 0,
                effectTrackCount = 0,
                materialVideoCount = 0,
                materialAudioCount = 0,
                existingAudioTrackNames = emptyList(),
                detectedRootKeys = emptyList(),
                unknownRootKeys = emptyList(),
                missingExpectedKeys = listOf("valid JSON root"),
                rawContentJson = contentJson,
                rawMetaJson = metaJson,
                warnings = listOf("Gagal parse JSON: ${err.message}")
            )
        }

        val metaObj = metaJson?.let { runCatching { JSONObject(it) }.getOrNull() }
        val detectedKeys = mutableListOf<String>()
        val iter = root.keys()
        while (iter.hasNext()) detectedKeys += iter.next()

        val unknownKeys = detectedKeys.filter { it !in KNOWN_CONTENT_ROOT_KEYS }
        val missingKeys = EXPECTED_CORE_KEYS.filter { !root.has(it) }
        if (missingKeys.isNotEmpty()) {
            warnings += "Field inti CapCut yang tidak ada: ${missingKeys.joinToString()}"
        }

        val canvasObj = root.optJSONObject("canvas_config")
        val canvasW = canvasObj?.optInt("width", 1080)?.takeIf { it > 0 } ?: 1080
        val canvasH = canvasObj?.optInt("height", 1920)?.takeIf { it > 0 } ?: 1920
        val canvasRatio = canvasObj?.optString("ratio")?.takeIf { it.isNotBlank() }

        val durationUs = root.optLong("duration", 0L).coerceAtLeast(0L)
        val fps = root.optDouble("fps", 30.0).takeIf { !it.isNaN() && it > 0.0 } ?: 30.0

        val materials = root.optJSONObject("materials")
        val matVideos = materials?.optJSONArray("videos") ?: JSONArray()
        val matAudios = materials?.optJSONArray("audios") ?: JSONArray()
        val audioNameById = HashMap<String, String>()
        for (i in 0 until matAudios.length()) {
            val a = matAudios.optJSONObject(i) ?: continue
            val id = a.optString("id")
            val name = a.optString("name").ifBlank {
                a.optString("path").substringAfterLast('/').ifBlank { "Audio $i" }
            }
            if (id.isNotBlank()) audioNameById[id] = name
        }

        val tracks = root.optJSONArray("tracks") ?: JSONArray()
        var videoTracks = 0
        var audioTracks = 0
        var effectTracks = 0
        val existingAudioNames = mutableListOf<String>()
        for (i in 0 until tracks.length()) {
            val tr = tracks.optJSONObject(i) ?: continue
            val type = tr.optString("type").lowercase()
            when (type) {
                "video" -> videoTracks++
                "audio" -> {
                    audioTracks++
                    val segs = tr.optJSONArray("segments")
                    if (segs != null && segs.length() > 0) {
                        for (s in 0 until segs.length()) {
                            val mid = segs.optJSONObject(s)?.optString("material_id").orEmpty()
                            existingAudioNames += audioNameById[mid] ?: "Track Audio ${i + 1}"
                        }
                    } else {
                        existingAudioNames += "Track Audio ${i + 1}"
                    }
                }
                "effect", "filter" -> effectTracks++
            }
        }

        val title = metaObj?.optString("draft_name")?.takeIf { it.isNotBlank() }
            ?: root.optString("name").takeIf { it.isNotBlank() }
            ?: fallbackTitle

        val platform = detectPlatform(root, metaObj, contentJson)
        if (platform == CapCutDraftPlatformFormat.PC_DRAFT) {
            warnings += "Draft terdeteksi berasal dari CapCut PC; diperlukan adaptasi kompatibilitas sebelum inject ke CapCut Mobile."
        }

        return DraftAnalysisReport(
            draftId = root.optString("id").ifBlank { draftId },
            draftTitle = title,
            platformFormat = platform,
            isValidJson = true,
            durationUs = durationUs,
            fps = fps,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
            canvasRatio = canvasRatio,
            videoTrackCount = videoTracks,
            audioTrackCount = audioTracks,
            effectTrackCount = effectTracks,
            materialVideoCount = matVideos.length(),
            materialAudioCount = matAudios.length(),
            existingAudioTrackNames = existingAudioNames.distinct(),
            detectedRootKeys = detectedKeys,
            unknownRootKeys = unknownKeys,
            missingExpectedKeys = missingKeys,
            rawContentJson = contentJson,
            rawMetaJson = metaJson,
            warnings = warnings
        )
    }

    private fun detectPlatform(root: JSONObject, meta: JSONObject?, raw: String): CapCutDraftPlatformFormat {
        val plat = root.optString("platform").ifBlank { meta?.optString("platform").orEmpty() }.lowercase()
        val os = root.optJSONObject("last_modified_platform")?.optString("os").orEmpty().lowercase()
        return when {
            plat == "pc" || os == "windows" || os == "macos" || meta?.has("draft_fold_path") == true ->
                CapCutDraftPlatformFormat.PC_DRAFT
            DraftDiscoveryEngine.detectPlatformFormatFromSnippet(raw.take(4096)) == CapCutDraftPlatformFormat.PC_DRAFT ->
                CapCutDraftPlatformFormat.PC_DRAFT
            root.has("tracks") && root.has("canvas_config") -> CapCutDraftPlatformFormat.MOBILE_DRAFT
            else -> CapCutDraftPlatformFormat.UNKNOWN
        }
    }

    private fun readTextTarget(pathOrUri: String?): String? {
        if (pathOrUri.isNullOrBlank()) return null
        val ctx = context
        return if (pathOrUri.startsWith("content://") && ctx != null) {
            runCatching {
                ctx.contentResolver.openInputStream(Uri.parse(pathOrUri))?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
        } else {
            runCatching {
                val f = File(pathOrUri)
                if (f.exists() && f.canRead()) f.readText() else null
            }.getOrNull()
        }
    }

    companion object {
        private val EXPECTED_CORE_KEYS = listOf("canvas_config", "tracks", "materials")
        private val KNOWN_CONTENT_ROOT_KEYS = setOf(
            "id", "name", "version", "new_version", "platform", "duration", "fps",
            "canvas_config", "tracks", "materials", "config", "cover", "extra_info",
            "keyframes", "last_modified_platform", "render_index_track_mode_order",
            "update_time", "create_time", "relationships", "mutable_config"
        )
    }
}
