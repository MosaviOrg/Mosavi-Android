package io.mosavi.android.sdk.model.res

/**
 * `GET /v1/channels/{channelId}/blacklist`: Response data for viewing the blocklist.
 *
 * Cursor-based pagination: omit `cursor` on the first request, then pass the previous response's [nextCursor] until [hasMore] is false
 * ([nextCursor] is then null). Sorted by the multilingual username AlphabeticIndex collation (same as the member list).
 */
data class ListChannelBlacklistRes(
    val list: List<ChannelBlacklistEntry>,
    val limit: Int,
    val hasMore: Boolean,
    val nextCursor: String? = null,
)

/**
 * Blocklist entry (per channel). Blocked users are already "non-members" and are not part of the [ChannelMembersRes] result set.
 *
 * @property pubkey Blocked user's public key (64-char hex).
 * @property name Blocked user's Nostr identity name (kind:0 metadata).
 * @property avatar Blocked user's Nostr identity avatar URL (kind:0 metadata).
 */
data class ChannelBlacklistEntry(
    val pubkey: String,
    val name: String,
    val avatar: String,
)
