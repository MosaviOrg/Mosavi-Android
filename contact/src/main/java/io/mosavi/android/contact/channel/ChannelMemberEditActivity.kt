package io.mosavi.android.contact.channel

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelMemberSelectionManager
import io.mosavi.android.base.manager.ChannelMemberSelectionManager.SelectedMember
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.ChannelMentionSelectedEvent
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelMemberEditVM
import io.mosavi.android.contact.channel.widget.ChannelEmptyState
import io.mosavi.android.contact.channel.widget.ChannelMemberEditBottomBar
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreFooter
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreTrigger
import io.mosavi.android.contact.channel.widget.channelMemberSection
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.nostr.model.GROUP_MENTION_ALL_KEY
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Channel.MemberEdit.PATH)
class ChannelMemberEditActivity : BaseComposeVMActivity<ChannelMemberEditVM>() {

    @AttrValueAutowiredAnno(RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID)
    var channelId: String? = null

    @AttrValueAutowiredAnno(RouterMap.Contact.Channel.MemberEdit.Params.ACTION)
    var action: String? = null

    private var owners by mutableStateOf<List<ChannelMemberRes>>(emptyList())
    private var admins by mutableStateOf<List<ChannelMemberRes>>(emptyList())
    private var normals by mutableStateOf<List<ChannelMemberRes>>(emptyList())
    private var hasMore by mutableStateOf(false)

    /** First-screen data loaded successfully: distinguishes "loading" from "really empty" so the empty state doesn't flash while loading. */
    private var contentLoaded by mutableStateOf(false)

    /** True only for MENTION when the current user is the owner / admin; controls visibility of the "@everyone" entry. */
    private var canMentionAll by mutableStateOf(false)

    /**
     * All three mirror the same [ChannelMemberSelectionManager.session]:
     *
     * - [selectedPubkeys]: all checked pubkeys (= system preselection ∪ manual user picks). Used to render each row as checked/unchecked.
     * - [selectedDisplays]: one-to-one with [selectedPubkeys], but keeps display info such as the avatar; used for the selected-avatar bar at the bottom,
     *   so a member still displays correctly even if not in the currently paged list.
     * - [preselectedPubkeys] ⊆ [selectedPubkeys]: the subset "preselected + locked" by the system (e.g. existing admins in ADD_ADMIN
     *   mode). Used to: (1) render list rows as disabled (not clickable + alpha 0.3); (2) on submit, compute
     *   `selectedPubkeys - preselectedPubkeys` to get the set the user actually newly selected, sent to the backend.
     */
    private var selectedPubkeys by mutableStateOf<Set<String>>(emptySet())
    private var selectedDisplays by mutableStateOf<List<SelectedMember>>(emptyList())
    private var preselectedPubkeys by mutableStateOf<Set<String>>(emptySet())

