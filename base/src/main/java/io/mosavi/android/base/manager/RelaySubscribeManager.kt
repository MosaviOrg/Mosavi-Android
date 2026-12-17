package io.mosavi.android.base.manager

import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.firebase.NotificationManager
import io.mosavi.android.base.model.eventbus.HomeTitleStatus
import io.mosavi.android.base.model.eventbus.SubscribeStatus
import io.mosavi.android.base.observer.MossNostrObservable
import io.mosavi.android.base.observer.MossNostrSubObservable
import io.mosavi.android.base.observer.NostrObservableResultListener
import io.mosavi.android.base.observer.NostrOpenListener
import io.mosavi.android.base.observer.SubscribeLifecycleListener
import io.mosavi.android.base.util.AppStateManager
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.ConversationRoom
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.NostrListener
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.subscriber.impl.MossSubscriber
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.DBHelper
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.group.GroupKeyOperateCallback
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.NetworkUtils
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update

/**
 * Events that must stay subscribed after the app starts
 */
object RelaySubscribeManager {

    private val appSubscribeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    var loadStatus: SubscribeStatus? = null

    private val lifecycleListeners = ConcurrentHashMap.newKeySet<SubscribeLifecycleListener>()

    /**
     * Registers a subscription lifecycle listener
     **/
    fun addLifecycleListener(listener: SubscribeLifecycleListener) {
        lifecycleListeners.add(listener)
    }

    fun removeLifecycleListener(listener: SubscribeLifecycleListener) {
        lifecycleListeners.remove(listener)
    }

    /** Dispatches the group data sync result; called by [GroupOperateManager.onAppBecameActive]. */
    internal fun notifyGroupDataSynced(success: Boolean) {
        lifecycleListeners.forEach { it.onGroupDataSynced(success) }
    }

    internal var sendDMEvents = ConcurrentHashMap<String, Event>()
    private val groupKeyRepoSubId = UUID.randomUUID().toString()
    internal var sendChannelEvents = ConcurrentHashMap<String, Event>()

    /**
     * giftWrapperEvent,originEvent
     */
    internal var sendGroupMsgEvents = ConcurrentHashMap<Event, Event>()

    // The start subscription id can stay the same; the nostr backend uses the latest subscription content
    private val dmAndDeleteEventNewlySubId = UUID.randomUUID().toString()
    private val groupMsgNewlySubId = UUID.randomUUID().toString()
    private val activeFriendShipRoomExtraInfoDsSubId = UUID.randomUUID().toString()
    private val batchSubId = UUID.randomUUID().toString()
    private val passiveSubId = UUID.randomUUID().toString()

    // Channel-related subscription; the backend pushes all changes to this subscription
    private val channelSubId = "channel-agg-" + UUID.randomUUID().toString()
    // end

    /** Retry interval for trySubscribe while the connection is being established; must be much smaller than NostrClient.CONNECT_SETUP_TIMEOUT_MS. */
    private const val CONNECT_SETUP_POLL_INTERVAL_MS = 200L

    fun isFetching(): Boolean {
        val loginFetchFailed = LoginMessageHistoryTask.getState() == SubscribeStatus.FAILED.name
        return if (loginFetchFailed) {
            false
        } else {
            loadStatus == SubscribeStatus.PENDING
        }
    }

    /**
     * Subscribes on the DB queue
     */
    fun subscribeInQueue(user: User) {
        DBHelper.runInQueue {
            subscribe(user)
        }
    }

