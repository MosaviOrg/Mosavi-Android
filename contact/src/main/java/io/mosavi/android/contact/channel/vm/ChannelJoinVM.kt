package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.model.JoinMode
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.JoinChannelRequest
import kotlinx.coroutines.launch

class ChannelJoinVM : BaseVM<String>() {

    fun joinChannel(channelId: String, mode: JoinMode) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelManager.joinChannel(
                channelId = channelId,
                req = JoinChannelRequest(isHidden = mode == JoinMode.Stealth),
                onSuccess = { id ->
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Success(id))
                    }
                },
                onError = { err ->
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Error(err))
                    }
                },
            )
        }
    }
}
