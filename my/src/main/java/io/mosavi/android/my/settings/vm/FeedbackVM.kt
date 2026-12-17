package io.mosavi.android.my.settings.vm

import android.util.Base64
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.util.FileProxyUtils
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.media_preview.uploader.fold
import io.mosavi.android.media_preview.uploader.uploadSilently
import io.mosavi.android.my.net.MyRepository
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.Feedback
import io.mosavi.android.sdk.model.req.FilePurpose
import io.mosavi.android.sdk.util.L
import com.luck.picture.lib.entity.LocalMedia
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.io.File

class FeedbackVM : BaseVM<Boolean>() {

    var localMedia: LocalMedia? = null

    fun uploadFile(media: LocalMedia?, success: () -> Unit) {
        media ?: return
        localMedia = media
        val file = File(media.realPath)
        viewModelScope.launch {
            if (!FileUtils.canRead(file)) {
                return@launch
            }
            _uiSharedState.emit(UiState.Loading())
            file.uploadSilently(FilePurpose.AVATAR).catch { e ->
                // Cancellation exceptions must be rethrown so they aren't shown as network errors and don't disrupt the normal lifecycle
                if (e is CancellationException) throw e
                // Fallback for other upstream exceptions: clear the local path and show an error
                localMedia?.path = null
                _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
            }.collect { status ->
                status.fold(
                    onSuccess = {
                        val filePath = it.data.filePath
                        if (filePath.isNullOrEmpty()) {
                            // Uploaded but no filePath: treat as failure, to avoid backfilling the local path and sending it to the backend by mistake
                            localMedia?.path = null
                            _uiSharedState.emit(UiState.Error(ApiError.NetworkError()))
                        } else {
                            localMedia?.path = FileProxyUtils.getChunkedRemoteFileUrl(filePath)
                            success.invoke()
                        }
                    },
                    onFailed = {
                        // Also clear the local path on failure so a leftover isn't sent to the backend by mistake
                        localMedia?.path = null
                        _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
                    },
                    onCancelled = {
                        // On cancellation clear the local path and exit loading, so a leftover local path isn't sent by mistake
                        localMedia?.path = null
                        _uiSharedState.emit(UiState.Default)
                    },
                )
            }
        }
    }

    fun sendFeedback(input: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val mediaUrls = mutableListOf<String>()
            localMedia?.let { lm ->
                lm.path?.let { p ->
                    mediaUrls.add(
                        Base64.encodeToString(
                            p.encodeToByteArray(), Base64.DEFAULT
                        )
                    )
                }
            }

            val feedback = Feedback(input, mediaUrls)
            feedback(feedback)
        }
    }

    private suspend fun feedback(feedback: Feedback) {
        L.i("Feedback feedback start!")
        MyRepository.postFeedback(feedback).catchApiHttpException {
            L.i("Feedback feedback catchApiHttpException message: ${it.message}")
            _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
        }.collect {
            L.i("Feedback feedback succeed!")
            _uiSharedState.emit(UiState.Success(true))
        }
    }

    fun clearImageUrl() {
        localMedia = null
    }
}
