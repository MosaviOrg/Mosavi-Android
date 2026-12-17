package io.mosavi.android.sdk.nostr.data

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.BurnData
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import java.util.concurrent.ConcurrentLinkedDeque

object NostrClient : INostrService {

    private val client = Client()
    private lateinit var keys: Keys

    fun getKeys(): Keys {
        return keys
    }

    fun setKeys(keys: Keys) {
        this.keys = keys
    }

    fun addListener(listener: NostrListener) {
        client.addListener(listener)
    }

    fun removeListener(listener: NostrListener) {
        client.removeListener(listener)
    }

    fun isAlive(): Boolean {
        return client.isAlive()
    }

    /**
     * Deadline (ms) for the connection-establishing window: beyond it the connection is considered stuck, and closeUnlessConnecting tears it down as usual.
     * External timers guarding the same condition (e.g. the subscription watchdog) should reuse this value rather than define their own.
     */
    const val CONNECT_SETUP_TIMEOUT_MS = Client.CONNECT_SETUP_TIMEOUT_MS

    /**
     * Close used only by the reconnect path: skipped while a connection is being established, so it isn't torn down. **Reconnects must always use this, never close().**
     *
     * Tearing down a connection the server has already handshaken invalidates the server's per-pubkey push channel: REQ/EOSE
     * keep working, but no server pushes arrive (group-chat and other category frames). At cold start several
     * reconnect triggers (foreground callback / network callback / env refresh / scheduled task) hit this window almost simultaneously, and isAlive()
     * is always false within it, so skipping duplicate reconnects is guaranteed inside the sdk rather than left to each caller.
     *
     * After the setup timeout this method closes as usual, so a stuck connection isn't protected forever.
     * Cases that must really disconnect, such as logout or switching accounts, use close(), which closes unconditionally.
     *
     * @return true if closed and the caller may proceed to connect; false if skipped, in which case do nothing.
     */
    fun closeUnlessConnecting(): Boolean {
        return client.closeUnlessConnecting()
    }

    override fun publishProfile(
        metadata: AccountMetadata,
        relays: Collection<String>,
    ): Event {
        L.i("Publish profile ${metadata.toJson()}")
        val event = Event.createMetadataEvent(
            metadata = metadata,
            keys = keys,
        )
        return returnEvent(event, relays)
    }

    override fun updateFriendShip(
        recipientPubkey: String, shipState: RelationShip, relays: Collection<String>,
    ): Event {
        L.i("Update friendship $recipientPubkey ${shipState.toJson()}")
        val event = Event.createFriendshipEvent(recipientPubkey, shipState.toJson(), keys)
        return returnEvent(event, relays)
    }

    override fun updateUserMetaDataExtraInfo(
        recipientPubkey: String,
        extra: MetaDataExternalInfo,
        relays: Collection<String>,
    ): Event {
        L.i("Update user metadata extra info $recipientPubkey ${extra.toJson()}")
        val event = Event.createUserMetadataExtraInfoEvent(recipientPubkey, extra.toJson(), keys)
        return returnEvent(event, relays)
    }

    override fun applyDirectMessage(
        recipientPubkey: String,
        shipState: RelationShip,
        relays: Collection<String>,
    ): Event {
        val event = Event.createApplyDirectMessage(recipientPubkey, shipState.text ?: "", keys)
        return returnEvent(event, relays)
    }

    override fun publishDirectMessage(
        recipientPubkey: String,
        content: String,
        type: MessageType,
        extra: MessageExtra?,
        quoteEventId: String?,
        burn: BurnData?,
        relays: Collection<String>,
    ): Event {
        L.i("publish dm : $recipientPubkey , $quoteEventId")
        val event = Event.createDirectMessage(
            recipientPubkey, content, type.value, extra, quoteEventId, burn, null, keys
        )
        return returnEvent(event, relays)
    }

    override fun mockDirectMessage(
        recipientPubkey: String,
        content: String,
        type: MessageType,
        extra: MessageExtra?,
        quoteEventId: String?,
        burn: BurnData?,
        relays: Collection<String>,
    ): Event {
        L.i("mock dm : $recipientPubkey , $quoteEventId")
        val event = Event.createDirectMessage(
            recipientPubkey, content, type.value, extra, quoteEventId, burn, null, keys
        )
        return event
    }

    override fun deleteEvent(
        recipientPubkey: String,
        eventId: String,
        relays: Collection<String>,
    ): Event {
        L.i("publish delete event id : $eventId to $recipientPubkey")
        val event = Event.deleteEvent(recipientPubkey, eventId, keys)
        return returnEvent(event, relays)
    }

    override fun deleteGiftWrapperEvent(
        wrapperEventId: String,
        rumorEventId: String,
        genPubKey: String,
        wrapperKeys: Keys,
        relays: Collection<String>
    ): Event {
        L.i("publish delete gift wrapper event id : $wrapperEventId to $genPubKey")
        val event =
            Event.deleteGiftWrapperEvent(wrapperEventId, rumorEventId, genPubKey, wrapperKeys)
        return returnEvent(event, relays)
    }

    override fun realTimeRelays(
        realTimeRelays: List<String>,
        relays: Collection<String>,
    ): Event {
        L.i("publish realtime relays ${realTimeRelays.toJson()} ")
        val event = Event.realTimeRelays(realTimeRelays, keys)
        return returnEvent(event, relays)
    }

    override fun createGiftWarp(
        genPubKey: String,
        kind: Int,
        content: Event,
        keys: Keys,
        burn: BurnData?,
        relays: Collection<String>
    ): Event {
        L.i("publish gift warp key: $genPubKey kind: $kind payload id: ${content.id}")
        val event = Event.createGiftWarp(genPubKey, kind, content, keys, burn)
        return returnEvent(event, relays)
    }

    override fun publishChannelMessage(
        channelId: String,
        content: String,
        type: MessageType,
        extra: MessageExtra?,
        quoteEventId: String?,
        relays: Collection<String>
    ): Event {
        val event = Event.createChannelMessage(
            channelId, content, type.value, extra, quoteEventId, null, keys
        )
        L.i("publish channel msg : $channelId , ${event.id} , $quoteEventId")
        return returnEvent(event, relays)
    }

    private fun returnEvent(event: Event, relays: Collection<String>): Event {
        client.publishToRelays(event = event, relays = relays)
        return event
    }

    override fun subscribe(filters: List<Filter>, relay: Relay, subId: SubId) {
        client.subscribe(filters = filters, relay = relay, subId = subId)
    }

    override fun unsubscribe(subscriptionIds: Collection<SubId>) {
        if (subscriptionIds.isEmpty()) return
        subscriptionIds.forEach {
            client.unsubscribe(it)
        }
    }

    override fun close() {
        client.close()
    }

    fun clearSubscriptions() {
        client.clearSubscriptions()
    }

    fun getAllSubscriptions(): ConcurrentLinkedDeque<SubInfo> {
        return client.getAllSubscriptions()
    }

    fun publishEvents(events: List<Event>) {
        L.i("publish events size: ${events.size}")
        client.publishEvents(events, MossSDK.DEFAULT_RELAYS)
    }

    fun send(text: String): Boolean {
        return client.send(text)
    }

}
