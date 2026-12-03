package com.fantrative.keytravia.model

enum class LogLevel {
    INFO,
    SUCCESS,
    WARNING,
    ERROR
}

data class ActivityLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val source: String,
    val message: String
)

enum class FeatureSupportStatus(val label: String) {
    SUPPORTED_PHASE_1("Aktif"),
    PARTIAL("Sebagian"),
    UNSUPPORTED("Belum didukung")
}

data class PipelineCapability(
    val id: String,
    val title: String,
    val description: String,
    val status: FeatureSupportStatus
)
