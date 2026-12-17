package io.mosavi.android.sdk.nostr.data

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.net.ws.WsModule
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.CopyOnWriteArrayList

internal class Client {

    private val stateLock = Any()

    @Volatile
    private var socketPair: Pair<Relay, WebSocket?>? = null
    private val subscriptions: ConcurrentLinkedDeque<SubInfo> = ConcurrentLinkedDeque()
    private val nostrListeners = CopyOnWriteArrayList<NostrListener>()

    @Volatile
    private var isConnected = false

    /**
     * Start time (ms) of "connection being established"; 0 means not establishing. addRelay sets it, and it is released when Client.subscribe registers
     * the first subscription, or by clear().
     *
     * onOpen does **not** release it: at cold start it measured ~1.2s from socket creation to subscription registration, and the handshake is only part of that.
     * A timestamp rather than a boolean gives this window a deadline; see CONNECT_SETUP_TIMEOUT_MS.
     * All reads and writes happen inside stateLock, so @Volatile isn't needed.
     */
    private var connectingSinceMs = 0L

    fun removeListener(listener: NostrListener) {
        nostrListeners.remove(listener)
    }

    fun addListener(listener: NostrListener) {
        nostrListeners.add(listener)
    }

    private var baseListener: WebSocketListener? = null

    private fun activeRelay(webSocket: WebSocket): Relay? = synchronized(stateLock) {
        socketPair?.takeIf { it.second === webSocket }?.first
    }

