package io.mosavi.android.sdk.net.http

import io.mosavi.android.sdk.util.L
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.HttpUrl
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.ConcurrentHashMap

class DiagnosticsEventListener : EventListener() {

    private var map = ConcurrentHashMap<Int, Long>()

    override fun callStart(call: Call) {
        super.callStart(call)
        map[call.hashCode()] = System.currentTimeMillis()
        L.d("Diagnostics start ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun callFailed(call: Call, ioe: IOException) {
        super.callFailed(call, ioe)
        L.d("Diagnostics canceled ${call.hashCode()} ${call.request().url}  ${getDiff(call)}")
    }

    private fun getDiff(call: Call): Long {
        return System.currentTimeMillis() - map.getOrDefault(
            call.hashCode(),
            System.currentTimeMillis()
        )
    }

    override fun canceled(call: Call) {
        super.canceled(call)
        L.d("Diagnostics canceled ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?
    ) {
        super.connectEnd(call, inetSocketAddress, proxy, protocol)
        L.d("Diagnostics connectEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException
    ) {
        super.connectFailed(call, inetSocketAddress, proxy, protocol, ioe)
        L.d("Diagnostics connectFailed ${call.hashCode()} ${call.request().url} ${getDiff(call)} ${ioe.message}")
    }

    override fun connectStart(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy
    ) {
        super.connectStart(call, inetSocketAddress, proxy)
        L.d("Diagnostics connectStart ${call.hashCode()} ${call.request().url} ${getDiff(call)} ${inetSocketAddress.toString()}")
    }

    override fun connectionAcquired(call: Call, connection: Connection) {
        super.connectionAcquired(call, connection)
        L.d("Diagnostics connectionAcquired ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun connectionReleased(call: Call, connection: Connection) {
        super.connectionReleased(call, connection)
        L.d("Diagnostics connectionReleased ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun dnsEnd(
        call: Call,
        domainName: String,
        inetAddressList: List<@JvmSuppressWildcards InetAddress>
    ) {
        super.dnsEnd(call, domainName, inetAddressList)
        L.d(
            "Diagnostics dnsEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)} ${
                inetAddressList.joinToString(
                    " , "
                ) { it.toString() }
            }")
    }

    override fun dnsStart(call: Call, domainName: String) {
        super.dnsStart(call, domainName)
        L.d("Diagnostics dnsStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun requestBodyEnd(call: Call, byteCount: Long) {
        super.requestBodyEnd(call, byteCount)
        L.d("Diagnostics requestBodyEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun requestBodyStart(call: Call) {
        super.requestBodyStart(call)
        L.d("Diagnostics requestBodyStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun requestFailed(call: Call, ioe: IOException) {
        super.requestFailed(call, ioe)
        L.d("Diagnostics requestFailed ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun requestHeadersEnd(call: Call, request: Request) {
        super.requestHeadersEnd(call, request)
        L.d(
            "Diagnostics requestHeadersEnd ${call.hashCode()} ${request.header("Trace-Id")} ${call.request().url} ${
                getDiff(
                    call
                )
            }"
        )
    }

    override fun requestHeadersStart(call: Call) {
        super.requestHeadersStart(call)
        L.d("Diagnostics requestHeadersStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        super.responseBodyEnd(call, byteCount)
        L.d("Diagnostics responseBodyEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun responseBodyStart(call: Call) {
        super.responseBodyStart(call)
        L.d("Diagnostics responseBodyStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun responseFailed(call: Call, ioe: IOException) {
        super.responseFailed(call, ioe)
        L.d("Diagnostics responseFailed ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        super.responseHeadersEnd(call, response)
        L.d(
            "Diagnostics responseHeadersEnd ${call.hashCode()} ${response.request.header("Trace-Id")} ${call.request().url} ${
                getDiff(
                    call
                )
            }"
        )
    }

    override fun responseHeadersStart(call: Call) {
        super.responseHeadersStart(call)
        L.d(
            "Diagnostics responseHeadersStart ${call.hashCode()} ${call.request().url} ${
                getDiff(
                    call
                )
            }"
        )
    }

    override fun satisfactionFailure(call: Call, response: Response) {
        super.satisfactionFailure(call, response)
        L.d("Diagnostics satisfactionFailure ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        super.secureConnectEnd(call, handshake)
        L.d("Diagnostics secureConnectEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun secureConnectStart(call: Call) {
        super.secureConnectStart(call)
        L.d("Diagnostics secureConnectStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun cacheConditionalHit(call: Call, cachedResponse: Response) {
        super.cacheConditionalHit(call, cachedResponse)
        L.d("Diagnostics cacheConditionalHit ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun cacheHit(call: Call, response: Response) {
        super.cacheHit(call, response)
        L.d("Diagnostics cacheHit ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun cacheMiss(call: Call) {
        super.cacheMiss(call)
        L.d("Diagnostics cacheMiss ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun callEnd(call: Call) {
        super.callEnd(call)
        L.d("Diagnostics callEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun proxySelectEnd(
        call: Call,
        url: HttpUrl,
        proxies: List<@JvmSuppressWildcards Proxy>
    ) {
        super.proxySelectEnd(call, url, proxies)
        L.d("Diagnostics proxySelectEnd ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }

    override fun proxySelectStart(call: Call, url: HttpUrl) {
        super.proxySelectStart(call, url)
        L.d("Diagnostics proxySelectStart ${call.hashCode()} ${call.request().url} ${getDiff(call)}")
    }
}