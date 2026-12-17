package io.mosavi.android.sdk.model.res

fun ApiResponse<*>.isSuccess(): Boolean {
    return code == 0
}


fun <T> ApiResponse<T>.fold(
    onSuccess: (T) -> Unit,
    onFailure: (Int, String) -> Unit
) {
    when {
        isSuccess() && data != null -> onSuccess(data!!)
        else -> onFailure(code, msg)
    }
}

fun <T> ApiResponse<T>.fold(): Any {
    return when {
        isSuccess() && data != null -> data!!
        else -> this
    }
}