package io.mosavi.android.base.observer

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.sdk.repo.normal.BaseRepo
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

/**
 * Operations where nostr interacts with the database should use the database operation observer, not the nostr operation observer directly
 */
object MossDBObservable {

    fun <T, R : OperateCallback<T>> addObservable(
        owner: LifecycleOwner,
        repo: BaseRepo<T, R>,
        observable: R,
    ) {
        val id = owner.hashCode().toString()
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
            }

            override fun onDestroy(owner: LifecycleOwner) {
                repo.observer.removeObserver(id)
            }
        })
        repo.observer.addObserver(id, observable)
    }
}