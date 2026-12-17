package io.mosavi.android.contact.channel

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossSearchBar
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.ChannelMemberChangedEvent
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelBlacklistUiState
import io.mosavi.android.contact.channel.vm.ChannelBlacklistVM
import io.mosavi.android.contact.channel.widget.ChannelEmptyState
import io.mosavi.android.contact.channel.widget.ChannelMemberItem
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreFooter
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreTrigger
import io.mosavi.android.sdk.model.res.ChannelBlacklistEntry
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

/**
 * Channel blocklist page (owner / admin only).
 *
 * Shows the channel blocklist ([io.mosavi.android.base.data.ChannelRepository.channelBlacklist], cursor-paginated);
 * the bottom "Block" / "Remove from Blocklist" buttons open the BLACKLIST_MEMBER / REMOVE_BLACKLIST selection flows of [ChannelMemberEditActivity].
 * After blocking / removing, this page is refreshed via [ChannelMemberChangedEvent].
 */
@RouterAnno(path = RouterMap.Contact.Channel.Blacklist.PATH)
class ChannelBlacklistActivity : BaseComposeVMActivity<ChannelBlacklistVM>() {

    @AttrValueAutowiredAnno
    var channelId: String? = null

    private var uiState by mutableStateOf(ChannelBlacklistUiState())

    override fun obtainViewModel(): ChannelBlacklistVM = createViewModel<ChannelBlacklistVM>().value

    // Only inset the top status bar; the bottom nav bar area is left for child content to render containerBg
    @Composable
    override fun safeAreaInsets(): WindowInsets = WindowInsets.statusBars

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cid = channelId
        if (cid.isNullOrEmpty()) {
            finish()
            return
        }
        observeViewModel()
        viewModel.start(cid)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch { viewModel.state.collect { uiState = it } }
            }
        }
        // Block / remove-from-blocklist sends an event once submitted on the selection page -> refresh here. The event may be sent while this page is covered and STOPPED,
        // so use a long-lived launch (CoroutineEventBus replay=0, collection must stay active).
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(ChannelMemberChangedEvent::class).collect { event ->
                if (event.channelId == channelId) viewModel.refresh()
            }
        }
    }

    @Composable
    override fun ColumnScope.RenderContent() {
        ChannelBlacklistScreen(
            cid = channelId.orEmpty(),
            state = uiState,
            onBackClick = { finish() },
            onSearchClick = ::openSearch,
            onLoadMore = viewModel::loadNextPage,
            onMemberClick = { openProfile(it.pubkey) },
            onBlacklistClick = ::openSelectBlacklist,
            onRemoveClick = ::openRemoveBlacklist,
        )
    }

    private fun openSearch() {
        val cid = channelId ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberSearch.PATH)
            .putString(RouterMap.Contact.Channel.MemberSearch.Params.CHANNEL_ID, cid)
            .putString(
                RouterMap.Contact.Channel.MemberSearch.Params.SCOPE,
                RouterMap.Contact.Channel.MemberSearch.Scope.BLACKLIST,
            )
            .forward()
    }

    private fun openSelectBlacklist() {
        openMemberEdit(RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER)
    }

    private fun openRemoveBlacklist() {
        openMemberEdit(RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST)
    }

    private fun openMemberEdit(action: String) {
        val cid = channelId ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberEdit.PATH)
            .putString(RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID, cid)
            .putString(RouterMap.Contact.Channel.MemberEdit.Params.ACTION, action)
            .forward()
    }

    private fun openProfile(pubkey: String?) {
        val pk = pubkey?.takeIf { it.isNotEmpty() } ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Profile.PATH)
            .putString(RouterMap.Contact.Profile.Params.PUBKEY, pk)
            .putInt(
                RouterMap.Contact.Profile.Params.TYPE,
                RouterMap.Contact.Profile.Type.NORMAL,
            )
            .forward()
    }
}

