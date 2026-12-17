package io.mosavi.android.home

import android.app.Application
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.cache.GroupOwnerTransferCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.ChannelManager.generateLocalHiddeJoinMessage
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RelaySubscribeManager.refreshSendReq
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ChannelOwnerTransferUnreadEvent
import io.mosavi.android.base.model.GroupChatNotification
import io.mosavi.android.base.model.GroupOwnerTransferUnreadEvent
import io.mosavi.android.base.model.WsCategory
import io.mosavi.android.base.model.WsChannelChatAction
import io.mosavi.android.base.model.WsGroupApplyItem
import io.mosavi.android.base.model.WsGroupChatAction
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.CreateChannelResponse
import io.mosavi.android.sdk.model.res.GroupCreateRes
import io.mosavi.android.sdk.model.res.GroupDisbandRes
import io.mosavi.android.sdk.model.res.GroupMemberAliasRes
import io.mosavi.android.sdk.model.res.GroupMetadataUpdateRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.res.ModifyGroupAdminRes
import io.mosavi.android.sdk.model.res.RemoveChannelMember
import io.mosavi.android.sdk.model.res.UpdateChannelMembers
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.net.ws.WsResultListener
import io.mosavi.android.sdk.nostr.data.WsResultManager
import io.mosavi.android.sdk.nostr.model.GroupAdminsModifyType
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupApplyInfoRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.timestampSec
import com.xiaojinzi.component.anno.ModuleAppAnno
import com.xiaojinzi.component.application.IApplicationLifecycle
import org.json.JSONObject

@ModuleAppAnno
class HomeApp : IApplicationLifecycle {

