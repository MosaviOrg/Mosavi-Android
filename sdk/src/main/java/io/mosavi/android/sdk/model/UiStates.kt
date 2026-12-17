package io.mosavi.android.sdk.model


sealed interface UiState<out T> {

    data object Default : UiState<Nothing>

    data class Loading(val l: UiLoading = UiLoading()) : UiState<Nothing>

    data class Success<T>(val data: T) : UiState<T>

    data class Error(val e: UiError) : UiState<Nothing>

}

data class UiLoading(
    var type: Int = 0, // 0 default loading, 1 custom loading
    val timestamp: Long = System.currentTimeMillis()
)


open class UiError(val code: Int, val message: String?) {
    private val timestamp: Long = System.currentTimeMillis()

    constructor(message: String?) : this(400, message)
}
