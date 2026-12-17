package io.mosavi.android.base.observer

import io.mosavi.android.sdk.nostr.data.Relay
import io.mosavi.android.sdk.nostr.data.SubId
import io.mosavi.android.sdk.nostr.model.Event

interface NostrObservableResultListener : NostrErrorListener {
    /**
     * @param eventId the subscribed eventId
     */
    fun onOk(eventId: String)

    /**
     * @param relay the subscribed relay
     * @param subscribeId after getting a result, check that subscribeId matches your own subscription
     * @param event the subscription event
     */
    fun onSubscribeResult(relay: Relay, subscribeId: SubId, event: Event)

    /**
     * @param relay the subscribed relay
     * @param subscribeId after getting a result, check that subscribeId matches your own subscription
     */
    fun onEOSE(relay: Relay, subscribeId: SubId)
}

interface NostrErrorListener {
    /**
     * @param relay the subscribed relay
     * @param msg the subscription failure message
     * @param eventId the subscribed eventId; null on network errors
     */
    fun onFailed(relay: Relay, msg: String, eventId: String? = null)
}

interface NostrOpenListener {
    fun onOpen(relay: Relay, msg: String)
}