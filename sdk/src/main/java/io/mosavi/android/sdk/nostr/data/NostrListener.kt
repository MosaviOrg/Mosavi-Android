package io.mosavi.android.sdk.nostr.data

import io.mosavi.android.sdk.nostr.model.Event

interface NostrListener {
    fun onOpen(relay: Relay, msg: String)
    fun onEvent(
        subscriptionId: SubId,
        event: Event,
        relay: Relay,
    )

    fun onNotice(relay: Relay, msg: String)

    /**
     * Business error, not a ws error
     */
    fun onError(relay: Relay, msg: String, throwable: Throwable? = null)

    fun onEOSE(relay: Relay, subscriptionId: SubId)
    fun onClosed(relay: Relay, subscriptionId: SubId, reason: String)
    fun onClose(relay: Relay, reason: String)

    /**
     * ws error
     * @param eventId null means the ws connection failed; non-null means the ws connected but received an error message
     */
    fun onFailure(relay: Relay, eventId: String?, msg: String?, throwable: Throwable? = null)
    fun onOk(relay: Relay, id: String, accepted: Boolean, msg: String)
    fun onAuth(relay: Relay, challengeString: String)
}
