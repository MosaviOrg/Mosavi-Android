package io.mosavi.android.sdk.repo.normal.callback

interface OperateCallback<T> {
    fun onCreate(data: T)
    fun onUpdate(data: T)
    fun onDelete(data: T)
}