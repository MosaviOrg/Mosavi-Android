package io.mosavi.android.base.manager

import io.mosavi.android.base.R
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.firebase.model.NotificationData
import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.firebase.model.PushMessageExtra
import io.mosavi.android.base.firebase.model.PushVersion
import io.mosavi.android.base.model.UnreadApplyData
import io.mosavi.android.base.util.TextPreviewManager
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.ConversationRoomMetadata
import io.mosavi.android.sdk.model.schema.DeletedEvent
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.GroupMessageExtension
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.EventId
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.BurnState
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.nostr.model.PushMessageType
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.nostr.model.ShareGroup
import io.mosavi.android.sdk.nostr.model.TagType
import io.mosavi.android.sdk.nostr.model.VoiceExtra
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ContactTagRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.repo.normal.DeletedEventRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMessageExtensionRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.search.SearchWriteQueueManager
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import fr.acinq.secp256k1.Hex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque

/** Callback pair for a profile fetch: (success -> UserMetadata?, failure -> UiError). */
private typealias ProfileFetchCb = Pair<(UserMetadata?) -> Unit, (UiError) -> Unit>

object DBOperatorManager {

    var scope: CoroutineScope? = CoroutineScope(Dispatchers.IO)

    internal fun buildVoiceExtra(extra: MessageExtra): VoiceExtra {
        return VoiceExtra(false, extra.duration).apply {
            fileKey = extra.fileKey
        }
    }

    private fun Event.directMessagePeerPubkey(currentUserPubkey: String): String? {
        if (!isDirectMessage()) return null
        val isSelf = currentUserPubkey == pubkey
        return if (isSelf) getTagPubkey() else pubkey
    }

    private fun decryptDirectMessageMediaExtra(
        event: Event,
        user: User,
        extra: MessageExtra,
        decryptFileName: Boolean = false,
        decryptFileKey: Boolean = false,
        decryptThumbnail: Boolean = false,
        decryptCover: Boolean = false,
    ): MessageExtra {
        val pub = event.directMessagePeerPubkey(user.pubkey) ?: return extra
        if (decryptFileName) {
            extra.fileName?.let { extra.fileName = Nip04.decrypt(it, user.secretKey, pub) }
        }
        if (decryptFileKey) {
            extra.fileKey?.let { extra.fileKey = Nip04.decrypt(it, user.secretKey, pub) }
        }
        if (decryptThumbnail) {
            extra.thumbnail?.let { extra.thumbnail = Nip04.decrypt(it, user.secretKey, pub) }
        }
        if (decryptCover) {
            extra.cover?.let { extra.cover = Nip04.decrypt(it, user.secretKey, pub) }
        }
        return extra
    }

    fun saveDeleteEvent(event: Event) {
        if (event.kind != Event.Kind.DELETE_EVENT) {
            return
        }
        val es = event.getTagEs()
        if (event.pubkey == MossSDK.callPubkey) {
            event.content.fromJson<List<String>>()?.forEach { id ->
                val delete = DeletedEvent().apply {
                    this.id = id
                    createdAt = event.createdAt
                }
                DeletedEventRepo.instance.createOrUpdate(delete, true)
            }
        } else if (es.size == 1) {
            if (event.content.isEmpty()) {
                val delete = DeletedEvent().apply {
                    id = es[0]
                    createdAt = event.createdAt
                }
                DeletedEventRepo.instance.createOrUpdate(delete)
            }
        } else {
            es.forEach {
                val c = ConversationRepo.instance.querySync(it)
                if (c != null) {
                    val delete = DeletedEvent().apply {
                        id = it
                        createdAt = event.createdAt
                    }
                    DeletedEventRepo.instance.createOrUpdate(delete)
                    return@forEach
                }
            }
        }
    }

    fun updateConversationState(eventId: String, state: MessageSendState) {
        ConversationRepo.instance.updateState(
            eventId, state
        ) { c ->
            conversationUpdate(c)
        }
    }

    private fun conversationUpdate(c: Conversation) {
        ConversationRepo.instance.observer.onUpdate(c)
    }

    fun updateConversationState(
        isChannel: Boolean,
        it: Map.Entry<String, Event>,
        eventId: String,
        state: MessageSendState,
    ) {
        if (it.key == eventId) {
            updateConversationState(eventId, state)
            if (state == MessageSendState.SUCCESS) {
                pushMessage(isChannel, it, state, eventId)
            }
        }
    }

    fun pushGroupMessage(giftWrapperEvent: Event, originEvent: Event, state: MessageSendState) {
        if (state == MessageSendState.SUCCESS) {
            UserManager.getCurrentUserProfile()?.let { u ->
                var name: String = u.getShowName()
                GroupMemberRepo.instance.querySync(originEvent.getTagId(), u.pubkey)?.let {
                    it.alias?.let { alias ->
                        if (alias.isNotEmpty()) {
                            name = alias
                        }
                    }
                }
                // Without the group key the preview can't be encrypted; skip the push instead of sending plaintext, matching iOS
                val genPubkey = GroupKeyRepo.instance.queryLastGroupNormalKeySync(originEvent.getTagId())
                    ?.takeIf { !it.privkey.isNullOrEmpty() }?.pubkey
                if (genPubkey.isNullOrEmpty()) {
                    L.w("pushGroupMessage(): no group key, push skipped")
                    return@let
                }
                val msgType = originEvent.getMessageType()?.toInt() ?: MessageType.TEXT.value
                val pushContent = getPushContentByLimit(msgType, originEvent.content)
                val pushMsg = PushMessage(
                    msgType = msgType,
                    chatType = ConversationRoomType.PRIVATE_GROUP.value,
                    chatId = originEvent.getTagId(),
                    username = name,
                    content = if (pushContent.isEmpty()) "" else Nip44v2.encrypt(
                        pushContent,
                        u.secretKey,
                        genPubkey
                    ),
                    eventId = giftWrapperEvent.id,
                    members = null
                )
                pushMsg.genPubkey = genPubkey
                pushMsg.pubkey = u.pubkey
                pushMsg.groupName = GroupMetadataRepo.instance.querySync(pushMsg.chatId)?.name ?: ""
                val extra = originEvent.getMessageExtra()?.fromJson<MessageExtra>()
                pushMsg.mentions = extra?.mentions
                if (msgType == MessageType.VOICE.value) {
                    val ext = originEvent.getMessageExtra()?.fromJson<PushMessageExtra>()
                    ext?.version = PushVersion.V2.value
                    pushMsg.extra = ext?.toJson()
                } else {
                    pushMsg.extra = PushMessageExtra(PushVersion.V2.value).toJson()
                }
                if (isBurnHintMessage(originEvent)) {
                    pushMsg.kind = Event.Kind.BURN_CONFIG
                } else {
                    pushMsg.kind = originEvent.kind
                }
                FirebaseManager.sendMessage(pushMsg)
            }
        }
    }

