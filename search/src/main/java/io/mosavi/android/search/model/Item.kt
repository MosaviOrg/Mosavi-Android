package io.mosavi.android.search.model

data class TitleItem(val title: Int)
data class MoreItem(val title: Int, val content: String)
class SearchItem(val pubkey: String)
class RoomItem(val pubkey: String?, val name: String?, val avatar: String?, val type: Int)

data class UnjoinedChannelItem(
    val channelId: String,
    val name: String,
    val avatar: String?,
    val memberCount: Int
)

data class JoinedChannelItem(
    val channelId: String,
    val name: String,
    val avatar: String?,
    val memberCount: Int
)