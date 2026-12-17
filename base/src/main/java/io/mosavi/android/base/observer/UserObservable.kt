package io.mosavi.android.base.observer

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.subscriber.impl.MossSubscriber
import io.mosavi.android.sdk.nostr.model.Event

/**
 * User info subscriptions
 */
object UserObservable {

    suspend fun subscribeMetaData(
        owner: LifecycleOwner,
        pubkey: String,
    ): List<Pair<Relay, SubId>>? {
        val p = MossSubscriber.subscribeFullProfile(pubkey)
        MossNostrObservable.addObservable(owner, p)
        return p
    }

    fun addMetaDataObservable(
        owner: LifecycleOwner,
        listener: NostrObservableResultListener,
    ) {
        val id = owner.hashCode().toString()
        val kind = Event.Kind.METADATA
        MossNostrSubObservable.addObserver(kind, id, listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
            }

            override fun onDestroy(owner: LifecycleOwner) {
                MossNostrSubObservable.removeObserver(kind, id)
            }
        })
    }

    fun addRelayMetaDataObservable(owner: LifecycleOwner, listener: NostrObservableResultListener) {
        val id = owner.hashCode().toString()
        MossNostrObservable.addObserver(id, listener)
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onCreate(owner: LifecycleOwner) {
            }

            override fun onDestroy(owner: LifecycleOwner) {
                MossNostrObservable.removeObserver(id)
            }
        })
    }
}