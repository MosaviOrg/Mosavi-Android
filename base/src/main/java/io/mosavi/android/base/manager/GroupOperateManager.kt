package io.mosavi.android.base.manager

import io.mosavi.android.base.R
import io.mosavi.android.base.cache.GroupOwnerTransferCache
import io.mosavi.android.base.data.GroupRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.dto.TaskStatus
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.GroupBatchReq
import io.mosavi.android.sdk.model.req.GroupCreateReq
import io.mosavi.android.sdk.model.req.GroupDisbandReq
import io.mosavi.android.sdk.model.req.GroupGenkeyLatestReq
import io.mosavi.android.sdk.model.req.GroupGenkeyReqItem
import io.mosavi.android.sdk.model.req.GroupMemberAddMemberReq
import io.mosavi.android.sdk.model.req.GroupMemberAliasReq
import io.mosavi.android.sdk.model.req.GroupMemberLatestReq
import io.mosavi.android.sdk.model.req.GroupMemberQuitReq
import io.mosavi.android.sdk.model.req.GroupMemberReqItem
import io.mosavi.android.sdk.model.req.GroupMemberUpdateReq
import io.mosavi.android.sdk.model.req.GroupMemberUpdateTask
import io.mosavi.android.sdk.model.req.GroupMetaDataContentReq
import io.mosavi.android.sdk.model.req.GroupMetadataLatestReq
import io.mosavi.android.sdk.model.req.GroupMetadataMemberChange
import io.mosavi.android.sdk.model.req.GroupMetadataUpdateReq
import io.mosavi.android.sdk.model.req.GroupOwnerTransferActionReq
import io.mosavi.android.sdk.model.req.GroupOwnerTransferApplyReq
import io.mosavi.android.sdk.model.req.GroupOwnerTransferReq
import io.mosavi.android.sdk.model.req.GroupSyncDataReq
import io.mosavi.android.sdk.model.req.MemberGenKey
import io.mosavi.android.sdk.model.req.MemberGenKeyAction
import io.mosavi.android.sdk.model.req.ModifyGroupAdminsReq
import io.mosavi.android.sdk.model.req.UnUpgradeGroupItemReq
import io.mosavi.android.sdk.model.req.UpgradeGroupReq
import io.mosavi.android.sdk.model.req.VersionNumberReq
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.res.GroupCreateRes
import io.mosavi.android.sdk.model.res.GroupDisbandRes
import io.mosavi.android.sdk.model.res.GroupGenkeyResItem
import io.mosavi.android.sdk.model.res.GroupMemberAction
import io.mosavi.android.sdk.model.res.GroupMemberAliasRes
import io.mosavi.android.sdk.model.res.GroupMemberResItem
import io.mosavi.android.sdk.model.res.GroupMemberResRole
import io.mosavi.android.sdk.model.res.GroupMemberStatus
import io.mosavi.android.sdk.model.res.GroupMetaDataContentRes
import io.mosavi.android.sdk.model.res.GroupMetadataResItem
import io.mosavi.android.sdk.model.res.GroupVersion
import io.mosavi.android.sdk.model.res.ModifyGroupAdminRes
import io.mosavi.android.sdk.model.res.UnUpgradeGroupResItem
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.BurnData
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.CreateGroup
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupAdminsModifyType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.Tag
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.TasksRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toHexString
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.conversation.ConversationCallService
import com.xiaojinzi.component.impl.service.service
import fr.acinq.secp256k1.Hex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Handles group-related operations
 * Creating groups, adding members, removing members, transferring ownership, adding admins, disbanding groups, etc.
 */
object GroupOperateManager {

    /**
     * Creates a group
     * @param groupName name
     * @param picture avatar
     * @param pubkeys member list
     * @param isReview whether approval is required
     * @param onGroupIdCb callback when the groupId is generated
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun createGroup(
        viewModelScope: CoroutineScope,
        groupName: String,
        picture: String?,
        pubkeys: Array<String>,
        isReview: Boolean,
        onGroupIdCb: (String) -> Unit,
        errorCb: (UiError) -> Unit,
        successCb: (String) -> Unit
    ) {
        val events = mutableListOf<String>()
        val me = UserManager.getCurrentUserProfile() ?: return
        viewModelScope.launch {
            val meKeys = Keys(me.pubkey, me.secretKey)
            val seed = KeyUtils.generateKeys().privkey
            val groupKeys = KeyUtils.generateKeys()
            val pks = pubkeys.toMutableList()
            pks.remove(meKeys.pubkey)
            pks.add(meKeys.pubkey)
            val time = MossSDK.getTimestamp()
            val groupId = Sha256Utils.digest((meKeys.pubkey + seed).toByteArray()).toHexString()
            onGroupIdCb.invoke(groupId)
            val createMsgPair = Event.createGroupMessage(
                groupId, groupKeys.pubkey, MessageType.GROUP_NOTIFICATION, GroupNotification(
                    GroupNotificationType.CREATE.value,
                    GroupNotificationInfo(founder = me.getShowName(), groupName = groupName)
                ).toJson(), meKeys, createdAt = time
            )
            events.add(Event.createGiftWarp(groupKeys.pubkey, createMsgPair, time).toJson())
            val firstUserName = UserMetadataRepo.instance.safeQuery(pks.getOrNull(0))?.getRealName()
            val invitePair = Event.createGroupMessage(
                groupId, groupKeys.pubkey, MessageType.GROUP_NOTIFICATION, GroupNotification(
                    GroupNotificationType.ADD.value, GroupNotificationInfo(
                        founder = me.getShowName(),
                        username = firstUserName ?: "",
                        pubkeys = pks.toList()
                    )
                ).toJson(), meKeys, createdAt = time + 1
            )
            events.add(Event.createGiftWarp(groupKeys.pubkey, invitePair, time).toJson())

            val membersGenKeys = mutableListOf<MemberGenKey>()
            pks.forEach {
                val k = MemberGenKey(it)
                k.genEncryptKey(groupKeys.privkey, meKeys.privkey)
                membersGenKeys.add(k)
            }
            val groupMetadata = GroupMetaDataContentReq(isReview, groupKeys.pubkey)
            groupMetadata.genName(groupName, groupKeys.privkey)
            groupMetadata.genPicture(picture, groupKeys.privkey)
            val clientEncryptedGenkey = if (isReview) {
                null
            } else {
                Nip44v2.encrypt(groupKeys.privkey, me.secretKey, MossSDK.groupPubKey)

            }
            groupMetadata.encryptedGenkeyWithClientKey = clientEncryptedGenkey
            val req = GroupCreateReq(seed, groupKeys.pubkey, membersGenKeys, groupMetadata, events)

            GroupRepository.createGroup(req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                saveGroupInfo(me, it, true, events, {
                    errorCb.invoke(DBError.DBError())
                }) {
                    DBHelper.runInQueue {
                        successCb.invoke(groupId)
                    }
                }
            }
        }
    }

    /**
     * Saves the result of creating a group or adding / removing members
     * @param data group creation result
     * @param isAddMember whether members were added. true: create group and add members, false: remove members, null: don't process memberlist data
     * @param events list of events to save
     */
    fun saveGroupInfo(
        me: User,
        data: GroupCreateRes,
        isAddMember: Boolean? = null,
        events: List<String>? = null,
        errorCb: (() -> Unit)? = null,
        onSuccess: (() -> Unit)? = null
    ) {
        // Save genkey
        val gk = GroupKey()
        gk.id = data.groupId
        gk.genkeyVer = data.versionNumber.genkeyVer
        val genkey = data.genkey
        val genPrikey = if (genkey != null) {
            val keys = decryptEncryptedKey(
                me.pubkey, genkey.encryptedKey, me.secretKey, genkey.encryptPubkey
            )
            val genPrikey = keys?.privkey
            if (genPrikey != null) {
                gk.privkey = keys.privkey
                gk.pubkey = KeyUtils.derivePubkey(keys.privkey)
                GroupKeyRepo.instance.create(gk)
            } else {
                L.e("Failed to decrypt group gen private key")
                errorCb?.invoke()
                return
            }
            genPrikey
        } else {
            data.metadata?.let { meta ->
                GroupKeyRepo.instance.queryNormalKeyByPubKeySync(meta.metadataEncryptPubkey)?.privkey
            }
        }
        events?.let {
            saveGroupEvents(me, events, if (isAddMember == false) null else gk)
        }
        // Save group metadata
        val owner = data.owner
        val groupId = data.groupId
        if (genPrikey != null) {
            data.metadata?.let { meta ->
                saveGroupMetadata(
                    me, groupId, genPrikey, owner, data.versionNumber, meta
                )
            }
        }
        if (isAddMember != null) {
            // Save members
            if (isAddMember) {
                // Add members
                data.memberList?.forEach { m ->
                    val gmb = GroupMember().apply {
                        id = groupId
                        pubkey = m.pubkey
                        orderIndex = m.sortId
                        memberVer = data.versionNumber.memberVer
                        role = if (m.pubkey == owner) {
                            GroupMemberRole.OWNER.value
                        } else {
                            GroupMemberRole.NORMAL.value
                        }
                    }
                    GroupMemberRepo.instance.createOrUpdate(gmb)
                }
                GroupMemberRepo.instance.updateMemberVer(groupId, data.versionNumber.memberVer)
            } else {
                // Remove members
                data.memberList?.let { ms ->
                    GroupMemberRepo.instance.delete(groupId, ms.map { it.pubkey })
                }
                GroupMemberRepo.instance.updateMemberVer(groupId, data.versionNumber.memberVer)
            }
        }
        // Update admin permissions
        data.adminList?.forEach { m ->
            GroupMemberRepo.instance.updateRole(
                groupId, m, GroupMemberRole.ADMIN.value, data.versionNumber.memberVer
            )
        }
        data.memberList?.let { ms ->
            fetchProfileByPubkeys(ms.map { it.pubkey })
        }
        // Called after saving succeeds
        onSuccess?.invoke()
    }

