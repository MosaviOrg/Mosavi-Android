package io.mosavi.android.contact.channel

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.highlightField
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelMemberSelectionManager
import io.mosavi.android.base.manager.ChannelMemberSelectionManager.SelectedMember
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.ChannelMentionSelectedEvent
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelMemberSearchVM
import io.mosavi.android.contact.channel.vm.MemberSearchHit
import io.mosavi.android.contact.channel.widget.ChannelEmptyState
import io.mosavi.android.contact.channel.widget.ChannelMemberAvatar
import io.mosavi.android.contact.channel.widget.ChannelMemberEditBottomBar
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreFooter
import io.mosavi.android.contact.channel.widget.ChannelMemberLoadMoreTrigger
import io.mosavi.android.contact.channel.widget.ChannelMemberRoleBadge
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.SearchHighlightField
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Channel.MemberSearch.PATH)
class ChannelMemberSearchActivity : BaseComposeVMActivity<ChannelMemberSearchVM>() {

    @AttrValueAutowiredAnno(RouterMap.Contact.Channel.MemberSearch.Params.CHANNEL_ID)
    var channelId: String? = null

    @AttrValueAutowiredAnno(RouterMap.Contact.Channel.MemberSearch.Params.EDIT_MODE)
    var editMode: Boolean = false

    @AttrValueAutowiredAnno(RouterMap.Contact.Channel.MemberSearch.Params.SCOPE)
    var scope: String? = null

    private var query by mutableStateOf("")
    private var hits by mutableStateOf<List<MemberSearchHit>>(emptyList())
    private var hasMore by mutableStateOf(false)
    private var isLoading by mutableStateOf(false)
    private var selectedPubkeys by mutableStateOf<Set<String>>(emptySet())
    private var selectedDisplays by mutableStateOf<List<SelectedMember>>(emptyList())
    private var preselectedPubkeys by mutableStateOf<Set<String>>(emptySet())
    private var singleSelect by mutableStateOf(false)

    /** Action of the current edit session (editMode only); for MENTION, tapping a result returns it directly without submit. */
    private var action: String? = null

    override fun obtainViewModel(): ChannelMemberSearchVM =
        createViewModel<ChannelMemberSearchVM>().value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cid = channelId
        if (cid.isNullOrEmpty()) {
            finish()
            return
        }
        observeViewModel()
        if (editMode) observeSelection()
        // Only an embedded edit session passes the action through (used to exclude the owner/self); plain browse search doesn't read a leftover session.
        action = if (editMode) ChannelMemberSelectionManager.session.value?.action else null
        viewModel.start(cid, action, scope)
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch { viewModel.query.collect { query = it } }
                launch { viewModel.hasMore.collect { hasMore = it } }
                launch { viewModel.isLoading.collect { isLoading = it } }
                launch {
                    viewModel.uiSharedState.collect { state ->
                        if (state is UiState.Success) hits = state.data
                    }
                }
            }
        }
    }

    /**
     * In embedded edit mode, follows [ChannelMemberSelectionManager.session]:
     * - syncs the checked state for rendering the inline checkbox;
     * - finishes itself automatically when the session is set to null externally (Edit submitted successfully / exited).
     */
    private fun observeSelection() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                launch {
                    ChannelMemberSelectionManager.session.collect { session ->
                        // Session end (=null: successful submit / exit / end() after a MENTION pick) happens before finish,
                        // while the page is still visible: resetting checked/preselected/singleSelect now would wrongly turn on showSelectionUi,
                        // making locked preselected rows flash a checkbox / lose their checked state during the closing animation. Keep the last frame; clearing is left to the
                        // drop(1) observer below, which triggers finish.
                        session ?: return@collect
                        selectedPubkeys = session.selectedItems.keys
                        selectedDisplays = session.displays
                        preselectedPubkeys = session.preselectedPubkeys
                        singleSelect = session.singleSelect
                    }
                }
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
        ChannelMemberSearchScreen(
            query = query,
            hits = hits,
            hasMore = hasMore,
            isLoading = isLoading,
            editMode = editMode,
            singleSelect = singleSelect,
            selectedPubkeys = selectedPubkeys,
            selectedDisplays = selectedDisplays,
            preselectedPubkeys = preselectedPubkeys,
            onQueryChange = viewModel::setQuery,
            onClearQuery = { viewModel.setQuery("") },
            onCancelClick = { finish() },
            onLoadMore = viewModel::loadNextPage,
            onHitClick = { hit ->
                when {
                    !editMode -> openProfile(hit.pubkey)
                    // MENTION: a tap returns the selected member (pubkey + display name), relayed by edit to the chat input.
                    action == RouterMap.Contact.Channel.MemberEdit.Action.MENTION ->
                        returnMentionResult(arrayOf(hit.pubkey), arrayOf(hit.selectionName()))
                    singleSelect -> selectAndSubmit(hit)
                    else -> toggleHit(hit)
                }
            },
            onDoneClick = { ChannelMemberEditActions.submit(this@ChannelMemberSearchActivity) },
            onRemoveSelected = { ChannelMemberSelectionManager.setSelected(it, selected = false) },
        )
    }

    private fun toggleHit(hit: MemberSearchHit) {
        val applied = ChannelMemberSelectionManager.toggle(
            SelectedMember(pubkey = hit.pubkey, name = hit.selectionName(), avatar = hit.avatar),
        )
        if (!applied) ChannelMemberEditActions.showSelectionLimitDialog(this)
    }

    /** Single-select mode (e.g. transferring channel ownership): tapping a search result means "select this person + submit (done)". */
    private fun selectAndSubmit(hit: MemberSearchHit) {
        ChannelMemberSelectionManager.setSelected(
            SelectedMember(pubkey = hit.pubkey, name = hit.selectionName(), avatar = hit.avatar),
            selected = true,
        )
        ChannelMemberEditActions.submit(this)
    }

    /**
     * MENTION: sends an event to the chat page to insert the mention and ends the session via [ChannelMemberSelectionManager.end].
     *
     * Uses an event instead of setResult: end() makes this search page and the edit page above it finish together in the same frame via the session observer,
     * bypassing onActivityResult to avoid a double closing animation of "close search, then close edit" (same as the remove-members flow).
     */
    private fun returnMentionResult(pubkeys: Array<String>, names: Array<String>) {
        CoroutineEventBus.tryPost(ChannelMentionSelectedEvent(channelId, pubkeys, names))
        ChannelMemberSelectionManager.end()
    }

    private fun openProfile(pubkey: String) {
        if (pubkey.isEmpty()) return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Profile.PATH)
            .putString(RouterMap.Contact.Profile.Params.PUBKEY, pubkey)
            .putInt(
                RouterMap.Contact.Profile.Params.TYPE,
                RouterMap.Contact.Profile.Type.NORMAL,
            )
            .forward()
    }
}

