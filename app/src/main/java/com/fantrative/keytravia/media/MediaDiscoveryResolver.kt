package com.fantrative.keytravia.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.fantrative.keytravia.importer.UriReadabilityResult
import com.fantrative.keytravia.importer.XmlFileMetadataReader
import com.fantrative.keytravia.importer.XmlUriStorageManager
import com.fantrative.keytravia.model.LayerType
import com.fantrative.keytravia.model.MediaReference
import com.fantrative.keytravia.model.MediaType
import com.fantrative.keytravia.model.ProjectTimeline
import java.io.File
import java.util.Locale

interface MediaUriInspector {
    fun inspect(uriString: String, takePersistablePermission: Boolean = false): InspectedMediaUri
}

/**
 * Android [ContentResolver] & [MediaMetadataRetriever]-backed URI inspector.
 * Reads stream headers and media metadata only (never loads whole video/audio files into RAM).
 */
class AndroidMediaUriInspector(
    private val context: Context,
    private val metadataReader: XmlFileMetadataReader = XmlFileMetadataReader(),
    private val uriStorageManager: XmlUriStorageManager = XmlUriStorageManager(context)
) : MediaUriInspector {

    override fun inspect(uriString: String, takePersistablePermission: Boolean): InspectedMediaUri {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) {
            return InspectedMediaUri(
                uriString = uriString,
                displayName = null,
                mimeType = null,
                sizeBytes = null,
                isReadable = false,
                isMissing = true,
                detail = "Referensi URI kosong."
            )
        }

        val parsedUri = runCatching { Uri.parse(trimmed) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase(Locale.ROOT)

        if (scheme == "am" || scheme == "amproj" || scheme == "http" || scheme == "https" || scheme == "asset") {
            return InspectedMediaUri(
                uriString = trimmed,
                displayName = extractFileName(trimmed),
                mimeType = null,
                sizeBytes = null,
                isReadable = false,
                isUnsupportedScheme = true,
                detail = "Referensi skema \"$scheme://\" merupakan aset internal Alight Motion / non-lokal dan perlu di-relink via SAF."
            )
        }

        if (scheme == null || scheme == "file") {
            val filePath = if (scheme == "file") parsedUri?.path else trimmed
            val file = filePath?.let { File(it) }
            if (file == null || !file.exists()) {
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = extractFileName(trimmed),
                    mimeType = inferMimeFromFileName(trimmed),
                    sizeBytes = null,
                    isReadable = false,
                    isMissing = true,
                    detail = "Berkas lokal tidak ditemukan pada path: ${filePath ?: trimmed}."
                )
            }
            if (!file.canRead()) {
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = file.name,
                    mimeType = inferMimeFromFileName(file.name),
                    sizeBytes = null,
                    isReadable = false,
                    accessDenied = true,
                    detail = "Akses baca ke path lokal ditolak oleh Android Scoped Storage. Relink melalui SAF."
                )
            }
            if (!file.isFile || file.length() <= 0L) {
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = file.name,
                    mimeType = inferMimeFromFileName(file.name),
                    sizeBytes = file.length(),
                    isReadable = false,
                    isInvalidMedia = true,
                    detail = "Berkas lokal kosong (0 byte) atau bukan file media yang valid."
                )
            }
            val mime = inferMimeFromFileName(file.name)
            val meta = extractRetrieverMetadata(Uri.fromFile(file), mime)
            return InspectedMediaUri(
                uriString = trimmed,
                displayName = file.name,
                mimeType = mime,
                sizeBytes = file.length(),
                durationMs = meta.durationMs,
                widthPx = meta.widthPx,
                heightPx = meta.heightPx,
                isReadable = true,
                detail = "Berkas lokal terbaca."
            )
        }

        if (scheme != "content") {
            return InspectedMediaUri(
                uriString = trimmed,
                displayName = extractFileName(trimmed),
                mimeType = null,
                sizeBytes = null,
                isReadable = false,
                isUnsupportedScheme = true,
                detail = "Skema URI \"$scheme\" tidak didukung untuk pembacaan langsung."
            )
        }

        val uri = parsedUri ?: return InspectedMediaUri(
            uriString = trimmed,
            displayName = null,
            mimeType = null,
            sizeBytes = null,
            isReadable = false,
            isInvalidMedia = true,
            detail = "Format URI tidak valid."
        )

        val resolver = context.contentResolver
        val persisted = if (takePersistablePermission) {
            uriStorageManager.takePersistableReadPermission(resolver, uri)
        } else {
            uriStorageManager.hasPersistedReadPermission(resolver, uri)
        }

        val meta = metadataReader.readMetadata(resolver, uri)
        val mime = meta.mimeType ?: inferMimeFromFileName(meta.name)

        when (val readCheck = metadataReader.checkUriReadable(resolver, uri, knownSizeBytes = meta.sizeBytes)) {
            is UriReadabilityResult.Readable -> Unit
            is UriReadabilityResult.AccessDenied -> {
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = meta.name,
                    mimeType = mime,
                    sizeBytes = meta.sizeBytes,
                    isReadable = false,
                    accessDenied = true,
                    isPersistedPermission = persisted,
                    detail = readCheck.detail
                )
            }
            is UriReadabilityResult.Empty -> {
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = meta.name,
                    mimeType = mime,
                    sizeBytes = 0L,
                    isReadable = false,
                    isInvalidMedia = true,
                    isPersistedPermission = persisted,
                    detail = readCheck.detail
                )
            }
            is UriReadabilityResult.NotFound,
            is UriReadabilityResult.IoError -> {
                val detailMsg = when (readCheck) {
                    is UriReadabilityResult.NotFound -> readCheck.detail
                    is UriReadabilityResult.IoError -> readCheck.detail
                    else -> "Berkas tidak dapat diakses."
                }
                return InspectedMediaUri(
                    uriString = trimmed,
                    displayName = meta.name,
                    mimeType = mime,
                    sizeBytes = meta.sizeBytes,
                    isReadable = false,
                    isMissing = true,
                    isPersistedPermission = persisted,
                    detail = detailMsg
                )
            }
        }

        val avMeta = extractRetrieverMetadata(uri, mime)

        return InspectedMediaUri(
            uriString = trimmed,
            displayName = meta.name,
            mimeType = mime,
            sizeBytes = meta.sizeBytes,
            durationMs = avMeta.durationMs,
            widthPx = avMeta.widthPx,
            heightPx = avMeta.heightPx,
            isReadable = true,
            isPersistedPermission = persisted,
            detail = "Terverifikasi dapat dibaca melalui ContentResolver."
        )
    }

    private data class AvMetadata(
        val durationMs: Long? = null,
        val widthPx: Int? = null,
        val heightPx: Int? = null
    )

    private fun extractRetrieverMetadata(uri: Uri, mimeType: String?): AvMetadata {
        val isAudioOrVideo = mimeType == null ||
            mimeType.startsWith("video/", ignoreCase = true) ||
            mimeType.startsWith("audio/", ignoreCase = true)
        if (!isAudioOrVideo) return AvMetadata()

        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
            AvMetadata(durationMs = durationMs, widthPx = width, heightPx = height)
        } catch (_: Throwable) {
            AvMetadata()
        } finally {
            runCatching { retriever.release() }
        }
    }

    companion object {
        fun inferMimeFromFileName(name: String?): String? {
            if (name.isNullOrBlank()) return null
            val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "png" -> "image/png"
                "webp" -> "image/webp"
                "gif" -> "image/gif"
                "heic", "heif" -> "image/heif"
                "mp4", "m4v" -> "video/mp4"
                "mov" -> "video/quicktime"
                "mkv" -> "video/x-matroska"
                "webm" -> "video/webm"
                "mp3" -> "audio/mpeg"
                "wav" -> "audio/wav"
                "m4a", "aac" -> "audio/mp4"
                "ogg" -> "audio/ogg"
                "flac" -> "audio/flac"
                else -> null
            }
        }

        fun extractFileName(ref: String?): String? {
            if (ref.isNullOrBlank()) return null
            val clean = ref.substringBefore('?').substringBefore('#')
            val lastSegment = clean.substringAfterLast('/').substringAfterLast(':')
            return lastSegment.takeIf { it.isNotBlank() }
        }
    }
}

