package com.fantrative.am2dpc.fns.model

/**
 * Media asset type associated with a layer or scene asset.
 */
enum class MediaType(val label: String) {
    IMAGE("Gambar"),
    VIDEO("Video"),
    AUDIO("Audio"),
    VECTOR("Vektor"),
    FONT("Font"),
    UNKNOWN("Tidak diketahui")
}

/**
 * Resolution status of a media reference discovered in XML.
 */
enum class MediaReferenceStatus(val label: String) {
    REFERENCED("Tereferensi"),
    EMBEDDED("Tertanam"),
    MISSING("Referensi hilang"),
    UNRESOLVED("Belum terpecahkan")
}

/**
 * Reference to external or embedded media discovered in an Alight Motion XML project.
 */
data class MediaReference(
    val id: String,
    val layerId: String? = null,
    val layerName: String? = null,
    val mediaType: MediaType = MediaType.UNKNOWN,
    val sourceUriOrPath: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val status: MediaReferenceStatus = MediaReferenceStatus.UNRESOLVED,
    val statusDetail: String = ""
)
