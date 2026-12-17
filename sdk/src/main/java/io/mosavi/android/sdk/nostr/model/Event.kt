package io.mosavi.android.sdk.nostr.model

import android.os.Parcelable
import io.mosavi.android.sdk.model.req.BurnChatType
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.nip.Nip04
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.EventUtils
import io.mosavi.android.sdk.util.UrlUtils.removeTrailingSlashes
import io.mosavi.android.sdk.util.getCurrentTimeInSeconds
import io.mosavi.android.sdk.util.toJson
import com.squareup.moshi.Json
import fr.acinq.secp256k1.Hex
import kotlinx.parcelize.Parcelize
import java.security.SecureRandom


typealias Tag = List<String>

fun Tag.getNip10Marker() = this.getOrNull(3)
fun Tag.getNip10RelayHint() = this.getOrNull(2)?.removeTrailingSlashes()

@Parcelize
data class Event(
    val id: String,
    val pubkey: String,
    @Json(name = "created_at")
    var createdAt: Long,
    var kind: Int,
    var tags: List<Tag>,
    var content: String,
    val sig: String? = null,
) : Parcelable {
    object Kind {
        const val METADATA = 0
        const val DIRECT_MESSAGE = 4
        const val DIRECT_BURN_MESSAGE = 1404
        const val DELETE_EVENT = 5

        const val DIRECT_CALL_MESSAGE = 104
        const val GROUP_CALL_MESSAGE = 1004


        const val MOSS_FRIENDSHIP = 39301
        const val MOSS_USER_METADATA_EXTRA_INFO = 39302
        const val MOSS_REALTIME_RELAYS = 39303


        const val BRIDGE = 13
        const val GIFT_WARP = 1059

        const val MOSS_MOMENTS_POST = 3001
        const val MOSS_MOMENTS_REPLY = 3002
        const val MOSS_MOMENTS_LIKE = 3003

        const val MOSS_GROUP_MESSAGE = 3042
        const val MOSS_GROUP_BURN_MESSAGE = 3048

        /**
         * Used only for database inserts; not a nostr kind
         */
        const val MOSS_SERVER_MESSAGE = 90001

        const val BURN_CONFIG = 39306

        const val MOSS_BACKEND_GROUP_BURN_MESSAGE = 1405

        const val CHANNEL_MESSAGE = 4001
    }

    companion object {

        /**
         * NIP-01 event id: sha256 of [serializeForId]. Used both when creating events and when verifying received ones.
         */
        fun generateId(
            pubkey: String,
            createdAt: Long,
            kind: Int,
            tags: List<Tag>,
            content: String,
        ): ByteArray {
            val json = serializeForId(pubkey, createdAt, kind, tags, content)
            return Sha256Utils.digest(json.toByteArray(Charsets.UTF_8))
        }

        /**
         * The NIP-01 id preimage `[0,<pubkey>,<created_at>,<kind>,<tags>,<content>]`, without whitespace.
         *
         * Written by hand instead of with Moshi: Moshi also escapes U+2028/U+2029, but NIP-01 requires every character
         * other than the ones it lists to be written verbatim (as JS `JSON.stringify` does), so ids of events containing
         * them would not match other clients. Escaping is otherwise the same as Moshi's: `"`, `\\`, `\b`, `\t`, `\n`,
         * `\f`, `\r` use their short forms and the other control characters below U+0020 use `\u00xx`.
         */
        internal fun serializeForId(
            pubkey: String,
            createdAt: Long,
            kind: Int,
            tags: List<Tag>,
            content: String,
        ): String = buildString {
            append("[0,")
            appendJsonString(pubkey)
            append(',').append(createdAt)
            append(',').append(kind)
            append(",[")
            tags.forEachIndexed { i, tag ->
                if (i > 0) append(',')
                append('[')
                // Tag is List<String>, but Moshi can put a JSON null into it; keep writing it as null like before
                val values: List<String?> = tag
                values.forEachIndexed { j, value ->
                    if (j > 0) append(',')
                    if (value == null) append("null") else appendJsonString(value)
                }
                append(']')
            }
            append("],")
            appendJsonString(content)
            append(']')
        }

        private fun StringBuilder.appendJsonString(value: String) {
            append('"')
            for (c in value) {
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\t' -> append("\\t")
                    '\n' -> append("\\n")
                    '\u000C' -> append("\\f")
                    '\r' -> append("\\r")
                    else -> if (c < ' ') {
                        append("\\u00")
                        append(HEX_DIGITS[c.code shr 4]).append(HEX_DIGITS[c.code and 0xF])
                    } else {
                        append(c)
                    }
                }
            }
            append('"')
        }

        private const val HEX_DIGITS = "0123456789abcdef"

        private fun create(
            kind: Int,
            tags: List<Tag>,
            content: String,
            keys: Keys,
            createdAt: Long = getCurrentTimeInSeconds()
        ): Event {
            val pubkey = keys.pubkey
            val id = generateId(
                pubkey, createdAt, kind, tags, content
            )
            val sig = SchnorrUtils.sign(id, Hex.decode(keys.privkey))
            return Event(
                id = Hex.encode(id),
                pubkey = pubkey,
                createdAt = createdAt,
                kind = kind,
                tags = tags,
                content = content,
                sig = Hex.encode(sig)
            )
        }

        private fun createByEmptySign(
            kind: Int, tags: List<Tag>, content: String, pubkey: Pubkey, createdAt: Long
        ): Event {
            val id = generateId(
                pubkey, createdAt, kind, tags, content
            )
            return Event(
                id = Hex.encode(id),
                pubkey = pubkey,
                createdAt = createdAt,
                kind = kind,
                tags = tags,
                content = content
            )
        }

        fun createMetadataEvent(metadata: AccountMetadata, keys: Keys): Event {
            return create(
                kind = Kind.METADATA, tags = emptyList(), content = metadata.toJson(), keys = keys
            )
        }

        fun createMomentsEvent(content: MomentsPost, keys: Keys): Event {
            return create(
                kind = Kind.MOSS_MOMENTS_POST,
                tags = emptyList(),
                content = content.toJson(),
                keys = keys
            )
        }

        fun recreateMomentsEvent(content: String, keys: Keys): Event {
            return create(
                kind = Kind.MOSS_MOMENTS_POST, tags = emptyList(), content = content, keys = keys
            )
        }

        fun createMomentsInteractionsEvent(
            postId: String,
            kind: Int,
            content: MomentsInteractions?,
            replyId: String? = null,
            replyPubkey: String? = null,
            keys: Keys
        ): Event {
            val tags = arrayListOf(
                listOf("e", postId, "root"),
            )
            if (!replyId.isNullOrEmpty() && !replyPubkey.isNullOrEmpty()) {
                tags.add(listOf("e", replyId, "reply"))
                tags.add(listOf("p", replyPubkey, "reply"))
            }
            return create(
                kind = kind,
                tags = tags,
                content = content?.toJson() ?: "",
                keys = keys
            )
        }

        fun createDirectMessage(
            recipientPubkey: String,
            content: String,
            type: Int,
            extra: MessageExtra? = null,
            quoteEventId: String? = null,
            burn: BurnData? = null,
            createdAt: Long? = null,
            keys: Keys,
        ): Event {
            val tags = mutableListOf<Tag>()
            var kind = Kind.DIRECT_MESSAGE
            burn?.let { b ->
                b.burnState?.let {
                    tags.add(listOf(TagType.DISAPPEARING.value, b.burnState, "${b.ttl}"))
                } ?: kotlin.run {
                    tags.add(listOf("l", burn.l))
                    tags.add(listOf(TagType.TTL.value, burn.ttl.toString()))
                    tags.add(listOf("expiration", burn.expiration.toString()))
                    kind = Kind.DIRECT_BURN_MESSAGE
                }
            }
            tags.add(listOf("p", recipientPubkey))
            tags.add(listOf(TagType.MESSAGE_TYPE.value, type.toString()))
            if (!quoteEventId.isNullOrEmpty()) {
                tags.add(listOf("e", quoteEventId, "", TagType.MESSAGE_QUOTE.value, keys.pubkey))
            }
            extra?.let {
                tags.add(listOf(TagType.MESSAGE_EXTRA_INFO.value, it.toJson()))
            }
            val finalTags = EventUtils.appendCompatibleTags(tags, content)
            return create(
                kind = kind,
                tags = finalTags,
                content = Nip04.encrypt(content, keys.privkey, recipientPubkey),
                keys = keys,
                createdAt = createdAt ?: getCurrentTimeInSeconds()
            )
        }

        fun createApplyDirectMessage(
            friendPubkey: String,
            content: String,
            keys: Keys,
        ): Event {
            return create(
                kind = Kind.DIRECT_MESSAGE,
                tags = listOf(listOf("p", friendPubkey), listOf(TagType.FRIEND_GREETINGS.value)),
                content = Nip04.encrypt(content, keys.privkey, friendPubkey),
                keys = keys
            )
        }

        fun createFriendshipEvent(
            friendPubkey: String,
            content: String,
            keys: Keys,
        ): Event {
            return create(
                kind = Kind.MOSS_FRIENDSHIP,
                tags = listOf(listOf("d", friendPubkey)),
                content = Nip44v2.encrypt(content, keys.privkey, friendPubkey),
                keys = keys
            )
        }

        fun createUserMetadataExtraInfoEvent(
            friendPubkey: String,
            content: String,
            keys: Keys,
        ): Event {
            return create(
                kind = Kind.MOSS_USER_METADATA_EXTRA_INFO,
                tags = listOf(listOf("d", friendPubkey)),
                content = Nip44v2.encrypt(content, keys.privkey, keys.pubkey),
                keys = keys
            )
        }

        fun deleteEvent(
            recipientPubkey: String,
            eventId: String,
            keys: Keys,
        ): Event {
            return create(
                kind = Kind.DELETE_EVENT,
                tags = listOf(listOf("e", eventId), listOf("p", recipientPubkey)),
                content = "",
                keys = keys
            )
        }

        fun deleteGiftWrapperEvent(
            wrapperEventId: String,
            rumorEventId: String,
            genPubKey: String,
            wrapperKeys: Keys,
        ): Event {
            return create(
                kind = Kind.DELETE_EVENT, tags = listOf(
                    listOf("e", wrapperEventId), listOf("e", rumorEventId), listOf("p", genPubKey)
                ), content = "", keys = wrapperKeys
            )
        }

        fun realTimeRelays(
            realTimeRelays: List<String>,
            keys: Keys,
        ): Event {
            return create(
                kind = Kind.MOSS_REALTIME_RELAYS,
                tags = listOf(),
                content = realTimeRelays.toJson(),
                keys = keys
            )
        }

        fun createGroupMessage(
            groupId: String,
            genPubKey: String,
            messageType: MessageType,
            content: String,
            me: Keys,
            extraTags: List<Tag>? = null,
            createdAt: Long? = null
        ): Pair<Int, Event> {
            val triple = createGroupMessageByOriginEvent(
                groupId,
                genPubKey,
                messageType,
                content,
                me,
                extraTags,
                createdAt = createdAt ?: getCurrentTimeInSeconds()
            )
            return Pair(triple.first, triple.third)
        }

        fun createGroupMessageByOriginEvent(
            groupId: String,
            groupPubKey: String,
            messageType: MessageType,
            content: String,
            me: Keys,
            extraTags: List<Tag>? = null,
            burn: BurnData? = null,
            createdAt: Long? = null
        ): Triple<Int, Event, Event> {
            var kind = Kind.MOSS_GROUP_MESSAGE
            val random = SecureRandom()
            val nonce = (1..10).map { random.nextInt(10) }.joinToString("")
            val tags = mutableListOf(
                listOf(TagType.ID.value, groupId),
                listOf("p", groupPubKey),
                listOf(TagType.MESSAGE_TYPE.value, messageType.value.toString()),
                listOf("nonce", nonce)
            )
            burn?.let { b ->
                b.burnState?.let {
                    tags.add(listOf(TagType.DISAPPEARING.value, b.burnState, "${b.ttl}"))
                } ?: kotlin.run {
                    tags.add(listOf("l", burn.l))
                    tags.add(listOf(TagType.TTL.value, burn.ttl.toString()))
                    tags.add(listOf("expiration", burn.expiration.toString()))
                    kind = Kind.MOSS_GROUP_BURN_MESSAGE
                }
            }
            extraTags?.let {
                tags.addAll(it)
            }
            val finalTags = EventUtils.appendCompatibleTags(tags, content)
            val origin = createByEmptySign(
                kind = kind,
                tags = finalTags,
                content = content,
                pubkey = me.pubkey,
                createdAt ?: getCurrentTimeInSeconds()
            )
            return Triple(origin.kind, origin, crateBridge(groupPubKey, origin.toJson(), me))
        }

        fun crateBridge(memberPubKey: String, content: String, keys: Keys): Event {
            return create(
                kind = Kind.BRIDGE,
                tags = listOf(),
                content = Nip44v2.encrypt(content, keys.privkey, memberPubKey),
                keys = keys
            )
        }

        fun createGiftWarp(
            genPubKey: String, kind: Int, content: Event, keys: Keys, burn: BurnData? = null
        ): Event {
            val tags = mutableListOf<Tag>()
            tags.add(listOf("p", genPubKey))
            tags.add(listOf("k", kind.toString()))
            burn?.let {
                burn.burnState?.let {
                    tags.add(listOf(TagType.DISAPPEARING.value, burn.burnState, "${burn.ttl}"))
                } ?: kotlin.run {
                    tags.add(listOf("l", burn.l))
                    tags.add(listOf(TagType.TTL.value, burn.ttl.toString()))
                    tags.add(listOf("expiration", burn.expiration.toString()))
                }
            }
            return create(
                kind = Kind.GIFT_WARP,
                tags = tags,
                content = Nip44v2.encrypt(content.toJson(), keys.privkey, genPubKey),
                keys = keys
            )
        }

        fun createGiftWarp(
            pubkey: String, eventPair: Pair<Int, Event>, createdAt: Long? = null
        ): Event {
            val keys = KeyUtils.generateKeys()
            val time = createdAt ?: getCurrentTimeInSeconds()
            return create(
                kind = Kind.GIFT_WARP,
                tags = listOf(listOf("k", eventPair.first.toString()), listOf("p", pubkey)),
                content = Nip44v2.encrypt(eventPair.second.toJson(), keys.privkey, pubkey),
                keys = keys,
                time
            )
        }

        fun createBurnConfig(
            pubkey: String, content: String, keys: Keys
        ): Event {
            return create(
                kind = Kind.BURN_CONFIG,
                tags = listOf(
                    listOf("d", Sha256Utils.digestPubkeys(pubkey, keys.pubkey)),
                    listOf("l", TagType.DISAPPEARING.value, BurnChatType.DIRECT.value),
                    listOf("p", pubkey)
                ),
                content = Nip44v2.encrypt(content, keys.privkey, pubkey),
                keys = keys
            )
        }

        fun createChannelMessage(
            channelId: String,
            content: String,
            type: Int,
            extra: MessageExtra? = null,
            quoteEventId: String? = null,
            createdAt: Long? = null,
            keys: Keys,
        ): Event {
            val tags = mutableListOf<Tag>()
            tags.add(listOf("p", channelId))
            tags.add(listOf(TagType.MESSAGE_TYPE.value, type.toString()))
            if (!quoteEventId.isNullOrEmpty()) {
                tags.add(listOf("e", quoteEventId, "", TagType.MESSAGE_QUOTE.value, keys.pubkey))
            }
            val random = SecureRandom()
            val nonce = (1..10).map { random.nextInt(10) }.joinToString("")
            tags.add(listOf("nonce", nonce))
            extra?.let {
                tags.add(listOf(TagType.MESSAGE_EXTRA_INFO.value, it.toJson()))
            }
            return create(
                kind = Kind.CHANNEL_MESSAGE,
                tags = tags,
                content = content,
                keys = keys,
                createdAt = createdAt ?: getCurrentTimeInSeconds()
            )
        }

        fun createMockChannelServerMessage(
            channelId: String,
            content: String,
            type: Int,
            serverPubKey: String,
            extra: MessageExtra? = null,
            createdAt: Long? = null,
        ): Event {
            val tags = mutableListOf<Tag>()
            tags.add(listOf("p", channelId))
            tags.add(listOf(TagType.MESSAGE_TYPE.value, type.toString()))
            extra?.let {
                tags.add(listOf(TagType.MESSAGE_EXTRA_INFO.value, it.toJson()))
            }
            return createByEmptySign(
                kind = Kind.CHANNEL_MESSAGE,
                tags = tags,
                content = content,
                pubkey = serverPubKey,
                createdAt = createdAt ?: getCurrentTimeInSeconds()
            )
        }
    }

    fun getQuoteId(): String? {
        val eventTags = tags.filter {
            it.size in 2..5 && it[0] == "e" && (when (it.getNip10Marker()) {
                TagType.MESSAGE_QUOTE.value -> true
                else -> false
            })
        }
        if (eventTags.isEmpty()) return null
        return when (eventTags.size) {
            1 -> eventTags[0][1]
            else -> eventTags[1][1]
        }
    }

    private fun getFirstETag(): Tag? {
        return tags.find { it.getOrNull(0) == "e" }
    }

    fun getReactedToId(): String? {
        return getFirstETag()?.getOrNull(1)
    }

    fun getRepostedId(): String? {
        return getFirstETag()?.getOrNull(1)
    }

    fun getRepostedRelayUrlHint(): String? {
        return getFirstETag()?.getNip10RelayHint()
    }

    fun getHashtags() =
        tags.filter { it[0] == "t" }.mapNotNull { it.getOrNull(1)?.trim()?.lowercase() }
            .filter { it.isNotEmpty() }.distinct()

    fun getTagPs() = tags.filter { it[0] == "p" }.mapNotNull { it.getOrNull(1)?.trim() }
        .filter { KeyUtils.isValidHexKey(it) }.distinct()

    fun getTagEventId() = tags.filter { it[0] == "e" }.mapNotNull { it.getOrNull(1)?.trim() }
        .filter { KeyUtils.isValidHexKey(it) }.distinct()[0]

    fun getTagPubkey() =
        tags.filter { it[0] == "p" || it[0] == "d" }.mapNotNull { it.getOrNull(1)?.trim() }
            .filter { KeyUtils.isValidHexKey(it) }.distinct()[0]

    fun getTagP() = tags.filter { it[0] == "p" }.mapNotNull { it.getOrNull(1)?.trim() }
        .filter { KeyUtils.isValidHexKey(it) }.distinct()[0]


    fun getTagEs() = tags.filter { it[0] == "e" }.mapNotNull { it.getOrNull(1)?.trim() }
        .filter { KeyUtils.isValidHexKey(it) }.distinct()

    fun getTagSeed() = tags.filter { it[0] == TagType.SEED.value }.getOrNull(0)?.getOrNull(1)
    fun getTagKind() = tags.filter { it[0] == TagType.KIND.value }.getOrNull(0)?.getOrNull(1)
    fun getTagId() = tags.filter { it[0] == TagType.ID.value }.getOrNull(0)?.getOrNull(1)
    fun getTagOwner() = tags.filter { it[0] == TagType.OWNER.value }.getOrNull(0)?.getOrNull(1)
    fun getTagD() = tags.filter { it[0] == "d" }.getOrNull(0)?.getOrNull(1)
    fun getTagI() = tags.filter { it[0] == "i" }.getOrNull(0)?.getOrNull(1)
    fun isTagBurn() = tags.filter { it[0] == TagType.BURN.value }.getOrNull(0)?.isNotEmpty()
    fun isTagFriendGreeting() = tags.any { it[0] == TagType.FRIEND_GREETINGS.value }
    fun getTagDisappearing() =
        tags.filter { it[0] == TagType.DISAPPEARING.value }.getOrNull(0)?.getOrNull(1)

    fun getTagBurnType() = tags.filter { it[0] == TagType.BURN.value }.getOrNull(0)?.getOrNull(2)
    fun getTagDisappearingTtl() =
        tags.filter { it[0] == TagType.DISAPPEARING.value }.getOrNull(0)?.getOrNull(2)

    fun getTagTtl() = tags.filter { it[0] == TagType.TTL.value }.getOrNull(0)?.getOrNull(1)

    fun getMessageType() =
        tags.filter { it[0] == TagType.MESSAGE_TYPE.value }.getOrNull(0)?.getOrNull(1)

    fun getMessageExtra() =
        tags.filter { it[0] == TagType.MESSAGE_EXTRA_INFO.value }.getOrNull(0)?.getOrNull(1)

    fun getAdminSig() = tags.filter { it[0] == TagType.SIG.value }.getOrNull(0)?.getOrNull(1)

    fun getTagReplace() =
        tags.filter { it[0] == TagType.REPLACE.value }.getOrNull(0)?.getOrNull(1)

    fun getTagChatType() =
        tags.filter { it[0] == TagType.CHAT_TYPE.value }.getOrNull(0)?.getOrNull(1)

    fun getTagVersion() =
        tags.filter { it[0] == TagType.VERSION.value }.getOrNull(0)?.getOrNull(1)

    /**
     * Checks the signature against the declared id only, without recomputing it. Not enough for received events:
     * use [hasValidIdAndSignature]. Internal so other modules can't use it on events from relays or HTTP.
     */
    internal fun hasVerifiedSignature(): Boolean {
        if (id.isEmpty() || sig.isNullOrEmpty()) return false
        return SchnorrUtils.verifySignature(Hex.decode(sig), Hex.decode(id), Hex.decode(pubkey))
    }

    /**
     * The recomputed id matches the declared one and the signature is valid. hasVerifiedSignature only checks the signature against the declared id
     * and doesn't bind the content: keeping someone else's real id/sig/pubkey and swapping only the content would still pass.
     * Use for events from untrusted sources; any exception such as malformed hex is treated as invalid.
     */
    fun hasValidIdAndSignature(): Boolean = runCatching {
        Hex.encode(generateId(pubkey, createdAt, kind, tags, content)).equals(id, ignoreCase = true) &&
            hasVerifiedSignature()
    }.getOrDefault(false)

    fun isProfileMetadata() = this.kind == Kind.METADATA
    fun isRelationship() = this.kind == Kind.MOSS_FRIENDSHIP
    fun isUserMetadataExtraInfo() = this.kind == Kind.MOSS_USER_METADATA_EXTRA_INFO
    fun isDeleteEvent() = this.kind == Kind.DELETE_EVENT
    fun isDirectMessage() =
        this.kind == Kind.DIRECT_MESSAGE || this.kind == Kind.DIRECT_BURN_MESSAGE

    fun isChannelMessage() = this.kind == Kind.CHANNEL_MESSAGE
}

enum class TagType(val value: String) {
    FRIEND_GREETINGS("greetings"),
    MESSAGE_TYPE("msg_type"),
    MESSAGE_EXTRA_INFO("extra"),
    MESSAGE_QUOTE("quote"),
    SEED("seed"),
    ID("id"),
    KIND("k"),
    OWNER("owner"),
    SIG("sig"),
    PRE_GEN_KEY("preGenPubkey"),
    CHALLENGE("challenge"),
    BURN("l"),
    DISAPPEARING("disappearing"),
    TTL("ttl"),
    VERSION("version"),
    FALLBACK("fallback"),
    REPLACE("replace"),
    CHAT_TYPE("chat_type");
}
