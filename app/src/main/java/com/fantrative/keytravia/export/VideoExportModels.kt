package com.fantrative.keytravia.export

import kotlin.math.ceil
import kotlin.math.roundToInt

enum class ExportResolutionPreset(
    val label: String,
    val shortSidePx: Int
) {
    P360("360p", 360),
    P480("480p", 480),
    P720("720p", 720),
    P1080("1080p", 1080)
}

enum class ExportFpsPreset(
    val fps: Int,
    val label: String
) {
    FPS_30(30, "30 FPS"),
    FPS_60(60, "60 FPS")
}

enum class ExportQualityPreset(
    val label: String,
    val bitrateMultiplier: Float,
    val audioBitrateBps: Int
) {
    LOW("Low", 0.65f, 96_000),
    MEDIUM("Medium", 1.0f, 128_000),
    HIGH("High", 1.65f, 192_000)
}

data class VideoExportPlan(
    val outputWidth: Int,
    val outputHeight: Int,
    val fps: Int,
    val durationMs: Long,
    val totalFrames: Long,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
    val estimatedSizeBytes: Long,
    val resolutionPreset: ExportResolutionPreset,
    val qualityPreset: ExportQualityPreset
)

data class VideoEncoderCheck(
    val isSupported: Boolean,
    val encoderName: String?,
    val warningMessage: String? = null
)

data class VideoExportProgress(
    val fraction: Float,
    val phase: String,
    val detail: String,
    val currentFrame: Long = 0L,
    val totalFrames: Long = 0L,
    val elapsedMs: Long = 0L,
    val estimatedRemainingMs: Long? = null
)

sealed interface VideoExportResult {
    data class Success(
        val outputUriString: String,
        val internalFilePath: String,
        val fileName: String,
        val width: Int,
        val height: Int,
        val fps: Int,
        val durationMs: Long,
        val frameCount: Long,
        val hasAudio: Boolean,
        val sizeBytes: Long,
        val savedSafUriString: String? = null
    ) : VideoExportResult

    data object Cancelled : VideoExportResult

    data class Failed(
        val reason: String,
        val detail: String? = null
    ) : VideoExportResult
}

/**
 * Pure Kotlin planner for H.264-compatible even export dimensions, bitrates, frame counts,
 * and measured real ETA estimation (returns null until enough frames are measured).
 */
object VideoExportPlanner {

    fun createPlan(
        canvasWidth: Int,
        canvasHeight: Int,
        durationMs: Long,
        resolution: ExportResolutionPreset,
        fpsPreset: ExportFpsPreset,
        quality: ExportQualityPreset
    ): VideoExportPlan {
        val (outW, outH) = computeExportDimensions(canvasWidth, canvasHeight, resolution.shortSidePx)
        val safeDuration = durationMs.coerceAtLeast(100L)
        val fps = fpsPreset.fps
        val totalFrames = ceil((safeDuration / 1000.0) * fps).toLong().coerceAtLeast(1L)

        val base30FpsBitrate = when (resolution) {
            ExportResolutionPreset.P360 -> 1_200_000
            ExportResolutionPreset.P480 -> 2_200_000
            ExportResolutionPreset.P720 -> 4_500_000
            ExportResolutionPreset.P1080 -> 8_000_000
        }
        val fpsFactor = if (fps >= 60) 1.45f else 1.0f
        val videoBitrate = (base30FpsBitrate * fpsFactor * quality.bitrateMultiplier).roundToInt()
        val durationSeconds = safeDuration / 1000.0
        val estimatedBytes = (((videoBitrate + quality.audioBitrateBps) / 8.0) * durationSeconds).toLong().coerceAtLeast(1024L)

        return VideoExportPlan(
            outputWidth = outW,
            outputHeight = outH,
            fps = fps,
            durationMs = safeDuration,
            totalFrames = totalFrames,
            videoBitrateBps = videoBitrate,
            audioBitrateBps = quality.audioBitrateBps,
            estimatedSizeBytes = estimatedBytes,
            resolutionPreset = resolution,
            qualityPreset = quality
        )
    }

    fun computeExportDimensions(
        canvasWidth: Int,
        canvasHeight: Int,
        shortSideTargetPx: Int
    ): Pair<Int, Int> {
        val safeW = canvasWidth.coerceAtLeast(16)
        val safeH = canvasHeight.coerceAtLeast(16)
        val targetShort = shortSideTargetPx.coerceAtLeast(16)

        val (rawW, rawH) = if (safeW <= safeH) {
            val scale = targetShort.toDouble() / safeW.toDouble()
            targetShort to (safeH * scale).roundToInt()
        } else {
            val scale = targetShort.toDouble() / safeH.toDouble()
            (safeW * scale).roundToInt() to targetShort
        }

        val evenW = makeEven(rawW.coerceAtLeast(16))
        val evenH = makeEven(rawH.coerceAtLeast(16))
        return evenW to evenH
    }

    /**
     * Computes remaining export duration purely from actual measured rendering throughput.
     * Returns null when fewer than 3 frames or < 800 ms have elapsed so ETA is never fabricated.
     */
    fun estimateRemainingMs(
        completedFrames: Long,
        totalFrames: Long,
        elapsedMs: Long
    ): Long? {
        if (completedFrames < 3L || totalFrames <= 0L || elapsedMs < 800L) return null
        if (completedFrames >= totalFrames) return 0L
        val remainingFrames = (totalFrames - completedFrames).coerceAtLeast(0L)
        val msPerFrame = elapsedMs.toDouble() / completedFrames.toDouble()
        return (remainingFrames * msPerFrame).roundToLongSafe()
    }

    fun formatEtaText(remainingMs: Long?): String {
        if (remainingMs == null) return "Menghitung estimasi..."
        if (remainingMs <= 500L) return "Hampir selesai..."
        val totalSeconds = ((remainingMs + 500L) / 1000L).coerceAtLeast(1L)
        val mins = totalSeconds / 60L
        val secs = totalSeconds % 60L
        return if (mins > 0L) {
            "Sisa waktu ~${mins}m ${secs}d"
        } else {
            "Sisa waktu ~${secs} detik"
        }
    }

    fun sanitizeVideoFileName(projectTitle: String?): String {
        val stem = projectTitle
            ?.trim()
            ?.replace(Regex("[^A-Za-z0-9._-]"), "_")
            ?.replace(Regex("_+"), "_")
            ?.trim('_', '.', '-')
            ?.take(42)
            .orEmpty()
            .ifBlank { "KeyTravia_export" }
        return "${stem}.mp4"
    }

    private fun makeEven(v: Int): Int = if (v % 2 == 0) v else (v + 1)

    private fun Double.roundToLongSafe(): Long {
        return if (isNaN() || isInfinite()) 0L else kotlin.math.round(this).toLong().coerceAtLeast(0L)
    }
}
