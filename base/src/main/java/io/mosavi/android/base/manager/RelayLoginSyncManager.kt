package io.mosavi.android.base.manager

import io.mosavi.android.base.R
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.GroupOperateManager.upgradeGroups
import io.mosavi.android.base.manager.LoginSyncRelayManager.UserMetadataLoginTask
import io.mosavi.android.base.manager.LoginSyncRelayManager.scope
import io.mosavi.android.base.model.GroupMessageFetch
import io.mosavi.android.base.model.eventbus.HomeHistorySyncStatus
import io.mosavi.android.base.model.eventbus.HomeTitleStatus
import io.mosavi.android.base.model.eventbus.SubscribeStatus
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.sdk.util.NetworkUtils
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toHexString
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object LoginSyncRelayManager {

    enum class StepState {
        USER_LOADED, CONTACT_LOADED, CHAT_LOADED
    }

    var onLoadStepCallback: ((step: StepState) -> Unit)? = null
    internal var scope = CoroutineScope(Dispatchers.IO)

    fun sync(
        user: User,
        onDeleted: () -> Unit,
        onFinish: () -> Unit,
        onNetworkError: (UiError) -> Unit,
    ) {
        syncHttp(user, onDeleted, onNetworkError, onFinish)
    }

    fun cancelJob() {
        scope.cancel()
        LoginMessageHistoryTask.clear()
    }

    private fun syncHttp(
        user: User, onDeleted: () -> Unit, onNetworkError: (UiError) -> Unit, onFinish: () -> Unit
    ) {
        scope = CoroutineScope(Dispatchers.IO)
        UserMetadataRepo.instance.createOrUpdate(UserMetadata().apply {
            this.pubkey = user.pubkey
            this.createdAt = 0
        })
        fetchProfile(
            user, onDeleted, {
                onLoadStepCallback?.invoke(StepState.USER_LOADED)
                upgradeGroups(scope, user, {
                    onNetworkError.invoke(it)
                    L.e("On login, legacy group upgrade failed ${it.code} ${it.message}")
                }, {
                    L.i("On login, legacy group upgrade succeeded")
                    val tasks = mutableListOf<LoginSyncTask>()
                    GroupOperateManager.onAppBecameActive(
                        scope,
                        user,
                        false,
                        {
                            onNetworkError.invoke(it)
                        }) {
                        tasks.add(RelationshipLoginTask(user))
                        tasks.add(MetaDataExtraInfoLoginTask(user))
                        tasks.add(UserMetadataLoginTask(user))
                        if (scope.isActive) {
                            scope.launch {
                                fetch(tasks, 0, {
                                    L.i("fetch login message is starting")
                                    ChannelManager.syncMyChannelList(scope, user, {
                                        LoginMessageHistoryTask.sync(user)
                                        RelaySubscribeManager.refreshSendReq(
                                            MossSDK.getTimestamp(),
                                            user
                                        )
                                        onFinish.invoke()
                                    }, {
                                        onNetworkError.invoke(it)
                                    })
                                }, onNetworkError)
                            }
                        }
                    }
                })
            }, onNetworkError
        )
    }

    /** Auto-retry limit when online but a single step fails; tolerates occasional timeouts / 5xx while avoiding infinite retries on persistent errors */
    private const val MAX_FETCH_RETRY = 3

    private fun fetch(
        tasks: List<LoginSyncTask>,
        position: Int,
        onSuccess: () -> Unit,
        onNetworkError: (UiError) -> Unit,
        retry: Int = 0,
    ) {
        if (position >= tasks.size) {
            onSuccess.invoke()
            return
        }
        if (!scope.isActive) {
            onNetworkError.invoke(ApiError.NetworkError())
            return
        }
        tasks[position].fetch { isSuccess ->
            if (isSuccess) {
                fetch(tasks, position + 1, onSuccess, onNetworkError)
            } else if (!scope.isActive) {
                // Login was canceled; don't call back
                return@fetch
            } else if (NetworkUtils.checkNetworkConnected() && retry < MAX_FETCH_RETRY) {
                scope.launch {
                    delay(1000)
                    fetch(tasks, position, onSuccess, onNetworkError, retry + 1)
                }
            } else {
                onNetworkError.invoke(ApiError.NetworkError())
            }
        }
    }

    /**
     * Fetches the logged-in user's info
     */
    fun fetchProfile(
        user: User,
        onDeleted: () -> Unit,
        onSuccess: () -> Unit,
        onNetworkError: (UiError) -> Unit,
    ) {
        RelayFetchManager.fetch(listOf(Filter.createProfileFilter(pubkeys = listOf(user.pubkey))), {
            onNetworkError.invoke(it)
        }, { events ->
            if (events.isEmpty()) {
                onNetworkError.invoke(ApiError.NetworkError())
            } else {
                events.forEach { event ->
                    val d = event.content.fromJson<AccountMetadata>()
                    d?.let {
                        if (d.deleted) {
                            onDeleted.invoke()
                            return@fetch
                        } else {
                            user.name = it.name
                            user.displayName = it.displayName
                            user.gender = it.gender
                            user.location = it.location
                            user.about = it.about
                            user.picture = it.picture
                            user.language = Language.getCurrentLanguage().value
                            user.createdAt = event.createdAt
                            UserManager.saveUser(user)
                            onSuccess.invoke()
                        }
                    }
                }
            }
        })
    }

    class RelationshipLoginTask(user: User) : LoginSyncTask(user) {

        override suspend fun genFilters(): List<List<Filter>> {
            return listOf(
                listOf(
                    Filter.createMossFriendFilter(user.pubkey, null, null, null),
                    Filter.createActiveMossFriendFilter(user.pubkey, null, null, null)
                )
            )
        }

        override fun onFailure(error: UiError) {

        }

        override fun onSaveEvent(event: Event) {
            DBOperatorManager.saveRelationship(event, user, true)
            DBOperatorManager.saveBurnConfig(user, event)
        }

        override fun onSaveComplete(events: MutableList<Event>) {
            DBOperatorManager.saveIndirectContact(user.pubkey)
        }

    }

    class MetaDataExtraInfoLoginTask(user: User) : LoginSyncTask(user) {

        override suspend fun genFilters(): List<List<Filter>> {
            return listOf(
                listOf(
                    Filter.createActiveMetadataExtraFilter(
                        user.pubkey, null, null, null
                    )
                )
            )
        }

        override fun onFailure(error: UiError) {

        }

        override fun onSaveEvent(event: Event) {
            DBOperatorManager.saveMossUserMetadataExtraInfo(event, user, true)
        }

        override fun onSaveComplete(events: MutableList<Event>) {
            onLoadStepCallback?.invoke(StepState.CONTACT_LOADED)
        }

    }

    abstract class LoginSyncTask(val user: User) {

        protected val maxFiltersSize = 200

        /**
         * Event subscription set
         */
        abstract suspend fun genFilters(): List<List<Filter>>

        /**
         * Failure callback
         */
        abstract fun onFailure(error: UiError)

        /**
         * Saves events
         */
        abstract fun onSaveEvent(event: Event)

        /**
         * Save end time
         */
        abstract fun onSaveComplete(events: MutableList<Event>)

        fun fetch(onFinish: ((Boolean) -> Unit)) {
            if (scope.isActive) {
                scope.launch {
                    val filters = genFilters()
                    L.i("fetch ${filters.toJson()}")
                    if (filters.isEmpty()) {
                        onFinish.invoke(true)
                    } else {
                        fetchSub(filters, 0, onFinish)
                    }
                }
            }
        }

        private fun fetchSub(
            filters: List<List<Filter>>, position: Int, onFinish: ((Boolean) -> Unit)
        ) {
            val fs = filters.getOrNull(position)
            if (fs == null) {
                onFinish.invoke(true)
                return
            }
            RelayFetchManager.fetch(fs, {
                CoroutineEventBus.tryPostSticky(HomeTitleStatus(SubscribeStatus.FAILED))
                onFailure(it)
                onFinish.invoke(false)
            }, { events ->
                if (scope.isActive) {
                    events.forEach { ev ->
                        onSaveEvent(ev)
                    }
                    onSaveComplete(events)
                    fetchSub(filters, position + 1, onFinish)
                }
            })
        }
    }

    class UserMetadataLoginTask(user: User) : LoginSyncTask(user) {

        override suspend fun genFilters(): List<List<Filter>> {
            val pks = mutableSetOf<String>()
            ContactRelationshipRepo.instance.queryAllKeys()?.let {
                pks.addAll(it)
            }
            GroupMemberRepo.instance.queryAllSync()?.mapNotNull { it.pubkey }?.let {
                pks.addAll(it)
            }
            ConversationRepo.instance.queryConversationByContactCardSync()
                ?.mapNotNull { EncodingUtils.npubNostrUriToNpubHex(it.plaintext) }?.let {
                    pks.addAll(it)
                }
            val ks = pks.filter { KeyUtils.isValidHexKey(it) }
            val filters = mutableListOf<List<Filter>>()
            ks.chunked(400).forEach { i ->
                filters.add(listOf(Filter.createProfileFilter(i.toList())))
            }
            return filters
        }

        override fun onFailure(error: UiError) {

        }

        override fun onSaveEvent(event: Event) {
            val account = DBOperatorManager.saveUserMetadata(event)
            val isSelf = user.pubkey == event.pubkey
            if (!isSelf) {
                val pub = event.pubkey
                ConversationRepo.instance.safeQueryByMessageType(
                    pub, MessageType.START_CHAT_HINT.value
                )?.let {
                    val s = getStr(R.string.chat_single_content_new_added_self_android)
                    if (it.plaintext == s) {
                        val plaintext = getStr(
                            R.string.chat_single_content_new_added_self_android,
                            account?.getShowName() ?: ""
                        )
                        ConversationRepo.instance.updateByStartChatHintType(pub, plaintext)
                    }
                }
            }
        }

        override fun onSaveComplete(events: MutableList<Event>) {
        }

    }
}

