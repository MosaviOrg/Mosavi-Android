package io.mosavi.android.sdk.util

object ListUtils {

    fun isStringListNotRealEmpty(list: List<String>?): Boolean {
        return !list.isNullOrEmpty() && list.all { it.isNotBlank() }
    }
}