@Composable
private fun ColumnScope.ChannelMemberSearchScreen(
    query: String,
    hits: List<MemberSearchHit>,
    hasMore: Boolean,
    isLoading: Boolean,
    editMode: Boolean,
    singleSelect: Boolean,
    selectedPubkeys: Set<String>,
    selectedDisplays: List<SelectedMember>,
    preselectedPubkeys: Set<String>,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onCancelClick: () -> Unit,
    onLoadMore: () -> Unit,
    onHitClick: (MemberSearchHit) -> Unit,
    onDoneClick: () -> Unit,
    onRemoveSelected: (SelectedMember) -> Unit,
) {
    // Single-select mode submits on tap: no checkboxes and no bottom Done bar.
    val showSelectionUi = editMode && !singleSelect
    SearchInputRow(
        value = query,
        onValueChange = onQueryChange,
        onClearQuery = onClearQuery,
        onCancelClick = onCancelClick,
    )
    // Has a keyword, search finished (not loading) and no hits -> empty state; no empty state for an empty/blank keyword or while loading, to avoid flashing at start/during debounce.
    if (query.isNotBlank() && hits.isEmpty() && !isLoading) {
        SearchEmptyState(modifier = Modifier.weight(1f))
    } else {
        ResultList(
            hits = hits,
            hasMore = hasMore,
            isLoading = isLoading,
            showCheckbox = showSelectionUi,
            selectedPubkeys = selectedPubkeys,
            disabledPubkeys = preselectedPubkeys,
            onLoadMore = onLoadMore,
            onHitClick = onHitClick,
            modifier = Modifier.weight(1f),
        )
    }
    if (showSelectionUi) {
        ChannelMemberEditBottomBar(
            selectedItems = selectedDisplays,
            preselectedPubkeys = preselectedPubkeys,
            onDoneClick = onDoneClick,
            onItemClick = onRemoveSelected,
        )
    }
}

/** Empty state for no search results: reuses [ChannelEmptyState] with the search module's "No results" text. */
@Composable
private fun SearchEmptyState(modifier: Modifier = Modifier) {
    ChannelEmptyState(
        text = stringResource(io.mosavi.android.search.R.string.search_no_result),
        modifier = modifier
            .fillMaxWidth()
            .background(MossColors.pageBg)
            .padding(horizontal = 8.dp),
    )
}

