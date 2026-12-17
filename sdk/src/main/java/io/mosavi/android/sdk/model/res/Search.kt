package io.mosavi.android.sdk.model.res

/**
 * Aggregated search response body (the `data` payload of `GET /v1/search`).
 *
 * Currently the server only returns first-page results for "public channels not joined" (`page=1` / `pageSize=20`, may be fewer than 20);
 * "joined channels" are searched locally by the client ([io.mosavi.android.sdk.repo.search.SearchContactRepo.searchChannel]).
 * Load more for "channels not joined" uses `GET /v1/search/channels`, continuing from `page=2`.
 */
data class SearchChannelData(
    /** First-page search results of public channels not joined; empty array when there are no results. */
    val unjoinedChannelList: List<SearchChannelResult> = emptyList(),
)

/**
 * Response body for searching channels not joined (load more) (the `data` payload of `GET /v1/search/channels`).
 *
 * Same shape as [SearchChannelData] except the list field is named `list`; page-based pagination that directly continues the `GET /api/v1/search` first page
 * (`page=1` / `pageSize=20`), requesting from `page=2`. Currently only returns public channels the current user has not joined.
 */
data class SearchChannelsPageData(
    /** Current page number (1-based). */
    val page: Int = 1,
    /** Page size; fixed at 20 for this API. */
    val pageSize: Int = 20,
    /** Whether there is a next page. */
    val hasMore: Boolean = false,
    /** Paged search results of public channels not joined; empty array when there are no results. */
    val list: List<SearchChannelResult> = emptyList(),
)

/**
 * `GET /api/v1/search`: A single search result for a channel not joined; only contains fields needed to render the results page.
 */
data class SearchChannelResult(
    /** Channel ID (64-char hex). */
    val channelId: String,
    val name: String,
    /** Channel avatar URL; the server returns an empty string `""` when there is no avatar. */
    val avatar: String = "",
    /** Current channel member count. */
    val memberCount: Int = 0,
    /** Highlight ranges matched in the channel name (same structure as member / blocklist search). */
    val matchedHighlights: List<SearchHighlight> = emptyList(),
)

/**
 * Match highlight: the set of character ranges to highlight on a displayed field.
 */
data class SearchHighlight(
    val field: String,
    /** Character ranges to highlight, sorted by `start` ascending; may contain multiple segments. */
    val ranges: List<SearchHighlightRange> = emptyList(),
)

object SearchHighlightField {
    const val HIGHLIGHT_FIELD_NAME = "name"

    /** In-channel member search: matched the channel alias field. */
    const val HIGHLIGHT_FIELD_ALIAS = "alias"
}

/**
 * Character range of a matched substring: `[start, end)` (start inclusive, end exclusive).
 */
data class SearchHighlightRange(
    /** Start index of the match (inclusive). */
    val start: Int,
    /** End index of the match (exclusive). */
    val end: Int,
)
