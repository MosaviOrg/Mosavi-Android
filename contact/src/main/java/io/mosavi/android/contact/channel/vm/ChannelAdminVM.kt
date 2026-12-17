package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.util.RemoteConfigUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ViewModel for the channel admin page: fetches the channel admin list (API role=admin) for ChannelAdminActivity.
 *
 * The admin list must be loaded **in full** at once: the preselection logic of the add-admin page (ADD_ADMIN; existing admins
 * are checked + locked by default) relies on the complete list, and paginated loading would give wrong checked states for admins on unloaded pages.
 * limit uses the remotely configured admin cap (channel_admin_max_count), which normally fits in one page; if the server still returns
 * hasMore=true (edge cases such as a mismatch between client config and server cap), keep fetching with nextCursor until
 * hasMore=false or nextCursor is empty, then emit Success once everything is loaded.
 */
class ChannelAdminVM : BaseVM<List<ChannelMemberRes>>() {

    private var channelId: String? = null
    private var started = false
    private var fetchJob: Job? = null

    fun start(channelId: String) {
        if (started) return
        started = true
        this.channelId = channelId
        fetchAll(channelId)
    }

    /**
     * Re-fetches the full list. Used to refresh after revoking/adding admins, bypassing the "run once" gate of [start].
     */
    fun refresh() {
        val cid = channelId ?: return
        fetchAll(cid)
    }

    private fun fetchAll(cid: String) {
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val limit = RemoteConfigUtils.getChatConfig().channelAdminMaxCount
            val result = mutableListOf<ChannelMemberRes>()
            var cursor: String? = null
            var hasMore: Boolean
            var failed = false
            do {
                hasMore = false
                ChannelRepository
                    .channelMemberList(cid, ROLE_ADMIN, mode = null, cursor = cursor, limit = limit)
                    .catchApiHttpException { e ->
                        // If any page fails the whole load fails; never emit a partial list
                        failed = true
                        _uiSharedState.emit(UiState.Error(ApiError.convert(e)))
                    }
                    .collect { res ->
                        result.addAll(res.memberList)
                        cursor = res.nextCursor
                        hasMore = res.hasMore
                    }
            } while (!failed && hasMore && cursor != null)
            if (!failed) _uiSharedState.emit(UiState.Success(result))
        }
    }

    companion object {
        private const val ROLE_ADMIN = "admin"
    }
}
