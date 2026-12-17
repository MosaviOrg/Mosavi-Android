package io.mosavi.android.sdk.nostr.data

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.BurnData
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.nostr.model.MessageExtra
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.nostr.model.RelationShip

interface INostrService {

    fun publishProfile(
        metadata: AccountMetadata,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun updateFriendShip(
        recipientPubkey: String,
        shipState: RelationShip,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun updateUserMetaDataExtraInfo(
        recipientPubkey: String,
        extra: MetaDataExternalInfo,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun applyDirectMessage(
        recipientPubkey: String,
        shipState: RelationShip,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun publishDirectMessage(
        recipientPubkey: String,
        content: String,
        type: MessageType,
        extra: MessageExtra? = null,
        quoteEventId: String? = null,
        burn: BurnData? = null,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun mockDirectMessage(
        recipientPubkey: String,
        content: String,
        type: MessageType,
        extra: MessageExtra? = null,
        quoteEventId: String? = null,
        burn: BurnData? = null,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun deleteEvent(
        recipientPubkey: String,
        eventId: String,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun deleteGiftWrapperEvent(
        wrapperEventId: String,
        rumorEventId: String,
        genPubKey: String,
        wrapperKeys: Keys,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun realTimeRelays(
        realTimeRelays: List<String>,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun createGiftWarp(
        genPubKey: String,
        kind: Int,
        content: Event,
        keys: Keys = KeyUtils.generateKeys(),
        burn: BurnData? = null,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS
    ): Event

    fun publishChannelMessage(
        channelId: String,
        content: String,
        type: MessageType,
        extra: MessageExtra? = null,
        quoteEventId: String? = null,
        relays: Collection<String> = MossSDK.DEFAULT_RELAYS,
    ): Event

    fun subscribe(filters: List<Filter>, relay: Relay, subId: SubId)

    fun unsubscribe(subscriptionIds: Collection<String>)

    fun close()
}
