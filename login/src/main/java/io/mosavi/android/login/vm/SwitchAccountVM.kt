package io.mosavi.android.login.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiLoading
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import kotlinx.coroutines.launch

class SwitchAccountVM : LoginVM() {

    fun switchAccount(privateKey: String) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            UserManager.logout {
                viewModelScope.launch {
                    val pubkey = KeyUtils.derivePubkey(privateKey)
                    UserManager.getUser(pubkey)?.let { u ->
                        MossSDK.setKeys(pubkey, privateKey)
                        if (u.isLoginSuccess) {
                            switch(u)
                        } else {
                            _uiSharedState.emit(UiState.Loading(UiLoading(1)))
                            syncRelay(u)
                        }
                    }
                }
            }
        }
    }

}