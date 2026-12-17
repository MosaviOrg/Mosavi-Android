package io.mosavi.android.sdk.model.res

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class Timestamp(val timestamp: Long)