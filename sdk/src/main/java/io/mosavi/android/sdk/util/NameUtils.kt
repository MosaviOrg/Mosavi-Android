package io.mosavi.android.sdk.util

object NameUtils {
    /**
     * Masks a user name: first character + **** + last character
     */
    fun maskUserName(userName: String): String {
        if (userName.isBlank()) return ""
        // Use String extension functions, which handle characters of all languages well
        val first = userName.first()
        val last = userName.last()
        return if (userName.length <= 1) {
            "$first****"
        } else {
            "$first****$last"
        }
    }
}