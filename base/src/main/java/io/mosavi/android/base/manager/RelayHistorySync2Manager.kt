package io.mosavi.android.base.manager

import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.HomeHistorySyncStatus
import io.mosavi.android.base.model.eventbus.HomeTitleStatus
import io.mosavi.android.base.model.eventbus.SubscribeStatus
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

object RelayHistorySync2Manager {

    private const val FILTER_MAX_LIMIT = 1000

    internal var scope: CoroutineScope = CoroutineScope(Dispatchers.IO)
    private var until = 0L

    private val processing = AtomicBoolean(false)

    fun fetchHistory(user: User, until: Long) {
        this.until = until
        if (LoginMessageHistoryTask.messagesIsNotLoaded()) {
            L.i("login message history is not loaded")
            CoroutineEventBus.tryPostSticky(HomeTitleStatus(SubscribeStatus.SUCCESS))
            return
        }
        if (!processing.compareAndSet(false, true)) {
            L.d("fetch history is processing $until")
            return
        }
        if (!scope.isActive) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        val ngks = mutableSetOf<String>()
        GroupKeyRepo.instance.queryHasMeAllGroupRecentFiveGenkeysSync()?.mapNotNull { it.pubkey }
            ?.toMutableSet()?.let { ks ->
                ngks.addAll(ks)
            }
        GroupOperateManager.onAppBecameActive(scope, user, false, { e ->
            // Group data is untrusted: don't fetch group messages or advance group sync progress; friend relationships and DMs are fetched as usual, ending in the failed state
            syncChannelsThen(user) { fetchRelayEvents(user, null, e) }
        }, { genPubkeys ->
            syncChannelsThen(user) {
                ngks.addAll(genPubkeys)
                fetchRelayEvents(user, ngks.toMutableList())
            }
        })
    }

    /**
     * Triggers the `GET /api/v1/me/channels` delta sync of my channel list; [next] runs on both success and failure so channel sync doesn't block the main relay fetch flow.
     */
    private fun syncChannelsThen(user: User, next: () -> Unit) {
        ChannelManager.syncMyChannelList(
            scope, user,
            onSuccess = {
                L.i("fetch history syncMyChannelList success")
                next()
            },
            onError = {
                L.w("fetch history syncMyChannelList error ${it.message}")
                next()
            },
        )
    }

    /**
     * Retries fetching login data
     */
    fun retryFetchLoginData(user: User) {
        if (!scope.isActive) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        processing.set(true)
        CoroutineEventBus.tryPostSticky(HomeHistorySyncStatus(SubscribeStatus.PENDING))
        LoginMessageHistoryTask.sync(user)
        val ngks = mutableSetOf<String>()
        GroupKeyRepo.instance.queryHasMeAllGroupRecentFiveGenkeysSync()?.mapNotNull { it.pubkey }
            ?.toMutableSet()?.let { ks ->
                ngks.addAll(ks)
            }
        GroupOperateManager.onAppBecameActive(scope, user, true, { e ->
            fetchRelayEvents(user, null, e)
        }, { genPubkeys ->
            ngks.addAll(genPubkeys)
            fetchRelayEvents(user, ngks.toMutableList())
        })
    }

    /**
     * @param genPubkeys null means group sync failed: group message tasks are skipped (group sync progress isn't advanced; the next success resumes from the old progress),
     * friend relationships, DMs and channels are fetched as usual, and on completion groupError sets the failed state without sending SUCCESS.
     */
    private fun fetchRelayEvents(
        user: User, genPubkeys: MutableList<String>?, groupError: UiError? = null
    ) {
        val tasks = mutableListOf<HistorySyncTask>()
        tasks.add(RelationshipAndRoomExtraInfoManager(user))
        tasks.add(DMMessagesManager(user))
        genPubkeys?.let { tasks.add(GroupMessagesManager(user, it)) }
        // Channel messages don't go through the relay task chain; syncChatInbox fetches them after fetch completes
        scope.launch {
            fetch(user, tasks, 0) {
                ChannelManager.syncChatInbox(scope, user, {
                    DBWriteQueueManager.enqueueTask {
                        if (genPubkeys == null) {
                            // Group sync failed: DMs and channels are done but group messages weren't fetched; stay in the failed state until the next full retry
                            updateSubscribeFailed(groupError)
                        } else {
                            processing.set(false)
                            L.i("fetch history complete")
                            CoroutineEventBus.tryPostSticky(HomeTitleStatus(SubscribeStatus.SUCCESS))
                        }
                        ChannelManager.syncChatEvents(scope, user, {
                            L.i("syncChatEvents success")
                        }, {
                            L.w("syncChatEvents error ${it.message}")
                        })
                    }
                }, {
                    updateSubscribeFailed(groupError)
                })
            }
        }
    }

