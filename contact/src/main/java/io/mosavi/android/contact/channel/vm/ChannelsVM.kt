package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMetadataOperateCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ChannelsVM : BaseVM<List<ChannelMetadata>>() {

    fun loadData(lifecycleOwner: LifecycleOwner) {
        emitChannels()
        MossDBObservable.addObservable(
            lifecycleOwner,
            ChannelMetadataRepo.instance,
            object : ChannelMetadataOperateCallback {
                override fun onCreate(data: ChannelMetadata) {
                    emitChannels()
                }

                override fun onUpdate(data: ChannelMetadata) {
                    emitChannels()
                }

                override fun onDelete(data: ChannelMetadata) {
                    emitChannels()
                }
            },
        )
    }

    private fun emitChannels() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = ChannelMetadataRepo.instance.querySaveContactAll()
                .orEmpty()
            _uiSharedState.emit(UiState.Success(list))
        }
    }
}