    /**
     * Saves group admin info; adminList is the full admin list
     */
    fun saveGroupAdmins(groupId: String, memberVer: Long, adminList: List<String>?) {
        if (adminList != null) {
            DBHelper.executeTransition({ h ->
                GroupMemberRepo.instance.updateAllAdminsToNormal(groupId, h)
                adminList.forEach { i ->
                    if (i.isBlank()) return@forEach
                    GroupMemberRepo.instance.upsertRole(
                        groupId = groupId,
                        pubkey = i,
                        role = GroupMemberRole.ADMIN.value,
                        memberVer = memberVer,
                        h = h
                    )
                }
                return@executeTransition true
            }) {
                GroupMemberRepo.instance.observer.onRoleChange(groupId)
            }
        }
    }

    /**
     * Saves chat room info
     * @param groupId group id
     * @param createdAt group metadata createdAt time
     */
    fun saveGroupRoomInfo(groupId: String, createdAt: Long?) {
        if (createdAt == null) return
        var room = ConversationRoomRepo.instance.safeQuery(groupId)
        if (room == null) {
            room = ConversationRoom().apply {
                id = groupId
                chatting = true
                isHide = false
                hideAt = 0
                this.createdAt = 0
                isMute = false
                isSticky = false
                isRead = true
                deletedMsgAt = 0
                lastReadedAt = 0
                type = ConversationRoomType.PRIVATE_GROUP.value
            }
            ConversationRoomRepo.instance.createSync(groupId, room)
        }
    }

    fun saveGroupMetadata(
        me: User,
        groupId: String,
        genPrikey: String,
        owner: String?,
        versionNumber: GroupVersion,
        metadata: GroupMetaDataContentRes,
    ) {
        val gm = GroupMetadata()
        val dbgm = GroupMetadataRepo.instance.querySync(groupId)
        // noticeTime is "when the user viewed the announcement" and is only written by viewing the announcement details; metadata sync only carries over the old value and must not set it to the announcement publish time.
        gm.noticeTime = dbgm?.noticeTime ?: 0
        dbgm?.let { i ->
            gm.saveToContacts = i.saveToContacts
            gm.onScreenNames = i.onScreenNames
            gm.remark = i.remark
            gm.mentionTime = i.mentionTime
        } ?: run {
            gm.onScreenNames = true
        }
        gm.id = groupId
        val name = metadata.getName(genPrikey)
        if (name != null) {
            gm.name = name
            gm.metadataVer = versionNumber.metadataVer
        } else {
            gm.metadataVer = dbgm?.metadataVer ?: 0
        }
        val nt = metadata.getNotice(genPrikey)
        if (nt != null) {
            gm.notice = nt
        } else {
            gm.notice = dbgm?.notice
        }
        val picture = metadata.getPicture(genPrikey)
        if (picture != null) {
            gm.picture = picture
        } else {
            gm.picture = dbgm?.picture
        }
        gm.createdAt = metadata.createdAt
        gm.requireReview = metadata.requireReview
        gm.disbanded = metadata.disbanded
        gm.version = metadata.version
        gm.encryptedMetadata = metadata.encryptedMetadata?.toJson()
        gm.encryptPubkey = metadata.metadataEncryptPubkey
        GroupMetadataRepo.instance.createOrUpdate(gm)
        metadata.burnAfterRead?.let { burnConfig ->
            val conversationRoomMetadata = ConversationRoomMetadata()
            conversationRoomMetadata.id = groupId
            conversationRoomMetadata.barType = burnConfig.type
            conversationRoomMetadata.barTTL = burnConfig.ttl
            conversationRoomMetadata.barCreatedAt = metadata.createdAt
            ConversationRoomMetadataRepo.instance.createOrUpdate(conversationRoomMetadata)
        }
        // Create the chat room
        saveGroupRoomInfo(groupId, metadata.createdAt)
        // Update the group owner
        owner?.takeIf { it.isNotBlank() }?.let {
            DBHelper.executeTransition({ h ->
                GroupMemberRepo.instance.updateOwnerToNormal(groupId, h)
                GroupMemberRepo.instance.upsertRole(
                    groupId = groupId,
                    pubkey = it,
                    role = GroupMemberRole.OWNER.value,
                    memberVer = versionNumber.memberVer,
                    h = h
                )
                return@executeTransition true
            }) {
                GroupMemberRepo.instance.observer.onRoleChange(groupId)
            }
        }
    }


    /**
     * Changes group admins
     * @param groupId group id
     * @param adminPubkeys admins to change
     * @param modifyType change type
     * @param errorCb error callback
     */
    fun modifyGroupAdmins(
        viewModelScope: CoroutineScope,
        groupId: String,
        adminPubkeys: Array<String>,
        modifyType: GroupAdminsModifyType,
        successCb: () -> Unit,
        errorCb: (UiError) -> Unit
    ) {
        val me = UserManager.getCurrentUserProfile() ?: return
        val genPubkey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey ?: return
        val meKeys = Keys(me.pubkey, me.secretKey)
        val events = mutableListOf<String>()
        val owner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey
        val ownerName = UserMetadataRepo.instance.safeQuery(owner)?.getRealName()
        val adminNames = mutableListOf<String>()
        adminPubkeys.forEach { adminPubkey ->
            UserMetadataRepo.instance.safeQuery(adminPubkey)?.let { member ->
                adminNames.add(member.getRealName())
            }
        }
        val groupNotificationInfo = GroupNotificationInfo(
            ownerName = ownerName, adminNames = adminNames, adminPubkeys = adminPubkeys.toList()
        )
        val modifyPair = if (modifyType == GroupAdminsModifyType.ADD) {
            Event.createGroupMessage(
                groupId, genPubkey, MessageType.GROUP_NOTIFICATION,
                GroupNotification(
                    GroupNotificationType.ADD_ADMIN.value, groupNotificationInfo
                ).toJson(),
                meKeys,
            )
        } else {
            Event.createGroupMessage(
                groupId, genPubkey, MessageType.GROUP_NOTIFICATION,
                GroupNotification(
                    GroupNotificationType.REMOVE_ADMIN.value, groupNotificationInfo
                ).toJson(),
                meKeys,
            )
        }
        events.add(Event.createGiftWarp(genPubkey, modifyPair).toJson())

        val groupVerInfo = GroupMetadataRepo.instance.queryVersions(groupId)
        val req = ModifyGroupAdminsReq(groupVerInfo, adminPubkeys.toList(), events)
        viewModelScope.launch {
            GroupRepository.modifyGroupAdmins(groupId, req, modifyType).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { result ->
                saveModifyGroupAdminsResult(result, modifyType)
                successCb.invoke()
            }
        }
    }

