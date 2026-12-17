package io.mosavi.android.contact.channel.vm

import android.os.SystemClock
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.ChannelBlacklistSearchItem
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import io.mosavi.android.sdk.model.res.ChannelMemberSearchItem
import io.mosavi.android.sdk.model.res.SearchHighlight
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * UI model for a search result row: results from member search (`GET /v1/channels/{channelId}/members/search`) and blocklist search (`GET /v1/channels/{channelId}/blacklist/search`) both map to this unified type,
 * so the result list is always a single type. [highlights] are the server match ranges, rendered in red per field (name / alias) in the row.
 */
data class MemberSearchHit(
    val pubkey: String,
    /** Nostr identity nickname (may be empty; falls back to a short pubkey when rendering). */
    val name: String,
    /** Alias in the channel (possible for member search; always empty for blocklist search). */
    val alias: String,
    val avatar: String?,
    val isHidden: Boolean,
    val role: ChannelMemberRoleRes,
    val highlights: List<SearchHighlight>,
) {
    /** Display name for selection / returned result: alias first, then name, then a short pubkey (consistent with [ChannelMemberRes.getShowName]). */
    fun selectionName(): String =
        alias.ifEmpty { name.ifEmpty { EncodingUtils.pubkeyShortKey(pubkey) } }
}

/**
 * Channel search ViewModel: by [scope], uses member search (`GET /v1/channels/{channelId}/members/search`) or blocklist search (`GET /v1/channels/{channelId}/blacklist/search`), both page-paginated.
 * Member search filters candidates by the current edit [action] + viewer role (consistent with [ChannelMemberEditVM]); blocklist search is read-only and unfiltered.
 */
class ChannelMemberSearchVM : BaseVM<List<MemberSearchHit>>() {

    private var channelId: String? = null
    private var started = false

    /** Action of the current edit session; candidate filtering stays consistent with [ChannelMemberEditVM] via [ChannelMemberCandidateFilter]. */
    private var action: String? = null

    /** Search scope; see [RouterMap.Contact.Channel.MemberSearch.Scope] for values. */
    private var scope: String = RouterMap.Contact.Channel.MemberSearch.Scope.MEMBER

    /**
     * The current user's channel role (lazily resolved and cached). Member search isn't filtered by role on the server,
     * so in admin remove/block scenarios the client must filter out admin candidates by viewerRole.
     */
    private var viewerRole: ChannelMemberRoleRes? = null
    private var viewerRoleResolved = false

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasMore = MutableStateFlow(false)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val hits = mutableListOf<MemberSearchHit>()
    private var currentPage = 1
    private var fetchJob: Job? = null
    private var activeKeyword: String = ""

    /** Timestamp when the last search/pagination request was actually sent; used with [MIN_REQUEST_INTERVAL_MS] for client-side rate limiting. */
    private var lastRequestAt = 0L

    /** Pending trailing-debounce job; cancelled and rescheduled whenever new input arrives. */
    private var debounceJob: Job? = null

    /**
     * Timestamp of the last actually started search (leading immediate or trailing catch-up), used to decide whether leading is idle.
     * Unlike SearchVM, no @Volatile is needed: collect and the trailing job both run on the single-threaded main dispatcher.
     */
    private var lastFireAt = 0L

    fun start(channelId: String, action: String?, scope: String?) {
        if (started) return
        started = true
        this.channelId = channelId
        this.action = action
        this.scope = scope ?: RouterMap.Contact.Channel.MemberSearch.Scope.MEMBER

        viewModelScope.launch {
            _query
                .drop(1)
                // distinct dedupes the raw input: ensures the "final keyword" always reaches applyQuery to reset isLoading,
                // so isLoading doesn't get stuck when the last word equals the previous one and is skipped.
                .distinctUntilChanged()
                // leading+trailing debounce (consistent with SearchVM public channel search): search immediately the first time after idle,
                // keep typing within the window to cancel and reschedule, then catch up with the last input after a pause.
                .collect { q ->
                    debounceJob?.cancel()
                    if (q.isBlank()) {
                        // Clearing has no network cost: apply immediately without taking the leading timestamp
                        applyQuery(q)
                        return@collect
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastFireAt >= SEARCH_DEBOUNCE_MS) {
                        // Take the leading timestamp synchronously to avoid duplicate leading calls on very fast typing
                        lastFireAt = now
                        applyQuery(q)
                    } else {
                        debounceJob = viewModelScope.launch {
                            delay(SEARCH_DEBOUNCE_MS)
                            lastFireAt = SystemClock.elapsedRealtime()
                            applyQuery(q)
                        }
                    }
                }
        }
    }

    fun setQuery(query: String) {
        _query.value = query
        // A non-blank keyword enters "searching" (including the debounce wait) to suppress the empty state flashing before results arrive;
        // blank input counts as "not searching" (consistent with applyQuery's trim semantics and the Activity's empty-state check); the real empty state shows only when the search ends with no hits.
        if (query.isNotBlank()) _isLoading.value = true
    }

