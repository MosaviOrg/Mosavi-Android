package io.mosavi.android.sdk.model

import io.mosavi.android.sdk.model.res.EnvConfig

data class Config(
    val isDebug: Boolean,
    val appScheme: String,
    val pubKey: String? = "",
    val secret: String? = "",
    val envConfig: EnvConfig?,
    val callPubkey: String,
    /** Bot public key (hex) used until the server provides one; empty when not configured */
    val botPubkey: String = "",
    val buildType: String,
    /** Product name in the UA `AppName/` segment, passed in by the app */
    val appName: String,
    val isTLS: Boolean = true,
)

/**
 * Cache file type
 * Can be specified when clearing files
 */
enum class HttpCacheType(val type: String) {
    /**
     * Normal type
     */
    NORMAL("0"),

    /**
     * Type for the first page of the user's own plaza
     */
    MOMENTS_SQUARE_FIRST_PAGE("2");

    companion object {
        fun typeOf(type: String): HttpCacheType =
            HttpCacheType.entries.find { it.type == type } ?: NORMAL
    }

}
