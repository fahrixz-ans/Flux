package com.fantrative.am2dpc.fns.media

import com.fantrative.am2dpc.fns.model.MediaType

/**
 * Real accessibility & relinking status for media references discovered in Alight Motion XML.
 * Never defaults to [FOUND] unless ContentResolver / storage verification confirms actual readability.
 */
enum class MediaAvailabilityStatus(val label: String) {
    FOUND("Found"),
    MISSING("Missing"),
    RELINKED("Relinked"),
    UNSUPPORTED("Unsupported"),
    ACCESS_DENIED("Access Denied"),
    INVALID_MEDIA("Invalid Media");

    val isResolved: Boolean
        get() = this == FOUND || this == RELINKED

    val needsRelink: Boolean
        get() = !isResolved
}

enum class MediaFilterTab(val label: String) {
    ALL("Semua"),
    MISSING("Missing"),
    FOUND("Found"),
    RELINKED("Relinked")
}

data class MediaItemState(
    val mediaKey: String,
    val mediaId: String,
    val displayName: String,
    val originalFileName: String?,
    val mediaType: MediaType,
    val originalRef: String?,
    val relinkedUri: String? = null,
    val relinkedFileName: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long? = null,
    val durationMs: Long? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val status: MediaAvailabilityStatus,
    val statusDetail: String,
    val layerNames: List<String> = emptyList(),
    val layerKeys: List<String> = emptyList(),
    val isPersistedPermission: Boolean = false
) {
    val activeUri: String?
        get() = relinkedUri ?: originalRef

    val hasExistingMapping: Boolean
        get() = !relinkedUri.isNullOrBlank()
}

data class RelinkSummary(
    val totalCount: Int = 0,
    val foundCount: Int = 0,
    val relinkedCount: Int = 0,
    val missingCount: Int = 0,
    val accessDeniedCount: Int = 0,
    val unsupportedCount: Int = 0,
    val invalidCount: Int = 0
) {
    val resolvedCount: Int get() = foundCount + relinkedCount
    val unresolvedCount: Int get() = (totalCount - resolvedCount).coerceAtLeast(0)
    val completionFraction: Float
        get() = if (totalCount == 0) 1f else resolvedCount.toFloat() / totalCount.toFloat()

    companion object {
        fun fromItems(items: List<MediaItemState>): RelinkSummary {
            return RelinkSummary(
                totalCount = items.size,
                foundCount = items.count { it.status == MediaAvailabilityStatus.FOUND },
                relinkedCount = items.count { it.status == MediaAvailabilityStatus.RELINKED },
                missingCount = items.count { it.status == MediaAvailabilityStatus.MISSING },
                accessDeniedCount = items.count { it.status == MediaAvailabilityStatus.ACCESS_DENIED },
                unsupportedCount = items.count { it.status == MediaAvailabilityStatus.UNSUPPORTED },
                invalidCount = items.count { it.status == MediaAvailabilityStatus.INVALID_MEDIA }
            )
        }
    }
}

data class PersistedMediaMapping(
    val originalRefKey: String,
    val originalRef: String?,
    val relinkedUri: String,
    val relinkedFileName: String?,
    val mimeType: String?,
    val durationMs: Long?,
    val fileSizeBytes: Long?,
    val updatedAtEpochMs: Long
)

data class InspectedMediaUri(
    val uriString: String,
    val displayName: String?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val durationMs: Long? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val isReadable: Boolean,
    val accessDenied: Boolean = false,
    val isMissing: Boolean = false,
    val isUnsupportedScheme: Boolean = false,
    val isInvalidMedia: Boolean = false,
    val isPersistedPermission: Boolean = false,
    val detail: String
)

data class RelinkMatchCandidate(
    val mediaItem: MediaItemState,
    val inspectedUri: InspectedMediaUri,
    val matchScore: Int,
    val matchReason: String
)