object LoginMessageHistoryTask {

    const val DEFAULT = ""
    private const val LOGIN_MESSAGE_HISTORY_STATE = "login_message_history_task_state"
    private var loading = false

    fun sync(user: User) {
        val state = getState()
        if (state == SubscribeStatus.SUCCESS.name) {
            return
        }
        loading = false
        httpSync(user)
    }

    /**
     * Fetches history messages over HTTP (DMs, group chats)
     */
    private fun httpSync(user: User) {
        if (!scope.isActive) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        scope.launch {
            loading = true
            updateState(SubscribeStatus.PENDING)
            UserMetadataLoginTask(user).fetch { isSuccess ->
                if (isSuccess) {
                    fetchMessages(user)
                } else {
                    updateState(SubscribeStatus.FAILED)
                }
            }
        }
    }

    private fun fetchMessages(user: User) {
        val limit = 20
        val cs = ContactRepo.instance.querySyncAll()?.toMutableList()
        val dmFilters = mutableMapOf<Int, MutableSet<Filter>>()
        val dfs = mutableSetOf<Filter>()
        val ks = cs?.mapNotNull { it.pubkey }?.toMutableList()
        // Put ourselves last so everyone else is handled in the same batch when batching
        ks?.remove(user.pubkey)
        ks?.add(user.pubkey)
        ks?.forEachIndexed { i, pk ->
            val sinceX = ConversationRoomRepo.instance.safeQuery(pk)?.deletedMsgAt ?: 0
            dfs.add(
                Filter.createSingleDirectMessageFilter(
                    user.pubkey, pk, limit, sinceX, null
                )
            )
            dfs.add(
                Filter.createSingleDirectMessageFilter(
                    pk, user.pubkey, limit, sinceX, null
                )
            )
        }
        dfs.chunked(40).forEachIndexed { i, ks ->
            dmFilters[i] = ks.toMutableSet()
        }
        val filters = mutableListOf<GroupMessageFetch>()
        val gks = GroupKeyRepo.instance.queryAllGroupId()
        val gPairs = mutableMapOf<String, List<String>>()
        gks?.forEach { gk ->
            gk.id?.let { gId ->
                GroupKeyRepo.instance.query30NormalKeySync(gk.id)?.mapNotNull { it.pubkey }
                    ?.let { ks ->
                        gPairs[gId] = ks
                    }
            }
        }
        fetchDMFilter(dmFilters, user, limit, 0, gPairs.isNotEmpty())
        gPairs.forEach { (gId, genkeys) ->
            val sinceX = ConversationRoomRepo.instance.safeQuery(gId)?.deletedMsgAt ?: 0
            val filter = Filter.createGiftWarpFilter(
                user.pubkey, listOf(
                    Event.Kind.MOSS_GROUP_MESSAGE.toString(),
                    Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString()
                ), sinceX, until = null, null, genkeys, limit
            )
            filters.add(GroupMessageFetch(gId, genkeys, filter))
        }
        val fms = mutableMapOf<Int, List<GroupMessageFetch>>()
        var i = 0
        filters.chunked(40).forEach { fs ->
            fms[i] = fs
            i++
        }
        val groupServerFilter = mutableListOf<Filter>()
        fetchGroup(fms, user, 0, groupServerFilter)
    }

