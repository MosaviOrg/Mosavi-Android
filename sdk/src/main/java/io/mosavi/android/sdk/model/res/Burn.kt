package io.mosavi.android.sdk.model.res

import androidx.annotation.StringRes
import io.mosavi.android.sdk.util.RemoteConfigUtils

class BurnConfig(
    val defaultTimes: List<BurnDefaultTime>,
    val customTimes: List<BurnCustomTime>,
    val maxTime: Long = RemoteConfigUtils.getChatConfig().maxBarMessageExpiredTime
)

class BurnDefaultTime(
    val ttl: Long
)

class BurnCustomTime(
    /**
     * Time range [start,end] with step 1
     */
    val range: List<Long>, var unit: String, @StringRes val title: Int
)

data class BurnCountdownMessage(
    /**
     * Room ID
     */
    val chatId: String,
    /**
     * Message ID
     */
    val msgId: String,
    /**
     * View time
     */
    val time: Long,
    /**
     * Time the message should be deleted
     */
    val burnAt: Long,

    /**
     * Message expiry duration
     */
    val ttl: Long
)

class BurnRes(val results: List<BurnDataRes>)

data class BurnDataRes(var id: String, val state: String, val burnAt: Long?)

enum class BurnResStatus(val value: String) {
    READ("read"), EXPIRED("expired"), UNREAD("unread");

    companion object {
        fun valueOfType(value: String?): BurnResStatus =
            BurnResStatus.entries.find { it.value == value } ?: READ
    }
}