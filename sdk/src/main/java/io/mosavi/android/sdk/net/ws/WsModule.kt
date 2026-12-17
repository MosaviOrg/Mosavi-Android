package io.mosavi.android.sdk.net.ws

import io.mosavi.android.sdk.net.http.HttpModule
import io.mosavi.android.sdk.nostr.data.Relay
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit


object WsModule {

    /**
     * Client ping interval. On a half-open connection (packets silently dropped after NAT expiry), send only enqueues and always returns true, and OkHttp sets
     * no read timeout for WebSocket, so without pings onFailure only fires after TCP retransmission gives up (over ten minutes); with pings, a missing pong before
     * the next ping counts as failure, triggering the existing reconnect and onOpen catch-up. 45s balances detection latency against background radio wakeups.
     */
    private const val PING_INTERVAL_SECONDS = 45L

    fun connect(url: String, listener: WebSocketListener): WebSocket {
        val request = Request.Builder().url(url.trim()).build()
        return HttpModule.getEncryptOkHttpClient().newBuilder()
            .pingInterval(PING_INTERVAL_SECONDS, TimeUnit.SECONDS)
            .build()
            .newWebSocket(request, listener)
    }

    fun connectBySpeedTest(relay: String, callback: (Relay, Boolean, Long) -> Unit) {
        val tsStart = System.currentTimeMillis()
        var isOpened = false
        connect(relay, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                isOpened = true
                callback(relay, true, System.currentTimeMillis() - tsStart)
                webSocket.close(0, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                super.onClosed(webSocket, code, reason)
                if (!isOpened) {
                    callback(relay, false, System.currentTimeMillis() - tsStart)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                super.onFailure(webSocket, t, response)
                if (!isOpened) {
                    callback(relay, false, System.currentTimeMillis() - tsStart)
                }
            }
        })
    }
}
