package io.mosavi.android.contact.channel.widget

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.mosavi.android.base.compose.theme.MossColors

/**
 * "Load more" footer for the paginated channel member list: attached by the caller at the end of the LazyColumn only when there is a next page (hasMore).
 *
 * Load-more is already triggered [CHANNEL_MEMBER_LOAD_MORE_THRESHOLD] rows from the bottom, so the request is in flight by the time the footer scrolls into view;
 * a constant spinner therefore means "fetching the next page". Once `hasMore=false` the caller removes the whole footer, matching iOS
 * MJRefreshAutoNormalFooter (text hidden, spinner only).
 * No background color; it inherits the list background (containerBg for member/blocklist lists, pageBg for edit/search lists).
 */
@Composable
internal fun ChannelMemberLoadMoreFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            color = MossColors.textPlaceholder,
            strokeWidth = 2.dp,
        )
    }
}
