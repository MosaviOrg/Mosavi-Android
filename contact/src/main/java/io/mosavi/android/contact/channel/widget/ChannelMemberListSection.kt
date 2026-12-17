package io.mosavi.android.contact.channel.widget

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import kotlinx.coroutines.delay

/**
 * "Section" LazyListScope extension for the channel member list: a category header ([ChannelMemberSectionHeader]) + the member rows of that section
 * ([ChannelMemberItem]). Shared by the channel member display page and the edit/select page so section rendering is consistent.
 *
 * Display scenarios (e.g. the channel member list) call it with default parameters for "plain categories, not checkable";
 * Selection scenarios (remove members / add admins, etc.) pass [selectable] / [selectedPubkeys] / [disabledPubkeys] to render the checked state.
 *
 * @param selectable whether to render a leading checkbox; when false it is a plain clickable row (a tap triggers [onMemberClick]).
 * @param selectedPubkeys pubkeys of checked members; only effective when [selectable] is true.
 * @param disabledPubkeys pubkeys of grayed-out / non-clickable members (system-preselected locked items).
 */
internal fun LazyListScope.channelMemberSection(
    titleRes: Int,
    items: List<ChannelMemberRes>,
    onMemberClick: (ChannelMemberRes) -> Unit,
    selectable: Boolean = false,
    selectedPubkeys: Set<String> = emptySet(),
    disabledPubkeys: Set<String> = emptySet(),
    onProfileClick: ((ChannelMemberRes) -> Unit)? = null,
) {
    item(key = "header_$titleRes") { ChannelMemberSectionHeader(titleRes = titleRes) }
    items(items = items, key = { "row_${titleRes}_${it.pubkey}" }) { member ->
        ChannelMemberItem(
            member = member,
            onClick = { onMemberClick(member) },
            selectable = selectable,
            isSelected = member.pubkey in selectedPubkeys,
            enabled = member.pubkey !in disabledPubkeys,
            onProfileClick = onProfileClick?.let { cb -> { cb(member) } },
        )
    }
}

/** Load-more threshold (remaining items from the bottom) for the paginated channel member list. Shared by the display page and the edit page. */
internal const val CHANNEL_MEMBER_LOAD_MORE_THRESHOLD = 5

/** Re-check interval after the bottom is hit, aligned with the server's 700ms minimum request interval, to avoid a busy loop of isLoading flip -> immediate retry after a failure. */
internal const val LOAD_MORE_RETRY_INTERVAL_MS = 700L

/**
 * Load-more trigger for the paginated channel member list: re-checks the threshold on scroll/drag/loading state changes and calls [onLoadMore] when hit.
 *
 * Request deduplication is handled by each VM's loading/hasMore guard in `loadNextPage`, so no dedup here -
 * if, like the old implementation, only a "near bottom" boolean were emitted, snapshotFlow's built-in dedup would mean
 * that after a load failure the condition stays true and never emits again, so the footer had to be scrolled out of view and back to retry.
 *
 * With [isLoading] included in the emitted tuple, there is always an emission when "loading ends" (success or failure): if a trigger from flinging to the bottom
 * is swallowed by the VM guard (request in flight / debounce window) or a page request fails, it re-triggers and retries automatically even while the list rests at the bottom.
 * Only the member search page passes it (the server rate-limits the search API, so requests from fast scrolling to the bottom may be rejected and need re-triggering); other pages' APIs aren't rate-limited
 * and failures are rare, so they keep the original "re-check on scroll" behavior with the default false. After a hit it is throttled by [LOAD_MORE_RETRY_INTERVAL_MS]
 * (snapshotFlow conflates by itself; delay only postpones and never drops the latest emission).
 */
@Composable
internal fun ChannelMemberLoadMoreTrigger(
    listState: LazyListState,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    isLoading: Boolean = false,
) {
    if (!hasMore) return
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    val loading = rememberUpdatedState(isLoading)
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            Triple(
                info.totalItemsCount,
                info.visibleItemsInfo.lastOrNull()?.index ?: -1,
                // The last two booleans only create emission points: re-check once when scroll state flips or loading ends; the condition only looks at the first two
                listState.isScrollInProgress to loading.value,
            )
        }.collect { (total, last, _) ->
            if (total > 0 && last >= total - CHANNEL_MEMBER_LOAD_MORE_THRESHOLD) {
                currentOnLoadMore()
                delay(LOAD_MORE_RETRY_INTERVAL_MS)
            }
        }
    }
}
