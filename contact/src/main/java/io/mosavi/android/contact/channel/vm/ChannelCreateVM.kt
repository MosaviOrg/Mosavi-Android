package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.ChannelMetadataReq
import io.mosavi.android.sdk.model.req.CreateChannelRequest
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.req.UpdateChannelRequest
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import com.hjq.toast.Toaster
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.io.File

class ChannelCreateVM : BaseVM<String>() {

    private val _uiAvatarSharedState = MutableSharedFlow<UiState<String>>(1)

    val uiAvatarSharedState: SharedFlow<UiState<String>> = _uiAvatarSharedState

    fun uploadAvatar(path: String) {
        viewModelScope.launch {
            _uiAvatarSharedState.emit(UiState.Loading())
            val file = File(path)
            if (!FileUtils.canRead(file)) return@launch
            file.upload(
                fileUseType = FilePurpose.AVATAR
            ).observeStatus(onSuccess = {
                it.data.filePath?.let { fp ->
                    _uiAvatarSharedState.emit(
                        UiState.Success(FileProxyUtils.getChunkedRemoteFileUrl(fp))
                    )
                } ?: run {
                    _uiAvatarSharedState.emit(UiState.Error(ApiError.NetworkError()))
                }
            }, onFailed = {
                _uiAvatarSharedState.emit(UiState.Error(UiError(it.code, it.message)))
            })
        }
    }

    fun createChannel(name: String, avatar: String?, description: String?) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelManager.createChannel(
                req = CreateChannelRequest(
                    metadata = ChannelMetadataReq(
                        name = name,
                        avatar = avatar,
                        description = description
                    ),
                ),
                onSuccess = { id ->
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Success(id))
                    }
                },
                onError = {
                    Toaster.show(it.message)
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Error(it))
                    }
                }
            )
        }
    }

    fun getChannelMetadata(channelId: String): ChannelMetadata? {
        return ChannelMetadataRepo.instance.query(channelId)
    }

    /** Whether the current user is the channel owner or an admin. Accesses WCDB synchronously; the caller must run it off the main thread. */
    fun canEditChannel(channelId: String?): Boolean {
        if (channelId.isNullOrEmpty()) return false
        val role = ChannelMemberRepo.instance.query(
            channelId,
            UserManager.getCurrentUserProfile()?.pubkey ?: ""
        )?.role
        return ChannelMemberRole.convert(role).isManager
    }

    fun modifyChannel(channelId: String, name: String, avatar: String?, description: String?) {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelManager.updateChannelMetadata(
                channelId = channelId,
                req = UpdateChannelRequest(
                    name = name,
                    avatar = avatar,
                    description = description
                ),
                errorCb = {
                    Toaster.show(it.message)
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Error(it))
                    }
                },
                successCb = {
                    viewModelScope.launch {
                        _uiSharedState.emit(UiState.Success(channelId))
                    }
                }
            )
        }
    }

}
