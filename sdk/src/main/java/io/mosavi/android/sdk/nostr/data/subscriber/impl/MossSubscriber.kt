package io.mosavi.android.sdk.nostr.data.subscriber.impl

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.subscriber.IMossSubscriber
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import java.util.concurrent.ConcurrentLinkedDeque

object MossSubscriber : IMossSubscriber {

    val subQueue = SubscriptionQueue()

    override suspend fun subscribeFullProfile(pubkey: String): List<Pair<Relay, SubId>>? {
        L.i("Subscribe full profile of $pubkey")
        UserMetadataRepo.instance.createOrUpdate(UserMetadata().apply {
            this.pubkey = pubkey
            this.createdAt = 0
        })
        val r = subQueue.submitProfile(pubkey = pubkey, relays = MossSDK.DEFAULT_RELAYS)
        subQueue.processNow()
        return r
    }

    override fun subscribeSimpleProfiles(pubkeys: List<String>): List<Pair<Relay, SubId>>? {
        L.i("Subscribe ${pubkeys.size} simple profiles")
        if (pubkeys.isEmpty()) return null
        val ks = pubkeys.filter { KeyUtils.isValidHexKey(it) }
        ks.forEach { i ->
            UserMetadataRepo.instance.createOrUpdate(UserMetadata().apply {
                this.pubkey = i
                this.createdAt = 0
            })
        }
        val r = subQueue.submitProfiles(pubkeys = ks, relays = MossSDK.DEFAULT_RELAYS)
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeMossFriends(
        subId: String?,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe $pubkey moss friends")
        val r = subQueue.submitMossFriends(
            subId, pubkey, since, until, Filter.MAX_LIMIT, relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeMetaDataExtraInfo(
        subId: String?,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe $pubkey metadata extra info")
        val r = subQueue.submitMetadataExtraInfo(
            subId, pubkey, since, until, Filter.MAX_LIMIT, relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeDirectMessage(
        isSelf: Boolean,
        pubkey: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe $pubkey direct message")
        val r = subQueue.submitDirectMessage(
            isSelf = isSelf,
            pubkey = pubkey,
            since = since,
            until,
            limit,
            relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeSingleDirectMessage(
        subId: String,
        sourcePubkey: Pubkey,
        targetPubkey: Pubkey,
        limit: Int,
        since: Long,
        until: Long?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe $sourcePubkey $targetPubkey single direct message")
        val r = subQueue.submitSingleDirectMessage(
            subId, sourcePubkey, targetPubkey, limit, since, until, relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override fun subscribeKeepInfo(
        subId: String?,
        pubkey: String?,
        kinds: List<Int>,
        since: Long?,
        until: Long?,
        d: List<String>?,
        p: List<String>?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe keep info ${kinds.toJson()}")
        val r = subQueue.submitKeepInfo(
            subId = subId,
            pubkey = pubkey,
            kinds,
            since = since,
            until = until,
            d = d,
            p = p,
            relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeDeletedEvent(
        isSelf: Boolean,
        pubkey: String,
        genPubKeys: List<String>?,
        since: Long?,
        until: Long?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe delete event")
        val r = subQueue.subscribeDeletedEvent(
            isSelf = isSelf,
            pubkey = pubkey,
            since = since,
            genPubKeys = genPubKeys,
            until = until,
            relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override suspend fun subscribeRealtimeRelays(pubkey: Pubkey): List<Pair<Relay, SubId>>? {
        L.i("Subscribe realtime realys event")
        val r = subQueue.subscribeRealtimeRelays(
            pubkey = pubkey, relays = MossSDK.DEFAULT_RELAYS
        )
        subQueue.processNow()
        return r
    }

    override fun subscribeGiftWarp(
        pubkey: Pubkey,
        kinds: List<String>,
        since: Long,
        groupIds: List<String>?,
        genPubKeys: List<String>?,
        limit: Int?,
        until: Long?,
        subId: String?,
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe gift warp kinds ${kinds.toJson()} since $since until $until")
        val r = subQueue.subscribeGiftWarp(
            pubkey = pubkey,
            kinds = kinds,
            since = since,
            limit = limit,
            until = until,
            groupIds = groupIds,
            genPubKeys = genPubKeys,
            relays = MossSDK.DEFAULT_RELAYS,
            subId = subId,
        )
        subQueue.processNow()
        return r
    }

    override fun batchFilters(
        filters: MutableSet<Filter>, relays: Collection<Relay>?, subId: String?
    ): List<Pair<Relay, SubId>>? {
        L.i("Subscribe batchFilters ${filters.toJson()}")
        val r = subQueue.batchFilters(filters, relays, subId)
        subQueue.processNow()
        return r
    }

    fun unsubscribe(pairs: List<Pair<Relay, SubId>>?) {
        val subIds = ArrayList<String>()
        pairs?.forEach { (_, subId) ->
            subIds.add(subId)
        }
        subQueue.unsubscribe(subIds)
    }

    fun unsubscribe(pairs: ConcurrentLinkedDeque<Pair<Relay, SubId>>?) {
        val subIds = ArrayList<String>()
        pairs?.forEach { (_, subId) ->
            subIds.add(subId)
        }
        subQueue.unsubscribe(subIds)
    }

    fun unsubscribe(subId: SubId) {
        subQueue.unsubscribe(listOf(subId))
    }
}
