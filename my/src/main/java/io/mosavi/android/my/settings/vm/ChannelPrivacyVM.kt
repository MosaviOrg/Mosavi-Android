package io.mosavi.android.my.settings.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.UpdateMyPreferencesRequest
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch

class ChannelPrivacyVM : BaseVM<Boolean>() {

    fun load() {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelRepository.myPreferences().catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
            }.collect {
                _uiSharedState.emit(UiState.Success(it.requireApproval))
            }
        }
    }

    fun setRequireConsent(enabled: Boolean) {
        viewModelScope.launch {
            ChannelRepository.updateMyPreferences(UpdateMyPreferencesRequest(enabled))
                .catchApiHttpException {
                    Toaster.show(ApiError.convert(it).message)
                }.collect {
                    _uiSharedState.emit(UiState.Success(enabled))
                }
        }
    }

}
