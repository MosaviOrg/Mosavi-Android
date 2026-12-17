package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.ChannelBlacklistEntry
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel for the channel member edit page: fetches channel members (role=all), filters candidates by the current action via [ChannelMemberCandidateFilter]
 * (e.g. excluding OWNER/self, excluding invisible members for ADD_ADMIN), then splits them into admin / normal sections for the UI.
 *
 * Selection state does not live in this VM; it is shared across pages through
 * [io.mosavi.android.base.manager.ChannelMemberSelectionManager].
 */
class ChannelMemberEditVM : BaseVM<ChannelMemberEditUiState>() {

    private var channelId: String? = null
    private var action: String? = null
    private var viewerRole: ChannelMemberRoleRes? = null
    private var started = false

    private val _hasMore = MutableStateFlow(false)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /**
     * Whether to show the "@everyone" entry. True only for [RouterMap.Contact.Channel.MemberEdit.Action.MENTION]
     * when the current user is the owner / admin; regular members have no @everyone permission.
     */
    private val _canMentionAll = MutableStateFlow(false)
    val canMentionAll: StateFlow<Boolean> = _canMentionAll.asStateFlow()

    private val all = mutableListOf<ChannelMemberRes>()
    private var nextCursor: String? = null
    private var fetchJob: Job? = null

    fun start(channelId: String, action: String?) {
        if (started) return
        started = true
        this.channelId = channelId
        this.action = action
        // Resolve the current user's role first (it decides the role param requested in the remove scenario), then fetch the first page.
        viewModelScope.launch {
            // A role resolution failure (DB error) shouldn't block list loading: viewerRole stays null and the filter degrades to "no role".
            viewerRole = runCatching {
                ChannelMemberCandidateFilter.resolveViewerRole(channelId)
            }.onFailure { L.e("resolveViewerRole failed: ${it.message}") }.getOrNull()
            _canMentionAll.value =
                action == RouterMap.Contact.Channel.MemberEdit.Action.MENTION &&
                (viewerRole == ChannelMemberRoleRes.OWNER || viewerRole == ChannelMemberRoleRes.ADMIN)
            fetchPage(channelId, cursor = null, append = false)
        }
    }

    fun loadNextPage() {
        if (!_hasMore.value || _isLoading.value) return
        val cid = channelId ?: return
        val cursor = nextCursor ?: return
        fetchPage(cid, cursor, append = true)
    }

    private fun fetchPage(cid: String, cursor: String?, append: Boolean) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _isLoading.value = true
            // REMOVE_BLACKLIST candidates come from the channel blocklist (`GET /v1/channels/{channelId}/blacklist`); other actions come from the channel member list (`GET /v1/channels/{channelId}/members`).
            if (action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST) {
                ChannelRepository
                    .channelBlacklist(cid, cursor, PAGE_SIZE)
                    .catchApiHttpException { e ->
                        _isLoading.value = false
                        _uiSharedState.emit(UiState.Error(ApiError.convert(e)))
                    }
                    .collect { res ->
                        applyPage(res.list.map { it.toMemberRes(cid) }, res.hasMore, res.nextCursor, append)
                    }
            } else {
                ChannelRepository
                    .channelMemberList(cid, roleParam(), mode = null, cursor = cursor, limit = PAGE_SIZE)
                    .catchApiHttpException { e ->
                        _isLoading.value = false
                        _uiSharedState.emit(UiState.Error(ApiError.convert(e)))
                    }
                    .collect { res ->
                        applyPage(res.memberList, res.hasMore, res.nextCursor, append)
                    }
            }
        }
    }

    private suspend fun applyPage(
        members: List<ChannelMemberRes>,
        hasMore: Boolean,
        nextCursor: String?,
        append: Boolean,
    ) {
        if (!append) all.clear()
        all.addAll(members)
        this.nextCursor = nextCursor
        _hasMore.value = hasMore
        _isLoading.value = false
        emitState()
    }

    private suspend fun emitState() {
        val candidates = ChannelMemberCandidateFilter.filter(all, action, viewerRole)
        // MENTION allows @-mentioning the owner, so the owner gets its own section; other actions already exclude the owner, so owners is always empty and behavior is unchanged.
        val owners = candidates.filter { it.role == ChannelMemberRoleRes.OWNER }
        val admins = candidates.filter { it.role == ChannelMemberRoleRes.ADMIN }
        val normals = candidates.filter { it.role == ChannelMemberRoleRes.MEMBER }
        _uiSharedState.emit(UiState.Success(ChannelMemberEditUiState(admins, normals, owners)))
    }

    /**
     * role param for the list request: when an admin removes/blocks members it can only apply to regular members, so pass `member` for server-side filtering (keeping pagination correct);
     * other scenarios (owner remove/block, ADD_ADMIN, TRANSFER_OWNER) pass `all` and filter on the client as needed.
     * (REMOVE_BLACKLIST uses the blocklist API and doesn't go through this method.)
     */
    private fun roleParam(): String =
        if ((action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER ||
                action == RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER) &&
            viewerRole == ChannelMemberRoleRes.ADMIN
        ) {
            ROLE_MEMBER
        } else {
            ROLE_ALL
        }

    /** Maps a blocklist entry to [ChannelMemberRes] (as a regular, non-invisible member) to reuse the member list's section rendering and selection logic. */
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

    companion object {
        private const val PAGE_SIZE = 20
        private const val ROLE_ALL = "all"
        private const val ROLE_MEMBER = "member"
    }
}

data class ChannelMemberEditUiState(
    val admins: List<ChannelMemberRes>,
    val normals: List<ChannelMemberRes>,
    /** Owner section; non-empty only for MENTION (other actions already exclude the owner). */
    val owners: List<ChannelMemberRes> = emptyList(),
)
