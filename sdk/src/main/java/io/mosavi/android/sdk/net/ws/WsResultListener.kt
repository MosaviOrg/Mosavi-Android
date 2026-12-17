package io.mosavi.android.sdk.net.ws

interface WsResultListener {

    fun onOpen() {}

    fun onClosed() {}

    fun onFailed(t: Throwable) {}

    fun onMessage(message: String)

}