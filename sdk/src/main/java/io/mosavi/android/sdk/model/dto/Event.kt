package io.mosavi.android.sdk.model.dto

import com.squareup.moshi.Json

data class EventCompatible(var rules: List<Rule>)

data class Rule(
    val conditions: Conditions,
    val localization: String?,
    @Json(name = "match_mode") val matchMode: String,
    val version: String
)

data class Conditions(
    val content: List<String>?,
    @Json(name = "msg_type") val msgType: List<String>?,
    val tags: List<String>?,
    @Json(name = "extra_fields") val extraFields: List<String>?
)

enum class EventMatchMode(val value: String) {
    OR("or"), AND("and")
}