package io.mosavi.android.sdk.nostr.model

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.Pubkey
import com.squareup.moshi.Json

data class Filter(
    val ids: List<String>? = null,
    val authors: List<Pubkey>? = null,
    val kinds: List<Int>? = null,
    @Json(name = "#d") val d: List<String>? = null,
    @Json(name = "#e") val e: List<String>? = null,
    @Json(name = "#p") val p: List<String>? = null,
    @Json(name = "#t") val t: List<String>? = null,
    @Json(name = "#k") val k: List<String>? = null,
    @Json(name = "#i") val i: List<String>? = null,
    val since: Long? = null,
    val until: Long? = null,
    val limit: Int? = null,
) {

    fun matches(event: Event): Boolean {
        return ((this.until
            ?: Long.MAX_VALUE) >= event.createdAt) && (this.kinds == null || this.kinds.contains(
            event.kind
        )) && (this.ids == null || this.ids.contains(event.id)) && checkTags(
            filter = this.t, index = "t", event = event
        ) && checkTags(filter = this.p, index = "p", event = event) && checkTags(
            filter = this.e, index = "e", event = event
        ) && checkTags(
            filter = this.k, index = "k", event = event
        ) && (this.authors == null || this.authors.contains(event.pubkey)) && ((this.since
            ?: 0) <= event.createdAt)
    }

    private fun checkTags(filter: List<String>?, index: String, event: Event): Boolean {
        return filter == null || event.tags.filter { it.firstOrNull() == index }
            .mapNotNull { it.getOrNull(1) }.any { tagValue -> filter.contains(tagValue) }
    }

    companion object {

        val MAX_LIMIT = 200

        fun createProfileFilter(pubkeys: List<String>): Filter {
            return Filter(
                authors = pubkeys, kinds = listOf(Event.Kind.METADATA)
            )
        }

        fun createMossFriendFilter(
            pubkey: String,
            since: Long?,
            until: Long?,
            limit: Int?,
        ): Filter {
            return Filter(
                kinds = listOf(Event.Kind.MOSS_FRIENDSHIP, Event.Kind.BURN_CONFIG),
                since = since,
                until = until,
                limit = limit,
                d = listOf(pubkey)
            )
        }

        fun createActiveMossFriendFilter(
            pubkey: String,
            since: Long?,
            until: Long?,
            limit: Int?,
        ): Filter {
            return Filter(
                authors = listOf(pubkey),
                kinds = listOf(Event.Kind.MOSS_FRIENDSHIP, Event.Kind.BURN_CONFIG),
                since = since,
                until = until,
                limit = limit,
            )
        }

        fun createActiveMetadataExtraFilter(
            pubkey: String,
            since: Long?,
            until: Long?,
            limit: Int?,
        ): Filter {
            return Filter(
                authors = listOf(pubkey),
                kinds = listOf(Event.Kind.MOSS_USER_METADATA_EXTRA_INFO),
                since = since,
                until = until,
                limit = limit,
            )
        }

        fun createDirectMessageFilter(
            isSelf: Boolean,
            pubkey: String,
            since: Long?,
            until: Long?,
            limit: Int?,
        ): Filter {
            return Filter(
                authors = if (isSelf) listOf(pubkey) else null,
                kinds = listOf(Event.Kind.DIRECT_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE),
                since = since,
                until = until,
                limit = limit,
                p = if (isSelf) null else listOf(pubkey),
            )
        }

        fun createSingleDirectMessageFilter(
            sourcePubkey: Pubkey,
            tartPubkey: Pubkey,
            limit: Int,
            since: Long,
            until: Long?,
        ): Filter {
            return Filter(
                authors = listOf(sourcePubkey),
                kinds = listOf(Event.Kind.DIRECT_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE),
                since = since,
                until = until,
                limit = limit,
                p = listOf(tartPubkey)
            )
        }

        fun createKeepInfoFilter(
            pubkey: String? = null,
            kinds: List<Int>,
            since: Long?,
            until: Long?,
            d: List<String>?,
            p: List<String>?,
            limit: Int? = null,
        ): Filter {
            val f = Filter(
                kinds = kinds,
                since = since,
                until = until,
                authors = pubkey?.let { listOf(it) },
                d = d,
                p = p,
                limit = limit
            )
            return f
        }

        fun deletedEvent(
            isSelf: Boolean,
            pubkey: String,
            genPubKeys: List<String>?,
            since: Long?,
            until: Long?,
        ): Filter {
            val ps = mutableListOf(pubkey)
            if (!genPubKeys.isNullOrEmpty()) {
                ps.addAll(genPubKeys)
            }
            val f = Filter(
                authors = if (isSelf) listOf(pubkey) else null,
                kinds = listOf(Event.Kind.DELETE_EVENT),
                since = since,
                until = until,
                p = if (isSelf) null else ps
            )
            return f
        }

        fun realtimeRelays(
            pubkey: String,
        ): Filter {
            val f = Filter(
                kinds = listOf(Event.Kind.MOSS_REALTIME_RELAYS), p = listOf(pubkey)
            )
            return f
        }

        fun createGiftWarpFilter(
            mPK: Pubkey,
            kinds: List<String>,
            since: Long,
            until: Long?,
            groupIds: List<String>?,
            genPubKeys: List<String>?,
            limit: Int?,
        ): Filter {
            val ps = mutableListOf(mPK)
            if (!groupIds.isNullOrEmpty()) {
                ps.addAll(groupIds)
            }
            if (!genPubKeys.isNullOrEmpty()) {
                ps.addAll(genPubKeys)
            }
            val ks = listOf(Event.Kind.GIFT_WARP)
            val f = Filter(
                kinds = ks,
                k = kinds,
                p = ps,
                since = since,
                limit = limit,
                until = until
            )
            return f
        }

        fun createDirectCallMsg(
            pubkeys: List<String>, since: Long, until: Long?, limit: Int? = null
        ): Filter {
            val f = Filter(
                kinds = listOf(Event.Kind.DIRECT_CALL_MESSAGE, Event.Kind.DIRECT_BURN_MESSAGE),
                authors = listOf(MossSDK.callPubkey),
                p = pubkeys,
                since = since,
                until = until,
                limit = limit
            )
            return f
        }

        fun createHistoryGroupServerMsg(
            pubkeys: List<String>,
            since: Long,
            until: Long?,
        ): Filter {
            val f = Filter(
                kinds = listOf(
                    Event.Kind.GROUP_CALL_MESSAGE,
                    Event.Kind.MOSS_BACKEND_GROUP_BURN_MESSAGE
                ),
                authors = listOf(MossSDK.callPubkey),
                p = pubkeys,
                since = since,
                until = until
            )
            return f
        }

        fun createGroupServerMsg(
            pubkeys: List<String>,
            since: Long,
            until: Long?,
        ): Filter {
            val f = Filter(
                kinds = listOf(
                    Event.Kind.GROUP_CALL_MESSAGE,
                    Event.Kind.MOSS_BACKEND_GROUP_BURN_MESSAGE,
                ),
                authors = listOf(MossSDK.callPubkey),
                p = pubkeys,
                since = since,
                until = until
            )
            return f
        }

        /**
         * Gets the server-delivered history messages in a private chat room (one-to-one call records)
         */
        fun createRoomServerMsg(
            sha256: String, since: Long, until: Long?, limit: Int? = null
        ): Filter {
            val f = Filter(
                kinds = listOf(Event.Kind.DIRECT_CALL_MESSAGE),
                authors = listOf(MossSDK.callPubkey),
                i = listOf(sha256),
                since = since,
                until = until,
                limit = limit
            )
            return f
        }

        fun createEventIds(eventIds: List<String>): Filter {
            val f = Filter(
                ids = eventIds
            )
            return f
        }
    }
}
