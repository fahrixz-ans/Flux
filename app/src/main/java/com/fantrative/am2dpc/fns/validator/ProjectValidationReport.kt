package com.fantrative.am2dpc.fns.validator

enum class ProjectValidationStatus(val label: String) {
    VALID("Valid"),
    VALID_WITH_WARNINGS("Valid with warnings"),
    INVALID("Invalid")
}

enum class ValidationSeverity(val label: String) {
    ERROR("Error"),
    WARNING("Warning")
}

enum class ValidationCategory(val label: String) {
    XML_STRUCTURE("Struktur XML"),
    MEDIA_MISSING("Media Hilang"),
    MEDIA_ACCESS_DENIED("Akses Media Ditolak"),
    MEDIA_INVALID_URI("URI / Media Tidak Valid"),
    LAYER_TIMING("Timing Layer"),
    KEYFRAME_OUT_OF_RANGE("Keyframe di Luar Durasi"),
    UNKNOWN_EFFECT("Efek Tidak Dikenal"),
    UNSUPPORTED_LAYER("Layer Belum Didukung"),
    INCOMPLETE_METADATA("Metadata Tidak Lengkap")
}

data class ValidationIssue(
    val id: String,
    val severity: ValidationSeverity,
    val category: ValidationCategory,
    val title: String,
    val message: String,
    val targetLayerKey: String? = null,
    val targetMediaKey: String? = null
)

data class ProjectValidationReport(
    val status: ProjectValidationStatus,
    val issues: List<ValidationIssue> = emptyList(),
    val summaryMessage: String
) {
    val errorCount: Int get() = issues.count { it.severity == ValidationSeverity.ERROR }
    val warningCount: Int get() = issues.count { it.severity == ValidationSeverity.WARNING }
    val errors: List<ValidationIssue> get() = issues.filter { it.severity == ValidationSeverity.ERROR }
    val warnings: List<ValidationIssue> get() = issues.filter { it.severity == ValidationSeverity.WARNING }
}
