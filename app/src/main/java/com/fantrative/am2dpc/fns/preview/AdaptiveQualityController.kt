package com.fantrative.am2dpc.fns.preview

import android.app.ActivityManager
import android.content.Context
import kotlin.math.roundToInt

enum class PreviewQualityTier(
    val label: String,
    val maxShortSidePx: Int
) {
    HIGH("Preview 540p", 540),
    BALANCED("Preview 420p", 420),
    LOW_RAM("Preview 320p (Hemat)", 320),
    MINIMAL("Preview 240p (Ultra Hemat)", 240)
}

data class RenderResolution(
    val width: Int,
    val height: Int,
    val tier: PreviewQualityTier
)

/**
 * Dynamically adapts preview resolution for entry-level Android devices based on available memory
 * and rolling frame render duration, while leaving export resolution strictly governed by user choice.
 */
class AdaptiveQualityController(
    isLowRamDevice: Boolean = false,
    maxHeapMb: Long = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
) {
    private val initialTier: PreviewQualityTier = if (isLowRamDevice || maxHeapMb <= 256L) {
        PreviewQualityTier.LOW_RAM
    } else {
        PreviewQualityTier.HIGH
    }

    var currentTier: PreviewQualityTier = initialTier
        private set

    private val recentFrameTimesMs = ArrayDeque<Long>()

    fun computePreviewResolution(canvasWidth: Int, canvasHeight: Int): RenderResolution {
        val safeW = canvasWidth.coerceAtLeast(16)
        val safeH = canvasHeight.coerceAtLeast(16)
        val targetShort = currentTier.maxShortSidePx
        val shortSide = minOf(safeW, safeH)
        val scale = (targetShort.toDouble() / shortSide.toDouble()).coerceAtMost(1.0)
        val outW = makeEven((safeW * scale).roundToInt().coerceAtLeast(16))
        val outH = makeEven((safeH * scale).roundToInt().coerceAtLeast(16))
        return RenderResolution(width = outW, height = outH, tier = currentTier)
    }

    /**
     * Records frame render cost and steps quality down adaptively if the device struggles.
     * Returns true if the quality tier changed.
     */
    fun recordFrameRenderTime(renderDurationMs: Long, targetFrameBudgetMs: Long = 34L): Boolean {
        if (recentFrameTimesMs.size >= 8) {
            recentFrameTimesMs.removeFirst()
        }
        recentFrameTimesMs.addLast(renderDurationMs)
        if (recentFrameTimesMs.size < 5) return false

        val avg = recentFrameTimesMs.average()
        if (avg > targetFrameBudgetMs * 1.4) {
            val next = stepDown(currentTier)
            if (next != currentTier) {
                currentTier = next
                recentFrameTimesMs.clear()
                return true
            }
        }
        return false
    }

    fun resetToInitial() {
        currentTier = initialTier
        recentFrameTimesMs.clear()
    }

    private fun stepDown(tier: PreviewQualityTier): PreviewQualityTier = when (tier) {
        PreviewQualityTier.HIGH -> PreviewQualityTier.BALANCED
        PreviewQualityTier.BALANCED -> PreviewQualityTier.LOW_RAM
        PreviewQualityTier.LOW_RAM -> PreviewQualityTier.MINIMAL
        PreviewQualityTier.MINIMAL -> PreviewQualityTier.MINIMAL
    }

    private fun makeEven(v: Int): Int = if (v % 2 == 0) v else (v + 1)

    companion object {
        fun fromContext(context: Context): AdaptiveQualityController {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val isLowRam = am?.isLowRamDevice == true
            val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
            return AdaptiveQualityController(isLowRamDevice = isLowRam, maxHeapMb = maxHeapMb)
        }
    }
}
