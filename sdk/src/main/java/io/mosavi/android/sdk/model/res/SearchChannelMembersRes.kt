package io.mosavi.android.sdk.model.res

/**
 * `GET /v1/channels/{channelId}/members/search`: Response data for searching members within a channel.
 *
 * Page-based pagination (unlike the cursor pagination of [ChannelMembersRes]): results are stably sorted by "AlphabeticIndex + pubkey",
 * returned flat rather than grouped by role. [list] is an empty array when there are no results.
 */
data class SearchChannelMembersRes(
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val list: List<ChannelMemberSearchItem> = emptyList(),
)

/**
 * `GET /v1/channels/{channelId}/members/search`: A single member search result; only contains fields needed to render the results page.
 *
 * @property matchedHighlights Highlight ranges computed by the server; `alias` / `name` matches return ranges for the corresponding field,
 *   empty array for exact `pubkey` matches.
 */
data class ChannelMemberSearchItem(
    val pubkey: String,
    val role: ChannelMemberRoleRes,
    val isHidden: Boolean,
    /** The member's alias within this channel; empty string when unset. */
    val alias: String = "",
    /** The member's Nostr identity name; empty string when the profile is missing. */
    val name: String = "",
    /** The member's Nostr identity avatar URL; empty string when the profile is missing. */
    val avatar: String = "",
    val matchedHighlights: List<SearchHighlight> = emptyList(),
)
