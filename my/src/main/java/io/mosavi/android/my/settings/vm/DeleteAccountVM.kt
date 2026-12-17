package io.mosavi.android.my.settings.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.firebase.FirebaseManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.my.model.TerminateUserReq
import io.mosavi.android.my.net.MyRepository
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

class DeleteAccountVM : BaseVM<Any>() {

    fun deleteAccount(req: TerminateUserReq) {
        viewModelScope.launch {
            _uiState.emit(UiState.Loading())
            // Unregister push before terminating (same order as iOS), so a failure never leaves this device receiving the deleted account's pushes
            flow {
                FirebaseManager.unregisterToken().collect()
                emitAll(MyRepository.terminateUser(req))
            }.catchApiHttpException {
                // The account is kept on failure: restore its push token
                FirebaseManager.updateFirebaseToken()
                _uiState.emit(UiState.Error(ApiError.convert(it)))
            }.collect {
                _uiState.emit(UiState.Success(it))
            }
        }
    }
}