/**
 * Discovers project media items, verifies real accessibility via [MediaUriInspector],
 * applies persisted relink mappings, validates user-picked replacement files,
 * and computes smart batch matches.
 */
class MediaDiscoveryResolver(
    private val uriInspector: MediaUriInspector
) {

    fun discoverAndVerify(
        timeline: ProjectTimeline?,
        mappingStore: MediaMappingStore
    ): List<MediaItemState> {
        if (timeline == null) return emptyList()

        val collectedRefs = collectDistinctMediaReferences(timeline)
        if (collectedRefs.isEmpty()) return emptyList()

        val allMappings = mappingStore.getAllMappings()
        return collectedRefs.map { group ->
            verifyGroup(group, allMappings)
        }
    }

    fun validateRelinkSelection(
        uriString: String,
        expectedType: MediaType,
        takePersistablePermission: Boolean = true
    ): InspectedMediaUri {
        val inspected = uriInspector.inspect(uriString, takePersistablePermission = takePersistablePermission)
        if (!inspected.isReadable) {
            return inspected
        }

        val mime = inspected.mimeType?.lowercase(Locale.ROOT)
        val fileName = inspected.displayName.orEmpty()
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

        if (mime != null && !isMimeCompatible(mime, ext, expectedType)) {
            return inspected.copy(
                isReadable = false,
                isInvalidMedia = true,
                detail = "Tipe berkas \"$mime\" tidak cocok dengan media target (${expectedType.label})."
            )
        }

        return inspected
    }

    fun applyRelinkToItem(
        item: MediaItemState,
        inspected: InspectedMediaUri,
        mappingStore: MediaMappingStore,
        nowEpochMs: Long = System.currentTimeMillis()
    ): MediaItemState {
        if (!inspected.isReadable) {
            val status = when {
                inspected.accessDenied -> MediaAvailabilityStatus.ACCESS_DENIED
                inspected.isInvalidMedia -> MediaAvailabilityStatus.INVALID_MEDIA
                inspected.isUnsupportedScheme -> MediaAvailabilityStatus.UNSUPPORTED
                else -> MediaAvailabilityStatus.MISSING
            }
            return item.copy(
                status = status,
                statusDetail = inspected.detail
            )
        }

        val mapping = PersistedMediaMapping(
            originalRefKey = item.mediaKey,
            originalRef = item.originalRef,
            relinkedUri = inspected.uriString,
            relinkedFileName = inspected.displayName,
            mimeType = inspected.mimeType,
            durationMs = inspected.durationMs,
            fileSizeBytes = inspected.sizeBytes,
            updatedAtEpochMs = nowEpochMs
        )
        mappingStore.saveMapping(mapping)

        return item.copy(
            relinkedUri = inspected.uriString,
            relinkedFileName = inspected.displayName,
            mimeType = inspected.mimeType ?: item.mimeType,
            fileSizeBytes = inspected.sizeBytes,
            durationMs = inspected.durationMs,
            widthPx = inspected.widthPx,
            heightPx = inspected.heightPx,
            status = MediaAvailabilityStatus.RELINKED,
            statusDetail = "Relink berhasil ke \"${inspected.displayName ?: inspected.uriString}\".",
            isPersistedPermission = inspected.isPersistedPermission
        )
    }

    /**
     * Matches picked SAF files against unresolved media items by filename, normalized stem,
     * and media type/MIME compatibility (one picked file assigned at most once).
     */
    fun findBatchMatches(
        items: List<MediaItemState>,
        pickedUris: List<String>
    ): List<RelinkMatchCandidate> {
        val targets = items.filter { it.status.needsRelink }
        if (targets.isEmpty() || pickedUris.isEmpty()) return emptyList()

        val inspectedPool = pickedUris.distinct().map { uri ->
            uriInspector.inspect(uri, takePersistablePermission = true)
        }.filter { it.isReadable }

        if (inspectedPool.isEmpty()) return emptyList()

        val scoredPairs = mutableListOf<RelinkMatchCandidate>()
        for (target in targets) {
            for (picked in inspectedPool) {
                val (score, reason) = computeMatchScore(target, picked)
                if (score > 0) {
                    scoredPairs += RelinkMatchCandidate(
                        mediaItem = target,
                        inspectedUri = picked,
                        matchScore = score,
                        matchReason = reason
                    )
                }
            }
        }

        val assignedMediaKeys = HashSet<String>()
        val assignedUris = HashSet<String>()
        val selected = mutableListOf<RelinkMatchCandidate>()

        for (candidate in scoredPairs.sortedByDescending { it.matchScore }) {
            if (candidate.mediaItem.mediaKey in assignedMediaKeys) continue
            if (candidate.inspectedUri.uriString in assignedUris) continue
            assignedMediaKeys += candidate.mediaItem.mediaKey
            assignedUris += candidate.inspectedUri.uriString
            selected += candidate
        }
        return selected
    }

    private fun computeMatchScore(target: MediaItemState, picked: InspectedMediaUri): Pair<Int, String> {
        val pickedName = picked.displayName ?: AndroidMediaUriInspector.extractFileName(picked.uriString).orEmpty()
        if (pickedName.isBlank()) return 0 to ""

        val mime = picked.mimeType?.lowercase(Locale.ROOT)
        val ext = pickedName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (mime != null && !isMimeCompatible(mime, ext, target.mediaType)) {
            return 0 to ""
        }

        val targetNames = listOfNotNull(
            target.originalFileName,
            AndroidMediaUriInspector.extractFileName(target.originalRef),
            target.displayName
        ).map { it.trim() }.filter { it.isNotBlank() }

        val pickedLower = pickedName.lowercase(Locale.ROOT)
        val pickedStem = normalizeStem(pickedLower)

        var bestScore = 0
        var bestReason = ""

        for (candidateName in targetNames) {
            val candLower = candidateName.lowercase(Locale.ROOT)
            val candStem = normalizeStem(candLower)
            if (candLower == pickedLower) {
                if (bestScore < 100) {
                    bestScore = 100
                    bestReason = "Nama file persis sama ($pickedName)"
                }
            } else if (candStem.isNotBlank() && candStem == pickedStem) {
                if (bestScore < 80) {
                    bestScore = 80
                    bestReason = "Nama dasar cocok ($candStem)"
                }
            } else if (candStem.length >= 4 && pickedStem.length >= 4 &&
                (pickedStem.contains(candStem) || candStem.contains(pickedStem))
            ) {
                if (bestScore < 55) {
                    bestScore = 55
                    bestReason = "Kemiripan nama file & tipe media cocok"
                }
            }
        }

        if (bestScore > 0 && mime != null && isPreferredMimeMatch(mime, target.mediaType)) {
            bestScore += 10
        }

        return bestScore to bestReason
    }

    private fun normalizeStem(fileName: String): String {
        val stem = fileName.substringBeforeLast('.')
        return stem.replace(Regex("[^a-z0-9]"), "")
    }

    private data class GroupedMediaRef(
        val mediaKey: String,
        val primaryRef: MediaReference,
        val layerNames: List<String>,
        val layerKeys: List<String>
    )

    private fun collectDistinctMediaReferences(timeline: ProjectTimeline): List<GroupedMediaRef> {
        val grouped = LinkedHashMap<String, GroupedMediaRef>()

        fun registerRef(ref: MediaReference, layerName: String?, layerKey: String?) {
            val stableKey = buildStableMediaKey(ref)
            val existing = grouped[stableKey]
            if (existing == null) {
                grouped[stableKey] = GroupedMediaRef(
                    mediaKey = stableKey,
                    primaryRef = ref,
                    layerNames = listOfNotNull(layerName ?: ref.layerName).distinct(),
                    layerKeys = listOfNotNull(layerKey ?: ref.layerId).distinct()
                )
            } else {
                grouped[stableKey] = existing.copy(
                    layerNames = (existing.layerNames + listOfNotNull(layerName ?: ref.layerName)).distinct(),
                    layerKeys = (existing.layerKeys + listOfNotNull(layerKey ?: ref.layerId)).distinct()
                )
            }
        }

        timeline.mediaReferences.forEach { ref ->
            registerRef(ref, ref.layerName, ref.layerId)
        }

        timeline.layers.forEach { layer ->
            val layerRef = layer.mediaReference
            if (layerRef != null) {
                registerRef(layerRef, layer.name, layer.internalKey)
            } else if (layer.type == LayerType.MEDIA || layer.type == LayerType.AUDIO) {
                val inferredType = if (layer.type == LayerType.AUDIO) MediaType.AUDIO else MediaType.IMAGE
                val synthetic = MediaReference(
                    id = "layer_${layer.internalKey}",
                    layerId = layer.layerId,
                    layerName = layer.name,
                    mediaType = inferredType,
                    sourceUriOrPath = null,
                    fileName = layer.name,
                    statusDetail = "Layer ${layer.type.displayLabel} tidak mencantumkan sumber URI media pada XML."
                )
                registerRef(synthetic, layer.name, layer.internalKey)
            }
        }

        return grouped.values.toList()
    }

    private fun verifyGroup(
        group: GroupedMediaRef,
        allMappings: Map<String, PersistedMediaMapping>
    ): MediaItemState {
        val ref = group.primaryRef
        val originalFileName = ref.fileName ?: AndroidMediaUriInspector.extractFileName(ref.sourceUriOrPath)
        val displayName = originalFileName ?: ref.layerName ?: ref.id

        val mapping = allMappings[group.mediaKey]
        if (mapping != null) {
            val relinkCheck = uriInspector.inspect(mapping.relinkedUri, takePersistablePermission = false)
            if (relinkCheck.isReadable) {
                return MediaItemState(
                    mediaKey = group.mediaKey,
                    mediaId = ref.id,
                    displayName = displayName,
                    originalFileName = originalFileName,
                    mediaType = ref.mediaType,
                    originalRef = ref.sourceUriOrPath,
                    relinkedUri = mapping.relinkedUri,
                    relinkedFileName = relinkCheck.displayName ?: mapping.relinkedFileName,
                    mimeType = relinkCheck.mimeType ?: mapping.mimeType ?: ref.mimeType,
                    fileSizeBytes = relinkCheck.sizeBytes ?: mapping.fileSizeBytes,
                    durationMs = relinkCheck.durationMs ?: mapping.durationMs,
                    widthPx = relinkCheck.widthPx,
                    heightPx = relinkCheck.heightPx,
                    status = MediaAvailabilityStatus.RELINKED,
                    statusDetail = "Tertaut ulang ke ${relinkCheck.displayName ?: mapping.relinkedUri}.",
                    layerNames = group.layerNames,
                    layerKeys = group.layerKeys,
                    isPersistedPermission = relinkCheck.isPersistedPermission
                )
            }

            val brokenStatus = when {
                relinkCheck.accessDenied -> MediaAvailabilityStatus.ACCESS_DENIED
                relinkCheck.isInvalidMedia -> MediaAvailabilityStatus.INVALID_MEDIA
                else -> MediaAvailabilityStatus.MISSING
            }
            return MediaItemState(
                mediaKey = group.mediaKey,
                mediaId = ref.id,
                displayName = displayName,
                originalFileName = originalFileName,
                mediaType = ref.mediaType,
                originalRef = ref.sourceUriOrPath,
                relinkedUri = mapping.relinkedUri,
                relinkedFileName = mapping.relinkedFileName,
                mimeType = mapping.mimeType ?: ref.mimeType,
                fileSizeBytes = mapping.fileSizeBytes,
                durationMs = mapping.durationMs,
                status = brokenStatus,
                statusDetail = "File relink sebelumnya tidak dapat diakses: ${relinkCheck.detail}",
                layerNames = group.layerNames,
                layerKeys = group.layerKeys
            )
        }

        val rawRef = ref.sourceUriOrPath?.trim()
        if (rawRef.isNullOrEmpty()) {
            return MediaItemState(
                mediaKey = group.mediaKey,
                mediaId = ref.id,
                displayName = displayName,
                originalFileName = originalFileName,
                mediaType = ref.mediaType,
                originalRef = null,
                mimeType = ref.mimeType,
                status = MediaAvailabilityStatus.MISSING,
                statusDetail = "Tidak ada path atau URI media pada XML untuk \"${displayName}\".",
                layerNames = group.layerNames,
                layerKeys = group.layerKeys
            )
        }

        val check = uriInspector.inspect(rawRef, takePersistablePermission = false)
        val status = when {
            check.isReadable -> MediaAvailabilityStatus.FOUND
            check.accessDenied -> MediaAvailabilityStatus.ACCESS_DENIED
            check.isInvalidMedia -> MediaAvailabilityStatus.INVALID_MEDIA
            check.isUnsupportedScheme -> MediaAvailabilityStatus.UNSUPPORTED
            else -> MediaAvailabilityStatus.MISSING
        }

        return MediaItemState(
            mediaKey = group.mediaKey,
            mediaId = ref.id,
            displayName = displayName,
            originalFileName = originalFileName,
            mediaType = ref.mediaType,
            originalRef = rawRef,
            mimeType = check.mimeType ?: ref.mimeType,
            fileSizeBytes = check.sizeBytes,
            durationMs = check.durationMs,
            widthPx = check.widthPx,
            heightPx = check.heightPx,
            status = status,
            statusDetail = check.detail,
            layerNames = group.layerNames,
            layerKeys = group.layerKeys,
            isPersistedPermission = check.isPersistedPermission
        )
    }

    companion object {
        fun buildStableMediaKey(ref: MediaReference): String {
            val normalizedRef = ref.sourceUriOrPath?.trim()?.takeIf { it.isNotEmpty() }
            if (normalizedRef != null) {
                return "ref:${normalizedRef.lowercase(Locale.ROOT)}"
            }
            val fileName = ref.fileName?.trim()?.takeIf { it.isNotEmpty() }
            if (fileName != null) {
                return "file:${ref.mediaType.name.lowercase(Locale.ROOT)}:${fileName.lowercase(Locale.ROOT)}"
            }
            return "id:${ref.id}"
        }

        fun isMimeCompatible(mime: String, extension: String, expectedType: MediaType): Boolean {
            val lower = mime.lowercase(Locale.ROOT)
            if (lower == "text/xml" || lower == "application/xml" ||
                lower == "application/vnd.android.package-archive" ||
                lower == "application/pdf" ||
                lower == "application/json"
            ) {
                return false
            }
            return when (expectedType) {
                MediaType.IMAGE -> lower.startsWith("image/") ||
                    (lower == "application/octet-stream" && extension in setOf("jpg", "jpeg", "png", "webp", "gif", "heic"))
                MediaType.VIDEO -> lower.startsWith("video/") ||
                    (lower == "application/octet-stream" && extension in setOf("mp4", "mov", "mkv", "webm", "m4v"))
                MediaType.AUDIO -> lower.startsWith("audio/") ||
                    (lower == "application/octet-stream" && extension in setOf("mp3", "wav", "m4a", "aac", "ogg", "flac"))
                MediaType.VECTOR -> lower.startsWith("image/") || lower.contains("svg")
                MediaType.FONT -> lower.startsWith("font/") || extension in setOf("ttf", "otf", "woff", "woff2")
                MediaType.UNKNOWN -> lower.startsWith("image/") || lower.startsWith("video/") || lower.startsWith("audio/")
            }
        }

        private fun isPreferredMimeMatch(mime: String, expectedType: MediaType): Boolean {
            val lower = mime.lowercase(Locale.ROOT)
            return when (expectedType) {
                MediaType.IMAGE -> lower.startsWith("image/")
                MediaType.VIDEO -> lower.startsWith("video/")
                MediaType.AUDIO -> lower.startsWith("audio/")
                MediaType.VECTOR -> lower.startsWith("image/")
                MediaType.FONT -> lower.startsWith("font/")
                MediaType.UNKNOWN -> true
            }
        }
    }
}
