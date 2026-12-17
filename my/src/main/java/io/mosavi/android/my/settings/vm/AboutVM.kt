package io.mosavi.android.my.settings.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.AppUpgrade
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.data.ToolkitRepository
import kotlinx.coroutines.launch

class AboutVM : BaseVM<AppUpgrade>() {

    fun checkUpdate() {
        viewModelScope.launch {
            ToolkitRepository.upgrade().catchApiHttpException { L.e(it) }.collect { update ->
                _uiSharedState.emit(UiState.Success(update))
            }
        }
    }
}