    fun loadNextPage() {
        if (!_hasMore.value || _isLoading.value) return
        val cid = channelId ?: return
        if (activeKeyword.isEmpty()) return
        fetchPage(cid, activeKeyword, currentPage + 1, append = true)
    }

    private fun applyQuery(query: String) {
        fetchJob?.cancel()
        val cid = channelId ?: return
        val keyword = query.trim()
        activeKeyword = keyword

        if (keyword.isEmpty()) {
            hits.clear()
            currentPage = 1
            _hasMore.value = false
            _isLoading.value = false
            viewModelScope.launch { _uiSharedState.emit(UiState.Success(emptyList())) }
            return
        }

        fetchPage(cid, keyword, page = 1, append = false)
    }

    private fun fetchPage(cid: String, keyword: String, page: Int, append: Boolean) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _isLoading.value = true
            // The server search API has a minimum request interval (exceeding it returns 7605, too many requests): if less than
            // MIN_REQUEST_INTERVAL_MS has passed since the last request, wait out the interval before sending. Only delay, never drop - isLoading is already true
            // to block repeated triggers, and if replaced by applyQuery/loadNextPage during the wait it is cancelled along with fetchJob.
            val wait = MIN_REQUEST_INTERVAL_MS - (SystemClock.elapsedRealtime() - lastRequestAt)
            if (wait > 0) delay(wait)
            lastRequestAt = SystemClock.elapsedRealtime()
            if (scope == RouterMap.Contact.Channel.MemberSearch.Scope.BLACKLIST) {
                ChannelRepository
                    .searchChannelBlacklist(cid, keyword, page, PAGE_SIZE)
                    .catchApiHttpException { e ->
                        _isLoading.value = false
                        _uiSharedState.emit(UiState.Error(ApiError.convert(e)))
                    }
                    .collect { res ->
                        if (keyword != activeKeyword) return@collect
                        if (!append) hits.clear()
                        hits.addAll(res.list.map { it.toHit() })
                        applyPageMeta(res.page, res.hasMore)
                    }
            } else {
                if (!viewerRoleResolved) {
                    viewerRole = ChannelMemberCandidateFilter.resolveViewerRole(cid)
                    viewerRoleResolved = true
                }
                ChannelRepository
                    .searchChannelMembers(cid, keyword, page, PAGE_SIZE, mode = null)
                    .catchApiHttpException { e ->
                        _isLoading.value = false
                        _uiSharedState.emit(UiState.Error(ApiError.convert(e)))
                    }
                    .collect { res ->
                        if (keyword != activeKeyword) return@collect
                        if (!append) hits.clear()
                        // The server doesn't filter by role; filter on the client by action + viewerRole (excluding owner/self/admins, etc.).
                        val allowed = ChannelMemberCandidateFilter
                            .filter(res.list.map { it.toMemberRes(cid) }, action, viewerRole)
                            .mapTo(HashSet()) { it.pubkey }
                        hits.addAll(res.list.filter { it.pubkey in allowed }.map { it.toHit() })
                        applyPageMeta(res.page, res.hasMore)
                    }
            }
        }
    }

    private suspend fun applyPageMeta(page: Int, hasMore: Boolean) {
        currentPage = page
        _hasMore.value = hasMore
        _isLoading.value = false
        _uiSharedState.emit(UiState.Success(hits.toList()))
    }

    private fun ChannelMemberSearchItem.toHit(): MemberSearchHit = MemberSearchHit(
        pubkey = pubkey,
        name = name,
        alias = alias,
        avatar = avatar.ifEmpty { null },
        isHidden = isHidden,
        role = role,
        highlights = matchedHighlights,
    )

    private fun ChannelBlacklistSearchItem.toHit(): MemberSearchHit = MemberSearchHit(
        pubkey = pubkey,
        name = name,
        alias = "",
        avatar = avatar.ifEmpty { null },
        isHidden = false,
        role = ChannelMemberRoleRes.MEMBER,
        highlights = matchedHighlights,
    )

    /** Only for reusing [ChannelMemberCandidateFilter] in candidate filtering (needs only role / isHidden / pubkey). */
    private fun ChannelMemberSearchItem.toMemberRes(channelId: String): ChannelMemberRes =
        ChannelMemberRes(
            alias = alias,
            channelId = channelId,
            isHidden = isHidden,
            joinedAt = 0L,
            pubkey = pubkey,
            role = role,
            name = name,
            avatar = avatar,
        )

    companion object {
        private const val PAGE_SIZE = 20

        /** Client-side leading+trailing debounce window (1s by default; the server's 700ms minimum request interval is the fallback throttle). */
        private const val SEARCH_DEBOUNCE_MS = 1000L

        /** Minimum interval between search/pagination requests: leaves headroom over the server throttle (700ms, returns 7605) so fast scroll-to-bottom paging isn't rejected. */
        private const val MIN_REQUEST_INTERVAL_MS = 1000L
    }
}
