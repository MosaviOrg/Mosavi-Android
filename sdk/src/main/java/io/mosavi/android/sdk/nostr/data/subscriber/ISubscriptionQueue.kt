package io.mosavi.android.sdk.nostr.data.subscriber

import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Filter


interface ISubscriptionQueue {

    fun submitProfile(pubkey: Pubkey, relays: Collection<Relay>?): List<Pair<Relay, SubId>>?

    fun submitProfiles(
        pubkeys: List<Pubkey>,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun submitMossFriends(
        subId: SubId?,
        pubkeys: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun submitMetadataExtraInfo(
        subId: SubId?,
        pubkeys: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun submitDirectMessage(
        isSelf: Boolean,
        pubkeys: Pubkey,
        since: Long?,
        until: Long?,
        limit: Int?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun submitSingleDirectMessage(
        subId: SubId,
        sourcePubkey: Pubkey,
        targetPubkey: Pubkey,
        limit: Int,
        since: Long,
        until: Long?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun submitKeepInfo(
        subId: String?,
        pubkey: Pubkey?,
        kinds: List<Int>,
        since: Long?,
        until: Long?,
        d: List<String>?,
        p: List<String>?,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun subscribeDeletedEvent(
        isSelf: Boolean,
        pubkey: Pubkey,
        genPubKeys: List<String>?,
        since: Long? = null,
        until: Long? = null,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun subscribeRealtimeRelays(
        pubkey: Pubkey,
        relays: Collection<Relay>?,
    ): List<Pair<Relay, SubId>>?

    fun subscribeGiftWarp(
        pubkey: Pubkey,
        kinds: List<String>,
        since: Long,
        limit: Int?,
        until: Long?,
        groupIds: List<String>?,
        genPubKeys: List<String>?,
        relays: Collection<Relay>?,
        subId: SubId?,
    ): List<Pair<Relay, SubId>>?

    fun batchFilters(
        filters: MutableSet<Filter>,
        relays: Collection<Relay>?,
        subId: String? = null
    ): List<Pair<Relay, SubId>>?

    fun processNow()
}
