package io.mosavi.android.media_preview.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.media_preview.uploader.observeStatus
import io.mosavi.android.media_preview.uploader.upload
import io.mosavi.android.sdk.model.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

class AvatarPreviewVM : BaseVM<FileUploadRes>() {

    protected val _fileProgressState = MutableStateFlow<UiState<Long>>(UiState.Default)

    val fileProgressState: StateFlow<UiState<Long>> = _fileProgressState

    fun uploadFile(file: File) {
        viewModelScope.launch {
            if (!FileUtils.canRead(file)) {
                return@launch
            }
            _uiSharedState.emit(UiState.Loading())

            file.upload(fileUseType = FilePurpose.AVATAR).observeStatus(
                onSuccess = {
                    it.data.filePath?.let { fp ->
                        it.data.filePath = FileProxyUtils.getChunkedRemoteFileUrl(fp)
                        FileCacheManager.writeFileMap(it.data.filePath ?: "", file.path)
                        _uiSharedState.emit(UiState.Success(it.data))
                    } ?: run {
                        _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
                    }
                },
                onFailed = {
                    _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
                }
            )
        }
    }
}
