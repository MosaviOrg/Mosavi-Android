package io.mosavi.android.base.model

import java.io.Serializable

data class UnreadApplyData(
    var isUnread: Boolean,
    val id: String,
    val time: Long,
) : Serializable

data class GroupOwnerTransferUnreadEvent(val unreadCount: Int)

data class ChannelOwnerTransferUnreadEvent(val unreadCount: Int)
