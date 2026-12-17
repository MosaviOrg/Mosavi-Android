package io.mosavi.android.contact.channel

import android.os.Bundle
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.ChannelMemberChangedEvent
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.MossSearchBar
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelMemberVM
import io.mosavi.android.contact.channel.vm.MemberTab
import io.mosavi.android.contact.channel.vm.MemberTabUiState
import io.mosavi.android.contact.channel.widget.ChannelEmptyState
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreFooter
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreTrigger
import io.mosavi.android.contact.channel.widget.channelMemberSection
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Channel.Member.PATH)
class ChannelMemberActivity : BaseComposeVMActivity<ChannelMemberVM>() {

    @AttrValueAutowiredAnno
    var channelId: String? = null

    private var tabStates by mutableStateOf<Map<MemberTab, MemberTabUiState>>(emptyMap())

    // Owner / admin only: the "Invisible" tab is visible and the remove entry is shown at the top right of the title bar.
    private var canManage by mutableStateOf(false)

    // Whether the current user is invisible in this channel: when invisible, tapping "Add" is intercepted with a toast (to avoid revealing the nickname).
    private var isSelfHidden = false

    override fun obtainViewModel(): ChannelMemberVM = createViewModel<ChannelMemberVM>().value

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
        val mePubkey = UserManager.getCurrentUserProfile()?.pubkey
        val selfMember = mePubkey?.let { ChannelMemberRepo.instance.query(cid, it) }
        canManage = ChannelMemberRole.convert(selfMember?.role).isManager
        isSelfHidden = selfMember?.isHidden == true
        observeViewModel()
        viewModel.start(cid, canManage)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch { viewModel.tabStates.collect { tabStates = it } }
            }
        }
        // After actions such as removing members, the edit page sends an event -> refresh all visible tabs here.
        // Use a long-lived launch (not repeatOnLifecycle(STARTED)): the event is sent while this page is covered by the edit page and STOPPED,
        // and CoroutineEventBus replay=0, so collection must stay active to avoid missing it.
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(ChannelMemberChangedEvent::class).collect { event ->
                if (event.channelId == channelId) viewModel.refresh()
            }
        }
    }

    @Composable
    override fun ColumnScope.RenderContent() {
        ChannelMemberScreen(
            tabStates = tabStates,
            canManage = canManage,
            onSearchClick = ::openSearch,
            onLoadMore = viewModel::loadNextPage,
            onBackClick = { finish() },
            onAddClick = ::openSelectAddMember,
            onRemoveClick = ::openRemoveMember,
            onMemberClick = { dto -> openProfile(dto.pubkey) },
        )
    }

    private fun openSearch() {
        val cid = channelId ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberSearch.PATH)
            .putString(RouterMap.Contact.Channel.MemberSearch.Params.CHANNEL_ID, cid)
            .forward()
    }

    private fun openSelectAddMember() {
        val cid = channelId ?: return
        // Adding members while invisible would reveal the nickname; intercept and show a hint
        if (isSelfHidden) {
            Toaster.show(R.string.channel_invisible_restricted_action_toast)
            return
        }
        if ((ChannelMetadataRepo.instance.query(cid)?.memberCount
                ?: 0) >= RemoteConfigUtils.getChatConfig().maxChannelMemberCount
        ) {
            Toaster.show(R.string.channel_member_count_limit_reached_toast)
            return
        }
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Select.PATH)
            .putInt(
                RouterMap.Contact.Select.Params.TYPE,
                RouterMap.Contact.Select.Type.SELECT_MULTI,
            )
            .putString(RouterMap.Contact.Select.Params.GROUP_ID, cid)
            .putString(
                RouterMap.Contact.Select.Params.ACTION,
                RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER,
            )
            .forward()
    }

    private fun openRemoveMember() {
        val cid = channelId ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberEdit.PATH)
            .putString(RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID, cid)
            .putString(
                RouterMap.Contact.Channel.MemberEdit.Params.ACTION,
                RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER,
            )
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

@Composable
@Preview
private fun PreviewChannelMemberScreen() {
    val sample = listOf(
        ChannelMemberRes(
            alias = "APena Norma",
            channelId = "preview",
            isHidden = false,
            joinedAt = 0,
            pubkey = "owner",
            role = ChannelMemberRoleRes.OWNER,
        ),
        ChannelMemberRes(
            alias = "APena Norma",
            channelId = "preview",
            isHidden = false,
            joinedAt = 0,
            pubkey = "admin1",
            role = ChannelMemberRoleRes.ADMIN,
        ),
        ChannelMemberRes(
            alias = "APena Norma",
            channelId = "preview",
            isHidden = true,
            joinedAt = 0,
            pubkey = "member1",
            role = ChannelMemberRoleRes.MEMBER,
        ),
    )
    MossPreviewColumn {
        ChannelMemberScreen(
            tabStates = mapOf(
                MemberTab.ALL to MemberTabUiState(members = sample, loading = false),
                MemberTab.HIDDEN to MemberTabUiState(
                    members = sample.filter { it.isHidden },
                    loading = false,
                ),
            ),
            canManage = true,
            onSearchClick = {},
            onLoadMore = {},
            onBackClick = {},
            onAddClick = {},
            onRemoveClick = {},
            onMemberClick = {},
        )
    }
}

