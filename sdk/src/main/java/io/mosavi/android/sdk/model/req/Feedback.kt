package io.mosavi.android.sdk.model.req

import com.squareup.moshi.Json

data class Feedback(
    val content: String,
    @Json(name = "media_urls") val mediaUrls: List<String>
)