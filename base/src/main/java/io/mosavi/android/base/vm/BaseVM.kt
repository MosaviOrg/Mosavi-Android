package io.mosavi.android.base.vm

import androidx.lifecycle.ViewModel
import io.mosavi.android.sdk.model.UiState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

open class BaseVM<T> : ViewModel() {

    protected val _uiSharedState = MutableSharedFlow<UiState<T>>(1)

    val uiSharedState: SharedFlow<UiState<T>> = _uiSharedState


    protected val _uiState = MutableStateFlow<UiState<T>>(UiState.Default)

    val uiState: StateFlow<UiState<T>> = _uiState

}