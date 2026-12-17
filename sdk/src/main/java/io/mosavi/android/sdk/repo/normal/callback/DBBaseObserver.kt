package io.mosavi.android.sdk.repo.normal.callback

import java.util.concurrent.ConcurrentHashMap

abstract class DBBaseObserver<T, R : OperateCallback<T>> : OperateCallback<T> {

    protected val observers = ConcurrentHashMap<String, R>()

    fun addObserver(requiredId: String, callback: R) {
        observers[requiredId] = callback
    }

    fun removeObserver(requiredId: String) {
        observers.remove(requiredId)
    }

    override fun onCreate(data: T) {
        observers.forEach { it.value.onCreate(data) }
    }

    override fun onUpdate(data: T) {
        observers.forEach { it.value.onUpdate(data) }
    }

    override fun onDelete(data: T) {
        observers.forEach { it.value.onDelete(data) }
    }

}