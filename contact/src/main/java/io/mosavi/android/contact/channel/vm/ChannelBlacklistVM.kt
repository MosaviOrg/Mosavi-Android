package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.res.ChannelBlacklistEntry
import com.hjq.toast.Toaster
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UI state for the channel blocklist (`GET /v1/channels/{channelId}/blacklist`). Cursor-paginated, following the same pattern as the member list.
 *
 * @property error first load failed with no current data; used to distinguish the empty-state text from "really empty" (failure doesn't show "No one has been blocked").
 */
data class ChannelBlacklistUiState(
    val entries: List<ChannelBlacklistEntry> = emptyList(),
    val hasMore: Boolean = false,
    val loading: Boolean = true,
    val error: Boolean = false,
)

/**
 * ViewModel for the channel blocklist page: owner / admin only; fetches via [ChannelRepository.channelBlacklist] with cursor pagination.
 * [refresh] is triggered by an external event after blocking / removing from the blocklist succeeds.
 */
class ChannelBlacklistVM : BaseVM<List<ChannelBlacklistEntry>>() {

    private var channelId: String? = null
    private var started = false
    private var cursor: String? = null
    private var job: Job? = null

    private val _state = MutableStateFlow(ChannelBlacklistUiState())
    val state: StateFlow<ChannelBlacklistUiState> = _state.asStateFlow()

    fun start(channelId: String) {
        if (started) return
        started = true
        this.channelId = channelId
        fetchPage(cursor = null, append = false)
    }

    /** Triggered by an external event (block / remove from blocklist completed): re-fetches the first page. */
    fun refresh() {
        fetchPage(cursor = null, append = false)
    }

    fun loadNextPage() {
        val state = _state.value
        if (!state.hasMore || state.loading) return
        val next = cursor ?: return
        fetchPage(cursor = next, append = true)
    }

    private fun fetchPage(cursor: String?, append: Boolean) {
        val cid = channelId ?: return
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = _state.value.copy(loading = true, error = false)
            ChannelRepository
                .channelBlacklist(cid, cursor, PAGE_SIZE)
                .catchApiHttpException {
                    val hasData = _state.value.entries.isNotEmpty()
                    // Existing data (load more / refresh failed): keep the old list + show a network error toast;
                    // no data (first load failed): set error so the UI empty state can tell "failed" from "really empty"; no toast.
                    _state.value = _state.value.copy(loading = false, error = !hasData)
                    if (hasData) Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
                }
                .collect { res ->
                    this@ChannelBlacklistVM.cursor = res.nextCursor
                    _state.value = _state.value.copy(
                        entries = if (append) _state.value.entries + res.list else res.list,
                        hasMore = res.hasMore,
                        loading = false,
                        error = false,
                    )
                }
        }
    }

    companion object {
        // Aligned with pageLimit of iOS ChannelBlockListDataProvider
        private const val PAGE_SIZE = 50
    }
}
