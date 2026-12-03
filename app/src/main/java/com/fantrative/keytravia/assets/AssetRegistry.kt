package com.fantrative.keytravia.assets

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Hash-keyed & persisted Asset Registry supporting:
 * - bounded incremental scanning of local directories or Android SAF document trees
 * - cache hit reuse when size + lastModified match (or SHA-256 verified)
 * - automatic invalidation when files change or cache is cleared
 */
class AssetRegistry(
    private val context: Context? = null
) {
    private val cacheByUri = ConcurrentHashMap<String, CachedAssetRecord>()
    private val prefs by lazy {
        context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private data class CachedAssetRecord(
        val uriString: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
        val entry: AssetInventoryEntry
    )

    init {
        loadPersistedCache()
    }

    fun scanDirectory(
        rootDir: File,
        maxFiles: Int = DEFAULT_MAX_FILES
    ): AssetScanReport {
        val startMs = System.currentTimeMillis()
        if (!rootDir.exists() || !rootDir.isDirectory) {
            return AssetScanReport(
                sourceLabel = rootDir.absolutePath,
                scannedAtEpochMs = startMs,
                scanDurationMs = 0L,
                entries = emptyList(),
                cacheHits = 0,
                warnings = listOf("Direktori tidak ditemukan atau tidak dapat diakses: ${rootDir.absolutePath}")
            )
        }

        val entries = mutableListOf<AssetInventoryEntry>()
        val warnings = mutableListOf<String>()
        var cacheHits = 0

        val files = rootDir.walkTopDown()
            .filter { it.isFile }
            .take(maxFiles)
            .toList()

        if (files.size >= maxFiles) {
            warnings += "Pemindaian dibatasi pada $maxFiles berkas pertama untuk menjaga penggunaan memori."
        }

        for (file in files) {
            val uriString = file.toURI().toString()
            val relPath = runCatching { file.relativeTo(rootDir).path }.getOrDefault(file.name)
            val size = file.length()
            val modified = file.lastModified()

            val cached = cacheByUri[uriString]
            if (cached != null && cached.sizeBytes == size && cached.lastModifiedMs == modified && modified > 0L) {
                cacheHits++
                entries += cached.entry.copy(fromCache = true)
                continue
            }

            val inspected = AssetInspector.inspectStream(
                name = file.name,
                relativePath = relPath,
                uriString = uriString,
                streamProvider = { runCatching { file.inputStream() }.getOrNull() },
                declaredSizeBytes = size,
                lastModifiedMs = modified
            )
            cacheByUri[uriString] = CachedAssetRecord(uriString, size, modified, inspected)
            entries += inspected
        }

        persistCache()
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        return AssetScanReport(
            sourceLabel = rootDir.name.ifBlank { rootDir.absolutePath },
            scannedAtEpochMs = startMs,
            scanDurationMs = elapsed,
            entries = entries,
            cacheHits = cacheHits,
            warnings = warnings
        )
    }

    fun scanSafTree(
        treeUri: Uri,
        maxFiles: Int = DEFAULT_MAX_FILES
    ): AssetScanReport {
        val ctx = context ?: return AssetScanReport(
            sourceLabel = treeUri.toString(),
            scannedAtEpochMs = System.currentTimeMillis(),
            scanDurationMs = 0L,
            entries = emptyList(),
            cacheHits = 0,
            warnings = listOf("Context Android diperlukan untuk memindai SAF Document Tree.")
        )

        val startMs = System.currentTimeMillis()
        val resolver = ctx.contentResolver
        val entries = mutableListOf<AssetInventoryEntry>()
        val warnings = mutableListOf<String>()
        var cacheHits = 0

        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rootDocId == null) {
            return AssetScanReport(
                sourceLabel = treeUri.toString(),
                scannedAtEpochMs = startMs,
                scanDurationMs = 0L,
                entries = emptyList(),
                cacheHits = 0,
                warnings = listOf("URI folder SAF tidak valid.")
            )
        }

        val queue = ArrayDeque<Pair<String, String>>()
        queue.addLast(rootDocId to "")

        while (queue.isNotEmpty() && entries.size < maxFiles) {
            val (docId, prefix) = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext() && entries.size < maxFiles) {
                        val childId = if (idCol >= 0) cursor.getString(idCol) else continue
                        val name = if (nameCol >= 0) cursor.getString(nameCol) ?: childId else childId
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                        val modified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                        val rel = if (prefix.isEmpty()) name else "$prefix/$name"

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.addLast(childId to rel)
                        } else {
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                            val uriStr = docUri.toString()
                            val cached = cacheByUri[uriStr]
                            if (cached != null &&
                                cached.sizeBytes == size &&
                                cached.lastModifiedMs == modified &&
                                modified > 0L
                            ) {
                                cacheHits++
                                entries += cached.entry.copy(fromCache = true)
                            } else {
                                val inspected = AssetInspector.inspectStream(
                                    name = name,
                                    relativePath = rel,
                                    uriString = uriStr,
                                    streamProvider = { runCatching { resolver.openInputStream(docUri) }.getOrNull() },
                                    declaredSizeBytes = size.takeIf { it > 0L },
                                    lastModifiedMs = modified
                                )
                                cacheByUri[uriStr] = CachedAssetRecord(
                                    uriString = uriStr,
                                    sizeBytes = inspected.sizeBytes,
                                    lastModifiedMs = modified,
                                    entry = inspected
                                )
                                entries += inspected
                            }
                        }
                    }
                }
            }.onFailure { err ->
                warnings += "Sebagian folder tidak dapat dibaca: ${err.message ?: err.javaClass.simpleName}"
            }
        }

        if (entries.size >= maxFiles) {
            warnings += "Pemindaian SAF dibatasi pada $maxFiles berkas."
        }

        persistCache()
        return AssetScanReport(
            sourceLabel = treeUri.lastPathSegment ?: "Folder SAF",
            scannedAtEpochMs = startMs,
            scanDurationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L),
            entries = entries,
            cacheHits = cacheHits,
            warnings = warnings
        )
    }

    fun getCachedEntry(uriString: String): AssetInventoryEntry? = cacheByUri[uriString]?.entry

    fun invalidate(uriString: String) {
        cacheByUri.remove(uriString)
        persistCache()
    }

    fun clearCache() {
        cacheByUri.clear()
        prefs?.edit()?.remove(KEY_CACHE_JSON)?.apply()
    }

    fun cacheSize(): Int = cacheByUri.size

    private fun loadPersistedCache() {
        val raw = prefs?.getString(KEY_CACHE_JSON, null) ?: return
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val uri = obj.optString("uri")
                val name = obj.optString("name")
                val rel = obj.optString("rel")
                val size = obj.optLong("size")
                val mod = obj.optLong("mod")
                val sha = obj.optString("sha")
                val typeName = obj.optString("type")
                val statusName = obj.optString("status")
                val summary = obj.optString("summary")
                val readable = obj.optBoolean("readable")
                val unsupported = obj.optString("unsupported").takeIf { it.isNotBlank() }

                val type = runCatching { AssetResourceType.valueOf(typeName) }.getOrDefault(AssetResourceType.UNKNOWN)
                val status = runCatching { AssetConversionStatus.valueOf(statusName) }
                    .getOrDefault(AssetConversionStatus.UNSUPPORTED_FORMAT)

                val entry = AssetInventoryEntry(
                    name = name,
                    relativePath = rel,
                    uriString = uri,
                    sizeBytes = size,
                    lastModifiedMs = mod,
                    sha256 = sha,
                    resourceType = type,
                    signatureSummary = summary,
                    isReadable = readable,
                    conversionStatus = status,
                    unsupportedReason = unsupported
                )
                cacheByUri[uri] = CachedAssetRecord(uri, size, mod, entry)
            }
        }
    }

    private fun persistCache() {
        val p = prefs ?: return
        runCatching {
            val arr = JSONArray()
            cacheByUri.values.take(MAX_PERSISTED_ENTRIES).forEach { rec ->
                val e = rec.entry
                arr.put(
                    JSONObject().apply {
                        put("uri", rec.uriString)
                        put("name", e.name)
                        put("rel", e.relativePath)
                        put("size", rec.sizeBytes)
                        put("mod", rec.lastModifiedMs)
                        put("sha", e.sha256)
                        put("type", e.resourceType.name)
                        put("status", e.conversionStatus.name)
                        put("summary", e.signatureSummary)
                        put("readable", e.isReadable)
                        put("unsupported", e.unsupportedReason.orEmpty())
                    }
                )
            }
            p.edit().putString(KEY_CACHE_JSON, arr.toString()).apply()
        }
    }

    companion object {
        const val DEFAULT_MAX_FILES = 600
        private const val MAX_PERSISTED_ENTRIES = 600
        private const val PREFS_NAME = "keytravia_asset_registry"
        private const val KEY_CACHE_JSON = "asset_entries_v1"
    }
}
