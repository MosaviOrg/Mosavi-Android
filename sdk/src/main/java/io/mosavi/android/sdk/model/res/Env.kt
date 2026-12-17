package io.mosavi.android.sdk.model.res

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Env config read from the `env.json` asset.
 * [baseDomain] is a `host[:port]` without a scheme; optional fields not sent are null.
 */
@JsonClass(generateAdapter = true)
data class EnvConfig(
    @Json(name = "VERSION")
    val version: Long,

    @Json(name = "BASE_DOMAIN")
    val baseDomain: String?,

    @Json(name = "API_KEY")
    val apiKey: String,

    @Json(name = "CLIENT_KEY")
    val clientKey: String,

    @Json(name = "ENCRYPTED_FILE_SALT")
    var encryptedFileSalt: String?,
)