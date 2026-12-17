package io.mosavi.android.toolkit.qr.vm

import android.content.Context
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.util.L
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.launch

class QRScanVM : BaseVM<ProcessCameraProvider>() {

    private var cameraProviderFuture: ListenableFuture<ProcessCameraProvider>? = null

    fun scan(context: Context) {
        try {
            val future = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture = future
            future.addListener(
                {
                    viewModelScope.launch {
                        try {
                            _uiSharedState.emit(UiState.Success(future.get()))
                        } catch (e: Exception) {
                            _uiSharedState.emit(UiState.Error(UiError("camera init error")))
                            L.e(e)
                        }
                    }
                }, ContextCompat.getMainExecutor(context)
            )
        } catch (e: Exception) {
            L.e(e)
        }
    }

    public override fun onCleared() {
        super.onCleared()
        cameraProviderFuture?.cancel(true)
    }

}