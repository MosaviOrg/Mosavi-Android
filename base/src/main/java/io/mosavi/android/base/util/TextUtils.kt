package io.mosavi.android.base.util

import androidx.compose.ui.text.style.TextOverflow

object TextUtils {

    val EllipsisEnd: TextOverflow = TextOverflow.Ellipsis

    fun getMomentsName(name: String?): String {
        if (name.isNullOrEmpty()) return ""
        val codePointCount = name.codePointCount(0, name.length)
        val limit = 20
        return if (codePointCount > limit) {
            // Get the boundary of the limit-th codePoint to avoid cutting an emoji
            val endIndex = name.offsetByCodePoints(0, limit)
            name.substring(0, endIndex) + "..."
        } else {
            name
        }
    }
}