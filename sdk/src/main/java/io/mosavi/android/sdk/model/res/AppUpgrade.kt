package io.mosavi.android.sdk.model.res

import android.os.Parcelable
import com.squareup.moshi.Json
import kotlinx.parcelize.Parcelize

@Parcelize
data class AppUpgrade(
    val version: String?,
    @Json(name = "forced_update")
    val forcedUpdate: Boolean?,
    @Json(name = "notice_max_times")
    val noticeMaxTimes: Int?,
    @Json(name = "notice_title")
    val noticeTitle: String?,
    @Json(name = "notice_content")
    val noticeContent: List<String>?,
    @Json(name = "apk_url")
    val apkUrl: String?,
    @Json(name = "android_url")
    val androidUrl: String?
) : Parcelable