    /**
     * Saves the result of changing group admins
     */
    fun saveModifyGroupAdminsResult(
        result: ModifyGroupAdminRes, modifyType: GroupAdminsModifyType
    ) {
        result.adminList.forEach { pubkey ->
            if (modifyType == GroupAdminsModifyType.ADD) {
                GroupMemberRepo.instance.updateRole(
                    result.groupId, pubkey, GroupMemberRole.ADMIN.value
                )
            } else {
                GroupMemberRepo.instance.updateRole(
                    result.groupId, pubkey, GroupMemberRole.NORMAL.value
                )
            }
        }
        GroupMetadataRepo.instance.updateGroupMetadataVer(
            result.groupId, result.versionNumber.metadataVer
        )
    }

    /**
     * Gets a user's profile; this method can't update, only fetch data not already in the database
     */
    fun fetchProfileByPubkeys(
        pubkeys: List<String>, errorCb: ((UiError) -> Unit)? = null, successCb: (() -> Unit)? = null
    ) {
        DBOperatorManager.updateUserProfile(pubkeys, false, errorCb, successCb)
    }

    /**
     * Updates the group name and avatar
     * @param groupId group id
     * @param name group name
     * @param picture group avatar
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun updateGroupNameOrPicture(
        viewModelScope: CoroutineScope,
        groupId: String,
        name: String?,
        picture: String?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val me = UserManager.getCurrentUserProfile()
        if (me == null) {
            errorCb.invoke(ApiError.NetworkError())
            return
        } else {
            viewModelScope.launch {
                val events = mutableListOf<String>()
                val oriName = GroupMetadataRepo.instance.querySync(groupId)?.name
                val genPubkey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey
                var finalName: String? = null
                if (oriName != name) {
                    genPubkey?.let { pk ->
                        val meKeys = Keys(me.pubkey, me.secretKey)
                        val renamePair = Event.createGroupMessage(
                            groupId, pk, MessageType.GROUP_NOTIFICATION, GroupNotification(
                                GroupNotificationType.RENAME.value,
                                GroupNotificationInfo(founder = me.getShowName(), groupName = name)
                            ).toJson(), meKeys
                        )
                        events.add(Event.createGiftWarp(pk, renamePair).toJson())
                    }
                    finalName = name
                }
                updateGroupMetadata(
                    viewModelScope,
                    groupId,
                    me,
                    events,
                    finalName,
                    picture,
                    null,
                    null,
                    null,
                    errorCb,
                    successCb
                )
            }
        }
    }

    /**
     * Updates the group announcement
     * @param groupId group id
     * @param notice group announcement
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun updateGroupNotice(
        viewModelScope: CoroutineScope,
        groupId: String,
        notice: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val me = UserManager.getCurrentUserProfile()
        if (me == null) {
            errorCb.invoke(ApiError.NetworkError())
            return
        } else {
            viewModelScope.launch {
                val events = mutableListOf<String>()
                val gn = GroupNotice(
                    me.pubkey, notice, MossSDK.getTimestamp()
                )
                val meKeys = Keys(me.pubkey, me.secretKey)
                if (notice.isNotEmpty()) {
                    GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey?.let { nk ->
                        val ttl = ConversationRoomMetadataRepo.instance.query(groupId)?.barTTL
                        var burnData: BurnData? = null
                        ttl?.let {
                            if (ttl > 0) {
                                burnData = BurnData(ttl = ttl)
                            }
                        }
                        val triple = Event.createGroupMessageByOriginEvent(
                            groupId,
                            nk,
                            MessageType.TEXT,
                            "[${getStr(R.string.message_tag_alarm_group_notice)}]\n$notice",
                            meKeys,
                            null,
                            burnData
                        )
                        val keys = KeyUtils.generateKeys()
                        val event = Event.createGiftWarp(
                            nk, triple.first, triple.third, keys, burnData
                        )
                        GroupMessageExtensionRepo.instance.create(GroupMessageExtension().apply {
                            rumorId = triple.second.id
                            giftWrapperId = event.id
                            wrapperPrivateKey = keys.privkey
                        })
                        RelaySubscribeManager.addGroupMessageEvent(event, triple.second)
                        events.add(event.toJson())
                    }
                }
                updateGroupMetadata(
                    viewModelScope, groupId, me, events, null, null, if (notice.isNotEmpty()) {
                        gn.toJson()
                    } else "", null, null, errorCb, successCb
                )
            }
        }
    }

    /**
     * Updates whether the group requires approval
     * @param groupId group id
     * @param requireReview whether approval is required
     */
    fun updateGroupRequireReview(
        viewModelScope: CoroutineScope,
        groupId: String,
        requireReview: Boolean,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val me = UserManager.getCurrentUserProfile()
        if (me == null) {
            errorCb.invoke(ApiError.NetworkError())
            return
        } else {
            updateGroupMetadata(
                viewModelScope,
                groupId,
                me,
                emptyList(),
                null,
                null,
                null,
                null,
                requireReview,
                errorCb,
                successCb
            )
        }
    }