    override fun obtainViewModel(): ChannelMemberEditVM =
        createViewModel<ChannelMemberEditVM>().value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cid = channelId
        val act = action
        if (cid.isNullOrEmpty() || act.isNullOrEmpty()) {
            finish()
            return
        }
        val cfg = RemoteConfigUtils.getChatConfig()
        // Total limit (includes preselected): only for adding admins - the total admin limit.
        val maxSelectable = when (act) {
            RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN -> cfg.channelAdminMaxCount
            else -> null
        }
        // New-selection limit (excludes preselected): all batch scenarios - the single batch operation limit.
        val maxNewSelectable = when (act) {
            RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN,
            RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER,
            RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER,
            RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST ->
                cfg.channelSelectMemberMaxCount

            else -> null
        }
        ChannelMemberSelectionManager.begin(
            cid,
            act,
            singleSelect = act == RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER ||
                act == RouterMap.Contact.Channel.MemberEdit.Action.MENTION,
            maxSelectable = maxSelectable,
            maxNewSelectable = maxNewSelectable,
        )
        observeViewModel()
        observeSelection()
        viewModel.start(cid, act)
    }

    /** Clears the shared session on finish. Every path (back / successful submit observer) ends up here. */
    override fun finish() {
        ChannelMemberSelectionManager.end()
        super.finish()
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch {
                    viewModel.uiSharedState.collect { state ->
                        if (state is UiState.Success) {
                            owners = state.data.owners
                            admins = state.data.admins
                            normals = state.data.normals
                            maybePreselectAdmins(state.data.admins)
                            contentLoaded = true
                        }
                    }
                }
                launch { viewModel.hasMore.collect { hasMore = it } }
                launch { viewModel.canMentionAll.collect { canMentionAll = it } }
            }
        }
    }

    /**
     * ADD_ADMIN mode: members who are already admins are checked + locked by default (not editable).
     * Handled idempotently via [ChannelMemberSelectionManager.markPreselected]; admins appended by pagination are covered automatically.
     */
    private fun maybePreselectAdmins(currentAdmins: List<ChannelMemberRes>) {
        if (action != RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN) return
        if (currentAdmins.isEmpty()) return
        ChannelMemberSelectionManager.markPreselected(
            currentAdmins.map {
                SelectedMember(pubkey = it.pubkey, name = it.getShowName(), avatar = it.avatar)
            },
        )
    }

    private fun observeSelection() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch {
                    ChannelMemberSelectionManager.session.collect { session ->
                        // Clearing the session (successful submit / exit) happens before finish while the page is still visible: resetting checked/preselected to empty now
                        // would make locked preselected rows flash as "selectable, unchecked" during the closing animation. Keep the last frame; clearing is left to the
                        // drop(1) observer below, which triggers finish.
                        session ?: return@collect
                        selectedPubkeys = session.selectedItems.keys
                        selectedDisplays = session.displays
                        preselectedPubkeys = session.preselectedPubkeys
                    }
                }
                // Session cleared externally (successful submit) -> finish automatically to avoid a lingering empty session
                launch {
                    ChannelMemberSelectionManager.session
                        .drop(1)
                        .collect { if (it == null && !isFinishing) finish() }
                }
            }
        }
    }

    @Composable
    override fun ColumnScope.RenderContent() {
        val isMention = action == RouterMap.Contact.Channel.MemberEdit.Action.MENTION
        // MENTION and TRANSFER_OWNER are both single-select: tapping a member completes it, so the bottom Done bar is not rendered.
        val singleSelect =
            action == RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER || isMention
        // Every action shows the empty state: once loading is done and there are really no candidates.
        // contentLoaded + !hasMore together confirm "loaded and really no data", rather than loading or more pages remaining.
        // !canMentionAll: when MENTION has the "@everyone" entry the list is not empty (canMentionAll can only be true for MENTION).
        val showEmpty =
            contentLoaded && !hasMore && !canMentionAll &&
                owners.isEmpty() && admins.isEmpty() && normals.isEmpty()
        // Text depends on the action: remove members keeps its own "no removable members"; everything else uses "no selectable members".
        val emptyTextRes = if (action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER) {
            R.string.empty_list_no_removable_members
        } else {
            R.string.empty_list_no_selectable_members
        }
        ChannelMemberEditScreen(
            titleRes = titleResForAction(action),
            owners = owners,
            admins = admins,
            normals = normals,
            hasMore = hasMore,
            singleSelect = singleSelect,
            showEmpty = showEmpty,
            emptyTextRes = emptyTextRes,
            showMentionAll = canMentionAll,
            selectedPubkeys = selectedPubkeys,
            selectedDisplays = selectedDisplays,
            disabledPubkeys = preselectedPubkeys,
            onSearchClick = ::openSearch,
            onMentionAllClick = ::onMentionAllClick,
            onMemberClick = ::onMemberClick,
            // The profile entry is only shown in the "remove members" scenario
            onProfileClick = if (action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER) {
                { openProfile(it.pubkey) }
            } else {
                null
            },
            onLoadMore = viewModel::loadNextPage,
            onCloseClick = { finish() },
            onDoneClick = { ChannelMemberEditActions.submit(this@ChannelMemberEditActivity) },
            onRemoveSelected = { ChannelMemberSelectionManager.setSelected(it, selected = false) },
        )
    }

    /** "@everyone": returns [GROUP_MENTION_ALL_KEY]; the name is built from a string resource on the conversation side. */
    private fun onMentionAllClick() {
        returnMentionResult(arrayOf(GROUP_MENTION_ALL_KEY), arrayOf(""))
    }

    /**
     * MENTION single-select completed: sends an event to the chat page to insert the mention and ends the session via [ChannelMemberSelectionManager.end].
     *
     * Uses an event instead of setResult: end() makes edit (and its search page) finish together in the same frame via the session observer,
     * so edit isn't resumed by onActivityResult, avoiding a double closing animation of "close search, then close edit".
     */
    private fun returnMentionResult(pubkeys: Array<String>, names: Array<String>) {
        CoroutineEventBus.tryPost(ChannelMentionSelectedEvent(channelId, pubkeys, names))
        ChannelMemberSelectionManager.end()
    }

    private fun openSearch() {
        val cid = channelId ?: return
        // Remove from blocklist: candidates come from the channel blocklist (same as this page's main list, see ChannelMemberEditVM), so search also uses blocklist search;
        // other actions (including "Block", which picks from members) use member search.
        val searchScope =
            if (action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST) {
                RouterMap.Contact.Channel.MemberSearch.Scope.BLACKLIST
            } else {
                RouterMap.Contact.Channel.MemberSearch.Scope.MEMBER
            }
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberSearch.PATH)
            .putString(RouterMap.Contact.Channel.MemberSearch.Params.CHANNEL_ID, cid)
            .putBoolean(RouterMap.Contact.Channel.MemberSearch.Params.EDIT_MODE, true)
            .putString(RouterMap.Contact.Channel.MemberSearch.Params.SCOPE, searchScope)
            .forward()
    }

    /** Profile entry at the end of the row: opens the member's profile page (only shown on this edit/select page). */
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

    /**
     * Member click dispatch: in single-select mode (TRANSFER_OWNER) a tap means "select this person + submit (done)", without the bottom Done;
     * in multi-select mode (REMOVE_MEMBER / ADD_ADMIN) it toggles the check.
     */
    private fun onMemberClick(member: ChannelMemberRes) {
        val item = SelectedMember(
            pubkey = member.pubkey, name = member.getShowName(), avatar = member.avatar,
        )
        when (action) {
            RouterMap.Contact.Channel.MemberEdit.Action.MENTION -> {
                // Single-select @: a tap returns the result and finishes, bypassing SelectionManager / submit.
                returnMentionResult(arrayOf(member.pubkey), arrayOf(member.getShowName()))
            }

            RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER -> {
                ChannelMemberSelectionManager.setSelected(item, selected = true)
                ChannelMemberEditActions.submit(this)
            }

            else -> {
                if (!ChannelMemberSelectionManager.toggle(item)) {
                    ChannelMemberEditActions.showSelectionLimitDialog(this)
                }
            }
        }
    }
}