    private var wsResultListener: WsResultListener = object : WsResultListener {

        override fun onOpen() {
            GroupOwnerTransferCache.clear()
            ChannelOwnerTransferCache.clear()
        }

        override fun onClosed() {

        }

        override fun onFailed(t: Throwable) {

        }

        override fun onMessage(message: String) {
            val root = JSONObject(message)
            val categoryKey = "category"
            when (root.optString(categoryKey)) {
                WsCategory.GROUP_CHAT.type -> {
                    val me = UserManager.getCurrentUserProfile() ?: return
                    val rootData =
                        EncryptUtils.wsDecryptData(root.optString("encrypt_key", ""), root)
                    val action = WsGroupChatAction.getAction(rootData.optString("action"))
                    val subData = parseGroupData(action, rootData)
                    when (action) {

                        null -> {

                        }

                        WsGroupChatAction.CREATE -> {
                            subData.fromJson<GroupCreateRes>()?.let { res ->
                                GroupOperateManager.saveGroupInfo(
                                    me,
                                    res,
                                    true,
                                )
                                GroupOperateManager.fetchGroupMember(
                                    me, res.groupId, false, {
                                        refreshGroupMessage(me)
                                    }) {
                                    refreshGroupMessage(me)
                                }
                            }
                        }

                        WsGroupChatAction.ADD_MEMBER, WsGroupChatAction.INVITED_MEMBER, WsGroupChatAction.ACCEPT_JOIN_REQUEST, WsGroupChatAction.REMOVE_MEMBER, WsGroupChatAction.MEMBER_JOIN -> {
                            subData.fromJson<GroupCreateRes>()?.let { res ->
                                GroupOperateManager.saveGroupInfo(me, res)
                                GroupOperateManager.fetchGroupMember(
                                    me, res.groupId, true, {
                                        refreshGroupMessage(me)
                                    }) {
                                    refreshGroupMessage(me)
                                }
                            }
                        }

                        WsGroupChatAction.ADD_ADMIN -> {
                            subData.fromJson<ModifyGroupAdminRes>()?.let { result ->
                                GroupOperateManager.saveModifyGroupAdminsResult(
                                    result, GroupAdminsModifyType.ADD
                                )
                            }
                        }

                        WsGroupChatAction.REMOVE_ADMIN -> {
                            subData.fromJson<ModifyGroupAdminRes>()?.let { result ->
                                GroupOperateManager.saveModifyGroupAdminsResult(
                                    result, GroupAdminsModifyType.REMOVE
                                )
                            }
                        }

                        WsGroupChatAction.UPDATE_METADATA -> {
                            subData.fromJson<GroupMetadataUpdateRes>()?.let {
                                val groupId = it.groupId
                                val owner =
                                    GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey ?: ""
                                val genPrikey =
                                    GroupKeyRepo.instance.queryKey(it.metadata.metadataEncryptPubkey)?.privkey
                                        ?: ""
                                GroupOperateManager.saveGroupMetadata(
                                    me, groupId, genPrikey, owner, it.versionNumber, it.metadata
                                )
                            }
                        }

                        WsGroupChatAction.MEMBER_QUIT -> {
                            subData.fromJson<GroupCreateRes>()?.let { res ->
                                GroupOperateManager.saveGroupInfo(me, res)
                                GroupOperateManager.fetchGroupMember(
                                    me, res.groupId, !(res.isAdminQuit ?: false), {
                                        L.e(it)
                                        refreshGroupMessage(me)
                                    }) {
                                    refreshGroupMessage(me)
                                }
                            }
                        }

                        WsGroupChatAction.UPDATE_ALIAS -> {
                            subData.fromJson<GroupMemberAliasRes>()?.let { res ->
                                GroupOperateManager.saveGroupMemberAlias(me, res)
                            }
                        }

                        WsGroupChatAction.DISBAND_GROUP -> {
                            subData.fromJson<GroupDisbandRes>()?.let { res ->
                                GroupOperateManager.saveGroupDisband(res)
                            }
                        }

                        WsGroupChatAction.APPLY_OWNER -> {
                            subData.fromJson<List<GroupOwnerTransferRes>>()?.let { res ->
                                CoroutineEventBus.tryPostSticky(
                                    GroupOwnerTransferEvent(
                                        GroupOwnerTransferCache.addCache(res)
                                    )
                                )
                            }
                        }

                        WsGroupChatAction.CHANGE_OWNER -> {
                            subData.fromJson<GroupCreateRes>()?.let { res ->
                                GroupOperateManager.saveGroupInfo(me, res)
                                GroupOperateManager.fetchGroupMember(
                                    me, res.groupId, true, {
                                        refreshGroupMessage(me)
                                    }) {
                                    refreshGroupMessage(me)
                                }
                            }
                        }

                        WsGroupChatAction.UPDATE_APPLY_INFO -> {
                            saveApplyInfo(subData)
                        }

                        WsGroupChatAction.UPDATE_APPLY_INFO_LIST -> {
                            GroupApplyInfoRepo.instance.clearAll()
                            saveApplyInfo(subData)
                        }

                        WsGroupChatAction.GENKEY_UPDATE -> {
                            subData.fromJson<GroupCreateRes>()?.let { res ->
                                GroupOperateManager.saveGroupInfo(me, res)
                            }
                        }

                        WsGroupChatAction.GROUP_NOTIFICATION -> {
                            subData.fromJson<GroupChatNotification>()?.let { res ->
                                CoroutineEventBus.tryPostSticky(GroupOwnerTransferUnreadEvent(res.unreadCount))
                            }
                        }
                    }
                }

                WsCategory.CHANNEL.type -> {
                    val rootData =
                        EncryptUtils.wsDecryptData(root.optString("encrypt_key", ""), root)
                    val action = WsChannelChatAction.getAction(rootData.optString("action"))
                    val subData = rootData.optJSONObject("data")?.toString() ?: ""
                    when (action) {
                        WsChannelChatAction.CREATE_CHANNEL -> {
                            subData.fromJson<CreateChannelResponse>()?.let { res ->
                                ChannelManager.saveChannelMetadata(res.metadata)
                                ChannelManager.saveChannelMember(res.memberList)
                                val u = UserManager.getCurrentUserProfile() ?: return
                                ChannelManager.fetchChannelMessageByAfter(u, res.metadata.channelId)
                            }
                        }

                        WsChannelChatAction.ADD_MEMBER, WsChannelChatAction.MEMBER_JOIN -> {
                            subData.fromJson<CreateChannelResponse>()?.let { res ->
                                ChannelManager.saveChannelMetadata(res.metadata)
                                ChannelManager.saveChannelMember(res.memberList)
                                val u = UserManager.getCurrentUserProfile() ?: return
                                ChannelManager.fetchChannelMessageByAfter(u, res.metadata.channelId)
                                if (action == WsChannelChatAction.MEMBER_JOIN) {
                                    res.memberList?.forEach { i ->
                                        if (i.isHidden && i.pubkey == u.pubkey) {
                                            generateLocalHiddeJoinMessage(
                                                i.channelId, i.updatedAt.timestampSec()
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        WsChannelChatAction.UPDATE_METADATA -> {
                            subData.fromJson<CreateChannelResponse>()?.let { res ->
                                ChannelManager.saveChannelMetadata(res.metadata)
                                // After channel info is updated, channel members' permissions may change
                                ChannelManager.updateChannelManagers(
                                    res.metadata.channelId, res.memberList
                                )
                                if (!res.metadata.disbanded) {
                                    ConversationRoomRepo.instance.updateChatting(
                                        res.metadata.channelId,
                                        true
                                    )
                                }
                            }
                        }

                        WsChannelChatAction.REMOVE_MEMBER -> {
                            val u = UserManager.getCurrentUserProfile() ?: return
                            subData.fromJson<RemoveChannelMember>()?.let { res ->
                                ChannelManager.removeChannelMemberByMe(
                                    res.channelId,
                                    u,
                                    res.member?.updatedAt?.timestampSec() ?: MossSDK.getTimestamp(),
                                    GroupNotificationType.CHANNEL_MEMBER_REMOVED_SELF
                                )
                            }
                        }

                        WsChannelChatAction.UPDATE_MEMBER -> {
                            subData.fromJson<UpdateChannelMembers>()?.let { res ->
                                ChannelManager.saveChannelMember(res.memberList)
                            }
                        }

                        WsChannelChatAction.MEMBER_QUIT -> {
                            val u = UserManager.getCurrentUserProfile() ?: return
                            subData.fromJson<RemoveChannelMember>()?.let { res ->
                                ChannelManager.removeChannelMemberByMe(
                                    res.channelId,
                                    u,
                                    res.member?.updatedAt?.timestampSec() ?: MossSDK.getTimestamp(),
                                    GroupNotificationType.CHANNEL_MEMBER_LEFT
                                )
                            }
                        }

                        WsChannelChatAction.ADD_BLOCK -> {
                            subData.fromJson<RemoveChannelMember>()?.let { res ->
                                val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return
                                ChannelManager.blockChannelMember(res.channelId, mpk)
                            }
                        }

                        WsChannelChatAction.TRANSFER_OWNER -> {
                            subData.fromJson<ChannelOwnerTransferRes>()?.let { res ->
                                CoroutineEventBus.tryPostSticky(
                                    ChannelOwnerTransferEvent(
                                        ChannelOwnerTransferCache.addCache(listOf(res))
                                    )
                                )
                            }
                        }

                        WsChannelChatAction.CHANNEL_NOTIFICATION -> {
                            subData.fromJson<GroupChatNotification>()?.let { res ->
                                CoroutineEventBus.tryPostSticky(ChannelOwnerTransferUnreadEvent(res.unreadCount))
                            }
                        }

                        null -> {
                            L.e("unknown channel action: ${rootData.optString("action")}")
                        }
                    }
                }
            }
        }
    }

    private fun refreshGroupMessage(me: User) {
        refreshSendReq(MossSDK.getTimestamp() - 60, me)
    }

    private fun parseGroupData(action: WsGroupChatAction?, rootData: JSONObject): String {
        return if (action == WsGroupChatAction.APPLY_OWNER) {
            rootData.getJSONArray("data").toString()
        } else {
            rootData.getJSONObject("data").toString()
        }
    }

    private fun saveApplyInfo(data: String) {
        // Iterate over the pushed groupIds: update if present, insert otherwise
        data.fromJson<Map<String, WsGroupApplyItem>>()?.forEach { (groupId, item) ->
            val groupApplyInfo = GroupApplyInfo().apply {
                this.id = groupId
                this.latestApplyAt = TimeUtils.millisToSeconds(item.latestApplyAt)
                this.pendingCount = item.pendingCount
            }
            GroupApplyInfoRepo.instance.createOrUpdate(groupApplyInfo)
        }
    }

    override fun onCreate(app: Application) {
        WsResultManager.addListener(wsResultListener)
        // Conversation media paging needed by the grid aggregation page: the loader uses conversation DTO conversion, so it can only be assembled in this module.
        // It is installed here instead of at each entry because entries such as the search page don't go through the preview page and have no other opportunity.
        ImagePreviewManager.installHistoryLoader(ConversationUtils.mediaHistoryLoader)
    }

    override fun onDestroy() {
        WsResultManager.removeListener(wsResultListener)
    }
}