@Composable
private fun SearchInputRow(
    value: String,
    onValueChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onCancelClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(MossColors.pageBg)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MossColors.containerBg)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = MossColors.textSecondary,
                    fontSize = 16.sp,
                ),
                cursorBrush = SolidColor(MossColors.brand),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (value.isEmpty()) {
                            Text(
                                text = stringResource(R.string.universal_search),
                                color = MossColors.textPlaceholder,
                                fontSize = 16.sp,
                            )
                        }
                        inner()
                    }
                },
            )
            if (value.isNotEmpty()) {
                Icon(
                    painter = painterResource(
                        io.mosavi.android.resource.R.drawable.ic_input_clear,
                    ),
                    contentDescription = "clear",
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .size(24.dp)
                        .noRippleClickable(onClick = onClearQuery),
                )
            }
        }

        Text(
            text = stringResource(R.string.universal_cancel_button),
            color = colorResource(io.mosavi.android.resource.R.color.channel_member_search_cancel_text),
            fontSize = 16.sp,
            modifier = Modifier
                .noRippleClickable(onClick = onCancelClick)
                .padding(horizontal = 13.dp),
        )
    }
}

@Composable
private fun ResultList(
    hits: List<MemberSearchHit>,
    hasMore: Boolean,
    isLoading: Boolean,
    showCheckbox: Boolean,
    selectedPubkeys: Set<String>,
    disabledPubkeys: Set<String>,
    onLoadMore: () -> Unit,
    onHitClick: (MemberSearchHit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .background(MossColors.pageBg),
    ) {
        items(items = hits, key = { it.pubkey }) { hit ->
            SearchResultRow(
                hit = hit,
                showCheckbox = showCheckbox,
                selected = hit.pubkey in selectedPubkeys,
                enabled = hit.pubkey !in disabledPubkeys,
                showDivider = hit !== hits.last(),
                onClick = { onHitClick(hit) },
            )
        }
        if (hasMore) {
            item(key = "load_more_footer") { ChannelMemberLoadMoreFooter() }
        }
    }

    ChannelMemberLoadMoreTrigger(
        listState = listState,
        hasMore = hasMore,
        isLoading = isLoading,
        onLoadMore = onLoadMore,
    )
}

@Composable
private fun SearchResultRow(
    hit: MemberSearchHit,
    showCheckbox: Boolean,
    selected: Boolean,
    enabled: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(MossColors.containerBg)
            // System-preselected locked items (e.g. existing admins in ADD_ADMIN) are not clickable, consistent with ChannelMemberItem on the Edit page,
            // to avoid toggling preselected items and breaking the submit semantics "new picks = selected - preselected".
            .noRippleClickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .alpha(if (enabled) 1f else 0.3f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCheckbox) {
                Icon(
                    painter = painterResource(
                        if (selected) {
                            io.mosavi.android.resource.R.drawable.ic_select_contact_selected
                        } else {
                            io.mosavi.android.resource.R.drawable.ic_select_contact_normal
                        },
                    ),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            ChannelMemberAvatar(hit.avatar)
            Spacer(modifier = Modifier.width(16.dp))
            // Two lines, name on top + alias below; matched fields are rendered in red per the server ranges; the badge follows the first-line name (consistent with ChannelMemberItem).
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val nameDisplay = hit.name.ifEmpty { EncodingUtils.pubkeyShortKey(hit.pubkey) }
                    Text(
                        text = highlightField(
                            nameDisplay,
                            SearchHighlightField.HIGHLIGHT_FIELD_NAME,
                            hit.highlights,
                            color = MossColors.error,
                        ),
                        color = MossColors.textSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // When the name is short the badge follows it; when long the name is ellipsized first and the badge stays visible.
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    ChannelMemberRoleBadge(role = hit.role, isHidden = hit.isHidden)
                }
                // Search page: the alias is shown only when it is matched (highlights contain the alias field with match ranges),
                // rather than "whenever an alias exists".
                val aliasMatched = hit.highlights.any {
                    it.field == SearchHighlightField.HIGHLIGHT_FIELD_ALIAS && it.ranges.isNotEmpty()
                }
                if (hit.alias.isNotEmpty() && aliasMatched) {
                    val aliasLabel = stringResource(R.string.universal_alias)
                    val aliasText = buildAnnotatedString {
                        append("$aliasLabel: ")
                        append(
                            highlightField(
                                hit.alias,
                                SearchHighlightField.HIGHLIGHT_FIELD_ALIAS,
                                hit.highlights,
                                color = MossColors.error,
                            ),
                        )
                    }
                    Text(
                        text = aliasText,
                        color = MossColors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.3.dp,
                color = MossColors.componentStroke,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 16.dp),
            )
        }
    }
}

