package io.mosavi.android.contact.group.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.DBOperatorManager.pushMessage
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.UpdateChannelRequest
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GroupNoticeVM : BaseGroupMetadataVM<GroupNotice>() {

    fun load(
        chatType: Int?,
        groupId: String?,
        callback: (Triple<Boolean, GroupNotice?, UserMetadata?>) -> Unit
    ) {
        fun emitResult(
            canEdit: Boolean,
            groupNotice: GroupNotice?,
            author: UserMetadata?
        ) {
            viewModelScope.launch(Dispatchers.Main) {
                callback.invoke(Triple(canEdit, groupNotice, author))
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            when (chatType) {
                ConversationRoomType.PRIVATE_GROUP.value -> {
                    val gm = GroupMetadataRepo.instance.querySync(groupId)
                    val groupNotice = gm?.groupNotice()
                    val author = UserMetadataRepo.instance.safeQuery(groupNotice?.author)
                    val gms = GroupMemberRepo.instance.querySync(groupId)
                    // Record the announcement version the user has seen (announcement createdAt), used to detect newer unread announcements later.
                    val readAt = groupNotice?.createdAt ?: MossSDK.getTimestamp()
                    GroupMetadataRepo.instance.updateNoticeCheck(groupId, readAt)
                    val canEdit =
                        gms?.find { it.pubkey == UserManager.getCurrentUserProfile()?.pubkey }?.role != GroupMemberRole.NORMAL.value
                    emitResult(canEdit, groupNotice, author)
                }

                ConversationRoomType.CHANNEL.value -> {
                    val gm = ChannelMetadataRepo.instance.query(groupId)
                    val groupNotice = gm?.channelNotice()
                    val author = UserMetadataRepo.instance.safeQuery(groupNotice?.author)
                    val pk = groupNotice?.author ?: ""
                    val me = ChannelMemberRepo.instance.queryUserDto(
                        groupId, UserManager.getCurrentUserProfile()?.pubkey
                    )
                    // Record the announcement version the user has seen (announcement createdAt), used to detect newer unread announcements later.
                    val readAt = groupNotice?.createdAt ?: MossSDK.getTimestamp()
                    ChannelMetadataRepo.instance.updateNoticeCheck(groupId, readAt)
                    // Not editable when the current user doesn't exist
                    val canEdit =
                        me != null && me.pubkey?.isEmpty() == false && me.role != GroupMemberRole.NORMAL.value
                    if (author != null || pk.isEmpty()) {
                        emitResult(canEdit, groupNotice, author)
                    } else {
                        DBOperatorManager.fetchUserProfile(
                            pk,
                            errorCb = {
                                emitResult(canEdit, groupNotice, null)
                            },
                            successCb = { user ->
                                emitResult(canEdit, groupNotice, user)
                            })
                    }
                }

                else -> {
                    emitResult(false, null, null)
                }
            }
        }
    }

    fun updateGroupNotice(
        groupId: String?, content: String, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        groupId ?: return
        GroupOperateManager.updateGroupNotice(viewModelScope, groupId, content, errorCb, successCb)
    }

    fun updateChannelMetadata(
        channelId: String?,
        content: String,
        errorCb: (UiError) -> Unit,
        successCb: (ChannelMetadata) -> Unit
    ) {
        channelId ?: return
        viewModelScope.launch {
            val me = UserManager.getCurrentUserProfile() ?: return@launch
            // Empty string -> delete the announcement; non-empty -> store GroupNotice JSON (contract in UpdateChannelRequest.announcement)
            val keys = Keys(me.pubkey, me.secretKey)
            val req = UpdateChannelRequest(announcement = "")
            val event = if (content.isNotEmpty()) {
                val channelEvent = Event.createChannelMessage(
                    channelId,
                    "[${getStr(io.mosavi.android.contact.R.string.channel_profile_announcement_entry_label)}]\n$content",
                    MessageType.TEXT.value,
                    keys = keys
                )
                req.announcement = GroupNotice(me.pubkey, content, MossSDK.getTimestamp()).toJson()
                req.eventList = listOf(channelEvent)
                channelEvent
            } else {
                null
            }
            ChannelManager.updateChannelMetadata(
                channelId, req, errorCb, { meta ->
                    if (event != null) {
                        mapOf(event.id to event).forEach { entry ->
                            pushMessage(
                                true, entry, MessageSendState.SUCCESS, event.id
                            )
                        }
                    }
                    successCb.invoke(meta)
                })
        }
    }

}