private fun titleResForAction(action: String?): Int = when (action) {
    RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER ->
        R.string.group_select_member_list_title_remove
    RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN ->
        R.string.channel_profile_manage_admin_select_members_list_title
    RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER ->
        R.string.channel_transfer_select_new_owner_page_title
    RouterMap.Contact.Channel.MemberEdit.Action.MENTION ->
        R.string.channel_add_channel_members_page_title
    RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER ->
        R.string.channel_profile_manage_ban_select_members_page_title
    RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST ->
        R.string.channel_profile_manage_ban_remove_members_page_title
    else -> R.string.group_select_member_list_title_remove
}

@Composable
private fun ColumnScope.ChannelMemberEditScreen(
    titleRes: Int,
    owners: List<ChannelMemberRes>,
    admins: List<ChannelMemberRes>,
    normals: List<ChannelMemberRes>,
    hasMore: Boolean,
    singleSelect: Boolean,
    showEmpty: Boolean,
    emptyTextRes: Int,
    showMentionAll: Boolean,
    selectedPubkeys: Set<String>,
    selectedDisplays: List<SelectedMember>,
    disabledPubkeys: Set<String>,
    onSearchClick: () -> Unit,
    onMentionAllClick: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
    onProfileClick: ((ChannelMemberRes) -> Unit)?,
    onLoadMore: () -> Unit,
    onCloseClick: () -> Unit,
    onDoneClick: () -> Unit,
    onRemoveSelected: (SelectedMember) -> Unit,
) {
    EditToolbar(titleRes = titleRes, onCloseClick = onCloseClick)
    SearchBarPlaceholder(onClick = onSearchClick)
    if (showEmpty) {
        EmptyState(textRes = emptyTextRes, modifier = Modifier.weight(1f))
    } else {
        MembersList(
            owners = owners,
            admins = admins,
            normals = normals,
            hasMore = hasMore,
            selectable = !singleSelect,
            showMentionAll = showMentionAll,
            selectedPubkeys = selectedPubkeys,
            disabledPubkeys = disabledPubkeys,
            onMentionAllClick = onMentionAllClick,
            onMemberClick = onMemberClick,
            onProfileClick = onProfileClick,
            onLoadMore = onLoadMore,
            modifier = Modifier.weight(1f),
        )
    }
    // In single-select mode (e.g. transferring channel ownership) tapping a member submits, so the bottom Done bar isn't rendered; nor is it in the empty state with no selectable members.
    if (!singleSelect && !showEmpty) {
        ChannelMemberEditBottomBar(
            selectedItems = selectedDisplays,
            preselectedPubkeys = disabledPubkeys,
            onDoneClick = onDoneClick,
            onItemClick = onRemoveSelected,
        )
    }
}

