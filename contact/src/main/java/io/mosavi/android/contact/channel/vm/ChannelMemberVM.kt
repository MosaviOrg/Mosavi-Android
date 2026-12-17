package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import com.hjq.toast.Toaster
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MemberTab { ALL, HIDDEN }

/**
 * UI state of a single tab. Each tab paginates and loads independently without overwriting the others,
 * so ViewPager-style switching back and forth keeps existing data and scroll position.
 */
data class MemberTabUiState(
    val members: List<ChannelMemberRes> = emptyList(),
    val hasMore: Boolean = false,
    val loading: Boolean = true,
    /** Load failed with no data to show (first load failed); used to distinguish the empty-state text from "really empty". */
    val error: Boolean = false,
)

class ChannelMemberVM : BaseVM<List<ChannelMemberRes>>() {

    private var channelId: String? = null
    private var started = false

    /** Tabs visible to the current role: regular members only see [MemberTab.ALL]; owner / admin also see [MemberTab.HIDDEN]. */
    private var visibleTabs: List<MemberTab> = listOf(MemberTab.ALL)

    private val _tabStates = MutableStateFlow<Map<MemberTab, MemberTabUiState>>(
        mapOf(MemberTab.ALL to MemberTabUiState()),
    )
    val tabStates: StateFlow<Map<MemberTab, MemberTabUiState>> = _tabStates.asStateFlow()

    private val cursors = mutableMapOf<MemberTab, String?>()
    private val jobs = mutableMapOf<MemberTab, Job?>()

    /**
     * @param canManage true for owner / admin, who can see the "Invisible" tab; false for regular members.
     */
    fun start(channelId: String, canManage: Boolean) {
        if (started) return
        started = true
        this.channelId = channelId
        visibleTabs = if (canManage) {
            listOf(MemberTab.ALL, MemberTab.HIDDEN)
        } else {
            listOf(MemberTab.ALL)
        }
        _tabStates.value = visibleTabs.associateWith { MemberTabUiState() }
        // On first entry, fetch all visible tabs in parallel so data is ready when switching, without reloading.
        visibleTabs.forEach { fetchFirstPage(it) }
    }

    /** Triggered by an external event (e.g. a member was removed): refreshes the first page of all visible tabs. */
    fun refresh() {
        visibleTabs.forEach { fetchFirstPage(it) }
    }

    fun loadNextPage(tab: MemberTab) {
        val state = _tabStates.value[tab] ?: return
        if (!state.hasMore || state.loading) return
        val cid = channelId ?: return
        val cursor = cursors[tab] ?: return
        fetchPage(tab, cid, cursor, append = true)
    }

    private fun fetchFirstPage(tab: MemberTab) {
        val cid = channelId ?: return
        fetchPage(tab, cid, cursor = null, append = false)
    }

    private fun fetchPage(tab: MemberTab, cid: String, cursor: String?, append: Boolean) {
        jobs[tab]?.cancel()

        val role: String
        val mode: String?
        when (tab) {
            MemberTab.HIDDEN -> {
                role = ROLE_MEMBER
                mode = MODE_HIDDEN_ONLY
            }
            MemberTab.ALL -> {
                role = ROLE_ALL
                mode = null
            }
        }

        jobs[tab] = viewModelScope.launch {
            updateTab(tab) { it.copy(loading = true, error = false) }
            ChannelRepository
                .channelMemberList(cid, role, mode, cursor, PAGE_SIZE)
                .catchApiHttpException {
                    val hasData = _tabStates.value[tab]?.members?.isNotEmpty() == true
                    // Existing data (load more / refresh failed): keep the old list + show a network error toast;
                    // no data (first load failed): set error so the UI empty state can tell "failed" from "really empty"; no toast.
                    updateTab(tab) { it.copy(loading = false, error = !hasData) }
                    if (hasData) Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
                }
                .collect { res ->
                    cursors[tab] = res.nextCursor
                    updateTab(tab) { current ->
                        current.copy(
                            members = if (append) current.members + res.memberList else res.memberList,
                            hasMore = res.hasMore,
                            loading = false,
                            error = false,
                        )
                    }
                }
        }
    }

    private fun updateTab(tab: MemberTab, transform: (MemberTabUiState) -> MemberTabUiState) {
        _tabStates.update { states ->
            val current = states[tab] ?: MemberTabUiState()
            states + (tab to transform(current))
        }
    }

    companion object {
        private const val PAGE_SIZE = 20
        private const val ROLE_ALL = "all"
        private const val ROLE_MEMBER = "member"
        private const val MODE_HIDDEN_ONLY = "hidden_only"
    }
}
