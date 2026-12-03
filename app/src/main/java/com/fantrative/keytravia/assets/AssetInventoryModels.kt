package com.fantrative.keytravia.assets

/**
 * Content-signature-verified resource classification used by KeyTravia Asset Intelligence.
 */
enum class AssetResourceType(val label: String, val isReadableAsset: Boolean) {
    XML_AM_SCENE("Alight Motion Scene XML", true),
    XML_AM_EFFECT_DEF("Alight Motion Effect Schema XML", true),
    XML_AM_SHAPE_DEF("Alight Motion Shape Schema XML", true),
    XML_ANDROID_BINARY_AXML("Android Binary XML (AXML)", false),
    XML_OTHER("XML Lainnya", true),
    SHADER_GLSL_VERT("GLSL Vertex Shader", true),
    SHADER_GLSL_FRAG("GLSL Fragment Shader", true),
    JSON_LOTTIE("Animasi Lottie JSON", true),
    JSON_FONT_DB("Database Font JSON", true),
    JSON_OTHER("Dokumen JSON", true),
    MEDIA_VIDEO("Video Media", true),
    MEDIA_IMAGE("Gambar Media", true),
    MEDIA_AUDIO("Audio Media", true),
    DATA_CAPABILITY_CSV("Tabel Kapabilitas Perangkat CSV", true),
    SCRIPT_JS("Skrip JavaScript", true),
    PROFILE_ART("Android ART Baseline Profile", false),
    BINARY_PROPRIETARY_IAP("Biner Terproteksi (IAP)", false),
    UNKNOWN("Format Tidak Dikenal", false)
}

enum class AssetConversionStatus(val label: String) {
    READY("Siap Digunakan"),
    REQUIRES_CONVERSION("Perlu Adaptasi / Konversi"),
    RELINK_REQUIRED("Perlu Relink Media"),
    UNSUPPORTED_FORMAT("Format Tidak Didukung"),
    CORRUPTED_OR_UNREADABLE("Tidak Dapat Dibaca")
}

enum class AssetDependencyKind(val label: String) {
    TEXTURE_CONTENT("Input Tekstur Konten"),
    TEXTURE_BUFFER("Buffer Multi-Pass"),
    MEDIA_URI("Referensi Media"),
    FONT_ASSET("Aset Font"),
    EFFECT_PASS("Efek Pass Lanjutan"),
    SHAPE_ASSET("Definisi Shape")
}

data class AssetDependency(
    val reference: String,
    val kind: AssetDependencyKind,
    val isResolved: Boolean,
    val note: String? = null
)

data class AssetInventoryEntry(
    val name: String,
    val relativePath: String,
    val uriString: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val sha256: String,
    val resourceType: AssetResourceType,
    val signatureSummary: String,
    val isReadable: Boolean,
    val conversionStatus: AssetConversionStatus,
    val unsupportedReason: String? = null,
    val dependencies: List<AssetDependency> = emptyList(),
    val cacheKey: String = buildCacheKey(sizeBytes, lastModifiedMs, sha256),
    val fromCache: Boolean = false
) {
    companion object {
        fun buildCacheKey(sizeBytes: Long, lastModifiedMs: Long, sha256: String): String =
            "$sizeBytes|$lastModifiedMs|$sha256"
    }
}

data class AssetScanReport(
    val sourceLabel: String,
    val scannedAtEpochMs: Long,
    val scanDurationMs: Long,
    val entries: List<AssetInventoryEntry>,
    val cacheHits: Int,
    val warnings: List<String> = emptyList()
) {
    val totalCount: Int get() = entries.size
    val readableCount: Int get() = entries.count { it.isReadable }
    val readyCount: Int get() = entries.count { it.conversionStatus == AssetConversionStatus.READY }
    val conversionNeededCount: Int get() = entries.count { it.conversionStatus == AssetConversionStatus.REQUIRES_CONVERSION }
    val relinkRequiredCount: Int get() = entries.count { it.conversionStatus == AssetConversionStatus.RELINK_REQUIRED }
    val unsupportedCount: Int get() = entries.count {
        it.conversionStatus == AssetConversionStatus.UNSUPPORTED_FORMAT ||
            it.conversionStatus == AssetConversionStatus.CORRUPTED_OR_UNREADABLE
    }
}