    /**
     * Updates the group's self-destruct setting
     * @param groupId group id
     * @param burnAfterRead self-destruct config
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun updateRoomBurnConfig(
        viewModelScope: CoroutineScope,
        groupId: String,
        burnAfterRead: BurnTTLConfig,
        events: List<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val me = UserManager.getCurrentUserProfile()
        if (me == null) {
            errorCb.invoke(ApiError.NetworkError())
            return
        } else {
            viewModelScope.launch {
                updateGroupMetadata(
                    viewModelScope,
                    groupId,
                    me,
                    events,
                    null,
                    null,
                    null,
                    burnAfterRead,
                    null,
                    errorCb,
                    successCb
                )
            }
        }
    }

    private fun updateGroupMetadata(
        viewModelScope: CoroutineScope,
        groupId: String,
        me: User,
        events: List<String>,
        name: String?,
        picture: String?,
        notice: String?,
        burnAfterRead: BurnTTLConfig?,
        requireReview: Boolean?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        viewModelScope.launch {
            val version = GroupMetadataRepo.instance.queryVersions(groupId)
            val genKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)
            val data = GroupMetadataUpdateReq(version, genKey?.pubkey ?: "", events)
            if (name != null) {
                data.genName(name, genKey?.privkey)
            }
            if (picture != null) {
                data.genPicture(picture, genKey?.privkey)
            }
            if (notice != null) {
                data.genNotice(notice, genKey?.privkey)
            }
            if (burnAfterRead != null) {
                data.burnAfterRead = burnAfterRead
            }
            if (requireReview != null) {
                val clientEncryptedGenkey = if (requireReview) {
                    null
                } else {
                    genKey?.privkey?.let { pk ->
                        Nip44v2.encrypt(pk, me.secretKey, MossSDK.groupPubKey)
                    }
                }
                data.requireReview = requireReview
                data.encryptedGenkeyWithClientKey = clientEncryptedGenkey
            }
            val owner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey ?: ""
            GroupRepository.updateGroupMeta(groupId, data).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                val genPrikey = genKey?.privkey
                if (genPrikey != null) {
                    saveGroupMetadata(
                        me, groupId, genPrikey, owner, res.versionNumber, res.metadata
                    )
                    saveGroupEvents(me, events, genKey)
                }
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * Transfers group ownership
     * @param groupId group id
     * @param pubkey pubkey to transfer to
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun transferGroupOwner(
        scope: CoroutineScope,
        me: User?,
        groupId: String?,
        pubkey: String?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            if (groupId == null || pubkey == null || me == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val vn = GroupMetadataRepo.instance.queryVersions(groupId)
            val time = MossSDK.getTimestamp() * 1000
            val action = "GROUP_OWNER_PUBKEY"
            val prefix = "${action.length}$action"
            val groupIdPre = "${groupId.length}$groupId"
            val newOwnerPubkey = "${pubkey.length}$pubkey"
            val createdAt = "${time.toString().length}$time"
            val payload = "$prefix|$groupIdPre$newOwnerPubkey$createdAt"
            val message = Sha256Utils.digest(payload.toByteArray())
            val sig = SchnorrUtils.sign(
                message, Hex.decode(me.secretKey)
            ).toHexString()
            val req = GroupOwnerTransferReq(vn, pubkey, sig, time)
            GroupRepository.groupOwnerTransfer(groupId, req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                GroupOwnerTransferCache.addCache(listOf(it))
                successCb.invoke()
            }
        }
    }

    /**
     * Accepts / rejects / cancels a group ownership transfer
     */
    fun transferApplyGroupOwner(
        scope: CoroutineScope,
        me: User?,
        groupId: String?,
        applyId: String?,
        action: GroupOwnerTransferActionReq,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            if (groupId == null || applyId == null || me == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val vn = GroupMetadataRepo.instance.queryVersions(groupId)
            val pubkeys = GroupMemberRepo.instance.queryMembers(groupId)?.mapNotNull { it.pubkey }
            val req = GroupOwnerTransferApplyReq(vn, action.action)
            val oldGroupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)
            val oldGenPubkey = oldGroupKey?.pubkey ?: run {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val oldGenPrikey = oldGroupKey.privkey ?: run {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val oldGenKeys = Keys(oldGenPubkey, oldGenPrikey)
            val meKeys = Keys(me.pubkey, me.secretKey)
            if (action == GroupOwnerTransferActionReq.ACCEPT) {
                val groupKeys = KeyUtils.generateKeys()
                req.genPubkey = groupKeys.pubkey
                val memberGenkeyList = mutableListOf<MemberGenKey>()
                pubkeys?.forEach { i ->
                    val k = MemberGenKey(i)
                    k.genEncryptKey(groupKeys.privkey, meKeys.privkey)
                    memberGenkeyList.add(k)
                }
                req.memberGenkeyList = memberGenkeyList
                val info = GroupNotificationInfo(
                    newOwnerPubkey = me.pubkey, newOwnerName = me.getShowName()
                )
                val events = mutableListOf<String>()
                val changePair = Event.createGroupMessage(
                    groupId, groupKeys.pubkey, MessageType.GROUP_NOTIFICATION,
                    GroupNotification(
                        GroupNotificationType.CHANGE_OWNER.value, info
                    ).toJson(),
                    meKeys,
                )
                events.add(Event.createGiftWarp(groupKeys.pubkey, changePair).toJson())
                req.eventList = events
                req.metadata = genGroupMetadata(me, groupId, oldGenKeys, groupKeys)
            }
            GroupRepository.groupOwnerTransferApply(groupId, applyId, req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                if (res.groupId.isNullOrEmpty()) {
                    // Not accepted
                } else {
                    val vm = res.versionNumber
                    val owner = res.owner
                    val metadata = res.metadata
                    val genkey = res.genkey
                    if (vm != null && owner != null && metadata != null && genkey != null) {
                        val data = GroupCreateRes(vm, groupId, owner, metadata, null, null, genkey)
                        saveGroupInfo(me, data)
                    }
                }
                CoroutineEventBus.tryPostSticky(
                    GroupOwnerTransferEvent(
                        GroupOwnerTransferCache.changeApplied(applyId)
                    )
                )
                successCb.invoke()
            }
        }
    }

    /**
     * Admin or owner adds members
     * @param scope coroutine scope
     * @param me current user
     * @param groupId group id
     * @param pubkeys member list
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun adminAddNormalMember(
        scope: CoroutineScope,
        me: User?,
        groupId: String,
        pubkeys: List<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            if (me == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val events = mutableListOf<String>()
            val meKeys = Keys(me.pubkey, me.secretKey)
            val groupKeys = KeyUtils.generateKeys()
            val firstUserName =
                UserMetadataRepo.instance.safeQuery(pubkeys.getOrNull(0))?.getRealName()
            val invitePair = Event.createGroupMessage(
                groupId, groupKeys.pubkey, MessageType.GROUP_NOTIFICATION, GroupNotification(
                    GroupNotificationType.ADD.value, GroupNotificationInfo(
                        founder = me.getShowName(),
                        username = firstUserName ?: "",
                        pubkeys = pubkeys
                    )
                ).toJson(), meKeys
            )
            events.add(Event.createGiftWarp(groupKeys.pubkey, invitePair).toJson())
            val update = genGroupMemberUpdateReq(groupId, me, groupKeys, true, pubkeys, events)
            if (update == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            GroupRepository.adminAddMember(groupId, update).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                saveGroupInfo(me, it, true, events)
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * Admin or owner removes members
     * @param scope coroutine scope
     * @param me current user
     * @param groupId group id
     * @param pubkeys member list
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun adminRemoveMember(
        scope: CoroutineScope,
        me: User?,
        groupId: String,
        pubkeys: List<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            if (me == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            val events = mutableListOf<String>()
            val groupKeys = KeyUtils.generateKeys()
            val meKeys = Keys(me.pubkey, me.secretKey)
            val firstUserName =
                UserMetadataRepo.instance.safeQuery(pubkeys.getOrNull(0))?.getRealName()
            GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.let {
                it.pubkey?.let { pk ->
                    val removeMsgPair = Event.createGroupMessage(
                        groupId, pk, MessageType.GROUP_NOTIFICATION, GroupNotification(
                            GroupNotificationType.REMOVE.value, GroupNotificationInfo(
                                founder = me.getShowName(),
                                username = firstUserName ?: "",
                                pubkeys = pubkeys
                            )
                        ).toJson(), meKeys
                    )
                    events.add(Event.createGiftWarp(pk, removeMsgPair).toJson())
                }
            }
            val update = genGroupMemberUpdateReq(groupId, me, groupKeys, false, pubkeys, events)
            if (update == null) {
                errorCb.invoke(ApiError.NetworkError())
                return@launch
            }
            GroupRepository.adminRemoveMember(groupId, update).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                saveGroupInfo(me, it, false, events)
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * @param newGroupKeys the new group genkey
     * @param isAdd whether users are being added; also true for the full user list
     * @param addMemberPubkeys list of added users; an empty array for the full user list
     * @param events list of events
     */
    fun genGroupMemberUpdateReq(
        groupId: String,
        me: User,
        newGroupKeys: Keys,
        isAdd: Boolean,
        addMemberPubkeys: List<String>,
        events: List<String>
    ): GroupMemberUpdateReq? {
        val meKeys = Keys(me.pubkey, me.secretKey)
        val oldGroupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)
        val oldGenPrikey = oldGroupKey?.privkey
        val oldGenPubkey = oldGroupKey?.pubkey
        if (oldGenPubkey == null || oldGenPrikey == null) {
            return null
        }
        val oldGenKeys = Keys(oldGenPubkey, oldGenPrikey)
        val membersGenKeys = mutableListOf<MemberGenKey>()
        val members =
            GroupMemberRepo.instance.querySync(groupId)?.mapNotNull { it.pubkey }?.toMutableList()
                ?: mutableListOf()
        if (isAdd) {
            members.forEach {
                val k = MemberGenKey(
                    it,
                )
                k.genEncryptKey(newGroupKeys.privkey, meKeys.privkey)
                membersGenKeys.add(k)
            }
            addMemberPubkeys.forEach {
                val k = MemberGenKey(
                    it,
                )
                k.action = MemberGenKeyAction.ADD.action
                k.genEncryptKey(newGroupKeys.privkey, meKeys.privkey)
                membersGenKeys.add(k)
            }
        } else {
            members.removeAll(addMemberPubkeys)
            members.forEach {
                val k = MemberGenKey(
                    it,
                )
                k.genEncryptKey(newGroupKeys.privkey, meKeys.privkey)
                membersGenKeys.add(k)
            }
            addMemberPubkeys.forEach {
                val k = MemberGenKey(
                    it,
                )
                k.action = MemberGenKeyAction.REMOVE.action
                membersGenKeys.add(k)
            }
        }
        val metaChange = genGroupMetadata(me, groupId, oldGenKeys, newGroupKeys)
        return GroupMemberUpdateReq(
            GroupMetadataRepo.instance.queryVersions(groupId),
            newGroupKeys.pubkey,
            membersGenKeys,
            metaChange,
            events
        )
    }

