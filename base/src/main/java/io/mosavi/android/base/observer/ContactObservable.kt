package io.mosavi.android.base.observer

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.util.UUID

object ContactObservable {

    fun updateFriendShipObservable(
        owner: LifecycleOwner,
        listener: NostrObservableResultListener,
    ) {
        val id = UUID.randomUUID().toString()
        MossNostrObservable.addLifecycleObserver(id, listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {}

            override fun onDestroy(owner: LifecycleOwner) {
                MossNostrObservable.removeLifecycleObserver(id)
            }
        })
    }

    fun updateUserMetadataExtraInfoObservable(
        owner: LifecycleOwner,
        listener: NostrObservableResultListener,
    ) {
        val id = UUID.randomUUID().toString()
        MossNostrObservable.addLifecycleObserver(id, listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {}

            override fun onDestroy(owner: LifecycleOwner) {
                MossNostrObservable.removeLifecycleObserver(id)
            }
        })
    }

}