    /**
     * Syncs history data
     * First connects the socket and subscribes to current data, then fetches history once connected
     * @param isForceSubscribe force subscribe, ignoring the in-progress state. Not needed normally
     */
    fun subscribe(
        user: User, isForceSubscribe: Boolean = false
    ) {
        if (!user.isLoginSuccess) {
            L.e("user login failed")
            return
        }
        RepairManager.init()
        val time = MossSDK.getTimestamp()
        if (!isForceSubscribe) {
            if (loadStatus == SubscribeStatus.PENDING) {
                val stackTraceElement = Thread.currentThread().stackTrace[4]
                val fullClassName = stackTraceElement.className
                val className = fullClassName.substring(fullClassName.lastIndexOf(".") + 1)
                val lineNumber = stackTraceElement.lineNumber
                val method = stackTraceElement.methodName
                L.i("subscribe is already in processing by $className.$method($className.kt:$lineNumber)")
                // TODO: after this return the caller won't rebuild the connection, but the coroutine from the earlier subscribe still
                //  reaches addRelay later, occasionally creating a second ws on cold start (both receive pushes; no functional impact for now).
                //  Fully fixing it requires unifying subscribe's in-flight state with the connection state, which is out of scope here.
                return
            }
        }
        L.d {
            "subscribe: isForceSubscribe=$isForceSubscribe, \n" + "dmAndDeleteEventNewlySubId=$dmAndDeleteEventNewlySubId, \ngroupMsgNewlySubId=$groupMsgNewlySubId, \n" + "activeFriendShipRoomExtraInfoDsSubId=$activeFriendShipRoomExtraInfoDsSubId, \nbatchSubId=$batchSubId, \npassiveSubId=$passiveSubId"
        }
        appSubscribeScope.launch {
            changeStatus(SubscribeStatus.PENDING)
            MossNostrObservable.clearExceptLifecycle()
            NostrClient.clearSubscriptions()
            MossNostrObservable.addOnOpenListener(
                UUID.randomUUID().toString(), object : NostrOpenListener {
                    override fun onOpen(
                        relay: Relay, msg: String
                    ) {
                        if (LoginMessageHistoryTask.needHistorySync()) {
                            L.i("fetch history is start")
                            RelayHistorySync2Manager.fetchHistory(user, time)
                        } else {
                            L.e("fetch login history is processing")
                        }
                        lifecycleListeners.forEach { it.onSubscribeOpen(appSubscribeScope) }
                    }
                })
            MossNostrObservable.addObserver(
                UUID.randomUUID().toString(), object : NostrObservableResultListener {
                    override fun onOk(eventId: String) {
                        MossNostrSubObservable.onOk(eventId)
                    }

                    override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                        MossNostrSubObservable.onFailed(
                            relay, msg, eventId
                        )
                    }

                    override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                        if (event.kind == Event.Kind.METADATA) {
                            val u = DBOperatorManager.saveUserMetadata(event)
                            MossNostrSubObservable.onSubscribeResult(
                                relay, subscribeId, event
                            )
                            if (u?.pubkey == user.pubkey) {
                                user.name = u.name
                                user.displayName = u.displayName
                                user.about = u.about
                                user.banner = u.banner
                                user.gender = u.gender
                                user.location = u.location
                                user.website = u.website
                                user.picture = u.picture
                                UserManager.saveCurrentUser(user)
                            }
                        }
                    }

                    override fun onEOSE(relay: Relay, subscribeId: SubId) {
                    }
                })
            subscribeForFeature(user, time)
            L.i("subscribe $time")
        }
    }

    fun notifyFailed() {
        changeStatus(SubscribeStatus.FAILED)
    }

    private fun changeStatus(status: SubscribeStatus) {
        loadStatus = status
        CoroutineEventBus.tryPostSticky(HomeTitleStatus(status))
    }

    fun addSelf(user: User) {
        CoroutineScope(Dispatchers.IO).launch {
            UserMetadataRepo.instance.createOrUpdate(UserMetadata().apply {
                pubkey = user.pubkey
                name = user.name
                picture = user.picture
                displayName = user.displayName
                about = user.about
                gender = user.gender
                location = user.location
                website = user.website
                banner = user.banner
                deleted = user.deleted
                createdAt = user.createdAt
                lastFetchAt = MossSDK.getTimestamp()
            })
            ContactRelationshipRepo.instance.queryShip(user.pubkey, user.pubkey).catchDBException {
                L.e(it)
            }.collect {
                if (it == null) {
                    ContactRelationship().apply {
                        sourceKey = user.pubkey
                        targetKey = user.pubkey
                        type = FriendType.MOSS.value
                        state = RelationShipState.ACCEPT.value
                        stateTime = MossSDK.getTimestamp()
                        ContactRelationshipRepo.instance.createOrUpdate(user.pubkey, this)
                    }
                }
            }
        }
        val c = Contact().apply {
            pubkey = user.pubkey
            type = FriendType.MOSS.value
        }
        ContactRepo.instance.createOrUpdate(c)
        if (ConversationRoomRepo.instance.safeQuery(user.pubkey) == null) {
            ConversationRoom().apply {
                id = user.pubkey
                chatting = true
                type = ConversationRoomType.PRIVATE.value
                isMute = false
                isHide = false
                hideAt = 0
                isSticky = false
                deletedMsgAt = 0
                lastReadedAt = 0
                createdAt = MossSDK.getTimestamp()
                ConversationRoomRepo.instance.createOrUpdate(this)
            }
        }
    }

    private fun subscribeForFeature(user: User, since: Long) {
        subscribeDMAndDeleteEvent(user)
        subscribeFriendShipAndExtraInfoAndMetadata(user, since)
        subscribeBatchFilters(user)
        subscribeEvents(user, since)
    }

    private fun subscribeBatchFilters(user: User) {
        val requiredId = UUID.randomUUID().toString()
        MossNostrObservable.addObserver(requiredId, object : NostrObservableResultListener {
            override fun onOk(eventId: String) {

            }

            override fun onFailed(relay: Relay, msg: String, eventId: String?) {
            }

            override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                if (batchSubId == subscribeId) {
                    DBOperatorManager.saveCallMessage(user, event)
                }
            }

            override fun onEOSE(relay: Relay, subscribeId: SubId) {
            }
        })
    }

    private fun subscribeDMAndDeleteEvent(user: User) {
        var requiredId = UUID.randomUUID().toString()
        MossNostrObservable.addObserver(requiredId, object : NostrObservableResultListener {
            override fun onOk(eventId: String) {
                sendDMEvents.forEach {
                    DBOperatorManager.updateConversationState(
                        false, it, eventId, MessageSendState.SUCCESS
                    )
                }
                sendDMEvents.remove(eventId)

                sendChannelEvents.forEach {
                    DBOperatorManager.updateConversationState(
                        true, it, eventId, MessageSendState.SUCCESS
                    )
                }
                sendChannelEvents.remove(eventId)
//                if (retryEvents.contains(eventId)) {
//                    retryEvents.remove(eventId)
//                    L.i("retry event success : $eventId  size : ${retryEvents.size}")
//                }
            }

            override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                eventId?.let {
                    CoroutineScope(Dispatchers.IO).launch {
                        // With multiple relays, prevent an earlier failure from updating data; if not updated successfully after 2s, treat it as failed
                        delay(2000)
                        sendDMEvents.forEach {
                            DBOperatorManager.updateConversationState(
                                false, it, eventId, MessageSendState.FAILED
                            )
                        }
                        sendDMEvents.remove(eventId)

                        sendChannelEvents.forEach {
                            DBOperatorManager.updateConversationState(
                                true, it, eventId, MessageSendState.FAILED
                            )
                        }
                        sendChannelEvents.remove(eventId)
                    }
                } ?: run {
                    // Prevent updating before inserting when there's no network
                    if (!NetworkUtils.checkNetworkConnected()) {
                        CoroutineScope(Dispatchers.IO).launch {
                            delay(200)
                            ConversationRepo.instance.updateStateByFailed()
                        }
                    }
//                    for ((key, value) in sendDMEvents) {
//                        if (!retryEvents.containsKey(key)) {
//                            retryEvents[key] = Pair(value, 0)
//                            L.i("retry event add event: ${value.id}  size : ${retryEvents.size}")
//                            retrySendPendingMessage()
//                        }
//                    }
                }
            }

            override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                if (dmAndDeleteEventNewlySubId == subscribeId && event.pubkey != MossSDK.callPubkey) { // Ignore messages sent by the backend
                    DBOperatorManager.saveNostrDirectMessageAndSendNotification(
                        event, user, true
                    )
                } else if (activeFriendShipRoomExtraInfoDsSubId == subscribeId) {
                    DBOperatorManager.saveNostrDirectMessage(event, user)
                } else if (subscribeId == channelSubId) {
                    DBOperatorManager.saveChannelMessageAndSendNotification(user, event)
                    DBOperatorManager.saveDeleteEvent(event)
                }
            }

            override fun onEOSE(relay: Relay, subscribeId: SubId) {
            }
        })
        requiredId = UUID.randomUUID().toString()
        MossNostrObservable.addObserver(requiredId, object : NostrObservableResultListener {
            override fun onOk(eventId: String) {
            }

            override fun onFailed(relay: Relay, msg: String, eventId: String?) {

            }

            override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                if (dmAndDeleteEventNewlySubId == subscribeId || batchSubId == subscribeId) {
                    DBOperatorManager.saveDeleteEvent(event)
                    event.getTagEs().forEach { i ->
                        NotificationManager.cancelNotificationsByEventId(i)
                    }
                    if (event.kind == Event.Kind.BURN_CONFIG) {
                        DBOperatorManager.saveBurnConfig(user, event)
                    }
                }
            }

            override fun onEOSE(relay: Relay, subscribeId: SubId) {
            }
        })
    }

    private var retryMessagesScope: CoroutineScope? = null
    internal var retryEvents = ConcurrentHashMap<String, Pair<Event, Int>>() // Messages pending retry
    private const val MAX_RETRY_TIMES = 3// Max retry count

    private fun retrySendPendingMessage() {
        if (retryEvents.isEmpty()) {
            stopRetryScope()
            return
        }
        if (retryMessagesScope?.isActive == true) return // Already polling to resend messages
        // Start resending messages
        val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
            L.e(throwable)
            stopRetryScope()
        }
        retryMessagesScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)
        retryMessagesScope?.launch {
            while (isActive && retryEvents.isNotEmpty()) {
                try {
                    for ((key, value) in retryEvents.entries.toList()) {
                        if (value.second >= MAX_RETRY_TIMES) {
                            sendDMEvents.remove(key)
                            retryEvents.remove(key)
                            ConversationRepo.instance.updateStateByFailedById(key)
                            L.i("retry event failed : $key  size : ${retryEvents.size}")
                        } else {
                            L.i("retry event resend : $key")
                            retryEvents[key] = Pair(value.first, value.second + 1)
                            NostrClient.publishEvents(listOf(value.first))
                        }
                    }
                    if (retryEvents.isEmpty()) stopRetryScope()
                    delay(3000)
                } catch (e: Exception) {
                    L.e(e)
                }
            }
        }
    }

    private fun stopRetryScope() {
        retryMessagesScope?.cancel()
        retryMessagesScope = null
    }

    private fun subscribeFriendShipAndExtraInfoAndMetadata(user: User, since: Long) {
        mossFriendShipAndExtraInfoAndMetadata(
            activeFriendShipRoomExtraInfoDsSubId, passiveSubId, user
        )
    }

    private fun mossFriendShipAndExtraInfoAndMetadata(
        activeSubId: String,
        passiveSubId: String,
        user: User,
    ) {
        L.d {
            "subscribe: activeSubId=$activeSubId, passiveSubId=$passiveSubId"
        }
        DBOperatorManager.updateUserMetadataByRelationship(user)
        MossNostrObservable.addObserver(
            UUID.randomUUID().toString(), object : NostrObservableResultListener {
                override fun onOk(eventId: String) {
                }

                override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                }

                override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                    if (activeSubId == subscribeId || passiveSubId == subscribeId) {
                        DBOperatorManager.saveRelationship(event, user)
                    }
                }

                override fun onEOSE(relay: Relay, subscribeId: SubId) {
                }
            })
        MossNostrObservable.addObserver(
            UUID.randomUUID().toString(), object : NostrObservableResultListener {
                override fun onOk(eventId: String) {
                }

                override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                }

                override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                    if (dmAndDeleteEventNewlySubId == subscribeId || activeSubId == subscribeId || passiveSubId == subscribeId) {
                        DBOperatorManager.saveBurnConfig(user, event)
                    }
                }

                override fun onEOSE(relay: Relay, subscribeId: SubId) {
                }
            })
        MossNostrObservable.addObserver(
            UUID.randomUUID().toString(), object : NostrObservableResultListener {
                override fun onOk(eventId: String) {
                }

                override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                }

                override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                    if (activeSubId == subscribeId || passiveSubId == subscribeId) {
                        DBOperatorManager.saveMossUserMetadataExtraInfo(event, user, false)
                    }
                }

                override fun onEOSE(relay: Relay, subscribeId: SubId) {
                }
            })
    }

    fun addGroupMessageEvent(giftWrapperEvent: Event, originEvent: Event) {
        sendGroupMsgEvents[giftWrapperEvent] = originEvent
    }

    private fun subscribeEvents(user: User, since: Long) {
        val giftWarpSubId = UUID.randomUUID().toString()
        MossNostrObservable.addObserver(giftWarpSubId, object : NostrObservableResultListener {
            override fun onOk(eventId: String) {
                var event: Event? = null
                sendGroupMsgEvents.forEach { (k, v) ->
                    if (eventId == k.id) {
                        event = k
                        // Receipts are matched by wrap id (k); message rows are stored by rumor id (v)
                        DBOperatorManager.updateConversationState(
                            v.id, MessageSendState.SUCCESS
                        )
                        CoroutineScope(Dispatchers.IO).launch {
                            DBOperatorManager.pushGroupMessage(
                                k, v, MessageSendState.SUCCESS
                            )
                        }
                        return@forEach
                    }
                }
                event?.let {
                    sendGroupMsgEvents.remove(event)
                }
            }

            override fun onFailed(relay: Relay, msg: String, eventId: String?) {
                eventId?.let {
                    var event: Event? = null
                    sendGroupMsgEvents.forEach { k, v ->
                        if (k.id == eventId) {
                            event = k
                            DBOperatorManager.updateConversationState(
                                v.id, MessageSendState.FAILED
                            )
                            return@forEach
                        }
                    }
                    event?.let {
                        sendGroupMsgEvents.remove(event)
                    }
                }
            }

            override fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
                if (groupMsgNewlySubId == subscribeId) {
                    if (event.kind == Event.Kind.BURN_CONFIG) {
                        DBOperatorManager.saveBurnConfig(user, event)
                    } else {
                        DBOperatorManager.saveGiftWarpAndSendNotification(event, user)
                    }
                }
            }

            override fun onEOSE(relay: Relay, subscribeId: SubId) {
            }
        })
        GroupKeyRepo.instance.observer.removeObserver(groupKeyRepoSubId)
        GroupKeyRepo.instance.observer.addObserver(
            groupKeyRepoSubId, object : GroupKeyOperateCallback {
                override fun onCreate(data: GroupKey) {
                    // Prevent message loss caused by timeouts while the websocket connects
                    refreshSendReq(MossSDK.getTimestamp() - 60, user)
                    val groupId = data.id
                    val pk = data.pubkey
                    if (groupId != null && pk != null) {
                        fetchGroupMessage(user, groupId, pk, MossSDK.getTimestamp() + 60)
                    }
                }

                override fun onUpdate(data: GroupKey) {
                }

                override fun onDelete(data: GroupKey) {

                }

                override fun onBatchInsertGenkeys() {
                    refreshSendReq(MossSDK.getTimestamp() - 60, user)
                }
            })
        refreshSendReq(since, user)
    }

    /**
     * Fetches 100 messages at a time until fewer than 100 are returned
     */
    private fun fetchGroupMessage(
        user: User, groupId: String, pk: String, until: Long
    ) {
        val task = GroupMessageRoomHistoryTask()
        task.fetchSingleRoomMessages(
            user, groupId, listOf(pk), 0, until, 100, false
        ) { time ->
            if (time != null) {
                fetchGroupMessage(user, groupId, pk, time)
            }
        }
    }

    fun refreshSendReq(since: Long, user: User) {
        sendKeepReq(since, user)
    }

    private fun sendKeepReq(since: Long, user: User) {
        if (user.pubkey != UserManager.getCurrentUserProfile()?.pubkey) {
            // Prevent the user from changing when switching accounts quickly
            L.e("subscribeGroupGiftWarp user is not current user")
            return
        }
        // Initiated actively
        MossSubscriber.subscribeKeepInfo(
            subId = activeFriendShipRoomExtraInfoDsSubId, pubkey = user.pubkey, kinds = listOf(
                Event.Kind.MOSS_FRIENDSHIP,
                Event.Kind.BURN_CONFIG,
                Event.Kind.MOSS_USER_METADATA_EXTRA_INFO,
                Event.Kind.DIRECT_MESSAGE,
                Event.Kind.DIRECT_BURN_MESSAGE
            ), since = since
        )
        // Received passively
        MossSubscriber.subscribeKeepInfo(
            subId = passiveSubId,
            kinds = listOf(
                Event.Kind.MOSS_FRIENDSHIP,
                Event.Kind.BURN_CONFIG,
            ),
            since = since,
            d = listOf(user.pubkey),
        )
        MossSubscriber.subscribeKeepInfo(
            subId = dmAndDeleteEventNewlySubId, kinds = listOf(
                Event.Kind.DIRECT_MESSAGE,
                Event.Kind.DELETE_EVENT,
                Event.Kind.BURN_CONFIG,
                Event.Kind.DIRECT_BURN_MESSAGE
            ), since = since, p = listOf(user.pubkey)
        )
        NostrClient.send("""["REQ","$channelSubId",{}]""")
        appSubscribeScope.launch {
            val gks =
                DBHelper.inQueueQuery { GroupKeyRepo.instance.queryHasMeAllLastGroupNormalKeySync() }
            val groupIds = mutableSetOf<String>()
            val gpks = mutableSetOf<String>()
            gks?.forEach { i ->
                i.id?.let {
                    groupIds.add(it)
                }
                i.pubkey?.let {
                    gpks.add(it)
                }
            }
            groupIds.removeIf { it.isEmpty() }
            gpks.removeIf { it.isEmpty() }
            var finalSince = since
            if (since > MossSDK.getTimestamp()) {
                // Prevent a missed receipt caused by a key fallback when sending
                finalSince = MossSDK.getTimestamp()
            }
            MossSubscriber.subscribeGiftWarp(
                user.pubkey, listOf(
                    Event.Kind.MOSS_GROUP_MESSAGE.toString(),
                    Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString()
                ), finalSince, groupIds.toList(), gpks.toList(), subId = groupMsgNewlySubId
            )
            val ngks = gks?.mapNotNull { it.pubkey }
            val filters = mutableSetOf<Filter>()
            val directCallFilter =
                Filter.createDirectCallMsg(mutableListOf(user.pubkey), finalSince, null)
            ngks?.let { ks ->
                if (ks.isNotEmpty()) {
                    filters.add(Filter.createHistoryGroupServerMsg(ks, finalSince, null))
                    filters.add(
                        Filter.createKeepInfoFilter(
                            null, listOf(
                                Event.Kind.DELETE_EVENT,
                                Event.Kind.BURN_CONFIG,
                            ), finalSince, null, null, ks
                        )
                    )
                }
            }
            filters.add(directCallFilter)
            filters.add(Filter.createProfileFilter(listOf(user.pubkey)))
            MossSubscriber.batchFilters(filters, MossSDK.DEFAULT_RELAYS, batchSubId)
        }
    }

    private val profilePubkeyMap = ConcurrentHashMap<String, Boolean>()

    private var ioScope = CoroutineScope(Dispatchers.IO)

    fun fetchProfile(pk: String) {
        if (!profilePubkeyMap.containsKey(pk)) {
            ioScope.launch {
                if (KeyUtils.isValidHexKey(pk)) {
                    delay(100)
                    val needRefreshMetadata = UserMetadataRepo.instance.queryNeedRefresh(pk)
                    if (needRefreshMetadata) {
                        immediateFetchProfile(listOf(pk))
                    }
                }
            }
        }
        profilePubkeyMap[pk] = true
    }

    fun immediateFetchProfile(
        pks: List<String>, userMetadataCB: ((List<UserMetadata>) -> Unit)? = null
    ) {
        val us = mutableListOf<UserMetadata>()
        RelayFetchManager.fetchProfile(listOf(Filter.createProfileFilter(pks)), {}, { events ->
            events.forEach { ev ->
                DBOperatorManager.saveUserMetadata(ev)?.let { u ->
                    us.add(u)
                }
            }
            userMetadataCB?.invoke(us)
        })
    }

    fun clear() {
        CoroutineEventBus.clearStickyEvents()
        RepairManager.clear()
        lifecycleListeners.forEach { it.onSubscribeClear() }
        sendGroupMsgEvents.clear()
        sendDMEvents.clear()
        // Stop resending messages
//        retryEvents.clear()
//        stopRetryScope()

        profilePubkeyMap.clear()
        DBOperatorManager.clear()
        LoginSyncRelayManager.cancelJob()
        RelayHistorySync2Manager.clear()
    }

    @OptIn(ExperimentalAtomicApi::class)
    private val failedRepeat = AtomicLong(0)
    private var retryJob: Job? = null

    @OptIn(ExperimentalAtomicApi::class)
    private fun resetFailedRepeat() {
        failedRepeat.store(0)
    }

    private var openWatchdogJob: Job? = null

    fun appGlobalNostrListener() {
        NostrClient.addListener(object : NostrListener {
            override fun onOpen(
                relay: Relay, msg: String
            ) {
                resetFailedRepeat()
                if (UserManager.getCurrentUserProfile()?.isLoginSuccess == true) {
                    // If no subscription is established within 3s after open (isAlive() is false), assume the handshake completed but the subscription path is broken, and resubscribe.
                    // Reuse the SDK's setup deadline so there aren't two separate copies of 3000.
                    openWatchdogJob?.cancel()
                    openWatchdogJob = appSubscribeScope.launch {
                        delay(NostrClient.CONNECT_SETUP_TIMEOUT_MS)
                        if (!NostrClient.isAlive()) {
                            resetAndRetrySubscribe()
                        }
                    }
                }
            }

            override fun onEvent(
                subscriptionId: SubId, event: Event, relay: Relay
            ) {
            }

            override fun onNotice(
                relay: Relay, msg: String
            ) {
            }

            override fun onError(
                relay: Relay, msg: String, throwable: Throwable?
            ) {
            }

            override fun onEOSE(
                relay: Relay, subscriptionId: SubId
            ) {
            }

            override fun onClosed(
                relay: Relay, subscriptionId: SubId, reason: String
            ) {
            }

            override fun onClose(
                relay: Relay, reason: String
            ) {
            }

            override fun onFailure(
                relay: Relay, eventId: String?, msg: String?, throwable: Throwable?
            ) {
                if (eventId == null) {
                    L.e("onFailed msg: $relay $msg")
                    appSubscribeScope.launch {
                        delay(1000)
                        if (!NostrClient.isAlive()) {
                            trySubscribe()
                        }
                    }
                }
            }

            override fun onOk(
                relay: Relay, id: String, accepted: Boolean, msg: String
            ) {
            }

            override fun onAuth(
                relay: Relay, challengeString: String
            ) {
            }
        })
    }

    /**
     * Tries to reconnect and resubscribe
     */
    fun resetAndRetrySubscribe() {
        resetFailedRepeat()
        trySubscribe()
    }

    @OptIn(ExperimentalAtomicApi::class)
    private fun trySubscribe() {
        retryJob?.cancel()
        retryJob = appSubscribeScope.launch {
            while (failedRepeat.load() <= 30) {
                delay(200 * failedRepeat.load() * 2)
                if (NostrClient.isAlive()) {
                    // The count is reset after a successful connection, so this may print 0
                    L.i("trySubscribe connected, stop retrying ${failedRepeat.load()}")
                    return@launch
                }
                // Reconnecting must use closeUnlessConnecting, not close(); see that method's KDoc.
                // When skipping, keep looping instead of exiting: this loop is the deadline's only observer, so if it exits nobody comes back after the timeout
                // to tear down a stuck connection (without onOpen the watchdog never arms, and onFailure waits for the 60s connect timeout).
                // Not counted in failedRepeat -- this isn't a failed attempt.
                if (!NostrClient.closeUnlessConnecting()) {
                    L.i("trySubscribe waiting for connection setup, attempt ${failedRepeat.load()}")
                    delay(CONNECT_SETUP_POLL_INTERVAL_MS)
                    continue
                }
                val user = UserManager.getCurrentUserProfile() ?: return@launch
                L.i("trySubscribe attempt ${failedRepeat.load()}")
                subscribe(user, isForceSubscribe = failedRepeat.load() > 2)
                failedRepeat.update { it + 1 }
            }
            L.e("subscribe failed after retrying")
            notifyFailed()
        }
    }

    private var lastNotificationSubscribeTime = 0L

    /**
     * Fetches messages directly after Firebase receives a notification
     */
    @OptIn(ExperimentalAtomicApi::class)
    fun trySubscribeByNotification() {
        if (NostrClient.isAlive()) {
            return
        }
        if (AppStateManager.isAppInForeground()) {
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastNotificationSubscribeTime < 3000) {
            // Only handle the first notification within 3 seconds to avoid duplicate connections
            return
        }
        lastNotificationSubscribeTime = now
        val currentFailedCount = failedRepeat.load()
        L.i("trySubscribeByNotification called, failedRepeat: $currentFailedCount")
        if (currentFailedCount > 3) {
            L.e("trySubscribeByNotification failedRepeat too many $currentFailedCount, reset failed count and retrying")
            resetAndRetrySubscribe()
        } else {
            trySubscribe()
        }
    }

}
