package io.mosavi.android.home.conversation.profile.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.data.ConversationRepository
import io.mosavi.android.home.model.Report
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import kotlinx.coroutines.launch

class ReportVM : BaseVM<Boolean>() {

    fun report(type: String?, reportId: String?) {
        type ?: return
        reportId ?: return
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ConversationRepository.report(Report(type, reportId)).catchApiHttpException {
                _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
            }.collect {
                _uiSharedState.emit(UiState.Success(true))
            }
        }
    }
}