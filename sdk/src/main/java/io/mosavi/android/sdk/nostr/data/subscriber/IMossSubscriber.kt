package io.mosavi.android.sdk.nostr.data.subscriber

import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Filter


interface IMossSubscriber {

    suspend fun subscribeFullProfile(pubkey: String): List<Pair<Relay, SubId>>?

    fun subscribeSimpleProfiles(
        pubkeys: List<Pubkey>,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeMossFriends(
        subId: String? = null,
        pubkey: Pubkey,
        since: Long? = null,
        until: Long? = null,
        limit: Int? = null,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeMetaDataExtraInfo(
        subId: String? = null,
        pubkey: Pubkey,
        since: Long? = null,
        until: Long? = null,
        limit: Int? = null,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeDirectMessage(
        isSelf: Boolean,
        pubkey: Pubkey,
        since: Long? = null,
        until: Long? = null,
        limit: Int? = null,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeSingleDirectMessage(
        subId: String,
        sourcePubkey: Pubkey,
        targetPubkey: Pubkey,
        limit: Int,
        since: Long,
        until: Long? = null,
    ): List<Pair<Relay, SubId>>?

    fun subscribeKeepInfo(
        subId: String? = null,
        pubkey: String? = null,
        kinds: List<Int>,
        since: Long? = null,
        until: Long? = null,
        d: List<String>? = null,
        p: List<String>? = null,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeDeletedEvent(
        isSelf: Boolean,
        pubkey: String,
        genPubKeys: List<String>?,
        since: Long? = null,
        until: Long? = null,
    ): List<Pair<Relay, SubId>>?

    suspend fun subscribeRealtimeRelays(
        pubkey: Pubkey,
    ): List<Pair<Relay, SubId>>?

    fun subscribeGiftWarp(
        pubkey: Pubkey,
        kinds: List<String>,
        since: Long,
        groupIds: List<String>?,
        genPubKeys: List<String>?,
        limit: Int? = null,
        until: Long? = null,
        subId: String? = null,
    ): List<Pair<Relay, SubId>>?

    fun batchFilters(
        filters: MutableSet<Filter>,
        relays: Collection<Relay>?,
        subId: String? = null
    ): List<Pair<Relay, SubId>>?
}