    fun pushMessage(
        isChannel: Boolean,
        it: Map.Entry<String, Event>,
        state: MessageSendState,
        eventId: String,
    ) {
        if (!it.value.isTagFriendGreeting() && state == MessageSendState.SUCCESS) {
            UserManager.getCurrentUserProfile()?.let { u ->
                val name = u.getShowName()
                val msgType = it.value.getMessageType()?.toInt() ?: MessageType.TEXT.value
                val encryptContent = if (it.value.kind != Event.Kind.CHANNEL_MESSAGE) {
                    val plainText = if (it.value.content.isNotEmpty()) Nip04.decrypt(
                        it.value.content, u.secretKey, it.value.getTagPubkey()
                    ) else ""
                    when (msgType) {

                        MessageType.GROUP_CARD.value -> {
                            it.value.content.fromJson<ShareGroup>()?.let {
                                "\"${u.getShowName()}\" ${getStr(R.string.group_invitation_sender)} \"${it.name}\", ${
                                    getStr(R.string.group_invitation_prompt_action)
                                }"
                            }?.let { r ->
                                Nip44v2.encrypt(
                                    r, u.secretKey, it.value.getTagPubkey()
                                )
                            } ?: ""
                        }

                        else -> {
                            val pushContent = getPushContentByLimit(msgType, plainText)
                            if (pushContent.isEmpty()) "" else Nip44v2.encrypt(
                                pushContent,
                                u.secretKey,
                                it.value.getTagPubkey()
                            )
                        }
                    }
                } else {
                    getPushContentByLimit(msgType, it.value.content)
                }
                val pushMsg = PushMessage(
                    msgType,
                    if (isChannel) ConversationRoomType.CHANNEL.value else ConversationRoomType.PRIVATE.value,
                    it.value.getTagPubkey(),
                    name,
                    encryptContent,
                    eventId
                )
                val pushExtra = PushMessageExtra(PushVersion.V2.value)
                when (msgType) {
                    MessageType.VOICE.value -> {
                        val ext = it.value.getMessageExtra()?.fromJson<PushMessageExtra>()
                        ext?.version = pushExtra.version
                        pushMsg.extra = ext?.toJson()
                    }

                    MessageType.CALL.value -> {
                        return
                    }

                    else -> {
                        pushMsg.extra = pushExtra.toJson()
                    }
                }
                pushMsg.pubkey = u.pubkey
                if (it.value.kind == Event.Kind.CHANNEL_MESSAGE) {
                    pushMsg.channelName =
                        ChannelMetadataRepo.instance.query(pushMsg.chatId)?.name ?: ""
                }
                if (isBurnHintMessage(it.value)) {
                    pushMsg.kind = Event.Kind.BURN_CONFIG
                } else {
                    pushMsg.kind = it.value.kind
                }
                FirebaseManager.sendMessage(pushMsg)
            }
        }
    }

    /**
     * Notification preview text: text messages are cut to `notification_content_limit` characters.
     * No "..." is appended, which keeps the preview the same as before the event payload was
     * removed from pushes (the text used to be cut once for the event and the ellipsis branch
     * never ran).
     */
    private fun getPushContentByLimit(msgType: Int, content: String): String {
        val limit = RemoteConfigUtils.getChatConfig().notificationContentLimit
        return if (msgType == MessageType.TEXT.value && content.length > limit) {
            content.substring(0, limit)
        } else {
            content
        }
    }

    private val relationShipDBSubId = UUID.randomUUID().toString()

    fun updateUserMetadataByRelationship(user: User) {
        ContactRelationshipRepo.instance.observer.removeObserver(relationShipDBSubId)
        ContactRelationshipRepo.instance.observer.addObserver(
            relationShipDBSubId, object : ContactRelationshipOperateCallback {

                override fun onCreate(data: ContactRelationship) {
                    CoroutineScope(Dispatchers.IO).launch {
                        val key =
                            if (data.sourceKey == user.pubkey) data.targetKey else data.sourceKey
                        key?.let {
                            updateUserProfile(listOf(it), false)
                        }
                    }
                    createContact(data, user)
                }

                override fun onUpdate(data: ContactRelationship) {

                }

                override fun onDelete(data: ContactRelationship) {
                }
            })
    }

    private fun createContact(
        data: ContactRelationship,
        user: User,
    ) {
        if (data.state == RelationShipState.ACCEPT.value && !data.deleted) {
            val c = Contact().apply {
                pubkey = if (data.sourceKey == user.pubkey) data.targetKey else data.sourceKey
                type = data.type
            }
            UncheckApplyCountManager.remove(c.pubkey)
            ContactRepo.instance.createOrUpdate(c)
        }
    }

    fun saveRelationship(
        event: Event, user: User, isBatchFetchUserProfile: Boolean = false
    ) {
        if (event.kind != Event.Kind.MOSS_FRIENDSHIP) {
            return
        }
        L.i(event.toJson())
        val isSelf = user.pubkey == event.pubkey
        val pub = if (isSelf) event.getTagPubkey() else event.pubkey
        val msg = Nip44v2.decrypt(
            event.content, user.secretKey, pub
        )
        msg?.fromJson<RelationShip>()?.let { s ->
            val cr = ContactRelationship().apply {
                sourceKey = event.pubkey
                targetKey = event.getTagPubkey()
                type = FriendType.MOSS.value
                state = s.state
                text = s.text
                deleted = s.deleted
                stateTime = s.stateTime
                deletedTime = s.deletedTime
                blocked = s.blocked
                blockedTime = s.blockedTime
                eventCreatedAt = event.createdAt
            }
            // Drop old events directly, to avoid recreating contacts, inserting greeting messages or unhiding conversations
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(cr.sourceKey, cr.targetKey)
                ?.takeIf { cr.eventCreatedAt < it.eventCreatedAt }
                ?.let { return }
            ContactRelationshipRepo.instance.createOrUpdate(user.pubkey, cr)
            val createdAt = s.stateTime
            if (s.state == RelationShipState.ACCEPT.value) {
                val c = ContactRepo.instance.safeQuery(pub)
                if (c == null) {
                    createContact(cr, user)
                }
                if (ConversationRepo.instance.safeQueryByMessageType(
                        pub, MessageType.GREETING_HINT.value
                    ) == null
                ) {
                    val plaintext = getStr(R.string.chat_single_content_new_added_greetings_sector)
                    val tags = listOf(
                        listOf("p", pub), listOf(
                            TagType.MESSAGE_TYPE.value, MessageType.GREETING_HINT.value.toString()
                        )
                    )
                    val id =
                        Event.generateId(pub, createdAt - 1, Event.Kind.DIRECT_MESSAGE, tags, "")
                    val greetingEvent = Event(
                        Hex.encode(id),
                        pub,
                        createdAt - 1,
                        Event.Kind.DIRECT_MESSAGE,
                        tags,
                        plaintext,
                        ""
                    )
                    saveDirectMessage(
                        greetingEvent,
                        MessageSendState.SUCCESS,
                        user,
                        pub,
                        plaintext,
                        tempEventId = null,
                        isBatchFetchUserProfile
                    )
                }
                addHintEvent(
                    user, isSelf, event, pub, createdAt, isBatchFetchUserProfile
                )
                if (!isSelf) {
                    var ocr = ConversationRoomRepo.instance.safeQuery(pub)
                    if (ocr == null) {
                        ocr = ConversationRoom().apply {
                            id = pub
                            type = ConversationRoomType.PRIVATE.value
                            isMute = false
                            isSticky = false
                            isHide = false
                            hideAt = 0
                            deletedMsgAt = 0
                            lastReadedAt = 0
                            chatting = true
                            this.createdAt = 0
                        }
                    } else if (ocr.type == ConversationRoomType.PRIVATE.value) {
                        ocr.chatting = true
                        ocr.isHide = false
                        ocr.hideAt = 0
                        ocr.createdAt = 0
                        ocr.isMute = false
                        ocr.isSticky = false
                    }
                    ConversationRoomRepo.instance.createOrUpdate(ocr)
                }
            } else if (s.state == RelationShipState.APPLY.value) {
                // Mutual requests: whether handling our own APPLY or receiving the other side's APPLY,
                // as long as both records are non-deleted APPLY/ACCEPT, add the other side as a contact.
                // The old user.pubkey == event.pubkey restriction was removed to avoid missing the Contact when "the other side's request arrives later".
                val otherSource = if (isSelf) event.getTagPubkey() else user.pubkey
                val otherTarget = if (isSelf) user.pubkey else event.pubkey
                ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                    otherSource, otherTarget
                )?.let { ncr ->
                    if (ncr.sourceKey != null && !ncr.deleted && !cr.deleted && (ncr.state == RelationShipState.APPLY.value || ncr.state == RelationShipState.ACCEPT.value)) {
                        ContactRepo.instance.createOrUpdate(Contact().apply {
                            pubkey = pub
                            type = FriendType.MOSS.value
                        })
                        // Mutual requests automatically become friends; create the conversation room at the same time so both sides can enter the chat.
                        // Can't use the !isSelf guard from the ACCEPT branch here: room creation is triggered by "whichever event arrives later",
                        // which may be our own APPLY, so the guard would cause it to be missed again.
                        var ocr = ConversationRoomRepo.instance.safeQuery(pub)
                        if (ocr == null) {
                            ocr = ConversationRoom().apply {
                                id = pub
                                type = ConversationRoomType.PRIVATE.value
                                isMute = false
                                isSticky = false
                                isHide = false
                                hideAt = 0
                                deletedMsgAt = 0
                                lastReadedAt = 0
                                chatting = true
                                this.createdAt = 0
                            }
                        } else if (ocr.type == ConversationRoomType.PRIVATE.value) {
                            ocr.chatting = true
                            ocr.isHide = false
                            ocr.hideAt = 0
                            ocr.createdAt = 0
                            ocr.isMute = false
                            ocr.isSticky = false
                        }
                        ConversationRoomRepo.instance.createOrUpdate(ocr)
                    }
                }
            }
            addUncheckApplyCount(user)
        }
    }

    private var debounceJob: Job? = null
    private fun addUncheckApplyCount(user: User, debounceTime: Long = 2000L) {
        debounceJob?.cancel()
        debounceJob = CoroutineScope(Dispatchers.IO).launch {
            delay(debounceTime)
            ContactRelationshipRepo.instance.queryAll(user.pubkey, FriendType.MOSS)
                .catchDBException {
                    L.e(it)
                }.collect { list ->
                    val filter =
                        list.filter { it.sourceKey != user.pubkey && it.state == RelationShipState.APPLY.value && it.stateTime > TimeUtils.get3DayAgo() }
                    filter.forEach { item ->
                        UncheckApplyCountManager.add(
                            UnreadApplyData(
                                true, item.sourceKey ?: "", item.stateTime
                            )
                        )
                    }
                }
        }
    }

    private fun addHintEvent(
        user: User,
        isSelf: Boolean,
        event: Event,
        pub: String,
        createdAt: Long,
        isBatchFetchUserProfile: Boolean
    ) {
        if (ConversationRepo.instance.safeQueryByMessageType(
                pub, MessageType.START_CHAT_HINT.value
            ) == null
        ) {
            var addPubkey = user.pubkey
            val plaintext = if (isSelf) {
                getStr(R.string.chat_single_content_new_added_self_android)
            } else {
                addPubkey = event.pubkey
                getStr(R.string.chat_single_content_new_added_opposite)
            }
            val tags = listOf(
                listOf("p", pub), listOf(
                    TagType.MESSAGE_TYPE.value, MessageType.START_CHAT_HINT.value.toString()
                )
            )
            val id = Event.generateId(
                event.pubkey, createdAt, Event.Kind.DIRECT_MESSAGE, tags, ""
            )
            val addedEvent = Event(
                Hex.encode(id), addPubkey, createdAt, Event.Kind.DIRECT_MESSAGE, tags, plaintext, ""
            )
            saveDirectMessage(
                addedEvent,
                MessageSendState.SUCCESS,
                user,
                pub,
                plaintext,
                tempEventId = null,
                isBatchFetchUserProfile
            )
        }
    }

    /**
     * Saves chat info
     */
    fun saveMossUserMetadataExtraInfo(
        event: Event,
        user: User,
        groupOnlyUpdate: Boolean
    ): ConversationRoom? {
        try {
            if (event.kind != Event.Kind.MOSS_USER_METADATA_EXTRA_INFO) {
                return null
            }
            val isSelf = user.pubkey == event.pubkey
            val recipientPubkey = event.getTagPubkey()
            if (isSelf) {
                L.d { "saveMossUserMetadataExtraInfo $recipientPubkey ${event.pubkey}" }
                val msg = Nip44v2.decrypt(
                    event.content, user.secretKey, user.pubkey
                )
                val extra = msg?.fromJson<MetaDataExternalInfo>()
                extra?.let {
                    if (it.type == ConversationRoomType.PRIVATE.value) {
                        UserMetadataRepo.instance.updateAliasAndRemark(recipientPubkey, it)
                        ContactTagRepo.instance.updateTags(recipientPubkey, it)
                    }
                    L.d {
                        "saveMossUserMetadataExtraInfo ${it.toJson()}"
                    }
                    val cr = ConversationRoom().apply {
                        id = recipientPubkey
                        type = it.type
                        isMute = it.isMute
                        isSticky = it.isSticky
                        isHide = it.isHide
                        hideAt = if (it.isHide) event.createdAt else 0
                        deletedMsgAt = it.deletedMsgAt
                        lastReadedAt = it.lastReadedAt
                        createdAt = event.createdAt
                        chatting = it.chatting
                    }
                    // Another device cleared the chat history: delete messages and indexes before that time on this device, otherwise they're still searchable
                    val newDeletedMsgAt = it.deletedMsgAt
                    DBHelper.runInQueue {
                        val old = ConversationRoomRepo.instance.safeQuery(recipientPubkey)?.deletedMsgAt ?: 0
                        if (newDeletedMsgAt > old) {
                            ConversationRepo.instance.deleteByRoomBefore(recipientPubkey, newDeletedMsgAt)
                        }
                    }
                    if (it.type == ConversationRoomType.PRIVATE_GROUP.value) {
                        if (groupOnlyUpdate) {
                            ConversationRoomRepo.instance.updateAsync(cr)
                        } else {
                            ConversationRoomRepo.instance.createOrUpdate(cr)
                        }
                    } else {
                        ConversationRoomRepo.instance.createOrUpdate(cr)
                    }
                    if (it.type == ConversationRoomType.PRIVATE_GROUP.value) {
                        GroupMetadataRepo.instance.updateByMetaExtraInfo(
                            recipientPubkey, it.remark, it.saveToContacts, it.onScreenNames
                        )
                    } else if (it.type == ConversationRoomType.CHANNEL.value) {
                        ChannelMetadataRepo.instance.updateByMetaExtraInfo(
                            recipientPubkey, it.remark, it.saveToContacts, it.onScreenNames
                        )
                    }
                    return cr
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
        return null
    }

    /**
     * Saves a direct message and sends a notification
     * Used when Firebase isn't available
     * @param event Event the DM event
     * @param user User the current user
     * @param isBatchFetchUserProfile whether to batch-fetch user profiles
     * @param isFetchRoomHistory whether this is fetching room history
     */
    fun saveNostrDirectMessageAndSendNotification(
        event: Event,
        user: User,
        isBatchFetchUserProfile: Boolean = false,
        isFetchRoomHistory: Boolean = false,
    ) {
        sendNotification(
            ConversationRoomType.PRIVATE.value, event, user
        )
        saveNostrDirectMessage(event, user, isBatchFetchUserProfile, isFetchRoomHistory)
    }

    /**
     * Saves a direct message
     * @param event Event the DM event
     * @param user User the current user
     * @param isBatchFetchUserProfile whether to batch-fetch user profiles
     * @param isFetchRoomHistory whether this is fetching room history
     */
    fun saveNostrDirectMessage(
        event: Event,
        user: User,
        isBatchFetchUserProfile: Boolean = false,
        isFetchRoomHistory: Boolean = false,
        isRepair: Boolean = false,
    ) {
        if (!event.isDirectMessage() || event.pubkey == MossSDK.callPubkey) {
            return
        }
        L.d(event.toJson())
        val isSelf = user.pubkey == event.pubkey
        val pub = if (isSelf) event.getTagPubkey() else event.pubkey
        try {
            val msg = Nip04.decrypt(
                event.content, user.secretKey, pub
            )
            if (event.isTagFriendGreeting()) {
                // Greeting
                val pair = generateConversation(event, msg, pub, MessageSendState.SUCCESS, user)
                val dm = pair.second
                dm.type = MessageType.GREETING.value
                L.i("save greeting ${event.id}")
                ConversationRepo.instance.createOrUpdate(dm, isFetchRoomHistory)
            } else {
                // Regular message
                saveDirectMessage(
                    event,
                    MessageSendState.SUCCESS,
                    user,
                    pub,
                    msg,
                    tempEventId = null,
                    isBatchFetchUserProfile,
                    isFetchRoomHistory,
                    isRepair
                )
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    fun saveChannelMessageAndSendNotification(
        user: User,
        event: Event,
    ) {
        if (event.kind != Event.Kind.CHANNEL_MESSAGE) {
            return
        }
        saveChannelMessage(user, event, MessageSendState.SUCCESS)
        sendNotification(
            ConversationRoomType.CHANNEL.value, event, user
        )
    }


    fun sendNotification(chatType: Int, event: Event, user: User) {
        // Local notification for incoming messages (also covers devices where push isn't delivered, e.g. without GMS)
        if (scope == null) scope = CoroutineScope(Dispatchers.IO)
        scope?.launch {
            if (chatType == ConversationRoomType.PRIVATE.value && event.isDirectMessage()) {
                if (event.pubkey == user.pubkey) {
                    return@launch
                }
                ConversationRepo.instance.querySync(event.id)?.let {
                    return@launch
                }
                if (event.getTagDisappearing() != null) {
                    return@launch
                }
                var msgType = event.getMessageType()?.toInt() ?: kotlin.run {
                    MessageType.TEXT.value
                }
                val msg = if (event.content.isEmpty()) "" else Nip04.decrypt(
                    event.content, user.secretKey, event.pubkey
                )
                if (event.isTagFriendGreeting()) {
                    msgType = PushMessageType.APPLY.value
                }
                val um = UserMetadataRepo.instance.safeQuery(event.pubkey)
                val d = NotificationData(
                    msgType,
                    chatType,
                    event.pubkey,
                    um?.getShowName() ?: "",
                    msg,
                    event.id,
                    extra = event.getMessageExtra(),
                    groupName = null,
                    mentions = null,
                    pubkey = null,
                    genPubkey = null,
                    userPubkey = event.pubkey
                )
                if (event.isTagFriendGreeting()) {
                    NotificationManager.listener?.onSend(d)
                } else {
                    ConversationRoomRepo.instance.safeQuery(event.pubkey)?.let { room ->
                        if (room.isMute == false) {
                            NotificationManager.listener?.onSend(d)
                        }
                    }
                }
            } else if (chatType == ConversationRoomType.PRIVATE_GROUP.value && event.kind == Event.Kind.GIFT_WARP && (event.getTagKind() == Event.Kind.MOSS_GROUP_MESSAGE.toString() || event.getTagKind() == Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString())) {
                val genPubKey = event.getTagPubkey()
                GroupKeyRepo.instance.queryNormalKeyByPubKeySync(genPubKey)?.let { gp ->
                    gp.privkey?.let { priKey ->
                        // Same checks as the save path (saveGiftWarp), so a forged bridge or rumor can't show a spoofed sender
                        Nip44v2.decrypt(event.content, priKey, event.pubkey)?.fromJson<Event>()
                            ?.takeIf { isValidBridge(event, it) }
                            ?.let {
                                val originEvent = Nip44v2.decrypt(
                                    it.content, priKey, it.pubkey
                                )?.fromJson<Event>()?.takeIf { ev -> isValidRumor(event, it, ev, gp.id) }
                                originEvent?.let { ev ->
                                    val pubkey = ev.getTagReplace() ?: ev.pubkey
                                    if (pubkey == user.pubkey) {
                                        return@launch
                                    }
                                    ConversationRepo.instance.querySync(ev.id)?.let {
                                        return@launch
                                    }
                                    if (ev.getTagDisappearing() != null) {
                                        return@launch
                                    }
                                    val msgType = ev.getMessageType()?.toInt() ?: kotlin.run {
                                        MessageType.TEXT.value
                                    }
                                    if (msgType == MessageType.GROUP_NOTIFICATION.value) return@launch
                                    val um = UserMetadataRepo.instance.safeQuery(pubkey)
                                    val gm = GroupMetadataRepo.instance.querySync(gp.id)
                                    if (um == null || gm == null) {
                                        delay(200)
                                    }
                                    val extra = ev.getMessageExtra()?.fromJson<MessageExtra>()
                                    val d = NotificationData(
                                        msgType,
                                        chatType,
                                        gp.id ?: "",
                                        um?.getShowName() ?: "",
                                        if (ev.content.isEmpty()) "" else Nip44v2.encrypt(
                                            ev.content, user.secretKey, gp.pubkey ?: ""
                                        ),
                                        event.id,
                                        extra = ev.getMessageExtra(),
                                        groupName = gm?.name,
                                        mentions = extra?.mentions?.toJson(),
                                        pubkey = user.pubkey,
                                        genPubkey = gp.pubkey,
                                        userPubkey = pubkey,
                                    )
                                    ConversationRoomRepo.instance.safeQuery(gp.id)?.let { room ->
                                        if (room.isMute == false && GroupMemberRepo.instance.hasMe(
                                                room.id, user.pubkey
                                            ) == true
                                        ) {
                                            NotificationManager.listener?.onSend(d)
                                        }
                                    }
                                }
                            }
                    }
                }
            } else if (chatType == ConversationRoomType.CHANNEL.value) {
                if (event.pubkey == user.pubkey || event.pubkey == MossSDK.callPubkey) {
                    return@launch
                }
                ConversationRepo.instance.querySync(event.id)?.let {
                    return@launch
                }
                if (event.getTagDisappearing() != null) {
                    return@launch
                }
                var msgType = event.getMessageType()?.toInt() ?: kotlin.run {
                    MessageType.TEXT.value
                }
                val msg = event.content
                if (event.isTagFriendGreeting()) {
                    msgType = PushMessageType.APPLY.value
                }
                val um = UserMetadataRepo.instance.safeQuery(event.pubkey)
                val channelId = event.getTagPubkey()
                val d = NotificationData(
                    msgType,
                    chatType,
                    channelId,
                    um?.getShowName() ?: "",
                    msg,
                    event.id,
                    extra = event.getMessageExtra(),
                    groupName = null,
                    mentions = null,
                    pubkey = null,
                    genPubkey = null,
                    userPubkey = event.pubkey
                )
                d.channelName = ChannelMetadataRepo.instance.query(channelId)?.name
                NotificationManager.listener?.onSend(d)
            }
        }
    }

    private fun saveDirectMessage(
        event: Event,
        sendState: MessageSendState,
        user: User,
        pub: String,
        msg: String,
        tempEventId: String? = null,
        isBatchFetchUserProfile: Boolean,
        isFetchRoomHistory: Boolean = false,
        isRepair: Boolean = false
    ) {
        if (!event.isDirectMessage()) {
            return
        }
        val pair = generateConversation(event, msg, pub, sendState, user, tempEventId)
        saveConversationPair(user, pair, msg, isBatchFetchUserProfile, isFetchRoomHistory, isRepair)
        if (ContactRepo.instance.safeQuery(pub) != null) {
            val room = ConversationRoomRepo.instance.safeQuery(pub)
            if (room == null) {
                ConversationRoom().apply {
                    id = pub
                    type = ConversationRoomType.PRIVATE.value
                    isMute = false
                    isSticky = false
                    isHide = false
                    hideAt = 0
                    deletedMsgAt = 0
                    lastReadedAt = 0
                    chatting = true
                    this.createdAt = 0
                    ConversationRoomRepo.instance.createOrUpdate(this)
                }
            } else {
                if (room.isHide == true || !room.chatting) {
                    if (ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                            user.pubkey, pub
                        )?.blocked == true
                    ) {
                        return
                    } else {
                        room.isHide = false
                        room.chatting = true
                    }
                    if ((pair.second.createdAt ?: 0) > (room.deletedMsgAt ?: 0)) {
                        // Persist locally first so it shows on the home page immediately, without relying on the 39302 echo (works for offline send/receive too)
                        ConversationRoomRepo.instance.updateChatting(pub, true, true)
                        updateMetadataExtraInfo(room, pub)
                    }
                }
            }
        }
    }

    private fun saveConversationPair(
        user: User,
        pair: Pair<Int, Conversation>,
        msg: String,
        isBatchFetchUserProfile: Boolean,
        isFetchRoomHistory: Boolean = false,
        isRepair: Boolean
    ) {
        val msgType = pair.first
        val dm = pair.second
        if (isRepair) {
            ConversationRepo.instance.foreUpdate(dm)
        } else {
            ConversationRepo.instance.createOrUpdate(dm, isFetchRoomHistory) {
                conversationUpdate(it)
            }
        }

        if (msgType == MessageType.CONTACT_CARD.value) {
            val isSelf = user.pubkey == dm.pubkey
            if (!isSelf) {
                val npubHex = EncodingUtils.npubNostrUriToNpubHex(msg)
                if (npubHex != null) {
                    updateUserProfile(listOf(npubHex), isBatchFetchUserProfile)
                    CoroutineScope(Dispatchers.IO).launch {
                        delay(200)
                        conversationUpdate(dm)
                    }
                }
            }
        }
        // Not parsed for now
//        if (msgType == MessageType.TEXT.value) {
//            CoroutineScope(Dispatchers.IO).launch {
//                var ext = MessageExtra()
//                dm.extra?.let {
//                    it.fromJson<MessageExtra>()?.let { ex ->
//                        ext = ex
//                    }
//                } ?: run {
//                    ext = MessageExtra()
//                }
//                ext.previews = mutableListOf()
//                val jobs = mutableListOf<Job>()
//                val urls = RegexUtil.matchUrls(msg)
//                if (urls.isNotEmpty()) {
//                    val job = launch {
//                        parseTextPreview(0, urls, ext) {
//                            L.i(it.toJson())
//                            if (!it.previews.isNullOrEmpty()) {
//                                ConversationRepo.instance.updateExtra(
//                                    dm.id, ext.toJson()
//                                )
//                            }
//                        }
//                    }
//                    jobs.add(job)
//                }
//                val nostrs = RegexUtil.matchNostrs(msg)
//                if (nostrs.isNotEmpty()) {
//                    val job = launch {
//                        val profileIds = mutableListOf<String>()
//                        nostrs.forEach {
//                            if (it.startsWith("${EncodingUtils.NOSTR_SCHEME}:${EncodingUtils.NPUB}")) {
//                                EncodingUtils.npubNostrUriToNpubHex(msg)?.let { hex ->
//                                    profileIds.add(hex)
//                                }
//                            } else if (it.startsWith("${EncodingUtils.NOSTR_SCHEME}:${EncodingUtils.NOTE}")) {
//                                // TODO subscribe to note
//                            } else if (it.startsWith("${EncodingUtils.NOSTR_SCHEME}:${EncodingUtils.EVENT}")) {
//                                // TODO subscribe to event
//                            }
//                        }
//                        updateUserProfile(profileIds, isBatchFetchUserProfile)
//                    }
//                    jobs.add(job)
//                }
//                jobs.joinAll()
//            }
//        }
    }

    fun generateConversation(
        event: Event,
        msg: String,
        roomId: String?,
        sendState: MessageSendState,
        user: User,
        tempEventId: String? = null,
    ): Pair<Int, Conversation> {
        val messageTypeStr = event.getMessageType()
        var msgType = MessageType.TEXT.value
        messageTypeStr?.let {
            msgType = it.toInt()
        } ?: run {
            msgType = MessageType.TEXT.value
        }
        var msgStr = msg
        if (event.getTagDisappearing() != null) {
            msgType = MessageType.BURN_STATE.value
            val userInfo = GroupMemberRepo.instance.queryDtoNameSync(roomId, event.pubkey)
            msgStr = dealBurnHintMessageContent(event, userInfo, user)
        }
        val replace = event.getTagReplace()
        val sendPubkey = if (replace.isNullOrBlank()) event.pubkey else replace
        val dm = Conversation().apply {
            id = event.id
            pubkey = sendPubkey
            kind = event.kind
            tags = event.tags.toJson()
            content = event.content
            plaintext = msgStr
            chatId = roomId
            type = msgType
            state = sendState.value
            createdAt = event.createdAt
            parentId = event.getQuoteId()
            tempId = tempEventId
            isDisappearing = event.isTagBurn() == true
        }
        when (msgType) {
            MessageType.VOICE.value -> {
                event.getMessageExtra()?.fromJson<MessageExtra>()?.let { ext ->
                    decryptDirectMessageMediaExtra(event, user, ext, decryptFileKey = true)
                    val voiceExtra = buildVoiceExtra(ext)
                    dm.extra = addTtlExtra(voiceExtra, dm, event).toJson()
                }
            }

            MessageType.FILE.value -> {
                event.getMessageExtra()?.fromJson<MessageExtra>()?.let { ext ->
                    decryptDirectMessageMediaExtra(
                        event,
                        user,
                        ext,
                        decryptFileName = true,
                        decryptFileKey = true,
                    )
                    ext.localUri = FileCacheManager.getLocalPath(msgStr)
                    dm.extra = addTtlExtra(ext, dm, event).toJson()
                }
            }

            MessageType.IMAGE.value -> {
                event.getMessageExtra()?.fromJson<MessageExtra>()?.let { ext ->
                    decryptDirectMessageMediaExtra(
                        event,
                        user,
                        ext,
                        decryptFileName = true,
                        decryptFileKey = true,
                        decryptThumbnail = true,
                    )
                    dm.extra = addTtlExtra(ext, dm, event).toJson()
                }
            }

            MessageType.VIDEO.value -> {
                event.getMessageExtra()?.fromJson<MessageExtra>()?.let { ext ->
                    decryptDirectMessageMediaExtra(
                        event,
                        user,
                        ext,
                        decryptCover = true,
                        decryptFileName = true,
                        decryptFileKey = true,
                        decryptThumbnail = true,
                    )
                    dm.extra = addTtlExtra(ext, dm, event).toJson()
                }
            }

            MessageType.GROUP_NOTIFICATION.value -> {
                val extra = event.getMessageExtra()?.fromJson<MessageExtra>() ?: MessageExtra()
                dm.extra = addTtlExtra(extra, dm, event).toJson()
            }

            else -> {
                var extraTTL: Long? = null
                if (dm.isDisappearing) {
                    event.getTagTtl()?.let {
                        dm.burnAt = it.toLong()
                        extraTTL = it.toLong()
                    }
                }
                if (event.getTagDisappearing() != null) {
                    val ttl = (event.getTagDisappearingTtl() ?: "1").toLong()
                    extraTTL = ttl
                }
                event.getMessageExtra()?.let { extra ->
                    val jo = JSONObject(extra)
                    if (extraTTL != null) {
                        jo.put("ttl", extraTTL)
                    }
                    // Save extra directly for compatibility with historical data
                    dm.extra = jo.toString()
                } ?: run {
                    if (extraTTL != null) {
                        dm.extra = MessageExtra(ttl = extraTTL).toJson()
                    }
                }
            }
        }
        return Pair(msgType, dm)
    }

    private fun addTtlExtra(extra: MessageExtra, dm: Conversation, event: Event): MessageExtra {
        if (dm.isDisappearing) {
            event.getTagTtl()?.let {
                dm.burnAt = it.toLong()
                extra.ttl = it.toLong()
            }
        }
        return extra
    }


    fun updateMetadataExtraInfo(
        room: ConversationRoom,
        pub: String,
    ) {
        val metaExtra = MetaDataExternalInfo()
        metaExtra.chatting = room.chatting
        metaExtra.type = room.type ?: ConversationRoomType.PRIVATE.value
        metaExtra.isMute = room.isMute ?: false
        metaExtra.isSticky = room.isSticky ?: false
        metaExtra.isHide = room.isHide ?: false
        metaExtra.deletedMsgAt = room.deletedMsgAt ?: 0
        metaExtra.lastReadedAt = room.lastReadedAt ?: 0
        CoroutineScope(Dispatchers.IO).launch {
            ContactTagRepo.instance.queryTags(pub).catchDBException {
                L.e(it)
            }.collect { tags ->
                if (room.type == ConversationRoomType.PRIVATE.value) {
                    // Accepting a friend inserts the room; prevent a remark name entered at the same time from being overwritten.
                    delay(1000)
                    UserMetadataRepo.instance.safeQuery(pub)?.let { u ->
                        metaExtra.alias = u.alias ?: ""
                        metaExtra.remark = u.remark ?: ""
                        metaExtra.tags = tags
                        publishMetadataExtraInfo(pub, metaExtra)
                    }
                } else if (room.type == ConversationRoomType.PRIVATE_GROUP.value) {
                    GroupMetadataRepo.instance.querySync(pub)?.let { g ->
                        metaExtra.remark = g.remark ?: ""
                        metaExtra.onScreenNames = g.onScreenNames
                        metaExtra.saveToContacts = g.saveToContacts
                        publishMetadataExtraInfo(pub, metaExtra)
                    }
                } else if (room.type == ConversationRoomType.CHANNEL.value) {
                    ChannelMetadataRepo.instance.query(pub)?.let { g ->
                        metaExtra.remark = g.remark ?: ""
                        metaExtra.onScreenNames = g.onScreenNames
                        metaExtra.saveToContacts = g.saveToContacts
                        publishMetadataExtraInfo(pub, metaExtra)
                    }
                }
            }
        }
    }

    fun saveTempDirectMessage(
        myPubkey: String,
        tempEventId: String,
        tempContent: String,
        tempMsgType: MessageType,
        roomId: String,
        msgState: Int,
        extra: MessageExtra?
    ) {
        val dm = Conversation().apply {
            pubkey = myPubkey
            tempId = tempEventId
            id = tempEventId
            plaintext = tempContent
            type = tempMsgType.value
            chatId = roomId
            state = msgState
            createdAt = MossSDK.getTimestamp() - 1
            this.extra = extra?.toJson()
        }
        ConversationRepo.instance.createTemp(dm)
    }

    private fun parseTextPreview(
        position: Int,
        urls: List<String>,
        results: MessageExtra,
        callback: ((MessageExtra) -> Unit),
    ) {
        if (position <= urls.size - 1) {
            TextPreviewManager.loadPreview(urls[position]) { result ->
                result?.let {
                    results.previews?.add(result)
                }
                parseTextPreview(position + 1, urls, results, callback)
            }
        } else {
            callback.invoke(results)
        }
    }

    private fun dealBurnHintMessageContent(
        event: Event, userInfo: GroupMemberDto?, currentUser: User
    ): String {
        return if (event.getTagDisappearing().equals(BurnState.OPEN.value)) {
            if (currentUser.pubkey == userInfo?.pubkey) {
                getStr(
                    R.string.chat_disappear_msg_chat_page_self_enabled_tip,
                    TimeUtils.parseTTL(event.getTagDisappearingTtl()?.toLong()).third
                )
            } else {
                getStr(
                    R.string.chat_disappear_msg_chat_page_other_enabled_tip,
                    userInfo?.getShowName(userInfo.pubkey) ?: "",
                    TimeUtils.parseTTL(event.getTagDisappearingTtl()?.toLong()).third
                )
            }
        } else {
            if (currentUser.pubkey == userInfo?.pubkey) {
                getStr(R.string.chat_disappear_msg_chat_page_self_disabled_tip)
            } else {
                getStr(
                    R.string.chat_disappear_msg_chat_page_other_disabled_tip,
                    userInfo?.getShowName(userInfo.pubkey) ?: ""
                )
            }
        }
    }

    fun isBurnHintMessage(event: Event): Boolean {
        return event.getTagDisappearing() != null
    }

    fun addSendDMEvent(event: Event) {
        RelaySubscribeManager.sendDMEvents[event.id] = event
    }

    fun saveDirectMessage(
        user: User, event: Event, sendState: MessageSendState, tempEventId: String? = null
    ) {
        addSendDMEvent(event)
        val isSelf = user.pubkey == event.pubkey
        val pub = if (isSelf) event.getTagPubkey() else event.pubkey
        val msg = Nip04.decrypt(
            event.content, user.secretKey, pub
        )
        saveDirectMessage(
            event, sendState, user, pub, msg, tempEventId, isBatchFetchUserProfile = false
        )
    }

    fun addSendChannelMessageEvent(event: Event) {
        RelaySubscribeManager.sendChannelEvents[event.id] = event
    }

    /**
     * Saves a channel message
     */
    fun saveChannelMessage(
        user: User,
        event: Event,
        sendState: MessageSendState,
        tempEventId: String? = null,
        isFetchRoomHistory: Boolean = false,
        isRepair: Boolean = false,
    ) {
        if (!event.isChannelMessage()) {
            return
        }
        val roomId = event.getTagPubkey()
        val extra = event.getMessageExtra()?.fromJson<MessageExtra>()
        val upk = user.pubkey
        var hasMention = false
        if (extra?.mentionAll == true && upk != event.pubkey) {
            hasMention = true
        } else if (extra?.mentions?.contains(upk) == true) {
            hasMention = true
        }
        if (hasMention) {
            ChannelMetadataRepo.instance.updateMentionCheck(
                roomId, event.createdAt
            )
        }
        val pair = generateConversation(
            event,
            event.content,
            event.getTagP(),
            sendState,
            user,
            tempEventId
        )
        saveConversationPair(user, pair, event.content, false, isFetchRoomHistory, isRepair)
        ConversationRoomRepo.instance.safeQuery(roomId)?.let { room ->
            if (room.isHide == true || !room.chatting) {
                ConversationRoomRepo.instance.updateChatting(roomId, true)
            }
        }
    }

    fun saveUserMetadata(event: Event): UserMetadata? {
        if (event.kind != Event.Kind.METADATA) {
            return null
        }
        val u = event.content.fromJson<UserMetadata>()?.let {
            UserMetadata().apply {
                pubkey = event.pubkey
                name = it.name
                displayName = it.displayName
                picture = it.picture
                about = it.about
                gender = it.gender
                location = it.location
                website = it.website
                banner = it.banner
                deleted = it.deleted
                createdAt = event.createdAt
                lastFetchAt = MossSDK.getTimestamp()
            }
        } ?: run {
            UserMetadata().apply {
                pubkey = event.pubkey
                // Prevent it from being treated as invalid and deleted
                createdAt = 1
            }
        }
        UserMetadataRepo.instance.createOrUpdate(u)
        return u
    }

    suspend fun deleteRoomConversations(
        pubkey: String,
        onFailure: suspend ((UiError) -> Unit),
        onFinish: (EventId) -> Unit,
        callback: ((MetaDataExternalInfo) -> Unit)? = null
    ) {
        val published = withContext(Dispatchers.IO) {
            ConversationRoomRepo.instance.safeQuery(pubkey) ?: return@withContext false
            // Reuse the assembly logic that fills fields by conversation type: group/channel remarks, save-to-contacts and show-member-nicknames aren't cleared
            val eventId = updateMetadataExtraInfo(pubkey) {
                val now = MossSDK.getTimestamp()
                it.deletedMsgAt = now
                it.lastReadedAt = now
                it.chatting = true
                callback?.invoke(it)
            }.id
            // Return right after sending: the OK receipt is dispatched synchronously on the WS thread, so switching back to the caller thread before the callback would leave a window for a missed check
            onFinish(eventId)
            true
        }
        if (!published) onFailure(DBError.DBError())
    }


    private var batchMemberAddMemberEvent = ConcurrentLinkedDeque<Pair<String, GroupKey>>()


    fun saveGiftWarpAndSendNotification(
        event: Event,
        user: User,
        isBatchFetchUserProfile: Boolean = false,
        isFetchRoomHistory: Boolean = false,
    ): Event? {
        sendNotification(
            ConversationRoomType.PRIVATE_GROUP.value, event, user
        )
        val originEvent = saveGiftWarp(
            event,
            user,
            isBatchFetchUserProfile,
            isFetchRoomHistory,
        )
        return originEvent
    }

    /**
     * Group event sync must always use the rumor event's time
     */
    fun saveGiftWarp(
        event: Event,
        user: User,
        isBatchFetchUserProfile: Boolean = false,
        isFetchRoomHistory: Boolean = false,
        genKey: GroupKey? = null
    ): Event? {
        if (event.kind != Event.Kind.GIFT_WARP) {
            return null
        }
        L.i(event.toJson())
        var originEvent: Event? = null
        when (event.getTagKind()) {

            Event.Kind.MOSS_GROUP_MESSAGE.toString(), Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString() -> {
                val genPubKey = event.getTagPubkey()
                if (genKey != null) {
                    genKey.privkey?.let { priKey ->
                        Nip44v2.decrypt(event.content, priKey, event.pubkey)?.fromJson<Event>()
                            ?.takeIf { isValidBridge(event, it) }
                            ?.let {
                                originEvent = Nip44v2.decrypt(
                                    it.content, priKey, it.pubkey
                                )?.fromJson<Event>()?.takeIf { ev -> isValidRumor(event, it, ev, genKey.id) }
                                originEvent?.let { ev ->
                                    saveGroupMessage(
                                        event.id,
                                        ev,
                                        user,
                                        isBatchFetchUserProfile,
                                        isFetchRoomHistory
                                    )
                                }
                            }
                    }
                } else {
                    GroupKeyRepo.instance.queryNormalKeyByPubKeySync(genPubKey)?.let { gp ->
                        gp.privkey?.let { priKey ->
                            Nip44v2.decrypt(event.content, priKey, event.pubkey)?.fromJson<Event>()
                                ?.takeIf { isValidBridge(event, it) }
                                ?.let {
                                    originEvent = Nip44v2.decrypt(
                                        it.content, priKey, it.pubkey
                                    )?.fromJson<Event>()?.takeIf { ev -> isValidRumor(event, it, ev, gp.id) }
                                    originEvent?.let { ev ->
                                        saveGroupMessage(
                                            event.id,
                                            ev,
                                            user,
                                            isBatchFetchUserProfile,
                                            isFetchRoomHistory
                                        )
                                    }
                                }
                        }
                    } ?: kotlin.run {
                        L.e("genPubKey not found $genPubKey")
                    }
                }
                // Query all keys with a time later than the current key, in ascending order.
//                GroupKeyRepo.instance.queryByPubkeyCreatedAfter(genPubKey)?.let { keys ->
//                    val size = keys.size
//                    if (size == 1) {
//                        // When there's only the current key, insert directly
//                        originEvent = checkAndSaveGroupMessage(
//                            keys[0].privkey,
//                            event,
//                            user,
//                            isBatchFetchUserProfile,
//                            isFetchRoomHistory
//                        )
//                    } else if (size > 1) {
//                        keys.find { it.pubkey == genPubKey }?.let { ks ->
//                            originEvent = checkAndSaveGroupMessage(
//                                ks.privkey,
//                                event,
//                                user,
//                                isBatchFetchUserProfile,
//                                isFetchRoomHistory
//                            )
//                            // When there are several, check the message time is between the current key and the next key (3600s of slack)
//                            //TODO validation temporarily removed; to ship together with the iOS feature
////                            if (event.createdAt < ((keys.getOrNull(1)?.createdAt ?: 0) + 3600)) {
////                                originEvent = checkAndSaveGroupMessage(
////                                    ks.privkey,
////                                    event,
////                                    user,
////                                    isBatchFetchUserProfile,
////                                    isFetchRoomHistory
////                                )
////                            } else {
////                                L.e("group message event ${event.id} time error")
////                            }
//                        }
//                    }
//                } ?: kotlin.run {
//                    L.e("genPubKey not found $genPubKey")
//                }
            }

            else -> {
                L.e("Unsupported kind ${event.tags}")
            }
        }

        return originEvent
    }

    /**
     * The bridge must be of BRIDGE kind, with an id matching its content and a valid signature.
     * The inner encryption of group messages is symmetric ECDH: anyone holding the genkey can build a decryptable bridge for any member's pubkey, so only the signature can identify the author.
     * Only the bridge is verified, not the giftwrap: the push path rewrites giftwrap content without re-signing.
     */
    private fun isValidBridge(giftWrap: Event, bridge: Event): Boolean {
        if (bridge.kind == Event.Kind.BRIDGE && bridge.hasValidIdAndSignature()) return true
        L.reportLog("group bridge invalid gift=${giftWrap.id} kind=${giftWrap.getTagKind()} bridgePk=${bridge.pubkey}")
        return false
    }

    /**
     * rumors aren't signed, so the author can only be trusted from the bridge signer.
     * The rumor's group id must be the group of the genkey that decrypted it, to prevent writing to group B with group A's genkey.
     */
    private fun isValidRumor(giftWrap: Event, bridge: Event, rumor: Event, groupId: String?): Boolean {
        val authorOk = rumor.pubkey == bridge.pubkey
        val groupOk = groupId != null && rumor.getTagId() == groupId
        if (authorOk && groupOk) return true
        L.reportLog("group rumor invalid gift=${giftWrap.id} kind=${rumor.kind} authorOk=$authorOk groupOk=$groupOk")
        return false
    }

    private var batchGroupMetadataEvent = ConcurrentHashMap<String, List<String>>()

    private fun saveGroupMessage(
        giftId: String,
        ev: Event,
        user: User,
        isBatchFetchUserProfile: Boolean,
        isFetchRoomHistory: Boolean = false
    ) {
        val roomId = ev.getTagId()
        val extra = ev.getMessageExtra()?.fromJson<MessageExtra>()
        val upk = user.pubkey
        var hasMention = false
        if (extra?.mentionAll == true && upk != ev.pubkey) {
            hasMention = true
        } else if (extra?.mentions?.contains(upk) == true) {
            hasMention = true
        }
        GroupMessageExtensionRepo.instance.create(GroupMessageExtension().apply {
            rumorId = ev.id
            giftWrapperId = giftId
            wrapperPrivateKey = ""
        })
        if (hasMention) {
            GroupMetadataRepo.instance.updateMentionCheck(
                roomId, ev.createdAt
            )
        }
        saveGroupMessage(ev, roomId, user, isBatchFetchUserProfile, isFetchRoomHistory, false)
        val room = ConversationRoomRepo.instance.safeQuery(roomId)
        if (ev.createdAt > (room?.deletedMsgAt ?: 0)) {
            ConversationRoomRepo.instance.updateChatting(
                roomId, true, true
            )
        }
        if (ev.createdAt > (room?.hideAt ?: 0)) {
            ConversationRoomRepo.instance.updateHide(
                roomId, false
            )
        }
    }

    fun saveGroupMessage(
        ev: Event,
        roomId: String?,
        user: User,
        isBatchFetchUserProfile: Boolean,
        isFetchRoomHistory: Boolean,
        isRepair: Boolean
    ) {
        val pair = generateConversation(
            ev, ev.content, roomId, MessageSendState.SUCCESS, user, null
        )
        saveConversationPair(
            user, pair, ev.content, isBatchFetchUserProfile, isFetchRoomHistory, isRepair
        )
    }

    fun updateMetadataExtraInfo(
        pubkey: String, updateCb: (meta: MetaDataExternalInfo) -> Unit
    ): Event {
        val meta = MetaDataExternalInfo()
        ConversationRoomRepo.instance.safeQuery(pubkey)?.let {
            meta.isMute = it.isMute == true
            meta.isSticky = it.isSticky == true
            meta.isHide = it.isHide == true
            meta.deletedMsgAt = it.deletedMsgAt ?: 0
            meta.lastReadedAt = it.lastReadedAt ?: 0
            meta.type = it.type ?: ConversationRoomType.PRIVATE.value
            meta.chatting = it.chatting
            when (meta.type) {
                ConversationRoomType.PRIVATE.value -> {
                    ContactTagRepo.instance.queryTagsSync(pubkey)?.let { tags ->
                        meta.tags = tags
                    }
                    UserMetadataRepo.instance.safeQuery(pubkey)?.let { u ->
                        meta.alias = u.alias ?: ""
                        meta.remark = u.remark ?: ""
                    }
                }

                ConversationRoomType.PRIVATE_GROUP.value -> {
                    GroupMetadataRepo.instance.querySync(pubkey)?.let { gm ->
                        meta.saveToContacts = gm.saveToContacts
                        meta.onScreenNames = gm.onScreenNames
                        meta.remark = gm.remark ?: ""
                        meta.alias = ""
                    }
                }

                ConversationRoomType.CHANNEL.value -> {
                    ChannelMetadataRepo.instance.query(pubkey)?.let { gm ->
                        meta.saveToContacts = gm.saveToContacts
                        meta.onScreenNames = gm.onScreenNames
                        meta.remark = gm.remark ?: ""
                        meta.alias = ""
                    }
                }

                else -> {
                    L.i("unknown type: ${meta.type}")
                }
            }
        } ?: kotlin.run {
            meta.isMute = false
            meta.isSticky = false
            meta.isHide = false
            meta.deletedMsgAt = 0
            meta.lastReadedAt = 0
            meta.chatting = true
            meta.type = ConversationRoomType.PRIVATE.value
            UserMetadataRepo.instance.safeQuery(pubkey)?.let { u ->
                meta.alias = u.alias ?: ""
                meta.remark = u.remark ?: ""
            }
        }
        updateCb.invoke(meta)
        return publishMetadataExtraInfo(pubkey, meta)
    }

    /**
     * Sends 39302 and persists locally with the same logic as the relay echo: settings aren't lost if offline or sending fails.
     * It's written again when the echo arrives; createOrUpdate compares createdAt, so the result is the same.
     * Persisting is done asynchronously on the write queue: callers (e.g. deleteRoomConversations) need the event id right after sending to match the OK receipt.
     */
    private fun publishMetadataExtraInfo(pub: String, meta: MetaDataExternalInfo): Event {
        val ev = NostrClient.updateUserMetaDataExtraInfo(pub, meta)
        UserManager.getCurrentUserProfile()?.let { u ->
            DBHelper.runInQueue { saveMossUserMetadataExtraInfo(ev, u, false) }
        }
        return ev
    }

    /**
     * Gets a user's profile
     * Fetches it if it's not in the current database
     */
    fun updateUserProfile(
        pubkeys: List<String>,
        isBatchFetchUserProfile: Boolean,
        errorCb: ((UiError) -> Unit)? = null,
        successCb: (() -> Unit)? = null
    ) {
        CoroutineScope(Dispatchers.IO).launch {
            val pks = mutableListOf<String>()
            pubkeys.forEach { p ->
                val u = UserMetadataRepo.instance.safeQuery(p)
                if (u == null) {
                    pks.add(p)
                }
            }
            if (pks.isNotEmpty()) {
                if (isBatchFetchUserProfile) {
                    // During login and cold start, a unified task fetches all user profiles
                } else {
                    val chunks = pubkeys.chunked(400)
                    chunks.forEachIndexed { index, ks ->
                        val isLastBatch = index == chunks.size - 1
                        RelayFetchManager.fetch(
                            listOf(Filter.createProfileFilter(ks)),
                            {
                                errorCb?.invoke(it)
                            },
                            { events ->
                                events.forEach { ev ->
                                    saveUserMetadata(ev)
                                }
                                if (isLastBatch) {
                                    // Callback when everything has completed
                                    successCb?.invoke()
                                }
                            })
                    }
                }
            } else {
                successCb?.invoke()
            }
        }
    }

    /**
     * pubkey -> list of callbacks (success, failure) waiting on that fetch.
     * Only one request is sent per pubkey, and all waiters are notified on completion: deduplicated without losing callbacks.
     */
    private val profileFetchCallbacks =
        ConcurrentHashMap<String, MutableList<ProfileFetchCb>>()

    fun fetchUserProfile(
        pubkey: String?,
        errorCb: ((UiError) -> Unit) = {},
        successCb: ((UserMetadata?) -> Unit)
    ) {
        if (pubkey.isNullOrEmpty()) {
            errorCb.invoke(UiError("pubkey is null or empty"))
            return
        }
        if (!KeyUtils.isValidPubkey(pubkey)) {
            errorCb.invoke(UiError("invalid pubkey"))
            return
        }
        // While the same pubkey is being fetched, queue this callback on the in-flight request, avoiding duplicate requests without losing callbacks
        var shouldFetch = false
        profileFetchCallbacks.compute(pubkey) { _, existing ->
            (existing ?: mutableListOf<ProfileFetchCb>().also { shouldFetch = true })
                .apply { add(successCb to errorCb) }
        }
        if (!shouldFetch) return

        RelayFetchManager.fetchProfile(
            listOf(Filter.createProfileFilter(listOf(pubkey))),
            { error ->
                profileFetchCallbacks.remove(pubkey)?.forEach { it.second.invoke(error) }
            },
            { events ->
                val event = events.getOrNull(0)
                val callbacks = profileFetchCallbacks.remove(pubkey)
                if (event != null) {
                    val metadata = saveUserMetadata(event)
                    callbacks?.forEach { it.first.invoke(metadata) }
                } else {
                    callbacks?.forEach { it.second.invoke(UiError("profile not found")) }
                }
            })
    }

    fun fetchUserProfiles(
        pubkeys: List<String>,
        errorCb: ((UiError) -> Unit) = {},
        successCb: ((MutableList<UserMetadata?>) -> Unit)
    ) {
        if (pubkeys.isEmpty()) {
            return
        }
        RelayFetchManager.fetchProfile(
            listOf(Filter.createProfileFilter(pubkeys)),
            { error ->
                errorCb.invoke(error)
            },
            { events ->
                val users = mutableListOf<UserMetadata?>()
                events.forEach { event ->
                    users.add(saveUserMetadata(event))
                }
                DBHelper.runInQueue {
                    successCb.invoke(users)
                }
            })
    }

    fun saveIndirectContact(mePubkey: String) {
        DBHelper.runInQueue {
            ContactRelationshipRepo.instance.queryRelationshipDoubleApplyState(mePubkey)?.let {
                it.forEach { i ->
                    val cr = ContactRepo.instance.querySync(i.sourceKey)
                    if (cr?.pubkey == null) {
                        val c = Contact()
                        c.pubkey = i.sourceKey
                        c.type = FriendType.MOSS.value
                        ContactRepo.instance.createOrUpdate(c)
                    }
                }
            }
        }
    }

    fun saveCallMessage(user: User, event: Event, isFetchRoomHistory: Boolean = false) {
        if (event.pubkey == MossSDK.callPubkey) {
            if (event.kind == Event.Kind.DIRECT_CALL_MESSAGE || event.kind == Event.Kind.DIRECT_BURN_MESSAGE) {
                var pub = ""
                val pubs = event.getTagPs()
                if (pubs.contains(user.pubkey)) {
                    pubs.forEach {
                        if (it != user.pubkey) {
                            pub = it
                        }
                    }
                    if (pub.isNotEmpty()) {
                        event.getMessageExtra()?.fromJson<MessageExtra>()?.let { extra ->
                            extra.caller?.let {
                                val dm = Event(
                                    id = event.id,
                                    pubkey = it,
                                    createdAt = event.createdAt,
                                    kind = Event.Kind.DIRECT_MESSAGE,
                                    tags = event.tags,
                                    content = event.content
                                )
                                saveDirectMessage(
                                    dm,
                                    MessageSendState.SUCCESS,
                                    user,
                                    pub,
                                    "",
                                    tempEventId = null,
                                    false,
                                    isFetchRoomHistory
                                )
                            }
                        }
                    }
                }
            } else if (event.kind == Event.Kind.GROUP_CALL_MESSAGE || event.kind == Event.Kind.MOSS_BACKEND_GROUP_BURN_MESSAGE) {
                val id = event.getTagId()
                id?.let {
                    event.getMessageExtra()?.fromJson<MessageExtra>()?.let { extra ->
                        extra.caller?.let {
                            val gm = Event(
                                id = event.id,
                                pubkey = it,
                                createdAt = event.createdAt,
                                kind = Event.Kind.MOSS_GROUP_MESSAGE,
                                tags = event.tags,
                                content = event.content
                            )
                            saveGroupMessage(event.id, gm, user, false, isFetchRoomHistory)
                        }
                    }
                }
            }
        }
    }

    fun saveBurnConfig(user: User, event: Event) {
        if (event.kind != Event.Kind.BURN_CONFIG) return
        val key = if (event.pubkey == user.pubkey) event.getTagP() else event.pubkey
        Nip44v2.decrypt(event.content, user.secretKey, key)?.fromJson<BurnTTLConfig>()
            ?.let { config ->
                ConversationRoomMetadataRepo.instance.createOrUpdate(
                    ConversationRoomMetadata().apply {
                        id = key
                        barType = config.type
                        barTTL = config.ttl
                        barCreatedAt = event.createdAt
                        barEventId = event.id
                    })
            }
    }

    fun clearChatHistory(roomId: String?, isChannel: Boolean = false) {
        roomId ?: return
        ConversationRoomRepo.instance.updateChatting(roomId, false)
        if (isChannel) {
            ChannelMemberRepo.instance.deleteAll(
                roomId,
                UserManager.getCurrentUserProfile()?.pubkey
            )
        } else {
            GroupMemberRepo.instance.delete(roomId)
        }
        ConversationRepo.instance.deleteByRoomId(roomId)
        updateMetadataExtraInfo(roomId) {
            it.isHide = true
            it.chatting = false
            it.deletedMsgAt = MossSDK.getTimestamp()
            it.lastReadedAt = MossSDK.getTimestamp()
        }
    }

    fun clear() {
        batchGroupMetadataEvent.clear()
        batchMemberAddMemberEvent.clear()
        DBWriteQueueManager.close()
        RelayFetchManager.clear()
        SearchWriteQueueManager.close()
        ContactRelationshipRepo.instance.observer.removeObserver(relationShipDBSubId)
        scope?.cancel()
        scope = null
    }

}