    private fun genGroupMetadata(
        me: User, groupId: String, oldGenKeys: Keys, newGenKeys: Keys
    ): GroupMetadataMemberChange {
        val metadata = GroupMetadataRepo.instance.querySync(groupId)
        val oldEncryptedMetadata = metadata?.encryptedMetadata?.fromJson<List<Tag>>()
        val encryptedMetadata = mutableListOf<Tag>()
        oldEncryptedMetadata?.forEach { tag ->
            val key = tag.getOrNull(0)
            val value = tag.getOrNull(1)
            if (value != null) {
                if (value.isEmpty()) {
                    if (key != null) {
                        encryptedMetadata.add(listOf(key, ""))
                    }
                } else {
                    var decrypt = Nip44v2.decrypt(value, oldGenKeys.privkey, oldGenKeys.pubkey)
                    if (decrypt == null) {
                        decrypt = Nip44v2.decrypt(value, MossSDK.groupPrivateKey, oldGenKeys.pubkey)
                    }
                    if (decrypt == null) {
                        decrypt = Nip44v2.decrypt(value, MossSDK.groupPrivateKey, me.pubkey)
                    }
                    if (decrypt != null) {
                        val encrypt =
                            Nip44v2.encrypt(decrypt, newGenKeys.privkey, newGenKeys.pubkey)

                        if (key != null) {
                            encryptedMetadata.add(listOf(key, encrypt))
                        }
                    } else {
                        L.e("genGroupMetadata decrypt metadata failed group=$groupId ver=${metadata.metadataVer}")
                    }
                }
            }
        }
        val isReview = metadata?.requireReview ?: false
        val clientEncryptedGenkey = if (isReview) {
            null
        } else {
            Nip44v2.encrypt(newGenKeys.privkey, me.secretKey, MossSDK.groupPubKey)
        }
        return GroupMetadataMemberChange(
            encryptedMetadata,
            newGenKeys.pubkey,
            isReview,
            clientEncryptedGenkey,
        )
    }

