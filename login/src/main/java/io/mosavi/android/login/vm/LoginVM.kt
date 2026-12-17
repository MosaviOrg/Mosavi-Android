package io.mosavi.android.login.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.LoginSyncRelayManager
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.MossError
import io.mosavi.android.sdk.model.NostrError
import io.mosavi.android.sdk.model.UiLoading
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

open class LoginVM : BaseVM<User>() {

    fun login(privateKey: String) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            val trimmed = privateKey.trim()
            val prikeyHex = EncodingUtils.nsecToHex(trimmed)
            UserManager.logout {
                viewModelScope.launch {
                    prikeyHex?.let { priKey ->
                        val pubkey = KeyUtils.derivePubkey(priKey)
                        MossSDK.setKeys(pubkey, priKey)
                        UserManager.getUser(pubkey)?.let { u ->
                            if (u.isLoginSuccess) {
                                switch(u)
                            } else {
                                _uiSharedState.emit(UiState.Loading(UiLoading(1)))
                                syncRelay(u)
                            }
                        } ?: run {
                            _uiSharedState.emit(UiState.Loading(UiLoading(1)))
                            val u = User(pubkey, priKey, false)
                            syncRelay(u)
                        }
                    } ?: run {
                        _uiSharedState.emit(UiState.Error(MossError.PrivateKeyError))
                    }
                }
            }
        }
    }

    fun switch(user: User) {
        LoginSyncRelayManager.fetchProfile(user, {
            deleted()
        }, {
            login(user)
        }, {
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Error(MossError.InternalError))
            }
        })
    }

    fun syncRelay(user: User) {
        LoginSyncRelayManager.sync(user, {
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Error(NostrError.DeletedAccountError()))
            }
            cancelLogin()
        }, {
            login(user)
        }, {
            cancelLogin()
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Error(MossError.InternalError))
            }
        })
    }

    fun login(it: User) {
        viewModelScope.launch(Dispatchers.IO) {
            ChannelManager.updateChatEventSyncSince(MossSDK.getTimestamp() * 1000)
            NostrClient.close()
            it.isLoginSuccess = true
            UserManager.saveCurrentUser(it)
            RelaySubscribeManager.addSelf(it)
            RelaySubscribeManager.subscribeInQueue(it)
            delay(300)
            _uiSharedState.emit(UiState.Success(it))
        }
    }

    fun cancelLogin() {
        LoginSyncRelayManager.cancelJob()
    }

    private fun deleted() {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Error(NostrError.DeletedAccountError()))
        }
    }
}