/** Maps a blocklist entry to [ChannelMemberRes] to reuse [ChannelMemberItem] (as a regular, non-invisible member without a role badge). */
private fun ChannelBlacklistEntry.toMemberRes(channelId: String): ChannelMemberRes =
    ChannelMemberRes(
        alias = null,
        channelId = channelId,
        isHidden = false,
        joinedAt = 0L,
        pubkey = pubkey,
        role = ChannelMemberRoleRes.MEMBER,
        name = name,
        avatar = avatar,
    )

@Composable
private fun ColumnScope.ChannelBlacklistScreen(
    cid: String,
    state: ChannelBlacklistUiState,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    onLoadMore: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
    onBlacklistClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    BlacklistToolbar(
        count = state.entries.size,
        onBackClick = onBackClick,
    )

    MossSearchBar(
        hint = stringResource(R.string.universal_search),
        onClick = onSearchClick,
    )

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
    ) {
        if (state.entries.isEmpty()) {
            BlacklistEmptyState(
                textRes = when {
                    state.loading -> io.mosavi.android.base.R.string.universal_loading
                    state.error -> R.string.universal_please_try_again_later_toast
                    else -> R.string.channel_profile_manage_ban_list_empty_text
                },
            )
        } else {
            BlacklistList(
                cid = cid,
                entries = state.entries,
                hasMore = state.hasMore,
                onLoadMore = onLoadMore,
                onMemberClick = onMemberClick,
            )
        }
    }

    BlacklistBottomBar(
        showRemove = state.entries.isNotEmpty(),
        onBlacklistClick = onBlacklistClick,
        onRemoveClick = onRemoveClick,
    )
}

@Composable
private fun BlacklistList(
    cid: String,
    entries: List<ChannelBlacklistEntry>,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.containerBg),
    ) {
        items(items = entries, key = { it.pubkey }) { entry ->
            val member = entry.toMemberRes(cid)
            ChannelMemberItem(
                member = member,
                onClick = { onMemberClick(member) },
                showRoleIcon = false,
            )
        }
        if (hasMore) {
            item(key = "load_more_footer") { ChannelMemberLoadMoreFooter() }
        }
    }

    ChannelMemberLoadMoreTrigger(
        listState = listState,
        hasMore = hasMore,
        onLoadMore = onLoadMore,
    )
}

@Composable
private fun BlacklistEmptyState(@StringRes textRes: Int) {
    ChannelEmptyState(
        text = stringResource(textRes),
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.containerBg)
            .padding(horizontal = 8.dp),
    )
}

/** [count] is the number of loaded entries (cursor-paginated, grows with scrolling beyond one page); the count suffix (full-width parentheses in zh/ja) is appended only when non-empty, matching iOS. */
@Composable
private fun BlacklistToolbar(count: Int, onBackClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(MossColors.pageBg),
    ) {
        val title = stringResource(R.string.channel_profile_manage_ban_list_page_title)
        Text(
            text = if (count > 0) {
                title + stringResource(io.mosavi.android.base.R.string.universal_count_suffix_format, count)
            } else {
                title
            },
            color = MossColors.textSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 26.sp,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(48.dp)
                .noRippleClickable(onClick = onBackClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(io.mosavi.android.resource.R.drawable.ic_back),
                contentDescription = "back",
                tint = MossColors.textSecondary,
            )
        }
    }
}

@Composable
private fun BlacklistBottomBar(
    showRemove: Boolean,
    onBlacklistClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(thickness = 0.3.dp, color = MossColors.componentStroke)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(53.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BlacklistBarButton(
                text = stringResource(R.string.channel_profile_manage_ban_menu),
                onClick = onBlacklistClick,
                modifier = Modifier.weight(1f),
            )
            if (showRemove) {
                BlacklistBarButton(
                    text = stringResource(R.string.channel_profile_manage_ban_list_remove_btn),
                    onClick = onRemoveClick,
                    color = MossColors.error,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun BlacklistBarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = colorResource(io.mosavi.android.resource.R.color.friend_color3),
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
        )
    }
}