/** Placeholder for an empty list: reuses [ChannelEmptyState] (ic_empty image + centered text); the text is passed by the caller based on the action. */
@Composable
private fun EmptyState(textRes: Int, modifier: Modifier = Modifier) {
    ChannelEmptyState(
        text = stringResource(textRes),
        modifier = modifier
            .fillMaxWidth()
            .background(MossColors.pageBg)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp),
    )
}

@Composable
private fun EditToolbar(titleRes: Int, onCloseClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(MossColors.pageBg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onCloseClick) {
            Icon(
                painter = painterResource(io.mosavi.android.resource.R.drawable.ic_back_close),
                contentDescription = "close",
                tint = MossColors.textSecondary,
            )
        }
        Text(
            text = stringResource(titleRes),
            color = MossColors.textSecondary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 26.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        // Placeholder balancing the left IconButton (44dp) to keep the title centered
        Spacer(modifier = Modifier.size(44.dp))
    }
}

@Composable
private fun SearchBarPlaceholder(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(MossColors.pageBg)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MossColors.containerBg)
                .noRippleClickable(onClick = onClick)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                painter = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_search_hint,
                ),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = stringResource(R.string.universal_search),
                color = MossColors.textPlaceholder,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
            )
        }
    }
}

@Composable
private fun MembersList(
    owners: List<ChannelMemberRes>,
    admins: List<ChannelMemberRes>,
    normals: List<ChannelMemberRes>,
    hasMore: Boolean,
    selectable: Boolean,
    showMentionAll: Boolean,
    selectedPubkeys: Set<String>,
    disabledPubkeys: Set<String>,
    onMentionAllClick: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
    onProfileClick: ((ChannelMemberRes) -> Unit)?,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .background(MossColors.pageBg),
    ) {
        // "@everyone" entry: visible only to owner / admin (showMentionAll), placed at the very top of the list.
        if (showMentionAll) {
            item(key = "mention_all") { MentionAllRow(onClick = onMentionAllClick) }
        }
        // Owner section: only has data in the MENTION scenario (the owner can be @-mentioned).
        if (owners.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_list_owner_section_header,
                items = owners,
                onMemberClick = onMemberClick,
                selectable = selectable,
                selectedPubkeys = selectedPubkeys,
                disabledPubkeys = disabledPubkeys,
                onProfileClick = onProfileClick,
            )
        }
        if (admins.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_list_admin_section_header,
                items = admins,
                onMemberClick = onMemberClick,
                selectable = selectable,
                selectedPubkeys = selectedPubkeys,
                disabledPubkeys = disabledPubkeys,
                onProfileClick = onProfileClick,
            )
        }
        if (normals.isNotEmpty()) {
            channelMemberSection(
                titleRes = R.string.channel_profile_member_avatars_label,
                items = normals,
                onMemberClick = onMemberClick,
                selectable = selectable,
                selectedPubkeys = selectedPubkeys,
                disabledPubkeys = disabledPubkeys,
                onProfileClick = onProfileClick,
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

/** "@everyone" row: icon + "all" text, the whole row is clickable. Visible only to owner / admin. */
@Composable
private fun MentionAllRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(MossColors.containerBg)
            .noRippleClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(
                io.mosavi.android.resource.R.drawable.ic_contact_group,
            ),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(3.dp)),
        )
        Spacer(modifier = Modifier.size(16.dp))
        Text(
            text = stringResource(R.string.group_select_mention_all_member),
            color = MossColors.textSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
        )
    }
}
