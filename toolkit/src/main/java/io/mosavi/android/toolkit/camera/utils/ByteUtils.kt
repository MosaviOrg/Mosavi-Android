package io.mosavi.android.toolkit.camera.utils

import java.util.Locale

object ByteUtils {

    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024

        return when {
            bytes >= mb -> String.format(Locale.US, "%.2f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.2f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}