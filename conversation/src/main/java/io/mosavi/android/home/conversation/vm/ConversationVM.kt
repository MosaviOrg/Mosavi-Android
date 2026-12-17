package io.mosavi.android.home.conversation.vm

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.ChannelMessageRoomHistoryTask
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.DirectMessageRoomHistoryTask
import io.mosavi.android.base.manager.GroupMessageRoomHistoryTask
import io.mosavi.android.base.manager.OnBurnCountdownListener
import io.mosavi.android.base.manager.RoomMessageHistoryTask
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.base.observer.ConversationObservable
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.ConversationFragment
import io.mosavi.android.home.model.ContactCardConversationMessage
import io.mosavi.android.home.model.GroupCallTop
import io.mosavi.android.home.model.GroupStatus
import io.mosavi.android.home.model.IConversationMessage
import io.mosavi.android.home.model.TextConversationMessage
import io.mosavi.android.home.util.ConversationUploadTracker
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ConversationItemDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.BurnCountdownMessage
import io.mosavi.android.sdk.model.res.BurnResStatus
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DeletedEvent
import io.mosavi.android.sdk.model.schema.GroupApplyInfo
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotice
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.DeletedEventRepo
import io.mosavi.android.sdk.repo.normal.GroupApplyInfoRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMemberOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversation.ConversationOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.conversationroom.ConversationRoomOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupApplyInfoOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupKeyOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMemberOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.conversation.ActiveGroupCall
import io.mosavi.android.service_interface.conversation.ConversationCallService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedDeque

class ConversationVM : BaseVM<Triple<Int, List<Any>, Int>>() {

    private var groupStatus: Int = GroupStatus.NORMAL.status
    val REFRESH_MESSAGE = 1
    val LOADMORE_MESSAGE = 2
    val UPDATE_MESSAGE = 3
    val DELETE_MESSAGE = 4
    val CREATE_MESSAGE = 5
    val ROOM_INFO = 7
    val CREATE_POSITION_MESSAGE = 8
    val LOCATED_MESSAGE = 9
    val CLEAR_ALL = 10
    val CONTACT = 11
    val GROUP_IN = 12
    val GROUP_TOP = 13
    val UPDATE_BURN_TIME = 14
    val BURN_TTL = 15
    val FIRST_LOADING_MESSAGE = 16

    private val ioScope = CoroutineScope(Dispatchers.IO)

    private lateinit var pubkey: Pubkey
    private var type = RouterMap.Conversation.Detail.Type.NORMAL

    // deleteEventId,messageEventId(giftWrapperEventId),messageEventId
    private var recallTriple: Triple<String, String, String>? = null
    private var recentlyMsg: ConversationItemDto? = null
    private var oldestMsg: ConversationItemDto? = null
    private var relationship: ContactRelationship? = null
    private var roomDeletedMsgAt: Long? = null
    private var loadedHints = ConcurrentLinkedDeque<String?>()
    private var groupKey: GroupKey? = null
    private var groupCallStateListener: ConversationCallService.OnChangeListener? = null
    // Written by the call module's projection coroutine, read by emitGroupTop's IO coroutine
    @Volatile
    private var activeGroupCall: ActiveGroupCall? = null
    private var groupMedadataDebounceJob: Job? = null
    private var groupOwnerTransfer: GroupOwnerTransferRes? = null
    private var channelOwnerTransfer: ChannelOwnerTransferRes? = null

    fun placeholderPubkey() {
        pubkey = ""
    }