    private fun getWebSocketListener(): WebSocketListener = synchronized(stateLock) {
        baseListener?.let { return it }
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val relay = activeRelay(webSocket) ?: run {
                    L.i("onOpen ignored: stale socket ${webSocket.request().url}")
                    return
                }
                isConnected = true
                L.i("onOpen ${webSocket.request().url} $response")
                nostrListeners.forEach {
                    it.onOpen(
                        relay = relay, msg = response.message
                    )
                }
                WsResultManager.dispatchOpen()
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                super.onMessage(webSocket, bytes)
                L.d { "${webSocket.request().url} websocket received bytes : ${bytes.size} bytes" }
                EncryptUtils.aesDecryptNotBase64(
                    MossSDK.wsSessionKey.encoded,
                    bytes.toByteArray(), { err ->
                        L.e("aesDecryptNotBase64 failed ($err), cancel websocket ${webSocket.request().url}")
                        webSocket.cancel()
                    }
                )?.let {
                    onMessage(webSocket, it)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val relay = activeRelay(webSocket) ?: run {
                    L.i("onMessage ignored: stale socket ${webSocket.request().url}")
                    return
                }
                L.d { "${webSocket.request().url} websocket received: $text" }
                try {
                    if (text.startsWith("{")) {
                        WsResultManager.dispatchMessage(text)
                    } else {
                        val msg = text.fromJson<List<Any>>()
                        if (msg != null) {
                            when (val type = msg[0].toString()) {
                                "EVENT" -> {
                                    msg[2].toJson().fromJson<Event>()?.let { event ->
                                        if (event.hasValidIdAndSignature()) {
                                            nostrListeners.forEach { l ->
                                                l.onEvent(
                                                    subscriptionId = msg[1].toString(),
                                                    event = event,
                                                    relay = relay
                                                )
                                            }
                                        } else {
                                            nostrListeners.forEach { l ->
                                                L.e("Event has invalid id or signature %s", text)
                                                l.onError(
                                                    relay = relay,
                                                    msg = "Event has invalid id or signature"
                                                )
                                            }
                                        }
                                    }
                                }

                                "OK" -> {
                                    nostrListeners.forEach { l ->
                                        val eventId = msg[1].toString()
                                        val accepted = msg[2].toString().toBoolean()
                                        val reason = msg[3].toString()
                                        if (accepted) {
                                            l.onOk(
                                                relay = relay,
                                                id = eventId,
                                                accepted = true,
                                                msg = reason
                                            )
                                        } else {
                                            l.onFailure(relay, eventId, reason, null)
                                        }
                                    }
                                }

                                "NOTICE" -> {
                                    nostrListeners.forEach { l ->
                                        l.onNotice(
                                            relay = relay, msg = "onNotice: ${msg[1]}"
                                        )
                                    }
                                }

                                "EOSE" -> {
                                    nostrListeners.forEach { l ->
                                        l.onEOSE(
                                            relay = relay, subscriptionId = msg[1].toString()
                                        )
                                    }
                                }

                                "CLOSED" -> {
                                    nostrListeners.forEach { l ->
                                        l.onClosed(
                                            relay = relay,
                                            subscriptionId = msg[1].toString(),
                                            reason = msg[2].toString()
                                        )
                                    }
                                }

                                "AUTH" -> {
                                    nostrListeners.forEach { l ->
                                        l.onAuth(
                                            relay = relay,
                                            challengeString = msg[1].toString(),
                                        )
                                    }
                                }

                                else -> {
                                    nostrListeners.forEach { l ->
                                        l.onError(
                                            relay = relay, msg = "Unknown type $type. Msg was $text"
                                        )
                                    }
                                }
                            }
                        }
                    }
                } catch (t: Throwable) {
                    L.e(t)
                    nostrListeners.forEach {
                        it.onError(
                            relay = relay, msg = "Problem with $text", throwable = t
                        )
                    }
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                L.e("onFailure: ${webSocket.request().url} ${response?.toString()} ${t.stackTraceToString()}")
                val relay = activeRelay(webSocket) ?: run {
                    L.i("onFailure ignored: stale socket ${webSocket.request().url}")
                    return
                }
                MossSDK.generateWsSessionKey()
                subscriptions.forEach {
                    it.isFailure = true
                }
                nostrListeners.forEach {
                    it.onFailure(
                        relay = relay, null, msg = response?.message, throwable = t
                    )
                }
                clear(resetListener = true)
                WsResultManager.dispatchFailed(t)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                super.onClosed(webSocket, code, reason)
                L.i("${webSocket.request().url} $code $reason")
                val relay = activeRelay(webSocket) ?: run {
                    L.w("onClosed ignored: stale socket ${webSocket.request().url}")
                    return
                }
                nostrListeners.forEach { it.onClose(relay = relay, reason = reason) }
                clear(resetListener = false)
                WsResultManager.dispatchClosed()
            }
        }
        baseListener = listener
        return listener
    }

    fun subscribe(filters: List<Filter>, relay: Relay, subId: String) {
        if (filters.isEmpty()) return
        addRelays(urls = listOf(relay))
        val request = createSubscriptionRequest(subId, filters)
        val socket = synchronized(stateLock) {
            val exists = subscriptions.any { it.subId == subId && it.relay == relay }
            if (!exists) {
                subscriptions.add(SubInfo(relay = relay, subId = subId, filters = filters))
            }
            // Once the subscription is registered the connection is considered established; release the "establishing" lock
            connectingSinceMs = 0L
            L.i("Subscribe in $relay: $request subscriptions:${subscriptions.count()}")
            socketPair?.second
        }
        if (socket == null) {
            L.w("Failed to sub ${filters.size} filters. Relay $relay is not registered")
            return
        }
        send(request)
    }

    private fun createSubscriptionRequest(
        subscriptionId: String,
        filters: List<Filter>,
    ): String {
        return """["REQ","$subscriptionId",${filters.joinToString(",") { it.toJson() }}]"""
    }

    fun unsubscribe(subscriptionId: String) {
        subscriptions.removeIf {
            if (it.subId == subscriptionId) {
                val close = """["CLOSE","$subscriptionId"]"""
                L.i(close)
                send(close)
                return@removeIf true
            } else {
                return@removeIf false
            }
        }
        L.i("Unsubscribes subscriptions:${subscriptions.count()}")
    }

