package io.mosavi.android.base.observer

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.NostrListener
import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.data.subscriber.impl.MossSubscriber
import io.mosavi.android.sdk.nostr.model.Event
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles the results of all nostr subscriptions
 */

object MossNostrObservable {

    private val results = ConcurrentHashMap<String, NostrObservableResultListener>()

    private val lifecycleResults = ConcurrentHashMap<String, NostrObservableResultListener>()

    private val openListeners = ConcurrentHashMap<String, NostrOpenListener>()

    private val errorListeners = ConcurrentHashMap<String, NostrErrorListener>()

    private val nostrListener = object : NostrListener {

        override fun onOpen(relay: Relay, msg: String) {
            openListeners.forEach {
                it.value.onOpen(relay, msg)
            }
        }

        override fun onEvent(subscriptionId: SubId, event: Event, relay: Relay) {
            results.entries.forEach { entry ->
                entry.value.onSubscribeResult(relay, subscriptionId, event)
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onSubscribeResult(relay, subscriptionId, event)
            }
        }

        override fun onNotice(relay: Relay, msg: String) {
            results.entries.forEach { entry ->
                entry.value.onFailed(relay, msg, "")
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onFailed(relay, msg, "")
            }
        }

        override fun onError(relay: Relay, msg: String, throwable: Throwable?) {
            results.entries.forEach { entry ->
                entry.value.onFailed(relay, msg, "")
            }
            errorListeners.entries.forEach { entry ->
                entry.value.onFailed(relay, msg, "")
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onFailed(relay, msg, "")
            }
        }

        override fun onEOSE(relay: Relay, subscriptionId: SubId) {
            results.entries.forEach { entry ->
                entry.value.onEOSE(relay, subscriptionId)
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onEOSE(relay, subscriptionId)
            }
        }

        override fun onClosed(relay: Relay, subscriptionId: SubId, reason: String) {
            results.entries.forEach { entry ->
                entry.value.onFailed(relay, reason, "")
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onFailed(relay, reason, "")
            }
        }

        override fun onClose(relay: Relay, reason: String) {
            results.entries.forEach { entry ->
                entry.value.onFailed(relay, reason, "")
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onFailed(relay, reason, "")
            }
        }

        override fun onFailure(
            relay: Relay,
            eventId: String?,
            msg: String?,
            throwable: Throwable?,
        ) {
            results.entries.forEach { entry ->
                entry.value.onFailed(relay, msg ?: "", eventId)
            }
            errorListeners.entries.forEach { entry ->
                entry.value.onFailed(relay, msg ?: "", eventId)
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onFailed(relay, msg ?: "", eventId)
            }
        }

        override fun onOk(relay: Relay, id: String, accepted: Boolean, msg: String) {
            results.entries.forEach { entry ->
                entry.value.onOk(id)
            }
            lifecycleResults.entries.forEach { entry ->
                entry.value.onOk(id)
            }
        }

        override fun onAuth(relay: Relay, challengeString: String) {

        }
    }

    fun init() {
        NostrClient.addListener(nostrListener)
    }

    /**
     *
     * @param id subscription id; must be unique per subscription, UUID recommended
     */
    internal fun addObserver(id: String, listener: NostrObservableResultListener) {
        results[id] = listener
    }

    internal fun addLifecycleObserver(id: String, listener: NostrObservableResultListener) {
        lifecycleResults[id] = listener
    }

    internal fun addOnOpenListener(id: String, listener: NostrOpenListener) {
        openListeners[id] = listener
    }

    fun addOnErrorListener(id: String, listener: NostrErrorListener) {
        errorListeners[id] = listener
    }

    internal fun removeOnOpenListener(id: String) {
        openListeners.remove(id)
    }

    /**
     * @param id the id used when adding
     */
    internal fun removeObserver(id: String) {
        results.remove(id)
    }

    /**
     * Listener added via addLifecycleObserver
     * @param id the id used when adding
     */
    internal fun removeLifecycleObserver(id: String) {
        lifecycleResults.remove(id)
    }

    /**
     * Clears all listeners; use with care, usually only called on logout
     */
    fun clear() {
        lifecycleResults.clear()
        clearExceptLifecycle()
    }

    /**
     * Clears non-lifecycle listeners; lifecycle listeners are removed automatically when their lifecycle ends
     */
    fun clearExceptLifecycle() {
        results.clear()
        errorListeners.clear()
        openListeners.clear()
    }

    internal fun addObservable(
        owner: LifecycleOwner,
        pairs: List<Pair<Relay, SubId>>?,
    ) {
        CoroutineScope(Dispatchers.Main).launch {
            owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onCreate(owner: LifecycleOwner) {
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    MossSubscriber.unsubscribe(pairs)
                }
            })
        }
    }

    fun addNostrErrorListener(owner: LifecycleOwner, listener: NostrErrorListener) {
        val key = System.identityHashCode(owner).toString()
        errorListeners[key] = listener
        CoroutineScope(Dispatchers.Main).launch {
            owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onCreate(owner: LifecycleOwner) {
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    errorListeners.remove(key)
                }
            })
        }
    }

    fun addNostrOpenListener(owner: LifecycleOwner, listener: NostrOpenListener) {
        val key = System.identityHashCode(owner).toString()
        openListeners[key] = listener
        CoroutineScope(Dispatchers.Main).launch {
            owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onCreate(owner: LifecycleOwner) {
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    openListeners.remove(key)
                }
            })
        }
    }

}