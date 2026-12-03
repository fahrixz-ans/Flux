package com.fantrative.keytravia.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0) return "Tidak tersedia"
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun formatDurationMs(durationMs: Long?): String {
        if (durationMs == null || durationMs < 0) return "Tidak tersedia"
        val totalSeconds = durationMs / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        val millis = durationMs % 1000
        return if (minutes > 0) {
            String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%.2f dtk (%d ms)", durationMs / 1000.0, durationMs)
        }
    }

    fun formatClockMs(durationMs: Long): String {
        val safe = durationMs.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    fun formatTimelineShort(startMs: Long, endMs: Long): String {
        val startSec = startMs / 1000.0
        val endSec = endMs / 1000.0
        return String.format(Locale.US, "%.2fs–%.2fs", startSec, endSec)
    }

    fun currentTimestamp(): String {
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        return sdf.format(Date())
    }
}
