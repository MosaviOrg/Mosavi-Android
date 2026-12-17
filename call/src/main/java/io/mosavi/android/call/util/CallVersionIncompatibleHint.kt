package io.mosavi.android.call.util

import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.model.req.CreateCallRequest
import io.mosavi.android.call.moduleLog
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.TagType
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.util.toJson
import java.util.UUID

/** Writes directly to the local message table, bypassing the send queue and relay; visible only on the caller's device. */
internal fun Throwable.saveVersionIncompatibleHint(request: CreateCallRequest) {
    val chatType = ChatType.ofWire(request.chatType)
    val notification = versionIncompatibleNotification(chatType, request.isVideo) ?: return
    // A persistence failure must not override the original API error, or the screen would lose the outdated-version dialog.
    runCatching {
        val user = UserManager.getCurrentUserProfile() ?: return
        ConversationRepo.instance.createOrUpdate(Conversation().apply {
            id = "call-version-incompatible-${UUID.randomUUID()}"
            pubkey = user.pubkey
            createdAt = MossSDK.getTimestamp()
            kind = if (chatType == ChatType.GROUP) Event.Kind.MOSS_GROUP_MESSAGE else Event.Kind.DIRECT_MESSAGE
            tags = listOf(
                listOf(TagType.MESSAGE_TYPE.value, MessageType.GROUP_NOTIFICATION.value.toString()),
            ).toJson()
            plaintext = GroupNotification(notification.value, GroupNotificationInfo()).toJson()
            content = plaintext
            chatId = request.conversationId
            type = MessageType.GROUP_NOTIFICATION.value
            state = MessageSendState.SUCCESS.value
        })
    }.onFailure { moduleLog.e("[call] version incompatible hint could not be saved: ${it.javaClass.simpleName}") }
}
