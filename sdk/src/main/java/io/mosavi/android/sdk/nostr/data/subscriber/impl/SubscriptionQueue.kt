package io.mosavi.android.sdk.nostr.data.subscriber.impl

import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.subscriber.ISubscriptionQueue
import io.mosavi.android.sdk.nostr.data.utils.addOrCreate
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class SubscriptionQueue : ISubscriptionQueue {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val jobTerminated = AtomicBoolean(false)
    private val lastProcessTime = AtomicLong(0L)

    // Not a synchronized map bc we synchronize with `synchronized()`
    // Empty Relay when null
    private val queue = mutableMapOf<Pair<Relay, SubId>, MutableSet<Filter>>()

    init {
        startProcessingJob()
    }

    override fun submitProfile(
        pubkey: Pubkey,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        return submitProfiles(
            pubkeys = listOf(pubkey), relays = relays
        )
    }

    override fun submitProfiles(
        pubkeys: List<Pubkey>,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        if (pubkeys.isEmpty() || relays?.isEmpty() == true) return null

        val profileFilter = Filter.createProfileFilter(pubkeys = pubkeys)
        val pairs = relays?.map { Pair(it, UUID.randomUUID().toString()) }
        queue.syncedAddOrCreate(pairs = pairs, filter = profileFilter)
        return pairs
    }

    override fun submitMossFriends(
        subId: SubId?,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val filter = Filter.createMossFriendFilter(pubkey, since, until, limit)
        val filterActive = Filter.createActiveMossFriendFilter(pubkey, since, until, limit)
        val id = subId ?: UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        queue.syncedAddOrCreate(pairs = pairs, filter = filterActive)
        return pairs
    }

    override fun submitMetadataExtraInfo(
        subId: SubId?,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
//        val filter = Filter.createMetadataExtraFilter(pubkey, since, until, limit)
        val filterActive = Filter.createActiveMetadataExtraFilter(pubkey, since, until, limit)
        val id = subId ?: UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
//        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        queue.syncedAddOrCreate(pairs = pairs, filter = filterActive)
        return pairs
    }

    override fun submitDirectMessage(
        isSelf: Boolean,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val id = UUID.randomUUID().toString()
        val filter = Filter.createDirectMessageFilter(isSelf, pubkey, since, until, limit)
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun submitSingleDirectMessage(
        subId: SubId,
        sourcePubkey: Pubkey,
        targetPubkey: Pubkey,
        limit: Int,
        since: Long,
        until: Long?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val filter =
            Filter.createSingleDirectMessageFilter(sourcePubkey, targetPubkey, limit, since, until)
        val pairs = relays?.map { Pair(it, subId) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun submitKeepInfo(
        subId: SubId?,
        pubkey: Pubkey?,
        kinds: List<Int>,
        since: Long?,
        until: Long?,
        d: List<String>?,
        p: List<String>?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val filter = Filter.createKeepInfoFilter(pubkey, kinds, since, until, d, p)
        val id = subId ?: UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun subscribeDeletedEvent(
        isSelf: Boolean,
        pubkey: Pubkey,
        genPubKeys: List<String>?,
        since: Long?,
        until: Long?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val filter = Filter.deletedEvent(isSelf, pubkey, genPubKeys, since, until)
        val id = UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun subscribeRealtimeRelays(
        pubkey: Pubkey,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>? {
        val filter = Filter.realtimeRelays(pubkey)
        val id = UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun subscribeGiftWarp(
        pubkey: Pubkey,
        kinds: List<String>,
        since: Long,
        limit: Int?,
        until: Long?,
        groupIds: List<String>?,
        genPubKeys: List<String>?,
        relays: Collection<Relay>?,
        subId: String?,
    ): List<Pair<Relay, SubId>>? {
        val filter =
            Filter.createGiftWarpFilter(
                pubkey,
                kinds,
                since,
                until,
                groupIds,
                genPubKeys,
                limit,
            )
        val id = subId ?: UUID.randomUUID().toString()
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filter = filter)
        return pairs
    }

    override fun batchFilters(
        filters: MutableSet<Filter>, relays: Collection<Relay>?, subId: String?
    ): List<Pair<Relay, SubId>>? {
        val id = if (subId.isNullOrEmpty()) UUID.randomUUID().toString() else subId
        val pairs = relays?.map { Pair(it, id) }
        queue.syncedAddOrCreate(pairs = pairs, filters = filters)
        return pairs
    }

    override fun processNow() {
        if (jobTerminated.compareAndSet(true, false)) startProcessingJob()
        val currentQueue: Map<Pair<Relay, SubId>, MutableSet<Filter>>
        synchronized(queue) {
            currentQueue = queue.toMap()
            queue.clear()
        }
        if (currentQueue.isEmpty()) return

        L.i("Process queue of ${currentQueue.size} relays")

        currentQueue.forEach { (pair, filters) ->
            NostrClient.subscribe(
                filters = filters.toList(), relay = pair.first, subId = pair.second
            )
        }
        lastProcessTime.set(System.currentTimeMillis())
    }

    fun unsubscribe(subscriptionIds: Collection<SubId>) {
        if (subscriptionIds.isEmpty()) return
        NostrClient.unsubscribe(subscriptionIds)
    }

    private fun startProcessingJob() {
        L.i("Start job")
        scope.launch {
            processNow()
        }.invokeOnCompletion {
            L.i("Processing job completed", it)
            jobTerminated.set(true)
        }
    }

    private fun MutableMap<Pair<Relay, SubId>, MutableSet<Filter>>.syncedAddOrCreate(
        pairs: Collection<Pair<Relay, SubId>>?,
        filter: Filter,
    ) {
        synchronized(this) {
            L.i(
                "kind ${filter.kinds?.toJson()} since ${TimeUtils.getTime(filter.since)} until ${
                    TimeUtils.getTime(
                        filter.until
                    )
                }"
            )
            if (pairs == null) this.addOrCreate(
                key = Pair("", ""), itemToAdd = filter
            )
            else pairs.forEach { relay -> queue.addOrCreate(relay, filter) }
        }
    }

    private fun MutableMap<Pair<Relay, SubId>, MutableSet<Filter>>.syncedAddOrCreate(
        pairs: Collection<Pair<Relay, SubId>>?,
        filters: MutableSet<Filter>,
    ) {
        synchronized(this) {
            filters.forEach { filter ->
                L.i(
                    "kind ${filter.kinds?.toJson()} since ${TimeUtils.getTime(filter.since)} until ${
                        TimeUtils.getTime(
                            filter.until
                        )
                    }"
                )
            }
            pairs?.forEach { relay -> queue.putIfAbsent(relay, filters) }
        }
    }
}
