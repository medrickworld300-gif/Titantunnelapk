package com.titan.tunnel.util

import java.util.Locale

object Format {
    fun speed(bps: Long): String = when {
        bps >= 1_048_576 -> String.format(Locale.getDefault(), "%.1f MB/s", bps / 1_048_576.0)
        bps >= 1024 -> String.format(Locale.getDefault(), "%.0f KB/s", bps / 1024.0)
        else -> "$bps B/s"
    }

    fun bytes(b: Long): String = when {
        b >= 1L shl 30 -> String.format(Locale.getDefault(), "%.2f GB", b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> String.format(Locale.getDefault(), "%.1f MB", b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> String.format(Locale.getDefault(), "%.0f KB", b / 1024.0)
        else -> "$b B"
    }

    fun duration(totalSec: Long): String =
        String.format(Locale.getDefault(), "%02d:%02d:%02d", totalSec / 3600, totalSec % 3600 / 60, totalSec % 60)
}
