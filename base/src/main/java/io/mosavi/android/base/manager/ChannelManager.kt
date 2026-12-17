package io.mosavi.android.base.manager

import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.ConversationBackHomeEvent
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.req.AddBlacklistRequest
import io.mosavi.android.sdk.model.req.ChannelInboxCursorReq
import io.mosavi.android.sdk.model.req.ChannelInboxParams
import io.mosavi.android.sdk.model.req.ChatHistoryDirection
import io.mosavi.android.sdk.model.req.CreateChannelRequest
import io.mosavi.android.sdk.model.req.JoinChannelRequest
import io.mosavi.android.sdk.model.req.UpdateChannelRequest
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.res.ChannelInboxResponse
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberStateRes
import io.mosavi.android.sdk.model.res.ChannelMetadataRes
import io.mosavi.android.sdk.model.res.ConversationEventsResponse
import io.mosavi.android.sdk.model.res.ListMyChannelsResponse
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.GroupNotification
import io.mosavi.android.sdk.nostr.model.GroupNotificationInfo
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.timestampSec
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object ChannelManager {

    /**
     * `GET /api/v1/me/channels`: Delta sync timestamp key for my channel list (MossKV secret domain; 13-digit milliseconds).
     */
    private const val KEY_MY_CHANNELS_SYNC_SINCE = "time_my_channels_sync_key"

    /**
     * Delta sync timestamp key for the channel inbox (MossKV secret domain; 13-digit milliseconds).
     */
    private const val KEY_CHAT_INBOX_SYNC_SINCE = "time_chat_inbox_sync_key"

    /**
     * Delta sync timestamp key for channel message events (MossKV secret domain; 13-digit milliseconds).
     */
    private const val KEY_CHAT_EVENTS_SYNC_SINCE = "time_chat_events_sync_key"

    /**
     * `GET /api/v1/me/channels`: Page size when fetching my channel list.
     */
    private const val MY_CHANNELS_PAGE_SIZE = 100


    /**
     * `GET /api/v1/me/channels`: Fetches my channel list (delta sync).
     *
     *
     * @param onSuccess called after all pages are fetched and persisted
     * @param onError called when any page fails; since isn't updated
     */
    fun syncMyChannelList(
        scope: CoroutineScope,
        user: User,
        onSuccess: () -> Unit,
        onError: (UiError) -> Unit,
    ) {
        scope.launch {
            val kv = MossKV.getSecretKV()
            val sinceParam = kv.getLong(KEY_MY_CHANNELS_SYNC_SINCE, 0L).takeIf { it > 0L }
            var page = 1
            var maxUpdatedAt: Long
            while (true) {
                var pageResp: ListMyChannelsResponse? = null
                var failed = false
                ChannelRepository.myChannelList(
                    since = sinceParam,
                    page = page,
                    pageSize = MY_CHANNELS_PAGE_SIZE,
                ).catchApiHttpException {
                    failed = true
                    onError(ApiError.convert(it))
                }.collect {
                    pageResp = it
                }
                if (failed) return@launch
                val resp = pageResp ?: return@launch
                maxUpdatedAt = resp.maxUpdatedAt
                applyMyChannelPage(user, resp)
                if (!resp.hasMore) break
                page++
            }
            DBHelper.runInQueue {
                if (maxUpdatedAt > 0L) {
                    kv.putLong(KEY_MY_CHANNELS_SYNC_SINCE, maxUpdatedAt)
                }
                onSuccess()
            }
        }
    }

    /**
     * Channel inbox catch-up: after relay history sync completes, fetches unread counts and latest events for each joined channel via requestId session pagination and persists them.
     * May be triggered repeatedly
     *
     * The first request uploads all active channel cursors + the last synced since (MossKV; first time 0 = everything); the server returns a requestId and page 1;
     * then loops over pages with requestId + page until `hasMore=false`. On `6703` (session expired) the full body is resent to rebuild the session,
     * retrying at most once. After all pages succeed, the largest `nextSince` of this round is written back to MossKV as the next delta baseline; if any page fails [onError] is called
     * and since isn't updated (the next run re-fetches from the old baseline). With no active channels, [onSuccess] is called directly.
     */
    fun syncChatInbox(
        scope: CoroutineScope,
        user: User,
        onSuccess: () -> Unit,
        onError: (UiError) -> Unit,
    ) {
        DBHelper.runInQueue {
            scope.launch {
                val channels = ConversationRoomRepo.instance.queryAllByActiveChannel(user.pubkey)
                val cursors = mutableListOf<ChannelInboxCursorReq>()
                L.d { "Channel inbox catch-up: active channels ${channels?.toJson()}" }
                channels?.forEach { i ->
                    i.id?.let { id ->
                        cursors.add(
                            ChannelInboxCursorReq(
                                chatId = id,
                                lastReadAt = i.lastReadedAt ?: 0L,
                            )
                        )
                    }
                }

                val kv = MossKV.getSecretKV()
                val sinceParam = kv.getLong(KEY_CHAT_INBOX_SYNC_SINCE, 0L)

                var maxNextSince = 0L
                var sessionRetried = false
                session@ while (true) {
                    var requestId: String? = null
                    var page = 1
                    var failed = false
                    var sessionExpired = false

                    while (true) {
                        val params = if (requestId == null) {
                            // First request: upload all channel cursors + since; page defaults to 1
                            ChannelInboxParams(channels = cursors, since = sinceParam, page = page)
                        } else {
                            // Page request: only the session cursor
                            ChannelInboxParams(requestId = requestId, page = page)
                        }
                        var resp: ChannelInboxResponse? = null
                        ChannelRepository.chatInbox(params).catchApiHttpException {
                            if (it.code == ApiError.CHAT_INBOX_SESSION_EXPIRED) {
                                sessionExpired = true
                            } else {
                                failed = true
                                L.e("sync chat inbox error ${it.message}")
                                onError(ApiError.convert(it))
                            }
                        }.collect { resp = it }

                        if (sessionExpired) break
                        if (failed) return@launch
                        val r = resp ?: return@launch

                        requestId = r.requestId
                        if (r.nextSince > maxNextSince) maxNextSince = r.nextSince

                        r.list.forEach { item ->
                            ConversationRoomRepo.instance.updateUnreadCount(
                                item.chatId, item.unreadCount
                            )
                            item.eventList.forEach { event ->
                                DBOperatorManager.saveChannelMessage(
                                    user, event, MessageSendState.SUCCESS
                                )
                            }
                        }
                        if (!r.hasMore || page >= r.totalPages) break
                        page++
                    }

                    if (sessionExpired) {
                        if (sessionRetried) {
                            L.e("sync chat inbox session expired after retry")
                            onError(
                                ApiError.ChatInboxSessionExpiredError()
                            )
                            return@launch
                        }
                        sessionRetried = true
                        continue@session
                    }
                    break@session
                }

                if (maxNextSince > 0L) {
                    kv.putLong(KEY_CHAT_INBOX_SYNC_SINCE, maxNextSince)
                }
                DBHelper.runInQueue {
                    onSuccess()
                }
            }
        }
    }

    /**
     * Updates the start time for fetching history messages
     * @param since millisecond timestamp
     */
    fun updateChatEventSyncSince(since: Long) {
        val kv = MossKV.getSecretKV()
        kv.putLong(KEY_CHAT_EVENTS_SYNC_SINCE, since)
    }

    /**
     * Incremental sync of channel message events.
     *
     * Fetches by `since` in a loop, using the server's `nextSince` as the next baseline; within a round, events are deduped by `event.id`
     * to avoid storing duplicates at page boundaries.
     */
    fun syncChatEvents(
        scope: CoroutineScope,
        user: User,
        onSuccess: () -> Unit,
        onError: (UiError) -> Unit,
    ) {
        scope.launch {
            val kv = MossKV.getSecretKV()
            var since = kv.getLong(KEY_CHAT_EVENTS_SYNC_SINCE, 0L)
            val seenIds = mutableSetOf<String>()
            var maxNextSince = since
            while (true) {
                var pageResp: ConversationEventsResponse? = null
                var failed = false
                ChannelRepository.syncChatEvents(if (since > 0L) since else 0L)
                    .catchApiHttpException {
                        failed = true
                        onError(ApiError.convert(it))
                    }.collect {
                        pageResp = it
                    }
                if (failed) return@launch
                val resp = pageResp ?: return@launch
                resp.events.forEach { item ->
                    if (!seenIds.add(item.id)) return@forEach
                    if (item.kind == Event.Kind.CHANNEL_MESSAGE) {
                        DBOperatorManager.saveChannelMessage(
                            user,
                            item,
                            MessageSendState.SUCCESS,
                            isFetchRoomHistory = true
                        )
                    }
                }
                if (resp.nextSince > maxNextSince) {
                    maxNextSince = resp.nextSince
                }
                if (!resp.hasMore) {
                    break
                }
                if (resp.nextSince <= since) {
                    L.e("syncChatEvents stalled since=$since nextSince=${resp.nextSince}")
                    onError(ApiError.NetworkError())
                    return@launch
                }
                since = resp.nextSince
            }
            if (maxNextSince > 0L) {
                kv.putLong(KEY_CHAT_EVENTS_SYNC_SINCE, maxNextSince)
            }
            DBHelper.runInQueue {
                ConversationRoomRepo.instance.resetCaughtUpChannelUnread(user.pubkey)
                onSuccess()
            }
        }
    }

    /**
     * Fetches one page of history messages (kind=4001) for the given channel and persists it.
     *
     * Driven by scrolling in the conversation UI: fetches one page at a time; [onSuccess] returns the full page response, and the caller uses
     * [ConversationEventsResponse.hasMore] / `nextSince` to decide whether to continue in the same [direction].
     *
     * @param since 10-digit seconds query baseline; when continuing with the response's nextSince (13-digit milliseconds), divide by 1000 first.
     * @param direction [ChatHistoryDirection.BEFORE] pages up through older messages / [ChatHistoryDirection.AFTER] fills in newer messages.
     * @param pageSize items per page, 1..200.
     */
    suspend fun loadChannelHistory(
        user: User,
        chatId: String,
        since: Long,
        direction: ChatHistoryDirection,
        pageSize: Int,
        onSuccess: (ConversationEventsResponse) -> Unit,
        onError: (UiError) -> Unit,
    ) {
        ChannelRepository.chatMessages(since, chatId, direction, pageSize)
            .catchApiHttpException {
                onError(ApiError.convert(it))
            }.collect {
                it.events.forEach { item ->
                    if (item.kind == Event.Kind.CHANNEL_MESSAGE) {
                        DBOperatorManager.saveChannelMessage(
                            user, item, MessageSendState.SUCCESS, null, true
                        )
                    }
                }
                DBHelper.runInQueue {
                    onSuccess(it)
                }
            }
    }

    /**
     * Handles a single `GET /api/v1/me/channels` page response: metadata disband flag / persistence, and members routed by self state
     *
     * - metadata: `disbanded=true` -> [ChannelMetadataRepo.markDisbanded] (doesn't revive the conversation); otherwise [saveChannelMetadata].
     * - member: only when **self and state in {blocked, left, removed}** is it removed from the local view (delete member + delete conversation messages + stop chatting);
     *   everything else (self `joined`, role / alias changes of other members) is upserted by pubkey. The server doesn't send other members leaving, so there's no need to handle it.
     */
    private fun applyMyChannelPage(
        user: User, resp: ListMyChannelsResponse
    ) {
        resp.metadataList.forEach { metadata ->
            saveChannelMetadata(metadata)
        }
        val membersToSave = mutableListOf<ChannelMemberRes>()
        resp.memberList.forEach { member ->
            when (member.state) {
                ChannelMemberStateRes.LEFT.name.lowercase() -> {
                    if (member.pubkey == user.pubkey) {
                        removeChannelMemberByMe(
                            member.channelId,
                            user,
                            member.updatedAt.timestampSec(),
                            GroupNotificationType.CHANNEL_MEMBER_LEFT
                        )
                    } else {
                        ChannelMemberRepo.instance.delete(member.channelId, member.pubkey)
                    }
                }

                ChannelMemberStateRes.REMOVED.name.lowercase() -> {
                    if (member.pubkey == user.pubkey) {
                        removeChannelMemberByMe(
                            member.channelId,
                            user,
                            member.updatedAt.timestampSec(),
                            GroupNotificationType.CHANNEL_MEMBER_REMOVED_SELF
                        )
                    } else {
                        ChannelMemberRepo.instance.delete(member.channelId, member.pubkey)
                    }
                }

                ChannelMemberStateRes.BLOCKED.name.lowercase() -> {
                    blockChannelMember(member.channelId, member.pubkey)
                }

                ChannelMemberStateRes.JOINED.name.lowercase() -> {
                    if (member.pubkey == user.pubkey) {
                        if (member.isHidden) {
                            generateLocalHiddeJoinMessage(
                                member.channelId, member.updatedAt.timestampSec()
                            )
                        }
                        ConversationRoomRepo.instance.updateChatting(member.channelId, true)
                    }
                    membersToSave.add(member)
                }

                else -> {
                    L.e("applyMyChannelPage unknown member state: ${member.toJson()}")
                }
            }
        }
        if (membersToSave.isNotEmpty()) {
            saveChannelMember(membersToSave)
        }
    }

    /**
     * Creates a channel
     */
    suspend fun createChannel(
        req: CreateChannelRequest, onSuccess: (String) -> Unit, onError: (UiError) -> Unit
    ) {
        ChannelRepository.create(req).catchApiHttpException {
            onError(ApiError.convert(it))
        }.collect {
            saveChannelMetadata(it.metadata)
            saveChannelMember(it.memberList)
            DBHelper.runInQueue {
                onSuccess(it.metadata.channelId)
            }
        }
    }

    /**
     * `POST /v1/channels/{channelId}/join`: Joins a channel (a non-member joining on their own).
     *
     * On success the full `Channel` (metadata + owner/admin memberList) is persisted,
     * and `channelId` is returned via `onSuccess` so the caller can open ConversationDetail.
     */
    suspend fun joinChannel(
        channelId: String,
        req: JoinChannelRequest,
        onSuccess: (String) -> Unit,
        onError: (UiError) -> Unit,
    ) {
        ChannelRepository.joinChannel(channelId, req).catchApiHttpException {
            onError(ApiError.convert(it))
        }.collect {
            saveChannelMetadata(it.metadata)
            saveChannelMember(it.memberList)
            DBHelper.runInQueue {
                onSuccess(it.metadata.channelId)
                if (req.isHidden) {
                    var time =
                        it.memberList?.firstOrNull { i -> i.pubkey == UserManager.getCurrentUserProfile()?.pubkey }?.updatedAt
                    time = time?.timestampSec() ?: MossSDK.getTimestamp()
                    generateLocalHiddeJoinMessage(channelId, time)
                }
            }
        }
    }

    fun generateLocalHiddeJoinMessage(channelId: String, updatedAt: Long) {
        UserManager.getCurrentUserProfile()?.let { u ->
            val event = Event.createMockChannelServerMessage(
                channelId,
                GroupNotification(
                    GroupNotificationType.CHANNEL_PREVIEW_JOINED_ANON_SELF.value,
                    GroupNotificationInfo()
                ).toJson(),
                MessageType.GROUP_NOTIFICATION.value,
                MossSDK.callPubkey,
                createdAt = updatedAt + 2,
            )
            DBOperatorManager.saveChannelMessage(
                u, event, MessageSendState.SUCCESS
            )
        }
    }

    /**
     * Saves channel member info to the local database
     */
    fun saveChannelMember(members: List<ChannelMemberRes>?) {
        members?.map {
            ChannelMember().apply {
                id = it.channelId
                pubkey = it.pubkey
                role = it.role.toDBRole().value
                alias = it.alias
                isHidden = it.isHidden
            }
        }?.let {
            ChannelMemberRepo.instance.batchCreate(it)
        }
    }

    /**
     * Saves channel info to the local database
     */
    fun saveChannelMetadata(data: ChannelMetadataRes, isLeave: Boolean? = false): ChannelMetadata {
        val metadata = ChannelMetadata().apply {
            id = data.channelId
            name = data.name
            picture = data.avatar
            memberCount = data.memberCount
            introduction = data.description
            notice = data.announcement
            createdAt = data.createdAt.timestampSec()
            disbanded = data.disbanded
            shareShortLink = data.linkCode
            publicSearchEnabled = data.publicSearchEnabled
            allMuted = data.allMuted
        }
        ChannelMetadataRepo.instance.createOrUpdate(metadata)
        val chat = ConversationRoom().apply {
            id = data.channelId
            type = ConversationRoomType.CHANNEL.value
            chatting = true
            isHide = false
            isMute = false
            isSticky = false
            deletedMsgAt = 0
            hideAt = 0
            // The unread SQL counts created_at > last_readed_at; NULL would keep the local unread count at 0
            lastReadedAt = 0
            createdAt = data.createdAt.timestampSec()
        }
        ConversationRoomRepo.instance.createOrUpdate(chat, { res ->
            ChannelMetadataRepo.instance.createSearch(metadata.id, metadata.name, metadata.remark)
        }, { res ->
            if (res.chatting) {
                ChannelMetadataRepo.instance.createSearch(
                    metadata.id,
                    metadata.name,
                    metadata.remark
                )
            }
            if (!res.chatting && isLeave != true) {
                ConversationRoomRepo.instance.updateChatting(chat.id, true, true)
            }
        })
        return metadata
    }

    /**
     * `DELETE /v1/channels/{channelId}`: Disbands the channel (owner only).
     *
     * On success the local channel metadata is marked `disbanded=true` and persisted, then `onSuccess` is called.
     * Business errors (e.g. `7604` insufficient permission) are passed through via `onError`.
     */
    suspend fun disbandChannel(
        channelId: String,
        onSuccess: () -> Unit,
        onError: (UiError) -> Unit,
    ) {
        ChannelRepository.disbandChannel(channelId).catchApiHttpException {
            onError(ApiError.convert(it))
        }.collect {
            ChannelMetadataRepo.instance.markDisbanded(channelId)
            ChannelMemberRepo.instance.deleteAll(
                channelId, UserManager.getCurrentUserProfile()?.pubkey
            )
            DBHelper.runInQueue {
                onSuccess()
            }
        }
    }

    suspend fun updateChannelMetadata(
        channelId: String,
        req: UpdateChannelRequest,
        errorCb: (UiError) -> Unit,
        successCb: (ChannelMetadata) -> Unit
    ) {
        ChannelRepository.updateChannelMetadata(
            channelId = channelId, req = req
        ).catchApiHttpException {
            errorCb(ApiError.convert(it))
        }.collect {
            val r = saveChannelMetadata(it.metadata, true)
            saveChannelMember(it.memberList)
            DBHelper.runInQueue {
                successCb(r)
            }
        }
    }

    fun leaveChannel(
        scope: CoroutineScope,
        me: User,
        channelId: String,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            ChannelRepository.quitChannel(channelId).catchApiHttpException {
                errorCb(ApiError.convert(it))
            }.collect {
                ChannelMemberRepo.instance.delete(channelId, me.pubkey)
                saveChannelMetadata(it.metadata)
                DBHelper.runInQueue {
                    successCb()
                }
            }
        }
    }

    /**
     * Blocks a member
     */
    fun blockChannelMember(
        scope: CoroutineScope,
        channelId: String,
        pubkeys: List<String>,
        errorCb: (UiError) -> Unit,
        successCb: () -> Unit
    ) {
        scope.launch {
            ChannelRepository.addBlacklist(channelId, AddBlacklistRequest(pubkeys))
                .catchApiHttpException {
                    errorCb(ApiError.convert(it))
                }.collect { mbs ->
                    mbs.succeeded.forEach { i ->
                        ChannelMemberRepo.instance.delete(channelId, i)
                    }
                    DBHelper.runInQueue {
                        successCb()
                    }
                }
        }
    }

    /**
     * `PUT /v1/channels/{channelId}/member/hidden`: Removes my hidden status in this channel.
     *
     * Only active regular members can call this; it can't be undone. On success `isHidden=false` is set optimistically locally
     * (the server also pushes the authoritative state to my devices via Switchboard `updateMember`).
     */
    fun disableMyHidden(
        scope: CoroutineScope, channelId: String, errorCb: (UiError) -> Unit, successCb: () -> Unit
    ) {
        scope.launch {
            ChannelRepository.disableMyHidden(channelId).catchApiHttpException {
                errorCb(ApiError.convert(it))
            }.collect {
                UserManager.getCurrentUserProfile()?.pubkey?.let { pk ->
                    ChannelMemberRepo.instance.updateHidden(channelId, pk, false)
                }
                DBHelper.runInQueue {
                    successCb()
                }
            }
        }
    }

    /**
     * Deletes the existing ones first and then adds, updating the channel admins and owner
     */
    fun updateChannelManagers(channelId: String, memberList: List<ChannelMemberRes>?) {
        memberList?.map {
            ChannelMember().apply {
                id = it.channelId
                pubkey = it.pubkey
                role = it.role.toDBRole().value
                alias = it.alias
                isHidden = it.isHidden
            }
        }?.let {
            ChannelMemberRepo.instance.updateManagers(channelId, it)
        }
    }

    fun removeChannelMemberByMe(
        channelId: String, user: User, updatedAt: Long, type: GroupNotificationType
    ) {
        ChannelOwnerTransferCache.removeCache(channelId)
        val event = Event.createMockChannelServerMessage(
            channelId,
            GroupNotification(
                type.value, GroupNotificationInfo()
            ).toJson(),
            MessageType.GROUP_NOTIFICATION.value,
            MossSDK.callPubkey,
            createdAt = updatedAt
        )
        DBOperatorManager.saveChannelMessage(
            user, event, MessageSendState.SUCCESS
        )
        ChannelMemberRepo.instance.deleteAll(channelId, user.pubkey)
    }

    fun blockChannelMember(channelId: String, pubkey: String) {
        val mpk = UserManager.getCurrentUserProfile()?.pubkey ?: return
        if (mpk == pubkey) {
            ChannelOwnerTransferCache.removeCache(channelId)
            CoroutineEventBus.tryPost(ConversationBackHomeEvent(channelId))
            ChannelMemberRepo.instance.deleteAll(channelId, pubkey)
            ConversationRoomRepo.instance.updateChatting(channelId, false)
            DBOperatorManager.clearChatHistory(channelId, true)
        } else {
            ChannelMemberRepo.instance.delete(channelId, pubkey)
        }
    }

    fun fetchChannelMessageByAfter(user: User, channelId: String) {
        MossSDK.appScope.launch {
            ChannelRepository.chatMessages(
                MossSDK.getTimestamp() - 10, channelId, ChatHistoryDirection.AFTER, 20
            ).catchApiHttpException {
                L.e(it.stackTraceToString())
            }.collect {
                it.events.forEach { item ->
                    DBOperatorManager.saveChannelMessage(
                        user, item, MessageSendState.SUCCESS, null
                    )
                }
            }
        }
    }
}