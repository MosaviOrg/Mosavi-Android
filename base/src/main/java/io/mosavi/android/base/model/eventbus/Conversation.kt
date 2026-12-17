package io.mosavi.android.base.model.eventbus

import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes

class HomeTitleStatus(val status: SubscribeStatus) {}

enum class SubscribeStatus {
    PENDING, SUCCESS, FAILED
}

data class GroupOwnerTransferEvent(val items: List<GroupOwnerTransferRes>)
data class ChannelOwnerTransferEvent(val items: List<ChannelOwnerTransferRes>)

class HomeHistorySyncStatus(val status: SubscribeStatus)

class ConversationBackHomeEvent(val chatId: String)