    /**
     * A member adds members
     * @param groupId group id
     * @param pubkeys member list
     * @param errorCb error callback
     * @param successCb success callback
     */
    fun normalAddNormalMember(
        scope: CoroutineScope,
        user: User,
        groupId: String,
        pubkeys: List<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val genKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId) ?: return@launch
            val genPubkey = genKey.pubkey ?: return@launch
            val genPrikey = genKey.privkey ?: return@launch
            val meKeys = Keys(user.pubkey, user.secretKey)
            val events = mutableListOf<String>()
            val firstUserName =
                UserMetadataRepo.instance.safeQuery(pubkeys.getOrNull(0))?.getRealName()
            val invitePair = Event.createGroupMessage(
                groupId, genPubkey, MessageType.GROUP_NOTIFICATION, GroupNotification(
                    GroupNotificationType.ADD.value, GroupNotificationInfo(
                        founder = user.getShowName(),
                        username = firstUserName ?: "",
                        pubkeys = pubkeys.toList()
                    )
                ).toJson(), meKeys
            )
            events.add(Event.createGiftWarp(genPubkey, invitePair).toJson())
            val version = GroupMetadataRepo.instance.queryVersions(groupId)
            val memberKeys = mutableListOf<MemberGenKey>()
            pubkeys.forEach {
                val k = MemberGenKey(it)
                k.genEncryptKey(genPrikey, meKeys.privkey)
                memberKeys.add(k)
            }
            val req = GroupMemberAddMemberReq(version, genPubkey, memberKeys, events)
            GroupRepository.memberAddMember(groupId, req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                saveGroupEvents(user, events, genKey)
                it.memberList.forEach { i ->
                    val m = GroupMember().apply {
                        id = it.groupId
                        pubkey = i.pubkey
                        alias = ""
                        orderIndex = i.sortId
                        memberVer = it.versionNumber.memberVer
                        role = GroupMemberRole.NORMAL.value
                    }
                    GroupMemberRepo.instance.createOrUpdate(m)
                }
                GroupMemberRepo.instance.updateMemberVer(it.groupId, it.versionNumber.memberVer)
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * Called when the app switches between foreground and background
     * Fetches group-related info
     *
     * Success or failure of the three-step chain (genkey -> metadata -> members) is dispatched via
     * [RelaySubscribeManager.notifyGroupDataSynced] to
     * [io.mosavi.android.base.observer.SubscribeLifecycleListener.onGroupDataSynced],
     * giving modules that depend on local group data a hook. Failures are dispatched too: a broken chain shouldn't block its dependents.
     */
    fun onAppBecameActive(
        scope: CoroutineScope,
        user: User,
        needSyncLogin: Boolean,
        errorCb: (UiError) -> Unit,
        successCb: (MutableList<String>) -> Unit
    ) {
        // Fetch genkey
        val reqId = UUID.randomUUID().toString()
        // Three steps in series; a failure at any step triggers only that step's callback once, never a duplicate dispatch
        val onFailed: (UiError) -> Unit = {
            RelaySubscribeManager.notifyGroupDataSynced(false)
            errorCb.invoke(it)
        }
        fetchGenkeyLatest(scope, user, reqId, onFailed) { genPubkeys ->
            // Fetch metadata
            fetchGroupMetadataLatest(scope, user, reqId, onFailed) {
                // Fetch members (people and group nicknames)
                fetchGroupMemberLatest(scope, user, reqId, onFailed) {
                    RepairManager.retryGroupUpdateGenkey(user)
                    RelaySubscribeManager.notifyGroupDataSynced(true)
                    successCb.invoke(genPubkeys)
                }
            }
        }
        upgradeGroups(scope, user, {
            L.e("Legacy group upgrade failed ${it.code} ${it.message}")
        }, {
            L.i("Legacy group upgrade succeeded")
        })
    }

    private fun fetchGenkeyLatest(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        errorCb: (UiError) -> Unit,
        successCb: (MutableList<String>) -> Unit
    ) {
        scope.launch {
            val index = null
            val groupList = mutableListOf<GroupGenkeyReqItem>()
            GroupKeyRepo.instance.queryAllGroupVersions()?.let { gks ->
                gks.forEach { i ->
                    val id = i.id
                    if (id != null) {
                        groupList.add(
                            GroupGenkeyReqItem(
                                id, VersionNumberReq(i.genkeyVer, i.metadataVer, i.memberVer)
                            )
                        )

                    }
                }
            }
            // With pagination the next page starts writing before the current page; multiple coroutines addAll concurrently, so it must be thread-safe
            val genPubkeys = CopyOnWriteArrayList<String>()
            fetchGenkey(scope, user, reqId, index, groupList, genPubkeys, errorCb, {
                successCb.invoke(genPubkeys)
            })
        }
    }

    private fun fetchGenkey(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        index: String?,
        groupList: List<GroupGenkeyReqItem>?,
        genPubkeys: MutableList<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val req = GroupBatchReq(reqId, index)
            val body = GroupGenkeyLatestReq(groupList)
            GroupRepository.genkeyLatest(req, body).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                if (res.index != null) {
                    fetchGenkey(
                        scope, user, reqId, res.index, null, genPubkeys, errorCb, successCb
                    )
                    genPubkeys.addAll(saveGroupGenkey(user, res.genkeyList).map { it.pubkey })
                } else {
                    genPubkeys.addAll(saveGroupGenkey(user, res.genkeyList).map { it.pubkey })
                    DBHelper.runInQueue {
                        successCb.invoke()
                    }
                }
            }
        }
    }

    /**
     * @return the list of decrypted gen pubkeys
     */
    fun saveGroupGenkey(user: User, items: List<GroupGenkeyResItem>): List<Keys> {
        val res = mutableListOf<Keys>()
        items.forEach { i ->
            val gk = GroupKey()
            gk.id = i.groupId
            gk.genkeyVer = i.genkeyVer
            val keys =
                decryptEncryptedKey(user.pubkey, i.encryptedKey, user.secretKey, i.encryptPubkey)
            if (keys != null) {
                gk.privkey = keys.privkey
                gk.pubkey = keys.pubkey
                res.add(keys)
                GroupKeyRepo.instance.createByNotObserver(gk)
            } else {
                L.e("saveGroupGenkey decrypt genkey failed group=${i.groupId} ver=${i.genkeyVer}")
            }
        }
        return res
    }

    private fun fetchGroupMetadataLatest(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val index = null
            fetchGroupMetadata(scope, user, reqId, index, errorCb, successCb)
        }
    }

    private fun fetchGroupMetadata(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        index: String?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val req = GroupBatchReq(reqId, index)
            val body = GroupMetadataLatestReq(null)
            GroupRepository.metadataLatest(req, body).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                if (it.index != null) {
                    fetchGroupMetadata(
                        scope, user, reqId, it.index, errorCb, successCb
                    )
                    saveGroupMetadata(user, it.metadataList)
                } else {
                    saveGroupMetadata(user, it.metadataList)
                    DBHelper.runInQueue {
                        successCb.invoke()
                    }
                }
            }
        }
    }

    private fun saveGroupMetadata(user: User, items: List<GroupMetadataResItem>) {
        items.forEach { i ->
            val genPrikey =
                GroupKeyRepo.instance.queryKey(i.metadata.metadataEncryptPubkey)?.privkey ?: ""
            saveGroupMetadata(
                user,
                i.groupId,
                genPrikey,
                i.owner,
                i.versionNumber,
                i.metadata,
            )
            saveGroupAdmins(i.groupId, i.versionNumber.memberVer, i.adminList)
        }
    }

    private fun fetchGroupMemberLatest(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            fetchGroupMember(scope, user, true, reqId, null, errorCb, successCb)
        }
    }

    /**
     * Gets group member changes; automatically upgrades the group if the user is an admin or owner
     */
    private fun fetchGroupMember(
        scope: CoroutineScope,
        user: User,
        isAutoUpgradeGenkey: Boolean,
        reqId: String,
        groupList: List<GroupMemberReqItem>?,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val index = null
        // Groups whose genkey needs upgrading
        val memberCountChangedGroups = mutableSetOf<String>()
        // Rooms with member changes
        val groupVersions = mutableMapOf<String, Long>()
        fetchGroupMember(
            scope, user, reqId, index, groupList, groupVersions, memberCountChangedGroups, errorCb
        ) {
            groupVersions.forEach { (gId, ver) ->
                GroupMemberRepo.instance.updateMemberVer(gId, ver)
            }
            // Notify that genkeys were batch-inserted successfully
            GroupKeyRepo.instance.notifyBatchInsertFinish()
            DBHelper.runInQueue {
                successCb.invoke()
                if (isAutoUpgradeGenkey) {
                    adminUpdateMember(user, memberCountChangedGroups)
                }
            }
        }
    }

    /**
     * Fetches the members of the current group; automatically updates the genkey if the current user is an admin or owner
     * @param user current user
     * @param groupId group id
     * @param isAutoUpgradeGenkey whether to auto-upgrade the genkey
     */
    fun fetchGroupMember(
        user: User,
        groupId: String,
        isAutoUpgradeGenkey: Boolean,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val vn = GroupMetadataRepo.instance.queryVersions(groupId)
        val groupList = listOf(
            GroupMemberReqItem(
                groupId, vn
            )
        )
        fetchGroupMember(
            CoroutineScope(Dispatchers.IO),
            user,
            isAutoUpgradeGenkey,
            UUID.randomUUID().toString(),
            groupList,
            {
                errorCb.invoke(it)
                L.e("group $groupId member fetch error")
            },
            {
                successCb.invoke()
                L.i("group $groupId member fetch success")
            })
    }

    /**
     * Fetches the members of the current group at the given version; automatically updates the genkey if the current user is an admin or owner
     * @param user current user
     * @param groupId group id
     * @param isAutoUpgradeGenkey whether to auto-upgrade the genkey
     */
    fun fetchTargetVersionGroupMember(
        user: User,
        groupId: String,
        version: VersionNumberReq,
        isAutoUpgradeGenkey: Boolean,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        val groupList = listOf(GroupMemberReqItem(groupId, version))
        fetchGroupMember(
            CoroutineScope(Dispatchers.IO),
            user,
            isAutoUpgradeGenkey,
            UUID.randomUUID().toString(),
            groupList,
            {
                errorCb.invoke(it)
                L.e("group $groupId member fetch error")
            },
            {
                successCb.invoke()
                L.i("group $groupId member fetch success")
            })
    }

    /**
     * An admin issues a new genkey, equivalent to a full update
     */
    private fun adminUpdateMember(me: User, groupIds: Set<String>) {
        val gIds = mutableListOf<String>()
        groupIds.forEach { i ->
            val gm = GroupMemberRepo.instance.querySync(i, me.pubkey)
            if (gm?.role == GroupMemberRole.OWNER.value || gm?.role == GroupMemberRole.ADMIN.value) {
                gIds.add(i)
            }
        }
        CoroutineScope(Dispatchers.IO).launch {
            upgradeGenkey(me, gIds, 0)
        }
    }

    /**
     * Admin or owner upgrades the genkey
     */
    private suspend fun upgradeGenkey(me: User, groupIds: List<String>, position: Int) {
        val groupId = groupIds.getOrNull(position)
        if (groupId == null) {
            L.i("Admin or owner passive genkey upgrade done, upgradeGenkey")
        } else {
            L.i("Admin or owner passive genkey upgrade in progress $groupId")
            val groupKeys = KeyUtils.generateKeys()
            genGroupMemberUpdateReq(
                groupId, me, groupKeys, true, emptyList(), listOf()
            )?.let { req ->
                val gt = GroupMemberUpdateTask(groupId, req)
                groupGenkeyUpgrade(me, groupId, req, {
                    L.e("Admin or owner passive genkey upgrade failed $groupId")
                    TasksRepo.instance.create(Tasks().apply {
                        type = TaskType.GROUP_GENKEY_UPGRADE.type
                        status = TaskStatus.PENDING.status
                        params = gt.toJson()
                        createdAt = System.currentTimeMillis()
                    })
                }) {
                    DBHelper.runInQueue {
                        CoroutineScope(Dispatchers.IO).launch {
                            upgradeGenkey(me, groupIds, position + 1)
                        }
                    }
                }
            }
        }
    }

    suspend fun groupGenkeyUpgrade(
        me: User,
        groupId: String,
        req: GroupMemberUpdateReq,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        req.metadata.requireReview = null
        GroupRepository.groupGenkeyUpgrade(groupId, req).catchApiHttpException {
            L.e(it)
            errorCb.invoke(ApiError.convert(it))
        }.collect { res ->
            saveGroupInfo(me, res, true, null, {
                L.e("Admin or owner passive genkey upgrade failed $groupId")
                errorCb.invoke(DBError.DBError())
            }, {
                successCb.invoke()
                L.i("Admin or owner passive genkey upgrade succeeded $groupId")
            })
        }
    }

    private fun fetchGroupMember(
        scope: CoroutineScope,
        user: User,
        reqId: String,
        index: String?,
        groupList: List<GroupMemberReqItem>?,
        groupVersions: MutableMap<String, Long>,
        memberCountChangedGroups: MutableSet<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val req = GroupBatchReq(reqId, index)
            val body = GroupMemberLatestReq(groupList)
            GroupRepository.memberLatest(req, body).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                if (it.index != null) {
                    fetchGroupMember(
                        scope,
                        user,
                        reqId,
                        it.index,
                        null,
                        groupVersions,
                        memberCountChangedGroups,
                        errorCb,
                        successCb
                    )
                    saveGroupMember(user, it.memberList, groupVersions, memberCountChangedGroups)
                } else {
                    saveGroupMember(user, it.memberList, groupVersions, memberCountChangedGroups)
                    DBHelper.runInQueue {
                        successCb.invoke()
                    }
                }
            }
        }
    }

    /**
     * Saves group users
     * @param user current user
     * @param memberChangeList list of group user changes
     * @param groupVersions group versions
     * @param groups groups with members not yet acknowledged
     */
    fun saveGroupMember(
        user: User,
        memberChangeList: List<GroupMemberResItem>,
        groupVersions: MutableMap<String, Long>,
        groups: MutableSet<String>,
    ) {
        val joinList = ArrayList<GroupMember>()
        memberChangeList.forEach { i ->
            val action = GroupMemberAction.getAction(i.action)
            val role = when (GroupMemberResRole.getRole(i.role)) {
                GroupMemberResRole.ADMIN -> {
                    GroupMemberRole.ADMIN.value
                }

                GroupMemberResRole.OWNER -> {
                    GroupMemberRole.OWNER.value
                }

                null -> {
                    GroupMemberRole.NORMAL.value
                }
            }
            val m = GroupMember().apply {
                id = i.groupId
                pubkey = i.pubkey
                memberVer = i.memberVer
                this.role = role
                groupVersions[i.groupId] = i.memberVer
            }
            when (action) {

                null -> {

                }

                GroupMemberAction.JOIN -> {
                    m.apply {
                        alias = i.alias
                        orderIndex = i.sortId
                    }
                    // Collect and write in batches, so tens of thousands of members at login don't get queued one by one and clog the search index
                    joinList.add(m)
                }

                GroupMemberAction.LEFT -> {
                    if (i.pubkey == user.pubkey) {
                        GroupMemberRepo.instance.delete(i.groupId)
                        ConversationCallService::class.service()?.onLeftGroup(i.groupId)
                    } else {
                        GroupMemberRepo.instance.delete(i.groupId, i.pubkey)
                    }
                }

                GroupMemberAction.ALIAS_RENAME -> {
                    GroupMemberRepo.instance.updateAlias(
                        i.groupId, i.pubkey, i.sortId, i.alias ?: "", i.memberVer
                    )
                }

                GroupMemberAction.CHANGE -> {
                    GroupMemberRepo.instance.updateAsync(
                        GroupMember().apply {
                            id = i.groupId
                            pubkey = i.pubkey
                            alias = i.alias ?: ""
                            orderIndex = i.sortId
                            memberVer = i.memberVer
                            this.role = role
                        })
                }
            }
            when (GroupMemberStatus.getStatus(i.status)) {
                GroupMemberStatus.UNHANDLED -> {
                    groups.add(i.groupId)
                }

                null -> {}
            }
        }
        if (joinList.isNotEmpty()) {
            GroupMemberRepo.instance.createOrUpdateBatch(joinList)
        }
        fetchProfileByPubkeys(memberChangeList.map { it.pubkey })
    }

    /**
     * When the API succeeds, saves the events in the request
     */
    private fun saveGroupEvents(me: User, events: List<String>, genKey: GroupKey?) {
        events.forEach { i ->
            i.fromJson<Event>()?.let { ev ->
                DBOperatorManager.saveGiftWarp(ev, me, genKey = genKey)
            }
        }
    }

    /**
     * A member or admin leaves the group
     */
    fun leaveGroup(
        scope: CoroutineScope,
        user: User,
        groupId: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val meKeys = Keys(user.pubkey, user.secretKey)
            val gm = GroupMemberRepo.instance.querySync(groupId, user.pubkey)
            val role = GroupMemberRole.valueOf(gm?.role)
            val number = GroupMetadataRepo.instance.queryVersions(groupId)
            val req = GroupMemberQuitReq(number)
            when (role) {
                GroupMemberRole.NORMAL -> {

                }

                GroupMemberRole.ADMIN -> {
                    val groupKeys = KeyUtils.generateKeys()
                    req.genPubkey = groupKeys.pubkey
                    val oldGroupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)
                    val oldGenPrikey = oldGroupKey?.privkey ?: return@launch
                    val oldGenPubkey = oldGroupKey.pubkey ?: return@launch
                    val oldGenKeys = Keys(oldGenPubkey, oldGenPrikey)
                    val pks =
                        GroupMemberRepo.instance.queryMembers(groupId)?.mapNotNull { it.pubkey }
                            ?.toMutableList()
                    pks?.remove(user.pubkey)
                    val membersGenKeys = mutableListOf<MemberGenKey>()
                    pks?.forEach {
                        val k = MemberGenKey(it)
                        k.genEncryptKey(groupKeys.privkey, meKeys.privkey)
                        membersGenKeys.add(k)
                    }
                    req.memberGenkeyList = membersGenKeys
                    req.metadata = genGroupMetadata(
                        user, groupId, oldGenKeys, groupKeys
                    )
                }

                GroupMemberRole.OWNER -> {

                }
            }
            GroupRepository.memberQuit(groupId, req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect {
                GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.pubkey?.let { pk ->
                    val removeMsgPair = Event.createGroupMessage(
                        groupId, pk, MessageType.GROUP_NOTIFICATION, GroupNotification(
                            GroupNotificationType.LEAVE.value, GroupNotificationInfo()
                        ).toJson(), meKeys
                    )
                    val ev = Event.createGiftWarp(pk, removeMsgPair)
                    DBOperatorManager.saveGiftWarp(ev, user)
                }
                GroupMemberRepo.instance.delete(groupId)
                ConversationCallService::class.service()?.onLeftGroup(groupId)
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * Changes the in-group nickname
     */
    fun memberChangeAlias(
        scope: CoroutineScope,
        user: User,
        groupId: String,
        alias: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            val number = GroupMetadataRepo.instance.queryVersions(groupId)
            val req = GroupMemberAliasReq(number, alias)
            GroupRepository.memberAlias(groupId, req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                saveGroupMemberAlias(user, res)
                DBHelper.runInQueue { successCb.invoke() }
            }
        }
    }

    /**
     * Saves the in-group nickname
     */
    fun saveGroupMemberAlias(me: User, res: GroupMemberAliasRes) {
        res.memberList.forEach { i ->
            GroupMemberRepo.instance.updateAlias(
                res.groupId, i.pubkey, i.sortId, i.alias, res.versionNumber?.memberVer ?: 0
            )
        }
        fetchGroupMember(
            me, res.groupId, false, {
                L.e(it)
            }) {}
    }

    /**
     * Owner disbands the group
     */
    fun groupDisband(
        scope: CoroutineScope, groupId: String, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        scope.launch {
            val oldGenkey =
                GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId) ?: return@launch
            val me = UserManager.getCurrentUserProfile() ?: return@launch
            val meKeys = Keys(me.pubkey, me.secretKey)
            val events = mutableListOf<String>()
            val disbandMsgPair = Event.createGroupMessage(
                groupId, oldGenkey.pubkey ?: "", MessageType.GROUP_NOTIFICATION, GroupNotification(
                    GroupNotificationType.DISBANDED.value,
                    GroupNotificationInfo(founder = me.getShowName())
                ).toJson(), meKeys
            )
            events.add(Event.createGiftWarp(oldGenkey.pubkey ?: "", disbandMsgPair).toJson())
            val vn = GroupMetadataRepo.instance.queryVersions(groupId)
            val req = GroupDisbandReq(vn, events)
            GroupRepository.groupDisband(groupId, req).catchApiHttpException {
                errorCb.invoke(
                    ApiError.convert(it)
                )
            }.collect { res ->
                saveGroupEvents(me, events, null)
                saveGroupDisband(res)
                DBHelper.runInQueue {
                    successCb.invoke()
                }
            }
        }
    }

    /**
     * Saves the group disband
     */
    fun saveGroupDisband(res: GroupDisbandRes) {
        var gm: GroupMember? = null
        var gmd: GroupMetadata? = null
        DBHelper.executeTransition({ h ->
            gm = GroupMemberRepo.instance.deleteByHandle(res.groupId, h)
            gmd = GroupMetadataRepo.instance.updateGroupDisband(
                res.groupId, res.versionNumber?.metadataVer ?: 0, h
            )
            return@executeTransition true
        }) {
            GroupMemberRepo.instance.notifyOnDelete(gm)
            GroupMetadataRepo.instance.notifyOnDelete(gmd)
            ConversationCallService::class.service()?.onLeftGroup(res.groupId)
        }
    }

    /**
     * Upgrades all of the user's groups
     */
    fun upgradeGroups(
        scope: CoroutineScope, user: User, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        scope.launch {
            val hasUnUpgradeGroupResItem = unUpgradeGroupMark[user.pubkey]
            if (hasUnUpgradeGroupResItem == null) {
                fetchUnUpgradeGroups(scope, user, errorCb) { unUpgradeGroups ->
                    upgradeGroupsStep2(scope, user, unUpgradeGroups, errorCb, successCb)
                }
            } else if (hasUnUpgradeGroupResItem) {
                fetchUnUpgradeGroups(scope, user, errorCb) { unUpgradeGroups ->
                    upgradeGroupsStep2(scope, user, unUpgradeGroups, errorCb, successCb)
                }
            } else {
                successCb.invoke()
            }
        }
    }

    private fun upgradeGroupsStep2(
        scope: CoroutineScope,
        user: User,
        unUpgradeGroups: List<UnUpgradeGroupResItem>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        fetchGroupMetadataEvents(user, unUpgradeGroups, errorCb) { groups ->
            if (groups.isEmpty()) {
                successCb.invoke()
            } else {
                upgradeGroups(scope, user, UpgradeGroupReq(groups), errorCb, successCb)
            }
        }
    }

    /**
     * Gets all of the user's groups that haven't been upgraded
     */
    private fun fetchUnUpgradeGroups(
        scope: CoroutineScope,
        user: User,
        errorCb: (UiError) -> Unit,
        successCb: (List<UnUpgradeGroupResItem>) -> Unit
    ) {
        scope.launch {
            GroupRepository.unUpgradeGroups().catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                unUpgradeGroupMark[user.pubkey] = res.genkeyList.isNotEmpty()
                successCb.invoke(res.genkeyList)
            }
        }
    }

    private fun decryptEncryptedKey(
        mePubkey: String, encryptedKey: String, priKey: String, pubkey: String
    ): Keys? {
        var genPrikey = Nip44v2.decrypt(encryptedKey, priKey, pubkey)
        var genPubkey: String? = null
        if (genPrikey != null) {
            genPubkey = KeyUtils.derivePubkey(genPrikey)
        } else {
            genPrikey = Nip44v2.decrypt(
                encryptedKey, MossSDK.groupPrivateKey, pubkey
            )
            if (genPrikey == null) {
                genPrikey = Nip44v2.decrypt(
                    encryptedKey, MossSDK.groupPrivateKey, mePubkey
                )
            }
            if (genPrikey != null) {
                genPubkey = KeyUtils.derivePubkey(genPrikey)
            } else {
                L.e("$encryptedKey cannot be decrypted")
            }
        }
        return if (genPubkey != null && genPrikey != null) {
            Keys(genPubkey, genPrikey)
        } else {
            L.e("Failed to decrypt genkey $encryptedKey pubkey $pubkey")
            null
        }
    }

    /**
     * Gets the group metadata event
     */
    private fun fetchGroupMetadataEvents(
        user: User,
        unUpgradeGroups: List<UnUpgradeGroupResItem>,
        errorCb: (UiError) -> Unit,
        successCb: (List<UnUpgradeGroupItemReq>) -> Unit
    ) {
        val groups = mutableMapOf<String, UnUpgradeGroupItemReq>()
        unUpgradeGroups.forEach { group ->

            val newGenkeys = decryptEncryptedKey(
                user.pubkey, group.encryptedKey, user.secretKey, group.encryptPubkey
            )

            val oldGenkys = decryptEncryptedKey(
                user.pubkey, group.metadataEncryptedKey, user.secretKey, group.metadataEncryptPubkey
            )

            val newPriKey = newGenkeys?.privkey
            if (newPriKey == null) {
                L.e("fetchGroupMetadataEvents newGenkys ${group.groupId} ${group.toJson()}")
                return@forEach
            }
            if (oldGenkys == null) {
                L.e("fetchGroupMetadataEvents oldGenkys ${group.groupId} ${group.toJson()}")
            }
            val event = group.metadataEvent
            oldGenkys?.privkey?.let { oldPriKey ->
                Nip44v2.decrypt(event.content, oldPriKey, event.pubkey)?.fromJson<Event>()?.let {
                    Nip44v2.decrypt(
                        it.content, oldPriKey, it.pubkey
                    )?.fromJson<Event>()?.let { ev ->
                        ev.getTagId()?.let { gId ->
                            val seed = ev.getTagSeed()
                            if (seed != null) {
                                ev.content.fromJson<CreateGroup>()?.let { metadata ->
                                    val groupMetadata = GroupMetaDataContentReq(
                                        metadata.requiresReview, newGenkeys.pubkey
                                    )
                                    groupMetadata.genName(metadata.name, newPriKey)
                                    groupMetadata.genPicture(metadata.picture, newPriKey)
                                    groupMetadata.genNotice(metadata.notice, newPriKey)
                                    groupMetadata.isDisbanded = metadata.disbanded
                                    groupMetadata.createdAt = ev.createdAt
                                    groups[gId] = UnUpgradeGroupItemReq(
                                        gId,
                                        seed,
                                        groupMetadata,
                                        group.genkeyVer,
                                    )
                                }
                            }
                        }
                    }
                } ?: run {
                    L.d("fetchGroupMetadataEvents ${group.groupId}")
                }
            }
        }
        successCb.invoke(groups.values.toList())
    }

    /**
     * Group upgrade flag
     * Whether the current user's pubkey has groups not yet upgraded; true: has un-upgraded groups, false: none
     */
    private val unUpgradeGroupMark = ConcurrentHashMap<Pubkey, Boolean>()

    /**
     * Calls the API to upgrade all of the user's groups
     */
    private fun upgradeGroups(
        scope: CoroutineScope,
        user: User,
        req: UpgradeGroupReq,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            GroupRepository.upgradeGroups(req).catchApiHttpException {
                errorCb.invoke(ApiError.convert(it))
            }.collect { res ->
                unUpgradeGroupMark[user.pubkey] = res.failedList.isNotEmpty()
                successCb.invoke()
            }
        }
    }


    /**
     * Syncs all info for a single group
     * @param groupId group id
     * @param memberVer group member version, defaults to null; 0: delete the local member list and re-insert
     */
    fun syncGroupData(groupId: String?, memberVer: Long? = null) {
        groupId ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val vn = GroupMetadataRepo.instance.queryVersions(groupId)
            val req =
                GroupSyncDataReq(if (memberVer == null) vn else vn.copy(memberVer = memberVer))
            GroupRepository.syncGroupData(groupId, req).catchApiHttpException {
                L.e(it)
            }.collect { res ->
                UserManager.getCurrentUserProfile()?.let { me ->
                    val owner = res.owner
                    val metadata = res.metadata
                    val genkeyList = res.genkeyList
                    if (genkeyList != null) {
                        val gks = mutableListOf<GroupGenkeyResItem>()
                        genkeyList.forEach { i ->
                            gks.add(
                                GroupGenkeyResItem(
                                    groupId, i.encryptedKey, i.encryptPubkey, i.genkeyVer
                                )
                            )

                        }
                        val keys = saveGroupGenkey(me, gks)
                        val priKey =
                            keys.find { it.pubkey == metadata?.metadataEncryptPubkey }?.privkey
                        if (metadata != null && owner != null && priKey != null) {
                            DBHelper.runInQueue {
                                saveGroupMetadata(
                                    me, res.groupId, priKey, owner, res.versionNumber, metadata
                                )
                            }
                        }
                    } else {
                        if (metadata != null && owner != null) {
                            GroupKeyRepo.instance.queryLastGroupNormalKeySync(groupId)?.privkey?.let { priKey ->
                                saveGroupMetadata(
                                    me, res.groupId, priKey, owner, res.versionNumber, metadata
                                )
                            }
                        }
                    }
                    val memberList = res.memberList
                    if (memberList != null) {
                        if (memberVer == 0L) {
                            GroupMemberRepo.instance.delete(groupId)
                            saveGroupMember(me, memberList, mutableMapOf(), mutableSetOf())
                        } else {
                            saveGroupMember(me, memberList, mutableMapOf(), mutableSetOf())
                        }
                    }
                }
            }
        }
    }
}