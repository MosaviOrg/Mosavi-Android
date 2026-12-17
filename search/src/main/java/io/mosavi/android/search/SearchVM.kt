package io.mosavi.android.search

import android.os.SystemClock
import androidx.core.text.htmlEncode
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.SearchConversationDto
import io.mosavi.android.sdk.model.dto.SearchConversionResultDto
import io.mosavi.android.sdk.model.res.SearchHighlight
import io.mosavi.android.sdk.model.res.SearchHighlightField
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import io.mosavi.android.sdk.repo.search.SearchConversationRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.search.model.JoinedChannelItem
import io.mosavi.android.search.model.MoreItem
import io.mosavi.android.search.model.RoomItem
import io.mosavi.android.search.model.SearchItem
import io.mosavi.android.search.model.TitleItem
import io.mosavi.android.search.model.UnjoinedChannelItem
import io.mosavi.android.search.util.SearchFilterUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val HIGHLIGHT_COLOR = "#D54941"
private const val HIGHLIGHT_CONTEXT_LENGTH = 12
private const val SEARCH_DEBOUNCE_MS = 700L

class SearchVM : BaseVM<List<Any>>() {

    private var job: Job? = null

    private var channelJob: Job? = null

    private var unjoinedChannelJob: Job? = null

    // leading+trailing debounce: records when the last network request was actually sent (not the keystroke time).
    // After >= 700ms idle, the first input searches immediately; consecutive input within the window is delayed, cancelled by later input, and the last one runs after a pause.
    // @Volatile: leading updates synchronously on the calling thread, trailing updates on the IO coroutine; cross-thread reads/writes need visibility.
    @Volatile
    private var lastUniSearchFireAt = 0L

    @Volatile
    private var lastUnjoinedFireAt = 0L

    private var room: RoomItem? = null
    val firstPage = 1L

    private val _uiUnjoinedChannelSharedState = MutableSharedFlow<UiState<List<Any>>>(1)

    val uiUnjoinedChannelSharedState: SharedFlow<UiState<List<Any>>> = _uiUnjoinedChannelSharedState

