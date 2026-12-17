package io.mosavi.android.sdk.model.res

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ApiResponse<T>(val code: Int, val msg: String, var data: T?)

data class ApiSourceResponse<T>(val source: ResultSource, var data: T)

enum class ResultSource(val form: String) {
    NETWORK("network"),
    CACHE("cache")
}