@Composable
private fun ColumnScope.ChannelMemberScreen(
    tabStates: Map<MemberTab, MemberTabUiState>,
    canManage: Boolean,
    onSearchClick: () -> Unit,
    onLoadMore: (MemberTab) -> Unit,
    onBackClick: () -> Unit,
    onAddClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
) {
    // Regular members only get the "All" page; owner / admin also get the "Invisible" page. The page count equals the number of visible tabs.
    val tabs = remember(canManage) {
        if (canManage) listOf(MemberTab.ALL, MemberTab.HIDDEN) else listOf(MemberTab.ALL)
    }

    MemberToolbar(
        canManage = canManage,
        onBackClick = onBackClick,
        onAddClick = onAddClick,
        onRemoveClick = onRemoveClick,
    )

    MossSearchBar(
        hint = stringResource(R.string.universal_search),
        onClick = onSearchClick,
    )

    val pagerState = rememberPagerState(pageCount = { tabs.size })

    // Show the top tabs only when there is more than one tab (owner / admin); otherwise show the full member list directly.
    if (tabs.size > 1) {
        val scope = rememberCoroutineScope()
        MemberTabRow(
            tabs = tabs,
            selected = tabs[pagerState.currentPage],
            onSelect = { tab ->
                scope.launch { pagerState.animateScrollToPage(tabs.indexOf(tab)) }
            },
        )
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        key = { tabs[it] },
    ) { page ->
        val tab = tabs[page]
        MemberTabPage(
            tab = tab,
            state = tabStates[tab] ?: MemberTabUiState(),
            onLoadMore = { onLoadMore(tab) },
            onMemberClick = onMemberClick,
        )
    }
}

@Composable
private fun MemberTabPage(
    tab: MemberTab,
    state: MemberTabUiState,
    onLoadMore: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
) {
    if (state.members.isEmpty()) {
        MemberEmptyState(
            textRes = when {
                state.loading -> io.mosavi.android.base.R.string.universal_loading
                // Failed with no data: distinguish from "really empty" (a failed invisible tab no longer wrongly shows "No invisible members")
                state.error -> R.string.universal_please_try_again_later_toast
                tab == MemberTab.HIDDEN -> R.string.channel_profile_member_list_invisible_empty
                else -> R.string.universal_please_try_again_later_toast
            },
        )
    } else {
        AllMembersList(
            members = state.members,
            hasMore = state.hasMore,
            onLoadMore = onLoadMore,
            onMemberClick = onMemberClick,
        )
    }
}

@Composable
private fun MemberEmptyState(@StringRes textRes: Int) {
    ChannelEmptyState(
        text = stringResource(textRes),
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.containerBg)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp),
    )
}

@Composable
private fun MemberToolbar(
    canManage: Boolean,
    onBackClick: () -> Unit,
    onAddClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(MossColors.pageBg),
    ) {
        // Title: absolutely centered within the whole title bar regardless of button widths on either side; 96dp on each side keeps long titles off the buttons
        Text(
            text = stringResource(R.string.channel_profile_member_avatars_label),
            color = MossColors.textSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 26.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 96.dp),
        )
        // Back button: aligned left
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
        // Aligned right: the plus is always shown (taps by invisible members are intercepted with a toast); the minus is visible only to owner / admin
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .noRippleClickable(onClick = onAddClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        io.mosavi.android.resource.R.drawable.ic_channel_member_add,
                    ),
                    contentDescription = "add member",
                    tint = Color.Unspecified,
                )
            }
            if (canManage) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .noRippleClickable(onClick = onRemoveClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(
                            io.mosavi.android.resource.R.drawable.ic_channel_member_remove,
                        ),
                        contentDescription = "remove member",
                        tint = Color.Unspecified,
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberTabRow(
    tabs: List<MemberTab>,
    selected: MemberTab,
    onSelect: (MemberTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MossColors.containerBg)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        tabs.forEach { tab ->
            TabItem(
                label = stringResource(tab.labelRes()),
                selected = selected == tab,
                onClick = { onSelect(tab) },
            )
        }
    }
}

@StringRes
private fun MemberTab.labelRes(): Int = when (this) {
    MemberTab.ALL -> R.string.channel_profile_member_list_tab_all
    MemberTab.HIDDEN -> R.string.channel_profile_member_list_tab_invisible
}

@Composable
private fun TabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .noRippleClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = label,
            color = if (selected) MossColors.brand else MossColors.textPlaceholder,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 18.sp,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .width(54.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (selected) MossColors.brand else Color.Transparent),
        )
    }
}

@Composable
private fun AllMembersList(
    members: List<ChannelMemberRes>,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
) {
    val owners = members.filter { it.role == ChannelMemberRoleRes.OWNER }
    val admins = members.filter { it.role == ChannelMemberRoleRes.ADMIN }
    val normals = members.filter { it.role == ChannelMemberRoleRes.MEMBER }
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.containerBg)
            .navigationBarsPadding(),
    ) {
        if (owners.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_list_owner_section_header,
                items = owners,
                onMemberClick = onMemberClick,
            )
        }
        if (admins.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_list_admin_section_header,
                items = admins,
                onMemberClick = onMemberClick,
            )
        }
        if (normals.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_avatars_label,
                items = normals,
                onMemberClick = onMemberClick,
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