    fun load(isBlock: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isBlock) {
                SearchContactRepo.instance.deleteByBlock()
                ContactRelationshipRepo.instance.queryAllBlocks(UserManager.getCurrentUserProfile()?.pubkey)
                    .catchDBException {
                        L.d(it)
                    }.collect {
                        val cs = mutableListOf<SearchContact>()
                        it.forEach { c ->
                            SearchContact().apply {
                                if (!c.pubkey.isNullOrEmpty()) {
                                    id = c.pubkey ?: ""
                                    name = c.getRealName()
                                    alias = c.alias
                                    type = SearchContact.TYPE_BLOCK
                                    cs.add(this)
                                }
                            }
                        }
                        SearchContactRepo.instance.createByBatch(cs)
                    }
            } else {
                SearchContactRepo.instance.updateTeamSearch()
                SearchConversationRepo.instance.deleteDuplicateIdData()
            }
        }
    }

    fun loadRoom(pubkey: Pubkey) {
        viewModelScope.launch {
            ContactRepo.instance.querySync(pubkey)?.let { c ->
                if (!c.pubkey.isNullOrEmpty()) {
                    val res =
                        RoomItem(c.pubkey, c.name, c.picture, ConversationRoomType.PRIVATE.value)
                    room = res
                }
            }
            GroupMetadataRepo.instance.querySync(pubkey)?.let { g ->
                val res = RoomItem(
                    g.id,
                    if (g.remark.isNullOrEmpty()) g.name else g.remark,
                    g.picture,
                    ConversationRoomType.PRIVATE_GROUP.value
                )
                room = res
            }
            ChannelMetadataRepo.instance.query(pubkey)?.let { c ->
                val res = RoomItem(
                    c.id,
                    if (c.remark.isNullOrEmpty()) c.name else c.remark,
                    c.picture,
                    ConversationRoomType.CHANNEL.value
                )
                room = res
            }
        }
    }

    fun search(content: String, isBlock: Boolean) {
        val limit = 4L
        val showSize = (limit - 1).toInt()
        val contactResult = mutableListOf<Any>()
        val groupContactResult = mutableListOf<Any>()
        val conversationResult = mutableListOf<Any>()
        val channelResult = mutableListOf<Any>()
        val result = mutableListOf<Any>()
        if (content.isEmpty()) {
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
            return
        }
        viewModelScope.launch {
            EncodingUtils.npubToHex(content)?.let {
                ContactRepo.instance.querySync(it)?.let { c ->
                    if (c.pubkey.isNullOrEmpty()) {
                        val item = SearchItem(EncodingUtils.hexToNpub(it))
                        result.add(item)
                    } else {
                        contactResult.add(c)
                    }
                }
            }
        }
        channelJob?.cancel()
        // Local aggregated search: launch first and keep the job reference; network "other public channels" results must wait for it to emit before inserting (see localJob.join() at the end).
        val localJob = viewModelScope.launch {
            job?.cancel()
            job = viewModelScope.launch(Dispatchers.IO) {
                val contactsJob = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.search(content, isBlock, limit, true)
                    if (!contacts.isNullOrEmpty()) {
                        contactResult.add(TitleItem(R.string.search_section_name_contacts))
                        if (contacts.size > showSize) {
                            contacts.subList(0, showSize).forEach {
                                contactResult.add(Divider(Divider.DIVIDER))
                                contactResult.add(it)
                            }
                            conversationResult.add(Divider(Divider.DIVIDER))
                            contactResult.add(
                                MoreItem(
                                    R.string.search_section_more_contacts, content
                                )
                            )
                        } else {
                            contacts.forEach {
                                contactResult.add(Divider(Divider.DIVIDER))
                                contactResult.add(it)
                            }
                        }
                    }
                }
                val groupJob = launch(Dispatchers.IO) {
                    val groups = SearchContactRepo.instance.searchGroup(
                        UserManager.getCurrentUserProfile()?.pubkey ?: "", content, limit
                    )
                    if (!groups.isNullOrEmpty()) {
                        groupContactResult.add(Divider(Divider.DIVIDER_CONTACT))
                        groupContactResult.add(TitleItem(R.string.search_section_name_group_chat))
                        if (groups.size > showSize) {
                            groups.subList(0, showSize).forEach {
                                groupContactResult.add(Divider(Divider.DIVIDER))
                                groupContactResult.add(it)
                            }
                            groupContactResult.add(Divider(Divider.DIVIDER))
                            groupContactResult.add(
                                MoreItem(
                                    R.string.search_section_more_group_chat, content
                                )
                            )
                        } else {
                            groups.forEach {
                                groupContactResult.add(Divider(Divider.DIVIDER))
                                groupContactResult.add(it)
                            }
                        }
                    }
                }
                val joinedChannelJob = launch(Dispatchers.IO) {
                    if (isBlock) return@launch
                    val channels = SearchContactRepo.instance.searchChannel(
                        content, limit
                    )
                    if (!channels.isNullOrEmpty()) {
                        channelResult.add(Divider(Divider.DIVIDER_CONTACT))
                        channelResult.add(TitleItem(R.string.search_section_channel_joined_title))
                        if (channels.size > showSize) {
                            channels.subList(0, showSize).forEach {
                                channelResult.add(Divider(Divider.DIVIDER))
                                channelResult.add(
                                    JoinedChannelItem(
                                        it.id,
                                        it.name.ifEmpty { it.remark.orEmpty() },
                                        it.picture,
                                        it.memberCount
                                    )
                                )
                            }
                            channelResult.add(Divider(Divider.DIVIDER))
                            channelResult.add(
                                MoreItem(
                                    R.string.search_section_channel_joined_more_btn, content
                                )
                            )
                        } else {
                            channels.forEach {
                                channelResult.add(Divider(Divider.DIVIDER))
                                channelResult.add(
                                    JoinedChannelItem(
                                        it.id,
                                        it.name.ifEmpty { it.remark.orEmpty() },
                                        it.picture,
                                        it.memberCount
                                    )
                                )
                            }
                        }
                    }
                }
                val conversationsJob = launch(Dispatchers.IO) {
                    val conversations = searchWithCallback(null, content, limit)
                    if (!conversations.isNullOrEmpty()) {
                        conversationResult.add(Divider(Divider.DIVIDER_CONTACT))
                        conversationResult.add(TitleItem(R.string.search_section_name_chat_history))
                        if (conversations.size > showSize) {
                            conversations.subList(0, showSize).forEach {
                                conversationResult.add(Divider(Divider.DIVIDER))
                                conversationResult.add(it)
                            }
                            conversationResult.add(Divider(Divider.DIVIDER))
                            conversationResult.add(
                                MoreItem(
                                    R.string.search_section_more_chat_history, content
                                )
                            )
                        } else {
                            conversations.forEach {
                                conversationResult.add(Divider(Divider.DIVIDER))
                                conversationResult.add(it)
                            }
                        }
                    }
                }
                contactsJob.join()
                groupJob.join()
                joinedChannelJob.join()
                conversationsJob.join()
            }
            job?.join()
            if (contactResult.isNotEmpty()) {
                result.addAll(contactResult)
            }
            if (groupContactResult.isNotEmpty()) {
                result.addAll(groupContactResult)
            }
            if (channelResult.isNotEmpty()) {
                result.addAll(channelResult)
            }
            if (conversationResult.isNotEmpty()) {
                result.addAll(conversationResult)
            }
            if (result.isEmpty()) {
                result.add(EmptyItem(0))
            }
            _uiSharedState.emit(UiState.Success(result))
        }
        // Network "other public channels" uses leading+trailing debounce: the first search after idle runs immediately (the leading timestamp is reserved synchronously on the calling thread,
        // avoiding cross-thread races and duplicate leading searches from very fast typing); consecutive input within the window cancels and reschedules, and the last one runs after a pause.
        // Blocked list search has nothing to do with channels, so no network request when isBlock.
        if (!isBlock) {
            val now = SystemClock.elapsedRealtime()
            val idle = now - lastUniSearchFireAt >= SEARCH_DEBOUNCE_MS
            if (idle) lastUniSearchFireAt = now
            channelJob = viewModelScope.launch(Dispatchers.IO) {
                if (!idle) {
                    delay(SEARCH_DEBOUNCE_MS)
                    lastUniSearchFireAt = SystemClock.elapsedRealtime()
                }
                val unjoined = buildUnjoinedChannelResult(content)
                // Show local results first (update replaces everything), then insert public channels; otherwise they'd be overwritten by update and lost
                localJob.join()
                _uiUnjoinedChannelSharedState.emit(UiState.Success(unjoined))
            }
        }
    }

    fun searchJoinedChannel(content: String, page: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val channelResult = mutableListOf<Any>()
            val channels = SearchContactRepo.instance.searchChannel(
                content, 20, false, page
            )
            if (!channels.isNullOrEmpty()) {
                channelResult.add(Divider(Divider.DIVIDER_CONTACT))
                if (page == firstPage) {
                    channelResult.add(TitleItem(R.string.search_section_channel_joined_title))
                }
                channels.forEach {
                    channelResult.add(Divider(Divider.DIVIDER))
                    channelResult.add(
                        JoinedChannelItem(
                            it.id,
                            it.name.ifEmpty { it.remark.orEmpty() },
                            it.picture,
                            it.memberCount
                        )
                    )
                }
            } else if (page == firstPage) {
                channelResult.add(EmptyItem(0))
            }
            // Must emit even for empty results / the last page; otherwise the Activity won't clear old results and finishLoadMore never fires
            _uiSharedState.emit(UiState.Success(channelResult))
        }
    }

    /**
     * Builds the "other public channels" group for the first screen of `GET /api/v1/search` aggregated search; degrades silently and returns an empty list on network failure.
     */
    private suspend fun buildUnjoinedChannelResult(content: String): List<Any> {
        val channelResult = mutableListOf<Any>()
        ChannelRepository.uniSearch(content).catchApiHttpException {
            L.d(it)
        }.collect { res ->
            val channels = res.unjoinedChannelList
            if (channels.isNotEmpty()) {
                channelResult.add(Divider(Divider.DIVIDER_CONTACT))
                channelResult.add(TitleItem(R.string.search_section_channel_not_joined_title))
                channels.subList(0, minOf(channels.size, 3)).forEach { i ->
                    channelResult.add(Divider(Divider.DIVIDER))
                    val c = UnjoinedChannelItem(
                        i.channelId,
                        highlightName(i.name, i.matchedHighlights),
                        i.avatar,
                        i.memberCount
                    )
                    channelResult.add(c)
                }
                if (channels.size > 3) {
                    channelResult.add(Divider(Divider.DIVIDER))
                    channelResult.add(
                        MoreItem(
                            R.string.search_section_channel_not_joined_more_btn, content
                        )
                    )
                }
            }
        }
        return channelResult
    }

    fun searchUnjoinedChannel(content: String, page: Long) {
        unjoinedChannelJob?.cancel()
        // Only the first-screen keyword uses leading+trailing debounce: the first search after idle runs immediately (leading timestamp reserved synchronously), cancels and reschedules within the window, and the last one runs after a pause; paging up has no delay
        val isFirstPage = page == firstPage
        val now = SystemClock.elapsedRealtime()
        val idle = now - lastUnjoinedFireAt >= SEARCH_DEBOUNCE_MS
        if (isFirstPage && idle) lastUnjoinedFireAt = now
        unjoinedChannelJob = viewModelScope.launch {
            if (isFirstPage && !idle) {
                delay(SEARCH_DEBOUNCE_MS)
                lastUnjoinedFireAt = SystemClock.elapsedRealtime()
            }
            ChannelRepository.searchUnjoinedChannels(content, page.toInt()).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect { res ->
                val channelResult = mutableListOf<Any>()
                val channels = res.list
                if (channels.isNotEmpty()) {
                    channelResult.add(Divider(Divider.DIVIDER_CONTACT))
                    if (page == firstPage) {
                        channelResult.add(TitleItem(R.string.search_section_channel_not_joined_title))
                    }
                    channels.forEach { i ->
                        channelResult.add(Divider(Divider.DIVIDER))
                        val c = UnjoinedChannelItem(
                            i.channelId,
                            highlightName(i.name, i.matchedHighlights),
                            i.avatar,
                            i.memberCount
                        )
                        channelResult.add(c)
                    }
                } else if (page == firstPage) {
                    channelResult.add(EmptyItem(0))
                }
                // Must emit even for empty results / the last page; otherwise the Activity won't clear old results and finishLoadMore never fires
                _uiSharedState.emit(UiState.Success(channelResult))
            }
        }
    }

    /**
     * Converts the `matchedHighlights` returned by `GET /api/v1/search` (character ranges matched in the channel name) into the same
     * `<font color="#D54941">…</font>` markup used by local search, rendered in red by the adapter's `Html.fromHtml`.
     * Raw text segments are all HTML-escaped, so characters like `<` and `&` in channel names are not parsed as markup.
     *
     * For long names the match may fall outside the visible TextView area, so the display window is trimmed around the match: keep
     * [HIGHLIGHT_CONTEXT_LENGTH] characters of context on each side and truncate the rest with `...` (both ends are elided when the match is centered), so the red match stays visible.
     * If the window is still too wide, the renderer's `setTextWithNeutralEllipsis` truncates again by measured width, and the ellipsis doesn't inherit the red color.
     */
    private fun highlightName(name: String, highlights: List<SearchHighlight>): String {
        val ranges = highlights
            .filter { it.field == SearchHighlightField.HIGHLIGHT_FIELD_NAME }
            .flatMap { it.ranges }
            .filter { it.start in name.indices && it.end in (it.start + 1)..name.length }
            .sortedBy { it.start }
        if (ranges.isEmpty()) return name.htmlEncode()
        // Keep contextLength characters of context on each side of the match; truncate the rest with "..."
        val windowStart = (ranges.first().start - HIGHLIGHT_CONTEXT_LENGTH).coerceAtLeast(0)
        val windowEnd = (ranges.last().end + HIGHLIGHT_CONTEXT_LENGTH).coerceAtMost(name.length)
        val sb = StringBuilder()
        if (windowStart > 0) sb.append("...")
        var cursor = windowStart
        for (r in ranges) {
            if (r.start < cursor) continue // Skip ranges overlapping the previous segment
            sb.append(name.substring(cursor, r.start).htmlEncode())
            sb.append("<font color=\"$HIGHLIGHT_COLOR\">")
                .append(name.substring(r.start, r.end).htmlEncode())
                .append("</font>")
            cursor = r.end
        }
        sb.append(name.substring(cursor, windowEnd).htmlEncode())
        if (windowEnd < name.length) sb.append("...")
        return sb.toString()
    }

    private suspend fun searchWithCallback(
        roomId: String?,
        content: String,
        limit: Long?
    ): List<SearchConversionResultDto>? =
        suspendCancellableCoroutine { continuation ->
            SearchConversationRepo.instance.search(roomId, content, limit) { conversations ->
                continuation.resume(conversations)
            }
        }

    val conversationMap = mutableMapOf<String, List<Pair<String, SearchConversationDto>>>()
    fun searchConversation(
        content: String,
        conversationPage: Long
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = mutableListOf<Any>()
            if (conversationMap.isEmpty() || conversationMap[content].isNullOrEmpty()) {
                conversationMap.clear()
                val searchResult = SearchConversationRepo.instance.getSearchResult(content)
                conversationMap[content] = searchResult.second.toList()
            }
            val list = conversationMap[content]
            if (list.isNullOrEmpty()) {
                result.add(EmptyItem(0))
                viewModelScope.launch(Dispatchers.Main) {
                    _uiSharedState.emit(UiState.Success(result))
                }
            } else {
                val startIndex =
                    (conversationPage - 1).toInt() * ConversationRepo.DEFAULT_PAGE_SIZE
                val safeSubList = safeSubList(
                    list, startIndex,
                    startIndex + ConversationRepo.DEFAULT_PAGE_SIZE
                )
                if (safeSubList.isNotEmpty()) {
                    SearchConversationRepo.instance.searchByContent(content, safeSubList)
                    { conversations ->
                        emit(conversations, conversationPage, result, content)
                        viewModelScope.launch(Dispatchers.Main) {
                            _uiSharedState.emit(UiState.Success(result))
                        }
                    }
                } else {
                    viewModelScope.launch(Dispatchers.Main) {
                        _uiSharedState.emit(UiState.Success(result))
                    }
                }
            }
        }
    }

    private fun safeSubList(
        list: List<Pair<String, SearchConversationDto>>,
        startIndex: Int,
        endIndex: Int
    ): List<Pair<String, SearchConversationDto>> {
        val safeStart = startIndex.coerceIn(0, list.size) // Ensure startIndex is within range
        val safeEnd = endIndex.coerceIn(safeStart, list.size) // Ensure endIndex is at least safeStart
        return list.subList(safeStart, safeEnd)
    }

    fun search(
        type: String,
        content: String,
        roomId: String?,
        conversationPage: Long,
        isBlock: Boolean,
        selectAction: String?
    ) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            if (type == SearchActivity.TYPE_CONTACT || type == SearchActivity.TYPE_MORE_CONTACT) {
                job = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.search(
                        content,
                        isBlock,
                        null,
                        type == SearchActivity.TYPE_MORE_CONTACT
                    )
                    if (!contacts.isNullOrEmpty()) {
                        if (!isBlock) {
                            result.add(TitleItem(R.string.search_section_name_contacts))
                        }
                        contacts.forEach {
                            result.add(Divider(Divider.DIVIDER))
                            result.add(it)
                        }
                    } else {
                        if (selectAction == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
                            || selectAction == RouterMap.Contact.Select.SelectAction.CONTACT_CARD_SHARE
                        ) {
                            EncodingUtils.npubToHex(content)?.let {
                                ContactRepo.instance.querySync(it)?.let { c ->
                                    if (!c.pubkey.isNullOrEmpty()) {
                                        result.add(Divider(Divider.DIVIDER))
                                        result.add(c)
                                    }
                                }
                            }
                        }
                    }
                }
                job?.join()
                if (result.isEmpty()) {
                    result.add(EmptyItem(0))
                }
            } else if (type == SearchActivity.TYPE_CONVERSATION) {
                room?.let {
                    if (conversationPage == firstPage) {
                        result.add(it)
                        result.add(Divider(Divider.DIVIDER_CONTACT))
                    }
                }
                job = launch(Dispatchers.IO) {
                    val conversations = if (roomId != null) {
                        SearchConversationRepo.instance.searchByRoomId(
                            content,
                            roomId,
                            conversationPage
                        )
                    } else {
                        emptyList()
                    }
                    emit(conversations, conversationPage, result, content)
                }
                job?.join()
            } else if (type == SearchActivity.TYPE_GROUP) {
                job = launch(Dispatchers.IO) {
                    val contacts = SearchContactRepo.instance.searchGroup(
                        UserManager.getCurrentUserProfile()?.pubkey ?: "", content, null
                    )
                    if (!contacts.isNullOrEmpty()) {
                        if (!isBlock) {
                            result.add(TitleItem(R.string.search_section_name_group_chat))
                        }
                        contacts.forEach {
                            result.add(Divider(Divider.DIVIDER))
                            result.add(it)
                        }
                    }
                }
                job?.join()
                if (result.isEmpty()) {
                    result.add(EmptyItem(0))
                }
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    private fun emit(
        conversations: List<SearchConversionResultDto>?,
        conversationPage: Long,
        result: MutableList<Any>,
        content: String
    ) {
        conversations?.let {
            if (it.isNotEmpty()) {
                if (conversationPage == firstPage) {
                    result.add(TitleItem(R.string.search_section_name_chat_history))
                }
                it.forEach { c ->
                    result.add(Divider(Divider.DIVIDER))
                    result.add(c)
                }
            } else {
                if (content.isNotEmpty() && conversationPage == firstPage) {
                    result.add(EmptyItem(0))
                }
            }
        } ?: run {
            if (content.isNotEmpty() && conversationPage == firstPage) {
                result.add(EmptyItem(0))
            }
        }
    }

    fun searchGroupMember(content: String, roomId: String?, selectAction: String?) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = launch(Dispatchers.IO) {
                val contacts = SearchContactRepo.instance.searchGroupMember(roomId ?: "", content)
                val me = UserManager.getCurrentUserProfile()?.pubkey
                if (contacts?.isNotEmpty() == true) {
                    contacts.let { list ->
                        list.forEach {
                            if (SearchFilterUtils.isNotMe(selectAction, it.pubkey, me)) {
                                result.add(Divider(Divider.DIVIDER))
                                result.add(it)
                            }
                        }
                    }
                } else {
                    EncodingUtils.npubToHex(content)?.let { pk ->
                        GroupMemberRepo.instance.queryMember(roomId, pk)?.let {
                            if (it.pubkey.isNullOrEmpty()) {
                                result.add(EmptyItem(R.string.search_no_result))
                            } else {
                                result.add(it)
                            }
                        }
                    } ?: kotlin.run {
                        result.add(EmptyItem(R.string.search_no_result))
                    }
                }
            }
            job?.join()
            if (result.isEmpty()) {
                result.add(EmptyItem(0))
            }

            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun searchSavedGroups(content: String) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = launch(Dispatchers.IO) {
                val contacts = SearchContactRepo.instance.searchSavedGroup(content)
                if (contacts?.isNotEmpty() == true) {
                    contacts.forEach {
                        result.add(Divider(Divider.DIVIDER))
                        result.add(it)
                    }
                }
            }
            job?.join()
            if (result.isEmpty()) {
                result.add(EmptyItem(0))
            }

            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun searchSavedChannel(content: String, page: Long) {
        job?.cancel()
        val result = mutableListOf<Any>()
        viewModelScope.launch(Dispatchers.IO) {
            job = launch(Dispatchers.IO) {
                val contacts = SearchContactRepo.instance.searchChannel(content, 20, true, page)
                if (contacts?.isNotEmpty() == true) {
                    contacts.forEach {
                        result.add(Divider(Divider.DIVIDER))
                        result.add(
                            JoinedChannelItem(
                                it.id,
                                it.name.ifEmpty { it.remark.orEmpty() },
                                it.picture,
                                it.memberCount
                            )
                        )
                    }
                }
            }
            job?.join()
            // Only add the empty placeholder when the first page is empty: the Activity appends with addMore, so an EmptyItem on an empty last page would be appended after existing results
            if (result.isEmpty() && page == firstPage) {
                result.add(EmptyItem(0))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }

    fun searchAddContact(content: String) {
        viewModelScope.launch {
            val result = mutableListOf<Any>()
            EncodingUtils.npubToHex(content)?.let {
                ContactRepo.instance.querySync(it)?.let { c ->
                    if (c.pubkey.isNullOrEmpty()) {
                        val item = SearchItem(EncodingUtils.hexToNpub(it))
                        result.add(item)
                    } else {
                        result.add(c)
                    }
                } ?: run {
                    val item = SearchItem(content)
                    result.add(item)
                }
            } ?: run {
                result.add(EmptyItem(0))
            }
            viewModelScope.launch(Dispatchers.Main) {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }
}