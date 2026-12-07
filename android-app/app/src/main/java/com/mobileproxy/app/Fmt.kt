package com.mobileproxy.app

import java.util.Locale

object Fmt {
    fun bytes(b: Long): String = when {
        b >= 1073741824L -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
        b >= 1048576L -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
        else -> "${b / 1024} KB"
    }

    fun speed(bps: Long): String = when {
        bps >= 1048576L -> String.format(Locale.US, "%.1f MB/s", bps / 1048576.0)
        else -> "${bps / 1024} KB/s"
    }

    fun ago(ts: Long): String {
        if (ts == 0L) return "never"
        val s = (System.currentTimeMillis() - ts) / 1000
        return when {
            s < 5 -> "just now"
            s < 60 -> "${s}s ago"
            s < 3600 -> "${s / 60}m ago"
            else -> "${s / 3600}h ago"
        }
    }
}