    private fun fetchDMFilter(
        filterMap: MutableMap<Int, MutableSet<Filter>>,
        user: User,
        limit: Int,
        position: Int,
        hasGroup: Boolean
    ) {
        if (filterMap.containsKey(position)) {
            val fs = filterMap.getOrDefault(position, mutableSetOf()).toList()
            if (fs.isNotEmpty()) {
                RelayFetchManager.fetch(fs, {
                    updateState(SubscribeStatus.FAILED)
                }, { events ->
                    if (scope.isActive) {
                        val es = events.sortedByDescending { it.createdAt }
                        val gs = mutableMapOf<String, Long>()
                        val fes = mutableMapOf<String, MutableList<Event>>()
                        val serverFilters = mutableListOf<Filter>()
                        fs.forEach { i ->
                            val pubkey = i.authors?.getOrNull(0) ?: ""
                            val otherPubkey = i.p?.getOrNull(0) ?: ""
                            val sha256 = calculateITag(pubkey, otherPubkey)
                            gs[sha256] = 0
                        }
                        es.forEach { event ->
                            val sha256 = calculateITag(event.pubkey, event.getTagPubkey())
                            gs[sha256] = event.createdAt
                            var ps = fes.getOrDefault(sha256, null)
                            if (ps == null) {
                                ps = mutableListOf()
                            }
                            if (ps.size < limit) {
                                ps.add(event)
                                fes[sha256] = ps
                            }
                        }
                        fes.forEach { (id, events) ->
                            events.forEach { event ->
                                DBOperatorManager.saveNostrDirectMessage(event, user, true)
                            }
                        }
                        gs.forEach { (key, value) ->
                            serverFilters.add(
                                Filter.createRoomServerMsg(
                                    key, value, null, null
                                ),
                            )
                        }
                        RelayFetchManager.fetch(serverFilters.toList(), {
                            updateState(SubscribeStatus.FAILED)
                        }, { events ->
                            events.forEach { event ->
                                DBOperatorManager.saveCallMessage(user, event)
                            }
                        })
                        if (position == filterMap.count() - 1 && !hasGroup) {
                            L.d("fetch login dm message is success")
                            updateState(SubscribeStatus.SUCCESS, user)
                        }
                        fetchDMFilter(filterMap, user, limit, position + 1, hasGroup)
                    }
                })
            }
        }
    }