    /**
     * Cancels tasks on logout
     */
    fun clear() {
        processing.set(false)
        scope.cancel()
    }

    private fun fetch(
        user: User, tasks: List<HistorySyncTask>, position: Int, onSuccess: (() -> Unit)
    ) {
        if (position >= tasks.size || !scope.isActive) {
            onSuccess.invoke()
            return
        }
        tasks[position].fetch { isSuccess ->
            if (isSuccess) {
                fetch(user, tasks, position + 1, onSuccess)
            } else {
                scope.launch {
                    delay(1000)
                    if (NetworkUtils.checkNetworkConnected()) {
                        if (scope.isActive) {
                            fetch(user, tasks, position, onSuccess)
                        } else {
                            updateSubscribeFailed(null)
                        }
                    } else {
                        updateSubscribeFailed(null)
                    }
                }
            }
        }
    }

    private fun updateSubscribeFailed(error: UiError?) {
        processing.set(false)
        L.e("fetch history failed code: ${error?.code} msg: ${error?.message}")
        CoroutineEventBus.tryPostSticky(HomeTitleStatus(SubscribeStatus.FAILED))
    }

    internal abstract class HistorySyncTask(val user: User) {

        val defaultSince = -1L

        abstract fun getSince(): Long

        /**
         * Event subscription set
         */
        abstract suspend fun genFilters(): List<Filter>

        /**
         * Failure callback
         */
        abstract fun onFailure(error: UiError)

        /**
         * Saves events
         */
        abstract fun onSaveEvent(event: Event)


        /**
         * Task completion flag
         * Subscription time committed at the end
         */
        abstract fun onCommitSince(since: Long)

        fun fetch(onFinish: (Boolean) -> Unit) {
            if (scope.isActive) {
                scope.launch {
                    fetchByBatch(defaultSince, genFilters(), onFinish)
                }
            } else {
                updateSubscribeFailed(null)
            }
        }

        private fun fetchByBatch(
            newSince: Long, filters: List<Filter>, onFinish: (Boolean) -> Unit
        ) {
            // Time between connecting and fetching can push the KV default since (current time) past until, leaving an empty window; finish with an empty result without sending a request
            if (filters.all { f ->
                    val s = f.since
                    val u = f.until
                    s != null && u != null && s > u
                }) {
                onEvents(newSince, filters, mutableListOf(), onFinish)
                return
            }
            RelayFetchManager.fetch(filters, {
                onFailure(it)
                onFinish.invoke(false)
            }, { events ->
                onEvents(newSince, filters, events, onFinish)
            })
        }

        private fun onEvents(
            newSince: Long,
            filters: List<Filter>,
            events: MutableList<Event>,
            onFinish: (Boolean) -> Unit
        ) {
            // Save in reverse order so the oldest data is stored first
            events.reverse()
            val isFinish = events.size < FILTER_MAX_LIMIT * filters.size
            for (event in events) {
                onSaveEvent(event)
            }
            val since = if (newSince == defaultSince) {
                events.lastOrNull()?.createdAt ?: getSince()
            } else {
                newSince
            }
            if (isFinish) {
                onCommitSince(since)
                onFinish.invoke(true)
            } else {
                val newUntil = events.firstOrNull()?.createdAt
                val nextFilters = filters.map { it.copy(until = newUntil) }
                fetchByBatch(since, nextFilters, onFinish)
            }
        }
    }

    /**
     * Fetches friend relationships and room info
     */
    internal class RelationshipAndRoomExtraInfoManager(user: User) : HistorySyncTask(user) {

        override fun getSince(): Long {
            return RelationshipAndRoomExtraInfoTimingManager.getCurrentTime()
        }

