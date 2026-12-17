package io.mosavi.android.sdk.model.req

class BurnStatusReq(val events: List<String>)

class BurnOpenReq(val events: List<BurnOpen>)

class BurnOpen(val id: String, val burnAt: Long)

class BurnConfigReq(val type: String, val chatId: String, val ttlSecs: Long)

enum class BurnChatType(val value: String) {
    DIRECT("dm"), GROUP("group");

    companion object {
        fun valueOfType(value: String?): BurnChatType? =
            BurnChatType.entries.find { it.value == value }
    }
}