    private fun calculateITag(pubkey: String, otherPubkey: String): String {
        val result = if (pubkey > otherPubkey) {
            "$otherPubkey${pubkey}"
        } else {
            "${pubkey}$otherPubkey"
        }
        return Sha256Utils.digest(result.toByteArray()).toHexString()
    }

    private fun fetchGroup(
        fms: Map<Int, List<GroupMessageFetch>>,
        user: User,
        position: Int,
        groupServerFilter: MutableList<Filter>,
    ) {
        if (scope.isActive) {
            if (fms.containsKey(position)) {
                val fs = fms.getOrDefault(position, emptyList())
                val filters = fs.map { it.filter }
                RelayFetchManager.fetch(filters, {
                    updateState(SubscribeStatus.FAILED)
                }, { events ->
                    val filtersMap = mutableMapOf<String, Long>()
                    if (scope.isActive) {
                        val es = events.sortedByDescending { it.createdAt }
                        fs.forEach { i ->
                            filtersMap[i.groupId] = 0
                        }
                        es.forEach { event ->
                            DBOperatorManager.saveGiftWarp(event, user, true)?.let { ev ->
                                val groupId = ev.getTagId()
                                if (groupId?.isNotEmpty() == true) {
                                    filtersMap[groupId] = ev.createdAt
                                }
                            }
                        }
                        filtersMap.forEach { (key, value) ->
                            val ks = fs.find { it.groupId == key }
                            if (ks != null) {
                                groupServerFilter.add(
                                    Filter.createGroupServerMsg(
                                        ks.genKeys, value, null
                                    )
                                )
                            }
                        }
                        fetchGroup(fms, user, position + 1, groupServerFilter)
                    }
                })
            } else {
                if (groupServerFilter.isNotEmpty()) {
                    val fms = mutableMapOf<Int, List<Filter>>()
                    var i = 0
                    groupServerFilter.chunked(40).forEach { fs ->
                        fms[i] = fs
                        i++
                    }
                    fetchGroupServerMessages(fms, user, 0)
                } else {
                    L.d("fetch login group message is success")
                    updateState(SubscribeStatus.SUCCESS, user)
                }
            }
        }
    }

