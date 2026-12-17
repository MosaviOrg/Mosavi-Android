package io.mosavi.android.sdk.nostr.data

import io.mosavi.android.sdk.net.ws.WsResultListener
import java.util.concurrent.CopyOnWriteArrayList

object WsResultManager {

    private val listeners = CopyOnWriteArrayList<WsResultListener>()

    fun addListener(listener: WsResultListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: WsResultListener) {
        listeners.remove(listener)
    }

    fun dispatchMessage(message: String) {
        listeners.forEach {
            it.onMessage(message)
        }
    }

    fun dispatchOpen() {
        listeners.forEach { it.onOpen() }
    }

    fun dispatchFailed(t: Throwable) {
        listeners.forEach { it.onFailed(t) }
    }

    fun dispatchClosed() {
        listeners.forEach { it.onClosed() }
    }

}