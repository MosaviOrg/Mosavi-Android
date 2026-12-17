package io.mosavi.android.sdk.model.res

/**
 * `GET /v1/channels/{channelId}/blacklist/search`: Response data for searching the channel blocklist.
 *
 * Page-based pagination; searches only users blocked by the current channel, with results stably sorted by "AlphabeticIndex + pubkey".
 * [list] is an empty array when there are no results.
 */
data class SearchChannelBlacklistRes(
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val list: List<ChannelBlacklistSearchItem> = emptyList(),
)

/**
 * `GET /v1/channels/{channelId}/blacklist/search`: A single blocklist search result; only contains fields needed to render the results page.
 *
 * @property blockedAt Time the user was blocked (13-digit millisecond timestamp).
 * @property matchedHighlights Highlight ranges computed by the server; currently only `name` highlighting is supported, empty array for exact `pubkey` matches.
 */
data class ChannelBlacklistSearchItem(
    val pubkey: String,
    /** Blocked user's nickname. */
    val name: String = "",
    /** Blocked user's avatar URL; empty string when there is no avatar. */
    val avatar: String = "",
    val blockedAt: Long = 0L,
    val matchedHighlights: List<SearchHighlight> = emptyList(),
)
