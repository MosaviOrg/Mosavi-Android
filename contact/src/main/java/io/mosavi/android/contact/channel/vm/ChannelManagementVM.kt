package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.contact.model.ChannelManagementVO
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.UpdateChannelRequest
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataOperateCallback
import com.hjq.toast.Toaster
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

class ChannelManagementVM : BaseVM<ChannelManagementVO>() {

    private val _disbandEvent = MutableSharedFlow<UiState<Boolean>>(extraBufferCapacity = 1)
    val disbandEvent: SharedFlow<UiState<Boolean>> = _disbandEvent

    fun loadData(lifecycleOwner: LifecycleOwner, channelId: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            val owner = ChannelMemberRepo.instance.queryOwner(channelId ?: "")
            ChannelMetadataRepo.instance.query(channelId)?.let {
                _uiSharedState.emit(UiState.Success(ChannelManagementVO(it, owner)))
            }
        }
        MossDBObservable.addObservable(
            lifecycleOwner, ChannelMetadataRepo.instance, object : ChannelMetadataOperateCallback {
                override fun onCreate(data: ChannelMetadata) {
                }

                override fun onUpdate(data: ChannelMetadata) {
                    viewModelScope.launch(Dispatchers.IO) {
                        if (data.id == channelId) {
                            val owner = ChannelMemberRepo.instance.queryOwner(channelId ?: "")
                            _uiSharedState.emit(UiState.Success(ChannelManagementVO(data, owner)))
                        }
                    }
                }

                override fun onDelete(data: ChannelMetadata) {
                    viewModelScope.launch {
                        if (data.id == channelId) {
                            _uiSharedState.emit(UiState.Error(DBError.NotFoundError()))
                        }
                    }
                }
            })
    }

    fun updateChannelCanSearch(channelId: String, enable: Boolean) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelManager.updateChannelMetadata(
                channelId = channelId, req = UpdateChannelRequest(
                    publicSearchEnabled = enable
                ), errorCb = {
                    Toaster.show(it.message)
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Error(it))
                    }
                }, successCb = { metadata ->
                    viewModelScope.launch(Dispatchers.IO) {
                        val owner = ChannelMemberRepo.instance.queryOwner(channelId)
                        _uiSharedState.emit(UiState.Success(ChannelManagementVO(metadata, owner)))
                    }
                })
        }
    }

    /**
     * `DELETE /v1/channels/{channelId}`: Disband the channel (owner only).
     *
     * On success notifies the UI via [disbandEvent] to leave the current page; errors go through the [_uiSharedState] Error state.
     */
    fun disbandChannel(channelId: String) {
        viewModelScope.launch {
            _disbandEvent.emit(UiState.Loading())
            ChannelManager.disbandChannel(channelId = channelId, onSuccess = {
                viewModelScope.launch {
                    _disbandEvent.emit(UiState.Success(true))
                }
            }, onError = {
                Toaster.show(it.message)
                viewModelScope.launch {
                    _disbandEvent.emit(UiState.Error(it))
                }
            })
        }
    }

    fun updateAllMute(channelId: String, enable: Boolean) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelManager.updateChannelMetadata(
                channelId = channelId, req = UpdateChannelRequest(
                    allMuted = enable
                ), errorCb = {
                    Toaster.show(it.message)
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Error(it))
                    }
                }, successCb = { metadata ->
                    viewModelScope.launch(Dispatchers.IO) {
                        if (enable) {
                            Toaster.show(R.string.channel_profile_manage_mute_all_members_enabled_toast)
                        }
                        val owner = ChannelMemberRepo.instance.queryOwner(channelId)
                        _uiSharedState.emit(UiState.Success(ChannelManagementVO(metadata, owner)))
                    }
                })
        }
    }

}