        override suspend fun genFilters(): List<Filter> {
            val at = getSince()
            val filters = mutableListOf(
                Filter.createKeepInfoFilter(
                    null,
                    listOf(Event.Kind.MOSS_FRIENDSHIP, Event.Kind.BURN_CONFIG),
                    at,
                    until,
                    listOf(user.pubkey),
                    null,
                    FILTER_MAX_LIMIT
                ), Filter.createKeepInfoFilter(
                    user.pubkey,
                    listOf(Event.Kind.MOSS_FRIENDSHIP, Event.Kind.BURN_CONFIG),
                    at,
                    until,
                    null,
                    null,
                    FILTER_MAX_LIMIT
                )
            )
            filters.add(
                Filter.createKeepInfoFilter(
                    user.pubkey,
                    listOf(Event.Kind.MOSS_USER_METADATA_EXTRA_INFO),
                    at,
                    until,
                    null,
                    null,
                    FILTER_MAX_LIMIT
                )
            )
            return filters
        }

        override fun onFailure(error: UiError) {

        }

        override fun onSaveEvent(event: Event) {
            DBOperatorManager.saveRelationship(event, user)
            DBOperatorManager.saveMossUserMetadataExtraInfo(event, user, true)
            DBOperatorManager.saveBurnConfig(user, event)
        }


        override fun onCommitSince(since: Long) {
            RelationshipAndRoomExtraInfoTimingManager.commitUpdateTime(since)
        }

    }

    /**
     * DM-related info
     */
    internal class DMMessagesManager(user: User) : HistorySyncTask(user) {

        override fun getSince(): Long {
            return DMMessagesTimingManager.getCurrentTime()
        }

        override suspend fun genFilters(): List<Filter> {
            val at = getSince()
            val filters = mutableListOf(
                Filter.createDirectMessageFilter(
                    true, user.pubkey, at, until, null
                )
            )
            filters.add(
                Filter.createDirectMessageFilter(
                    false, user.pubkey, at, until, null
                )
            )
            filters.add(
                Filter(
                    kinds = listOf(Event.Kind.DIRECT_CALL_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE),
                    authors = listOf(MossSDK.callPubkey),
                    p = listOf(user.pubkey),
                    since = at,
                    until = until,
                    limit = null
                )
            )
            return filters
        }

        override fun onFailure(error: UiError) {

        }

        override fun onSaveEvent(event: Event) {
            if (event.pubkey == MossSDK.callPubkey) {
                DBOperatorManager.saveCallMessage(user, event)
            } else {
                DBOperatorManager.saveNostrDirectMessage(event, user)
            }
        }

        override fun onCommitSince(since: Long) {
            DMMessagesTimingManager.commitUpdateTime(since)
        }
    }

    /**
     * Group chat-related info
     */
    internal class GroupMessagesManager(user: User, val groupGenPubkey: List<String>) :
        HistorySyncTask(user) {

        override fun getSince(): Long {
            return GroupMessagesTimingManager.getCurrentTime()
        }

        override suspend fun genFilters(): List<Filter> {
            val genPubkeys = groupGenPubkey.toMutableSet().toList()
            val at = getSince()
            val channelIds = ChannelMemberRepo.instance.queryAllIn(user.pubkey)?.map { it.id }
            val pk = mutableListOf<String>()
            pk.addAll(genPubkeys)
            pk.addAll(channelIds ?: emptyList())
            val filters = mutableListOf(
                Filter.deletedEvent(
                    true, user.pubkey, pk, at, until
                ), Filter.deletedEvent(
                    false, user.pubkey, pk, at, until
                )
            )
            filters.add(
                Filter.createGiftWarpFilter(
                    user.pubkey,
                    listOf(
                        Event.Kind.MOSS_GROUP_MESSAGE.toString(),
                        Event.Kind.MOSS_GROUP_BURN_MESSAGE.toString(),
                    ),
                    at,
                    until,
                    null,
                    genPubkeys,
                    null,
                )
            )
            filters.add(
                Filter.createHistoryGroupServerMsg(
                    genPubkeys, at, until
                )
            )
            return filters
        }

        override fun onFailure(error: UiError) {
        }

        override fun onSaveEvent(event: Event) {
            DBOperatorManager.saveDeleteEvent(event)
            DBOperatorManager.saveGiftWarp(event, user)
            if (event.pubkey == MossSDK.callPubkey) {
                DBOperatorManager.saveCallMessage(user, event)
            }
        }

        override fun onCommitSince(since: Long) {
            GroupMessagesTimingManager.commitUpdateTime(since)
        }
    }
}
