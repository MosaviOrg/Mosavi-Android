package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferAction
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferActionReq
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferRes
import kotlinx.coroutines.launch

/**
 * VM for the channel transfer action page.
 *
 * Currently handles `POST /v1/channels/{channelId}/owner/change` initiating a transfer; actions such as accept / reject / cancel will be added once the server APIs are available
 * (add a new `_xxxState: MutableSharedFlow` instead of reusing `_uiSharedState`, so results of different actions don't overwrite each other).
 */
class ChannelOwnerTransferVM : BaseVM<ChannelOwnerTransferRes>() {

    /**
     * `POST /v1/channels/{channelId}/owner/change/{applyId}`: Handle channel transfer actions (accept / decline / withdraw).
     *
     * Permissions: accept / reject must be called by the recipient; cancel must be called by the original owner.
     * Errors (request already final / expired / insufficient permission) are returned by the server as codes, converted via [ApiError] and emitted.
     *
     * on the channel settings / details page; the action entry is in [io.mosavi.android.contact.channel.ChannelOwnerTransferActivity]),
     * so there is no cross-contamination risk. The caller uses `status` to tell `pending` from the post-action final state.
     */
    fun applyAction(
        channelId: String,
        applyId: String,
        action: ChannelOwnerTransferAction,
    ) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelRepository.channelOwnerTransferAction(
                channelId, applyId, ChannelOwnerTransferActionReq(action)
            ).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect { res ->
                CoroutineEventBus.tryPostSticky(
                    ChannelOwnerTransferEvent(
                        ChannelOwnerTransferCache.changeApplied(applyId)
                    )
                )
                _uiSharedState.emit(UiState.Success(res))
            }
        }
    }

}
