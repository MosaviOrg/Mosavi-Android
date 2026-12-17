package io.mosavi.android.login.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.login.data.LoginRepository
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File


class RegisterVM : BaseVM<User>() {

    fun register(user: User, filePath: String?) {
        user.createdAt = MossSDK.getTimestamp()
        MossSDK.setKeys(user.pubkey, user.secretKey)
        val keys = Keys(user.pubkey, user.secretKey)
        viewModelScope.launch {
            if (filePath?.isNotEmpty() == true) {
                uploadAvatar(filePath, {
                    _uiState.update { UiState.Error(ApiError.NetworkError()) }
                }, { url ->
                    user.picture = url
                    register(user, keys)
                })
            } else {
                register(user, keys)
            }
        }
    }

    private fun register(
        user: User,
        keys: Keys
    ) {
        val event = Event.createMetadataEvent(
            metadata = user.getAccountMetadata(),
            keys = keys,
        )
        viewModelScope.launch {
            // The profile request body is encrypted with the bot public key, which a fresh install
            // only has once the server provides it
            if (MossSDK.getBotKey().isEmpty()) {
                BotRepository.getBotProfile().catchApiHttpException { error ->
                    L.e(error)
                }.firstOrNull()?.let { bot ->
                    MossSDK.setBotKey(bot.nostrPubkey)
                }
            }
            LoginRepository.createMyProfile(event).catchApiHttpException { error ->
                L.e(error)
                _uiState.update { UiState.Error(ApiError.NetworkError()) }
            }.collect {
                DBOperatorManager.saveUserMetadata(event)
                // registerUser reporting doesn't depend on the page lifecycle; to make sure it reaches the server, use the global scope
                MossSDK.appScope.launch {
                    LoginRepository.registerUser().catchApiHttpException { error ->
                        L.e(error)
                    }.collect {
                    }
                }
                _uiState.update { UiState.Success(user) }
            }
        }
    }

    fun uploadAvatar(filePath: String?, onFailure: () -> Unit, onFinished: (String) -> Unit) {
        viewModelScope.launch {
            if (!filePath.isNullOrEmpty()) {
                val file = File(filePath)
                if (!FileUtils.canRead(file)) {
                    onFailure.invoke()
                    return@launch
                }
                file.upload(fileUseType = FilePurpose.AVATAR).observeStatus(
                    onSuccess = {
                        it.data.filePath?.let { fp ->
                            val avatarUrl = FileProxyUtils.getChunkedRemoteFileUrl(fp)
                            onFinished.invoke(avatarUrl)
                        } ?: run {
                            onFailure.invoke()
                        }
                    },
                    onFailed = {
                        onFailure.invoke()
                    }
                )
            }
        }
    }

}