    fun publishToRelays(event: Event, relays: Collection<String>? = null) {
        relays?.let { addRelays(it) }
        val request = """["EVENT",${event.toJson()}]"""
        send(request)
    }

    fun publishEvents(events: List<Event>, relays: Collection<String>? = null) {
        relays?.let { addRelays(it) }
        val request = """["EVENTS",${events.toJson()}]"""
        send(request)
    }

    fun send(text: String): Boolean = synchronized(stateLock) {
        val key = MossSDK.wsSessionKey
        val content = EncryptUtils.aesEncryptNotBase64(
            key,
            key.encoded.copyOfRange(0, 16),
            text
        )
        val result = socketPair?.second?.send(content.toByteString()) == true
        L.d { "Send raw message result $result : $text" }
        result
    }

    private fun addRelays(urls: Collection<String>) = synchronized(stateLock) {
        urls.forEach { addRelay(it) }
    }

    private fun addRelay(url: Relay) = synchronized(stateLock) {
        L.i("Add relay $url ${socketPair.hashCode()}")
        if (socketPair?.first == url) {
            return@synchronized
        }
        socketPair?.first?.let { currentRelay ->
            L.i("Add relay replace: $currentRelay -> $url")
            clear(resetListener = false)
        }
        L.i("Add relay $url")
        socketPair = Pair(url, null)
        L.i("socket is null $url ${socketPair.hashCode()}")
        connectingSinceMs = System.currentTimeMillis()
        val socket = WsModule.connect(url, getWebSocketListener())
        socketPair = Pair(url, socket)
        L.i("socket is $url ${socketPair.hashCode()}")
    }

    private fun clear(resetListener: Boolean = true) = synchronized(stateLock) {
        L.i("clear socket and subscriptions (resetListener=$resetListener)")
        isConnected = false
        connectingSinceMs = 0L
        socketPair?.second?.close(WS_NORMAL_CLOSURE, WS_NORMAL_CLOSURE_REASON)
        socketPair = null
        clearSubscriptions()
        if (resetListener) baseListener = null
    }

    fun clearSubscriptions() {
        subscriptions.clear()
    }

    fun close() = synchronized(stateLock) {
        L.i("active websocket close")
        clear()
    }

    fun getAllSubscriptions(): ConcurrentLinkedDeque<SubInfo> {
        return subscriptions
    }

    fun isAlive(): Boolean {
        probeAlive()
        L.d { "websocket isAlive: $isConnected ${subscriptions.count()}" }
        return isConnected && subscriptions.isNotEmpty()
    }

    private fun probeAlive() = synchronized(stateLock) {
        isConnected = send("[\"CLOSE\",\"-\"]")
    }

    /** Close used only by the reconnect path; doesn't tear down while establishing. See NostrClient.closeUnlessConnecting for semantics. */
    fun closeUnlessConnecting(): Boolean = synchronized(stateLock) {
        val since = connectingSinceMs
        if (since != 0L && System.currentTimeMillis() - since < CONNECT_SETUP_TIMEOUT_MS) {
            return@synchronized false
        }
        clear()
        true
    }

    companion object {
        private const val WS_NORMAL_CLOSURE = 1000
        private const val WS_NORMAL_CLOSURE_REASON = "Normal closure"

        /**
         * Deadline for the establishing window; beyond it the connection is considered stuck and reconnect may tear it down.
         *
         * The subscription watchdog on the base side reuses the same value (exposed via NostrClient) instead of defining its own.
         * The watchdog counts from onOpen and this deadline from addRelay, so when the watchdog fires this deadline has always expired.
         */
        internal const val CONNECT_SETUP_TIMEOUT_MS = 3000L
    }

}

data class SubInfo(
    val relay: Relay,
    val subId: SubId,
    val filters: List<Filter>,
    var isFailure: Boolean = false,
)