    fun load(
        fragment: ConversationFragment,
        pubkey: String,
        isTextSizeExample: Boolean,
        msgId: String? = null,
    ) {
        this.pubkey = pubkey
        this.type = fragment.type
        if (isTextSizeExample) {
            viewModelScope.launch {
                val result = mutableListOf<TextConversationMessage>()
                ConversationItemDto().apply {
                    id = UUID.randomUUID().toString()
                    plaintext = getStr(R.string.settings_text_size_showcase_self)
                    TextConversationMessage(true, this).apply {
                        result.add(this)
                    }
                }
                ConversationItemDto().apply {
                    id = UUID.randomUUID().toString()
                    plaintext = getStr(R.string.settings_text_size_showcase_oppo)
                    TextConversationMessage(false, this).apply {
                        result.add(this)
                    }
                }
                _uiSharedState.emit(UiState.Success(Triple(LOADMORE_MESSAGE, result, result.size)))
            }
            return
        } else if (isGroup()) {
            viewModelScope.launch {
                CoroutineEventBus.subscribeSticky(GroupOwnerTransferEvent::class).collect { event ->
                    groupOwnerTransfer = null
                    event.items.forEach { i ->
                        val me = UserManager.getCurrentUserProfile()?.pubkey
                        if (i.targetPubkey == me && pubkey == i.groupId) {
                            if (i.applyId.isNotEmpty()) {
                                val owner = GroupMemberRepo.instance.queryGroupOwner(pubkey)?.pubkey
                                if (owner != me) {
                                    groupOwnerTransfer = i
                                }
                                emitGroupTop()
                            } else {
                                groupOwnerTransfer = null
                                emitGroupTop()
                            }
                        }
                    }
                }
            }
            groupCallStateListener = object : ConversationCallService.OnChangeListener {
                override fun onCallChange(gs: List<ActiveGroupCall>) {
                    // The callback runs on the call module's Default pool (call commands queue there too), so only store state here;
                    // member lookup is done in emitGroupTop's existing IO coroutine.
                    // No join prompt if this device is already in the room; an empty member list means this payload doesn't yet say who is in the call,
                    // so the banner has nothing to show, and an empty array can't be used to build the member query's IN ()
                    activeGroupCall = gs.firstOrNull {
                        it.groupId == pubkey && !it.joined && it.members.isNotEmpty()
                    }
                    emitGroupTop()
                }
            }
            groupCallStateListener?.let {
                ConversationCallService::class.service()?.addOnChangeListener(it)
            }
            MossDBObservable.addObservable(
                fragment, GroupMemberRepo.instance, object : GroupMemberOperateCallback {
                    override fun onCreate(data: GroupMember) {
                        if (data.id == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }

                    override fun onUpdate(data: GroupMember) {
                        if (data.id == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }

                    override fun onDelete(data: GroupMember) {
                        if (data.id == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }

                    override fun onRoleChange(modifyGroupId: String?) {
                        if (modifyGroupId == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }

                })
            MossDBObservable.addObservable(
                fragment, GroupMetadataRepo.instance, object : GroupMetadataOperateCallback {

                    override fun onCreate(data: GroupMetadata) {
                    }

                    override fun onUpdate(data: GroupMetadata) {
                        if (data.id == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }

                    override fun onDelete(data: GroupMetadata) {
                        if (data.id == pubkey) {
                            emitGroupMetadata(200)
                        }
                    }
                })
            MossDBObservable.addObservable(
                fragment, GroupKeyRepo.instance, object : GroupKeyOperateCallback {
                    override fun onCreate(data: GroupKey) {
                        if (data.id == pubkey) {
                            groupKey = data
                        }
                    }

                    override fun onUpdate(data: GroupKey) {
                    }

                    override fun onDelete(data: GroupKey) {
                    }

                    override fun onBatchInsertGenkeys() {
                        groupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(pubkey)
                    }
                })
            MossDBObservable.addObservable(
                fragment, GroupApplyInfoRepo.instance, object : GroupApplyInfoOperateCallback {
                    override fun onCreate(data: GroupApplyInfo) {
                        emitGroupTop()
                    }

                    override fun onUpdate(data: GroupApplyInfo) {
                        emitGroupTop()
                    }

                    override fun onDelete(data: GroupApplyInfo) {
                    }
                })
            groupKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(pubkey)
            emitGroupMetadata()
        } else if (isChannel()) {
            NotificationManager.clearChannelMessageNotification(pubkey)
            viewModelScope.launch {
                CoroutineEventBus.subscribeSticky(ChannelOwnerTransferEvent::class)
                    .collect { event ->
                        channelOwnerTransfer = null
                        viewModelScope.launch(Dispatchers.IO) {
                            event.items.forEach { i ->
                                val me = UserManager.getCurrentUserProfile()?.pubkey
                                if (i.targetPubkey == me && pubkey == i.channelId) {
                                    if (i.applyId.isNotEmpty()) {
                                        val owner =
                                            ChannelMemberRepo.instance.queryGroupOwner(pubkey)?.pubkey
                                        if (owner != me) {
                                            channelOwnerTransfer = i
                                        }
                                        emitChannelMetadata(200)
                                    } else {
                                        channelOwnerTransfer = null
                                        emitChannelMetadata(200)
                                    }
                                }
                            }
                        }
                    }
            }
            MossDBObservable.addObservable(
                fragment, ChannelMetadataRepo.instance, object : ChannelMetadataOperateCallback {
                    override fun onCreate(data: ChannelMetadata) {
                    }

                    override fun onUpdate(data: ChannelMetadata) {
                        if (data.id == pubkey) {
                            emitChannelMetadata(200)
                        }
                    }

                    override fun onDelete(data: ChannelMetadata) {
                    }
                })
            MossDBObservable.addObservable(
                fragment, ChannelMemberRepo.instance, object : ChannelMemberOperateCallback {
                    override fun onCreate(data: ChannelMember) {
                        if (data.id == pubkey && data.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                            emitChannelMetadata(200)
                        }
                    }

                    override fun onUpdate(data: ChannelMember) {
                        if (data.id == pubkey && data.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                            emitChannelMetadata(200)
                        }
                    }

                    override fun onDelete(data: ChannelMember) {
                        if (data.id == pubkey && data.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                            emitChannelMetadata(200)
                        }
                    }

                })
            emitChannelMetadata()
        } else {
            emitContactItem(pubkey)
            MossDBObservable.addObservable(
                fragment,
                ContactRelationshipRepo.instance,
                object : ContactRelationshipOperateCallback {
                    override fun onCreate(data: ContactRelationship) {

                    }

                    override fun onUpdate(data: ContactRelationship) {
                        queryRelationship(pubkey)
                    }

                    override fun onDelete(data: ContactRelationship) {
                    }
                })
            queryRelationship(pubkey)
        }
        emitBurnState(null)
        val firstLoad = {
            msgId?.let {
                loadLocatedConversations(it, true)
            } ?: run {
                firstLoadConversations()
            }
        }
        if (isPrivate()) {
            viewModelScope.launch(Dispatchers.IO) {
                if (ConversationRoomRepo.instance.safeQuery(pubkey) != null) {
                    firstLoad()
                    return@launch
                }
                // Both private chat messages and the chat info page JOIN the chat table; without a chat row, hint messages don't show and the other party's profile is empty.
                // Fallback for: old data, friends we accepted where Mosavi is missing 39302, contacts backfilled by saveIndirectContact, and strangers.
                // Create a hidden, local-only conversation (no 39302 sent); it doesn't show on the home page and saveDirectMessage unhides it on the first sent/received message.
                val now = MossSDK.getTimestamp()
                ConversationRoomRepo.instance.createSync(pubkey, ConversationRoom().apply {
                    id = pubkey
                    type = ConversationRoomType.PRIVATE.value
                    isMute = false
                    isSticky = false
                    isHide = true
                    hideAt = now
                    deletedMsgAt = 0
                    lastReadedAt = now
                    isRead = true
                    chatting = true
                    createdAt = 0
                })
                // createSync goes through the write queue; load after it so the first screen can JOIN the chat row
                DBHelper.runInQueue { firstLoad() }
            }
        } else {
            firstLoad()
        }
        viewModelScope.launch {
            val room = ConversationRoomRepo.instance.safeQuery(pubkey)
            roomDeletedMsgAt = room?.deletedMsgAt
            ConversationRoomRepo.instance.queryConversationRoomUnreadCount(
                UserManager.getCurrentUserProfile()?.pubkey, pubkey
            ).catchDBException {
                L.d(it)
            }.collect {
                L.d("unread count: ${it.first} ${it.second}")
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            ROOM_INFO, listOf(it, room?.useVoice ?: false), 1
                        )
                    )
                )
            }
        }
        MossDBObservable.addObservable(
            fragment, ConversationRoomRepo.instance, object : ConversationRoomOperateCallback {

                override fun onCreate(data: ConversationRoom) {
                }

                override fun onUpdate(data: ConversationRoom) {
                    if (data.id == pubkey) {
                        if ((data.deletedMsgAt ?: 0) > (roomDeletedMsgAt ?: 0)) {
                            viewModelScope.launch {
                                _uiSharedState.emit(
                                    UiState.Success(Triple(CLEAR_ALL, listOf(), 1))
                                )
                            }
                        }
                    }
                }

                override fun onDelete(data: ConversationRoom) {

                }
            })
        MossDBObservable.addObservable(
            fragment, ConversationRepo.instance, object : ConversationOperateCallback {
                override fun onExtraUpdate(data: Conversation, extra: String) {
                    if (data.chatId != pubkey) {
                        return
                    }
                    viewModelScope.launch {
                        ConversationRepo.instance.queryConversationItemDtoByFlow(data.id)
                            .catchDBException {
                                _uiSharedState.emit(UiState.Error(DBError.DBError()))
                            }.collect {
                                val result = mutableListOf<IConversationMessage>()
                                val isSelf = ConversationUtils.isSelfMessage(it)
                                val type = ConversationUtils.messageType(it)
                                ConversationUtils.toConversationMessage(type, it, result, isSelf)
                                if (it.type == MessageType.VOICE.value || it.type == MessageType.FILE.value) {
                                    _uiSharedState.emit(
                                        UiState.Success(Triple(UPDATE_MESSAGE, result, 1))
                                    )
                                } else {
                                    _uiSharedState.emit(
                                        UiState.Success(Triple(CREATE_POSITION_MESSAGE, result, 1))
                                    )
                                }
                            }
                    }
                }

                override fun onCreate(data: Conversation) {
                    if (data.chatId != pubkey || data.deletedAt != null || (data.createdAt
                            ?: 0) <= (roomDeletedMsgAt ?: 0)
                    ) {
                        return
                    }
                    createConversation(data)
                    val t = data.createdAt
                    if (t != null && data.pubkey != UserManager.getCurrentUserProfile()?.pubkey) {
                        ConversationRoomRepo.instance.updateReadTime(pubkey, t, true, false)
                    }
                }

                override fun onUpdate(data: Conversation) {
                    if (data.chatId != pubkey) {
                        return
                    }
                    DBHelper.runInQueue {
                        ConversationRepo.instance.queryConversationItemDtoSync(data.id)?.let {
                            viewModelScope.launch {
                                _uiSharedState.emit(
                                    UiState.Success(
                                        Triple(
                                            UPDATE_MESSAGE,
                                            ConversationUtils.toIConversationMessage(it),
                                            1
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                override fun onDelete(data: Conversation) {
                    if (data.chatId != pubkey) {
                        return
                    }
                    val ids = mutableListOf<String>()
                    data.id?.let {
                        ids.add(it)
                    }
                    viewModelScope.launch {
                        _uiSharedState.emit(
                            UiState.Success(
                                Triple(
                                    DELETE_MESSAGE, ids, 1
                                )
                            )
                        )
                    }
                }
            })
        MossDBObservable.addObservable(
            fragment, UserMetadataRepo.instance, object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {
                    if (data.pubkey != pubkey) {
                        return
                    }
                    emitContactItem(pubkey)
                }

                override fun onCreate(data: UserMetadata) {
                    // Update UI info after receiving a contact card
                    viewModelScope.launch {
                        ConversationRepo.instance.queryConversationByContactCard(
                            pubkey, data.pubkey
                        ).catchDBException { L.d(it) }.collect {
                            it?.let { c ->
                                _uiSharedState.emit(
                                    UiState.Success(
                                        Triple(
                                            UPDATE_MESSAGE, listOf(
                                                ContactCardConversationMessage(
                                                    ConversationUtils.isSelfMessage(c),
                                                    c,
                                                    data.pubkey,
                                                    data.getShowName(),
                                                    data.picture
                                                )
                                            ), 1
                                        )
                                    )
                                )
                            }
                        }
                    }
                }

                override fun onUpdate(data: UserMetadata) {
                    if (data.pubkey != pubkey) {
                        return
                    }
                    emitContactItem(pubkey)
                }

                override fun onDelete(data: UserMetadata) {
                }
            })
        MossDBObservable.addObservable(
            fragment,
            ConversationRoomMetadataRepo.instance,
            object : ConversationRoomMetadataOperateCallback {
                override fun onCreate(data: ConversationRoomMetadata) {
                    emitBurnState(data)
                }

                override fun onUpdate(data: ConversationRoomMetadata) {
                    emitBurnState(data)
                }

                override fun onDelete(data: ConversationRoomMetadata) {

                }
            })
        ConversationObservable.deletedEventObservable(
            fragment, object : NostrObservableResultListener {
                override fun onOk(eventId: String) {
                    if (recallTriple?.first == eventId) {
                        val delete = DeletedEvent().apply {
                            // Message rows are stored by rumor id; for group chats, second is the wrap id, used only for recall pushes
                            id = recallTriple?.third
                            createdAt = MossSDK.getTimestamp()
                        }
                        DeletedEventRepo.instance.createOrUpdate(delete)
                        UserManager.getCurrentUserProfile()?.let { u ->
                            var pushMsg = PushMessage(
                                MessageType.RECALL.value,
                                ConversationRoomType.PRIVATE.value,
                                pubkey,
                                u.getShowName(),
                                "",
                                recallTriple?.second ?: "",
                            )
                            if (isGroup()) {
                                pushMsg = PushMessage(
                                    msgType = MessageType.RECALL.value,
                                    chatType = ConversationRoomType.PRIVATE_GROUP.value,
                                    chatId = pubkey,
                                    username = u.getShowName(),
                                    content = "",
                                    eventId = recallTriple?.second ?: "",
                                    members = null
                                )
                                pushMsg.groupName =
                                    GroupMetadataRepo.instance.querySync(pushMsg.chatId)?.name ?: ""
                            }
                            pushMsg.kind =
                                ConversationRepo.instance.querySync(recallTriple?.third)?.kind
                            FirebaseManager.sendMessage(pushMsg)
                        }
                    }
                }

                override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                }

                override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                }

                override fun onEOSE(relay: Relay, subscribeId: SubId) {
                }
            })
    }

    private val maxTTL: Long by lazy {
        RemoteConfigUtils.getChatConfig().maxBarMessageExpiredTime
    }
    private var checkUnreadBurnMessageEarliestTime = 0L

    private fun checkUnreadBurnMessage(startTime: Long?) {
        L.d("startTime $startTime")
        ioScope.launch {
            if (startTime == null) return@launch
            val cs = ConversationRepo.instance.queryConversationItemDtos(
                pubkey, startTime, ConversationRepo.DEFAULT_PAGE_SIZE * 4, true
            )
            checkUnreadBurnMessageEarliestTime = cs?.firstOrNull()?.createdAt ?: 0L
            val ids = cs?.mapNotNull { it.pubkey }?.toMutableList()
            val idsSize = ids?.size ?: 0
            if (idsSize == 0 || idsSize < ConversationRepo.DEFAULT_PAGE_SIZE) {
                return@launch
            }
            val burnIds = cs?.filter {
                it.deletedAt == null && it.isDisappearing && (it.burnAt ?: 0) <= maxTTL
            }?.mapNotNull { it.id }
            L.d("checkUnreadBurnMessage burnIds ${burnIds?.size}")
            if (burnIds?.isEmpty() == true) {
                return@launch
            }
            BurnCountdownManager.syncBurnState(isGroup(), burnIds) { res ->
                val expiredIds =
                    res.filter { it.state == BurnResStatus.EXPIRED.value }.map { it.id }
                ids?.removeAll(expiredIds)
                val resIds = ids?.size ?: 0
                if (resIds < (idsSize / 4)) {
                    // Keep checking history
                    checkUnreadBurnMessage(checkUnreadBurnMessageEarliestTime)
                }
            }
        }
    }

    private fun firstLoadConversations() {
        // Bump createdAt slightly so messages with slightly larger timestamps still display
        loadConversations(true, LOADMORE_MESSAGE, MossSDK.getTimestamp() + 3600)
    }

    fun onResume() {
        BurnCountdownManager.setCountdownListener(pubkey, object : OnBurnCountdownListener {
            override fun onBurnCountdown(msg: BurnCountdownMessage) {
                if (msg.time < msg.burnAt) {
                    viewModelScope.launch {
                        L.d("burnx onBurnCountdown:${msg.toJson()}")
                        _uiSharedState.emit(
                            UiState.Success(Triple(UPDATE_BURN_TIME, listOf(msg), 1))
                        )
                    }
                }
            }
        })
    }

    fun isGroup(): Boolean {
        return type == RouterMap.Conversation.Detail.Type.GROUP
    }

    fun isPrivate(): Boolean {
        return type == RouterMap.Conversation.Detail.Type.NORMAL
    }

    fun isChannel(): Boolean {
        return type == RouterMap.Conversation.Detail.Type.CHANNEL
    }

    /**
     * File fields (fileName/fileKey/thumbnail) of group/channel messages are stored in plaintext; private chats are Nip04-encrypted.
     */
    fun isGroupOrChannel(): Boolean = isGroup() || isChannel()

    private fun emitChannelMetadata(delayTime: Long = 0L) {
        groupMedadataDebounceJob?.cancel()
        groupMedadataDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            if (delayTime != 0L) {
                delay(delayTime)
            }
            val res = mutableListOf<Any>()
            val ch = ChannelMetadataRepo.instance.query(pubkey) ?: run {
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            GROUP_IN, listOf(), GroupStatus.DISBANDED.status
                        )
                    )
                )
                val c = ContactItemDto()
                c.pubkey = pubkey
                c.name = EncodingUtils.pubkeyShortKey(pubkey)
                res.add(c)
                res.add(1)
                _uiSharedState.emit(
                    UiState.Success(
                        Triple(
                            CONTACT, res, 1
                        )
                    )
                )
                return@launch
            }
            val c = ContactItemDto()
            c.pubkey = ch.id
            c.name = ch.name
            res.add(c)
            res.add(ch.memberCount)
            if (!ch.remark.isNullOrEmpty()) {
                c.name = ch.remark
                res.add(ch.name)
            }
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        CONTACT, res, if (ch.onScreenNames) 1 else 0
                    )
                )
            )
            var isMuted = false
            UserManager.getCurrentUserProfile()?.pubkey?.let { mpk ->
                val cm = ChannelMemberRepo.instance.query(pubkey, mpk)
                groupStatus =
                    if (cm != null) GroupStatus.NORMAL.status else GroupStatus.LEAVE.status
                if (cm?.role == ChannelMemberRole.NORMAL.value && ch.allMuted) {
                    isMuted = true
                }
            }
            if (ch.disbanded) {
                groupStatus = GroupStatus.DISBANDED.status
            }
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        GROUP_IN, if (isMuted) listOf(true) else listOf(), groupStatus
                    )
                )
            )
            // lastReadNoticeAt = createdAt of the announcement the user has seen; an announcement published later is unread
            val noticeTime = ch.lastReadNoticeAt
            val hasNewNotice = ch.notice?.isNotEmpty() == true &&
                    (ch.channelNotice()?.createdAt ?: 0) > noticeTime
            val notice = if (hasNewNotice) ch.channelNotice()?.content ?: "" else ""
            val noChannelTransfer =
                ChannelOwnerTransferRes(pubkey, "", "", 0, ChannelOwnerTransferStatus.CANCELED)
            val cacheTransfer = ChannelOwnerTransferCache.getChannelApply(pubkey)
            val rawTransfer = cacheTransfer ?: this@ConversationVM.channelOwnerTransfer
            val mePubkey = UserManager.getCurrentUserProfile()?.pubkey
            // Raw channel transfer object; not shown if the member left/the channel was disbanded or to the initiator, only to the recipient (targetPubkey == self).
            // The UI handles visibility and clicks by type (is ChannelOwnerTransferRes)
            val channelTransfer =
                if (groupStatus == GroupStatus.NORMAL.status &&
                    rawTransfer != null && rawTransfer.targetPubkey == mePubkey
                ) rawTransfer
                else noChannelTransfer
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        GROUP_TOP, listOf(
                            GroupCallTop().apply { chatType = ConversationRoomType.CHANNEL.value },
                            0,
                            notice,
                            channelTransfer,
                        ), 1
                    )
                )
            )
        }
    }

    private fun emitGroupMetadata(delayTime: Long = 0L) {
        groupMedadataDebounceJob?.cancel()
        groupMedadataDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            if (delayTime != 0L) {
                delay(delayTime)
            }
            val gm = GroupMetadataRepo.instance.queryDtoSync(pubkey)
            val me = UserManager.getCurrentUserProfile()
            val hasMe = GroupMemberRepo.instance.hasMe(gm?.id, me?.pubkey)
            val c = ContactItemDto()
            c.pubkey = gm?.id
            val res = mutableListOf<Any>()
            if (!gm?.remark.isNullOrEmpty()) {
                c.name = gm.remark
                res.add(c)
                res.add(if (hasMe == true) gm.count else 0)
                gm.name?.let { n ->
                    res.add(n)
                }
            } else {
                c.name = gm?.name
                res.add(c)
                res.add(if (hasMe == true) gm?.count ?: 0 else 0)
            }
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        CONTACT, res, if (gm?.onScreenNames == true) 1 else 0
                    )
                )
            )
            groupStatus = if (hasMe == true) GroupStatus.NORMAL.status else GroupStatus.LEAVE.status
            if (gm?.disbanded == true) {
                groupStatus = GroupStatus.DISBANDED.status
            }
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        GROUP_IN, listOf(), groupStatus
                    )
                )
            )
            emitGroupTop()
        }
    }

    private fun emitGroupTop() {
        viewModelScope.launch(Dispatchers.IO) {
            val gm = GroupMetadataRepo.instance.queryDtoSync(pubkey)
            // noticeTime = createdAt of the announcement the user has seen; an announcement published later is unread
            val noticeTime = gm?.noticeTime ?: 0
            val hasNewNotice = gm?.notice?.isNotEmpty() == true &&
                    (gm.notice?.fromJson<GroupNotice>()?.createdAt ?: 0) > noticeTime
            val applyCount = GroupApplyInfoRepo.instance.safeQueryPendingCount(pubkey)
            val notice = if (hasNewNotice) gm.groupNotice()?.content ?: "" else ""
            // Not in the group (removed / left / disbanded) means no right to join, so close the call banner directly
            val callTop = activeGroupCall
                ?.takeIf { groupStatus == GroupStatus.NORMAL.status }
                ?.let { call ->
                    GroupCallTop().apply {
                        memberStatus = GroupMemberRepo.instance.querySyncByPubkeys(
                            pubkey, call.members.toTypedArray()
                        )
                        // Credentials never leave the call module; joining only uses groupId to re-claim them via the router
                        chatId = call.groupId
                    }
                } ?: GroupCallTop()
            val noOwnerTransfer = GroupOwnerTransferRes(null, pubkey, "", "", 0, "")
            var groupTransferInvite = groupOwnerTransfer ?: noOwnerTransfer
            // Don't show the ownership transfer invitation once the member left or the group was disbanded
            if (groupStatus != GroupStatus.NORMAL.status) {
                groupTransferInvite = noOwnerTransfer
            }
            _uiSharedState.emit(
                UiState.Success(
                    Triple(
                        GROUP_TOP, listOf(
                            callTop,
                            applyCount,
                            notice,
                            groupTransferInvite,
                        ), 1
                    )
                )
            )
        }
    }

    private fun emitContactItem(pubkey: String) {
        if (pubkey == this.pubkey) {
            viewModelScope.launch {
                ContactRepo.instance.queryAsync(pubkey).catchDBException {
                    L.e(it)
                }.collect {
                    _uiSharedState.emit(UiState.Success(Triple(CONTACT, listOf(it), 0)))
                }
            }
        }
    }

    private fun emitBurnState(data: ConversationRoomMetadata?) {
        viewModelScope.launch {
            val barTTL =
                data?.barTTL ?: (ConversationRoomMetadataRepo.instance.query(pubkey)?.barTTL ?: 0)
            _uiSharedState.emit(UiState.Success(Triple(BURN_TTL, listOf(barTTL), 0)))
        }
    }

    private fun queryRelationship(pubkey: String) {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(pubkey, u.pubkey)
                    .catchDBException {
                        L.e(it)
                    }.collect {
                        relationship = it
                    }
            }
        }
    }

    private fun createConversation(data: Conversation) {
        DBHelper.runInQueue {
            ConversationRepo.instance.queryConversationItemDtoSync(data.id)?.let { c ->
                val result = mutableListOf<Any>()
                val msg = if ((data.createdAt ?: 0) >= (recentlyMsg?.createdAt ?: 0)) recentlyMsg
                else oldestMsg
                if ((c.createdAt ?: 0) >= (recentlyMsg?.createdAt ?: 0)) {
                    recentlyMsg = c
                } else if ((c.createdAt ?: 0) <= (oldestMsg?.createdAt ?: 0)) {
                    oldestMsg = c
                }
                result.addAll(ConversationUtils.toIConversationMessage(c))
                ConversationUtils.addDateMessage(msg, c)?.let { d ->
                    result.add(d)
                }
                viewModelScope.launch {
                    _uiSharedState.emit(
                        UiState.Success(
                            Triple(
                                CREATE_MESSAGE,
                                result,
                                if (data.pubkey == UserManager.getCurrentUserProfile()?.pubkey) 1 else 0
                            )
                        )
                    )
                }
            }
        }
    }

    fun updateUseVoice(used: Boolean) {
        ConversationRoomRepo.instance.updateUseVoice(pubkey, used)
    }

    fun updateConversationMark() {
        if (isChannel()) {
            ChannelMetadataRepo.instance.updateMarkWhenConversationInQueue(pubkey)
        } else {
            GroupMetadataRepo.instance.updateMarkWhenConversationInQueue(pubkey)
        }
    }

    fun updateReadTimeByDB() {
        DBHelper.runInQueue {
            ConversationRepo.instance.queryConversationRoomLatestMessage(
                pubkey, UserManager.getCurrentUserProfile()?.pubkey
            )?.createdAt?.let { time ->
                ConversationRoomRepo.instance.updateReadTime(pubkey, time, true)
            }
        }
    }

    fun updateReadTime() {
        DBHelper.runInQueue {
            val time = ConversationRepo.instance.queryConversationRoomLatestMessage(
                pubkey, UserManager.getCurrentUserProfile()?.pubkey
            )?.createdAt ?: MossSDK.getTimestamp()
            ConversationRoomRepo.instance.safeQuery(pubkey)?.let {
                if (it.chatting) {
                    ConversationRoomRepo.instance.updateReadTime(pubkey, time, true)
                    it.lastReadedAt = time
                    DBOperatorManager.updateMetadataExtraInfo(it, pubkey)
                }
            }
        }
    }

    fun loadRefresh() {
        loadConversations(
            false, REFRESH_MESSAGE, recentlyMsg?.createdAt ?: 0
        )
    }

    fun loadMore() {
        oldestMsg?.createdAt?.let {
            loadConversations(
                false, LOADMORE_MESSAGE, it
            )
        }
    }

    private fun loadConversations(
        isFirstLoad: Boolean = false,
        action: Int,
        createdAt: Long,
        size: Int = ConversationRepo.DEFAULT_PAGE_SIZE
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            ConversationRepo.instance.queryConversationItemDtosByFlow(
                pubkey, createdAt, size, action == LOADMORE_MESSAGE
            ).catchDBException {
                _uiSharedState.emit(UiState.Error(DBError.DBError()))
            }.collect {
                if (isFirstLoad) {
                    checkUnreadBurnMessage(it.firstOrNull()?.createdAt)
                }
                var localResult = it.toMutableList()
                if (action == REFRESH_MESSAGE) {
                    emmitResult(localResult, action)
                } else if (action == LOADMORE_MESSAGE) {
                    localResult = localResult.asReversed()
                    if (localResult.size < ConversationRepo.DEFAULT_PAGE_SIZE) {
                        if (isFirstLoad) {//On first load, show the local database first
                            if (localResult.isEmpty()) {
                                emmitResult(localResult, FIRST_LOADING_MESSAGE)
                            } else {
                                //Less than a page: load hints
                                loadHints()?.let { hints ->
                                    val rs = dealHintData(hints.toMutableList())
                                    if (rs.isNotEmpty() && (rs.first().createdAt
                                            ?: 0) < (localResult.last().createdAt ?: 0)
                                    ) {
                                        localResult.addAll(0, rs)
                                        localResult =
                                            localResult.sortedWith(compareBy<ConversationItemDto> { item -> item.createdAt }.thenBy { item -> item.insertedAt })
                                                .toMutableList()
                                    }
                                }
                                emmitResult(localResult, FIRST_LOADING_MESSAGE)
                            }
                        }
                        val task: RoomMessageHistoryTask = when {
                            isGroup() -> GroupMessageRoomHistoryTask()
                            isChannel() -> ChannelMessageRoomHistoryTask()
                            else -> DirectMessageRoomHistoryTask()
                        }
                        val deleteTime =
                            ConversationRoomRepo.instance.safeQuery(pubkey)?.deletedMsgAt ?: 0
                        val until =
                            if (isFirstLoad) createdAt else (localResult.firstOrNull()?.createdAt
                                ?: oldestMsg?.createdAt ?: createdAt)
                        task.execute(
                            pubkey, deleteTime, until
                        ) {
                            val time = if (isFirstLoad) createdAt else oldestMsg?.createdAt ?: 0
                            ConversationRepo.instance.queryConversationItemDtos(
                                pubkey, time, ConversationRepo.DEFAULT_PAGE_SIZE, true
                            ) { results ->
                                var taskResult = mutableListOf<ConversationItemDto>()
                                if (!results.isNullOrEmpty()) {
                                    taskResult.addAll(results.asReversed())
                                    if (results.size < ConversationRepo.DEFAULT_PAGE_SIZE) {
                                        //Less than a page: load hints, meaning this is all the data
                                        loadHints()?.let { hints ->
                                            val rs = dealHintData(hints.toMutableList())
                                            val res = mutableListOf<ConversationItemDto>()
                                            rs.forEach { r ->
                                                if (!loadedHints.contains(r.id)) {
                                                    res.add(r)
                                                }
                                            }
                                            if (res.isNotEmpty() && (res.first().createdAt
                                                    ?: 0) < (taskResult.last().createdAt ?: 0)
                                            ) {
                                                taskResult.addAll(0, res)
                                                taskResult =
                                                    taskResult.sortedWith(compareBy<ConversationItemDto> { item -> item.createdAt }.thenBy { item -> item.insertedAt })
                                                        .toMutableList()
                                            }
                                        }
                                    }
                                    viewModelScope.launch {
                                        emmitResult(taskResult, action, results.size)
                                    }
                                } else {//No data: load hints
                                    loadHints()?.let { hints ->
                                        val rs = dealHintData(hints.toMutableList())
                                        val res = mutableListOf<ConversationItemDto>()
                                        rs.forEach { r ->
                                            if (!loadedHints.contains(r.id)) {
                                                res.add(r)
                                            }
                                        }
                                        taskResult.addAll(0, res)
                                    }
                                    viewModelScope.launch {
                                        emmitResult(taskResult, action, it.size)
                                    }
                                }
                            }
                        }
                    } else {
                        if (localResult.lastOrNull()?.id != recentlyMsg?.id) {
                            emmitResult(localResult, action)
                        }
                    }
                }
            }
        }
    }

    /*
     * Filters cases where hintMessages has a GREETING_HINT type without a GREETING type message; the two should come in pairs
     */
    private fun dealHintData(
        list: MutableList<ConversationItemDto>
    ): List<ConversationItemDto> {
        val hintList = list.asReversed()
        val hasGreeting = hintList.any { it.type == MessageType.GREETING.value }
        if (!hasGreeting) {
            hintList.removeAll { it.type == MessageType.GREETING_HINT.value }
        }
        return hintList
    }


    private suspend fun emmitResult(
        result: MutableList<ConversationItemDto>,
        action: Int,
        dbResultSize: Int? = null,
    ) {
        result.forEach {
            if (action != FIRST_LOADING_MESSAGE) {
                if (it.type == MessageType.GREETING.value || it.type == MessageType.GREETING_HINT.value || it.type == MessageType.START_CHAT_HINT.value) {
                    loadedHints.add(it.id)
                }
            }
        }
        result.lastOrNull()?.let { t ->
            recentlyMsg = if (recentlyMsg == null) {
                t
            } else {
                if ((t.createdAt ?: 0) > (recentlyMsg?.createdAt ?: 0)) t else recentlyMsg
            }
        }
        result.firstOrNull()?.let { t ->
            oldestMsg = if (oldestMsg == null) {
                t
            } else {
                if ((t.createdAt ?: 0) < (oldestMsg?.createdAt ?: 0)) t else oldestMsg
            }
        }
        val size: Int = dbResultSize ?: result.size
        ConversationUtils.convertMessage(result)?.let { d ->
            _uiSharedState.emit(UiState.Success(Triple(action, d, size)))
        }
    }

    fun loadLocatedConversations(id: String?, isFirstLoad: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            ConversationRepo.instance.queryConversationItemDtosByFlow(pubkey, id).catchDBException {
                _uiSharedState.emit(UiState.Error(DBError.DBError()))
                if (isFirstLoad) firstLoadConversations()
            }.collect {
                val res = it.toMutableList().asReversed()
                recentlyMsg = null
                oldestMsg = null
                emmitResult(res, LOCATED_MESSAGE)
                if (isFirstLoad && res.isEmpty()) {
                    firstLoadConversations()
                }
            }
        }
    }

    fun sendMessage(
        content: String,
        msgType: MessageType,
        msgExtra: MessageExtra? = null,
        quoteEventId: String? = null,
        tempEventId: String? = null,
        mentions: List<String>? = null,
    ): Event? {
        return if (isGroup()) {
            groupKey?.pubkey?.let {
                ConversationUtils.sendMessageByGroup(
                    pubkey, it, content, msgType, msgExtra, quoteEventId, tempEventId, mentions
                )
            }
        } else if (isChannel()) {
            ConversationUtils.sendMessage(
                ConversationUtils.SendTarget.Channel(pubkey, mentions),
                content,
                msgType,
                msgExtra,
                quoteEventId,
                tempEventId
            )
        } else {
            ConversationUtils.sendMessageByPrivate(
                pubkey, content, msgType, msgExtra, quoteEventId, tempEventId, relationship
            )
        }
    }

    /**
     * Upload images, videos, and audio
     */
    fun uploadFile(file: File, msgType: MessageType, audionDuration: Long? = 0) {
        try {
            UserManager.getCurrentUserProfile()?.let {
                ioScope.launch {
                    if (!FileUtils.canRead(file)) {
                        L.e("uploadFile does not exist at path: ${file.absolutePath}")
                        return@launch
                    }
                    val dimPair = when (msgType) {
                        MessageType.IMAGE -> {
                            MediaUtil.getImageDimensions(file.path)
                        }

                        MessageType.VIDEO -> {
                            MediaUtil.getVideoDimensions(file.path)
                        }

                        else -> {
                            null
                        }
                    }

                    val tempId = UUID.randomUUID().toString()
                    val duration = when (msgType) {
                        MessageType.VIDEO -> {
                            MediaUtil.getMediaDuration(file.path)
                        }

                        MessageType.VOICE -> {
                            audionDuration
                        }

                        else -> {
                            null
                        }
                    }

                    var dim: String? = null
                    dimPair?.let { d ->
                        dim = "${d.first}x${d.second}"
                    }
                    val extra = MessageExtra(
                        dim = dim,
                        duration = duration,
                        thumbnail = null,
                        fileName = file.name,
                        fileSize = file.length()
                    )
                    FileCacheManager.writeFileMap(file.path, file.absolutePath)
                    DBOperatorManager.saveTempDirectMessage(
                        it.pubkey,
                        tempId,
                        file.path,
                        msgType,
                        pubkey,
                        MessageSendState.PENDING.value,
                        extra,
                    )
                    // Generate thumbnails (images/videos)
                    val thumbnailFile = when (msgType) {
                        MessageType.IMAGE -> MediaUtil.createImageThumbnail(file.path)

                        MessageType.VIDEO -> MediaUtil.createVideoThumbnail(file.path)

                        else -> null
                    }
                    thumbnailFile?.let { tf -> //Write the thumbnail to the cache
                        extra.thumbnail = tf.path
                        ConversationRepo.instance.updateExtra(tempId, extra.toJson())
                        FileCacheManager.writeFileMap(tf.path, tf.absolutePath)
                    }
                    val uploadTask = file.upload(
                        fileUseType = FilePurpose.CHAT,
                        thumbnailFile = thumbnailFile,
                    )
                    ConversationUploadTracker.track(tempId, uploadTask.uploadId)
                    uploadTask.observeStatus(onSuccess = { result ->
                        ConversationUploadTracker.untrack(tempId)
                        result.data.let { data ->
                            val filePath = data.filePath ?: return@let
                            data.thumbnailPath?.let { thumbnailPath ->
                                when (msgType) {
                                    MessageType.IMAGE, MessageType.VIDEO -> {
                                        extra.thumbnail = if (isGroupOrChannel()) {
                                            thumbnailPath
                                        } else {
                                            Nip04.encrypt(thumbnailPath, it.secretKey, pubkey)
                                        }
                                    }

                                    else -> {}
                                }
                                thumbnailFile?.let { tf -> //Write the thumbnail to the cache
                                    FileCacheManager.writeFileMap(thumbnailPath, tf.absolutePath)
                                }
                            }
                            data.fileKey?.let { fileKey ->
                                extra.fileKey = if (isGroupOrChannel()) {
                                    fileKey
                                } else {
                                    Nip04.encrypt(fileKey, it.secretKey, pubkey)
                                }
                            }
                            extra.fileName =
                                if (isGroupOrChannel()) file.name else Nip04.encrypt(
                                    file.name, it.secretKey, pubkey
                                )
                            //Write the file path to the cache
                            FileCacheManager.writeFileMap(filePath, file.absolutePath)
                            ConversationRepo.instance.queryByTempId(pubkey, tempId)?.let {
                                sendMessage(
                                    filePath,
                                    msgType,
                                    extra,
                                    quoteEventId = null,
                                    tempEventId = tempId
                                )
                            }
                        }
                    }, onFailed = {
                        ConversationUploadTracker.untrack(tempId)
                        DBOperatorManager.updateConversationState(
                            tempId, MessageSendState.FAILED
                        )
                    })
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    /**
     * Upload files that were selected or shared in from outside
     */
    fun uploadFile(context: Context?, fileName: String, uri: Uri, fileSize: Long) {
        if (context == null || !FileUtils.isUriFileReadable(context, uri)) return
        UserManager.getCurrentUserProfile()?.let {
            val extra = MessageExtra(
                fileName = fileName,
                fileSize = fileSize,
            )
            val tempId = UUID.randomUUID().toString()
            val file = FileSaver.uriToExternalCacheFile(context, uri, fileName)
            extra.localUri = file?.absolutePath
            DBOperatorManager.saveTempDirectMessage(
                it.pubkey,
                tempId,
                uri.toString(),
                MessageType.FILE,
                pubkey,
                MessageSendState.PENDING.value,
                extra,
            )
            ioScope.launch {
                val uploadTask = uri.upload(
                    fileName = fileName, fileUseType = FilePurpose.CHAT
                )
                ConversationUploadTracker.track(tempId, uploadTask.uploadId)
                uploadTask.observeStatus(onSuccess = { result ->
                    ConversationUploadTracker.untrack(tempId)
                    result.data.filePath?.let { url ->
                        if (url.isNotEmpty()) {
                            file?.absolutePath?.let { path ->
                                FileCacheManager.writeFileMap(url, path)
                            }
                            extra.fileName =
                                if (isGroupOrChannel()) fileName else Nip04.encrypt(
                                    fileName, it.secretKey, pubkey
                                )
                            result.data.fileKey?.let { fileKey ->
                                extra.fileKey = if (isGroupOrChannel()) {
                                    fileKey
                                } else {
                                    Nip04.encrypt(fileKey, it.secretKey, pubkey)
                                }
                            }
                            extra.fileName =
                                if (isGroupOrChannel()) fileName else Nip04.encrypt(
                                    fileName, it.secretKey, pubkey
                                )
                            ConversationRepo.instance.queryByTempId(pubkey, tempId)?.let { c ->
                                sendMessage(
                                    url,
                                    MessageType.FILE,
                                    extra,
                                    quoteEventId = null,
                                    tempEventId = tempId
                                )
                            }
                        }
                    }
                }, onFailed = {
                    ConversationUploadTracker.untrack(tempId)
                    DBOperatorManager.updateConversationState(
                        tempId, MessageSendState.FAILED
                    )
                })
            }
        }
    }

    fun recall(eventId: String) {
        if (isGroup()) {
            val genKey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(pubkey)?.pubkey
            GroupMessageExtensionRepo.instance.query(eventId)?.let {
                it.wrapperPrivateKey?.let { pri ->
                    if (pri.isNotEmpty()) {
                        val id = NostrClient.deleteGiftWrapperEvent(
                            it.giftWrapperId ?: "",
                            it.rumorId ?: "",
                            genKey ?: "",
                            Keys(KeyUtils.derivePubkey(pri), pri)
                        ).id
                        recallTriple = Triple(id, it.giftWrapperId ?: "", eventId)
                    }
                }
            }
        } else {
            val id = NostrClient.deleteEvent(pubkey, eventId).id
            recallTriple = Triple(id, eventId, eventId)
        }
    }

    private fun loadHints(): List<ConversationItemDto>? {
        return ConversationRepo.instance.queryConversationItemDtoByHints(pubkey)
    }

    fun queryGroupMember(groupId: String?, pubkeys: Array<String>?): List<GroupMemberDto>? {
        return GroupMemberRepo.instance.querySyncByPubkeys(groupId, pubkeys)
    }

    fun queryUsers(pubkeys: Array<String>?): List<UserMetadata>? {
        return UserMetadataRepo.instance.queryByPubkeys(pubkeys?.toList() ?: emptyList())
    }

    fun generateModule(): List<HeaderItem> {
        val data = mutableListOf<HeaderItem>()
        data.add(
            HeaderItem(
                HeaderItem.ALBUM,
                R.string.chat_panel_album,
                io.mosavi.android.resource.R.drawable.ic_conversation_module_album
            )
        )
        data.add(
            HeaderItem(
                HeaderItem.CAMERA,
                R.string.chat_panel_camera,
                io.mosavi.android.resource.R.drawable.ic_conversation_module_camera
            )
        )

        ConversationCallService::class.service()?.let { callService ->
            if (isGroup()) {
                val group = callService.conversationGroupCallMenu()
                data.add(
                    HeaderItem(
                        HeaderItem.GROUP_CALL,
                        group.titleRes,
                        group.iconRes
                    )
                )
            } else if (pubkey != UserManager.getCurrentUserProfile()?.pubkey && isPrivate()) {
                val voice = callService.conversationVoiceCallMenu()
                data.add(
                    HeaderItem(
                        HeaderItem.VOICE_CALL,
                        voice.titleRes,
                        voice.iconRes
                    )
                )
                val video = callService.conversationVideoCallMenu()
                data.add(
                    HeaderItem(
                        HeaderItem.VIDEO_CALL,
                        video.titleRes,
                        video.iconRes
                    )
                )
            }
        }

        data.add(
            HeaderItem(
                HeaderItem.CONTACT_CARD,
                R.string.chat_panel_contact,
                io.mosavi.android.resource.R.drawable.ic_conversation_module_contact_card
            )
        )
        data.add(
            HeaderItem(
                HeaderItem.FILE,
                R.string.chat_panel_file,
                io.mosavi.android.resource.R.drawable.ic_conversation_module_file
            )
        )
        return data
    }

    override fun onCleared() {
        super.onCleared()
        if (::pubkey.isInitialized) {
            BurnCountdownManager.releaseChat(pubkey)
        }
        groupCallStateListener?.let {
            ConversationCallService::class.service()?.removeOnChangeListener(it)
        }
    }

    fun hasChannelBlockUserPermission(targetPubkey: String): Boolean {
        return if (isChannel()) {
            val targetRole = ChannelMemberRepo.instance.query(pubkey, targetPubkey)?.role ?: 0
            val meRole = ChannelMemberRepo.instance.query(
                pubkey, UserManager.getCurrentUserProfile()?.pubkey ?: ""
            )?.role ?: 0
            meRole > targetRole
        } else {
            false
        }
    }

}