    private fun fetchGroupServerMessages(
        fms: Map<Int, List<Filter>>,
        user: User,
        position: Int,
    ) {
        if (scope.isActive) {
            if (fms.containsKey(position)) {
                val fs = fms.getOrDefault(position, emptyList())
                RelayFetchManager.fetch(fs, {
                    updateState(SubscribeStatus.FAILED)
                }, { events ->
                    if (position == fms.count() - 1) {
                        L.d("fetch login group message is success")
                        updateState(SubscribeStatus.SUCCESS, user)
                    }
                    events.forEach { event ->
                        DBOperatorManager.saveCallMessage(user, event)
                    }
                    fetchGroupServerMessages(fms, user, position + 1)
                })
            }
        }
    }

    /**
     * When state is SubscribeStatus.SUCCESS the login flow has completed, and user must be passed
     */
    fun updateState(state: SubscribeStatus, user: User? = null) {
        L.d("updateState ${state.name} user: ${user?.pubkey}")
        if (state == SubscribeStatus.SUCCESS) {
            if (user != null) {
                ChannelManager.syncChatInbox(scope, user, {
                    DBWriteQueueManager.enqueueTask {
                        MossKV.getSecretKV().putString(LOGIN_MESSAGE_HISTORY_STATE, state.name)
                        CoroutineEventBus.tryPostSticky(HomeTitleStatus(SubscribeStatus.SUCCESS))
                        CoroutineEventBus.tryPostSticky(HomeHistorySyncStatus(SubscribeStatus.SUCCESS))
                    }
                }, {
                    updateState(SubscribeStatus.FAILED)
                })
            } else {
                L.e("updateState error: user is null when state is SUCCESS")
                updateState(SubscribeStatus.FAILED)
            }
        } else {
            MossKV.getSecretKV().putString(LOGIN_MESSAGE_HISTORY_STATE, state.name)
            CoroutineEventBus.tryPostSticky(HomeHistorySyncStatus(state))
        }
    }

    /**
     * History messages haven't finished fetching
     */
    fun messagesIsNotLoaded(): Boolean {
        val mg = getState()
        return mg == SubscribeStatus.FAILED.name
    }

    /**
     * History message fetch state
     */
    fun getState(): String {
        var state = MossKV.getSecretKV().getString(LOGIN_MESSAGE_HISTORY_STATE, DEFAULT)
        L.d("LoginMessageHistoryTask real state: $state ${MossKV.getSecretKV().hashCode()} ")
        if (!loading && state == SubscribeStatus.PENDING.name) {
            state = SubscribeStatus.FAILED.name
        }
        L.d("LoginMessageHistoryTask state: $state")
        return state
    }

    /**
     * Whether data can be fetched on foreground/background switches
     */
    fun needHistorySync(): Boolean {
        val state = MossKV.getSecretKV().getString(LOGIN_MESSAGE_HISTORY_STATE, DEFAULT)
        return state == SubscribeStatus.SUCCESS.name || state == DEFAULT
    }

    /**
     * Whether message data needs syncing after login
     */
    fun needLoginMessageSync(): Boolean {
        val state = MossKV.getSecretKV().getString(LOGIN_MESSAGE_HISTORY_STATE, DEFAULT)
        return state == DEFAULT
    }

    fun isSyncingHistory(): Boolean {
        return getState() == SubscribeStatus.PENDING.name
    }

    private fun resetSyncState() {
        val state = MossKV.getSecretKV().getString(LOGIN_MESSAGE_HISTORY_STATE, DEFAULT)
        if (state == SubscribeStatus.PENDING.name || state == SubscribeStatus.FAILED.name) {
            MossKV.getSecretKV().putString(
                LOGIN_MESSAGE_HISTORY_STATE, SubscribeStatus.FAILED.name
            )
        }
    }

    fun clear() {
        loading = false
        resetSyncState()
    }

}