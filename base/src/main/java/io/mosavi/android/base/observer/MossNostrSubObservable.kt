package io.mosavi.android.base.observer

import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Event
import java.util.concurrent.ConcurrentHashMap

object MossNostrSubObservable {

    private val results = ConcurrentHashMap<Pair<Int, String?>, NostrObservableResultListener>()

    internal fun addObserver(kind: Int, id: String?, listener: NostrObservableResultListener) {
        results.forEach {
            if (it.key.first == kind && it.key.second == id) {
                return
            }
        }
        results[Pair(kind, id)] = listener
    }

    internal fun removeObserver(kind: Int, id: String) {
        results.forEach { entry ->
            if (entry.key.first == kind && entry.key.second == id) {
                results.remove(entry.key)
            }
        }
    }

    internal fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event) {
        results.forEach { entry ->
            if (entry.key.first == event.kind) {
                entry.value.onSubscribeResult(relay, subscribeId, event)
            }
        }
    }

    fun onFailed(relay: Relay, msg: String, eventId: String?) {
        results.forEach { entry ->
            entry.value.onFailed(relay, msg, eventId)
        }
    }

    fun onOk(eventId: String) {
        results.forEach { entry ->
            entry.value.onOk(eventId)
        }
    }
}