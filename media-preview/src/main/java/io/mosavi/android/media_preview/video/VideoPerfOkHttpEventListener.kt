package io.mosavi.android.media_preview.video

import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

/**
 * OkHttp EventListener that timestamps the fine-grained phases of encrypted video network requests, to locate the root cause of slow first frames.
 *
 * Each HTTP call produces a set of marks:
 *   http_call_start → http_dns_* → http_connect_* → http_secure_connect_* →
 *   http_conn_acquired → http_request_sent → http_response_headers_* → http_call_end
 *
 * Every mark carries `elapsedInCall`, the cumulative milliseconds since callStart for this call.
 * Comparing the elapsedInCall difference between adjacent marks shows which phase took the longest:
 *   - dns_start → dns_end: DNS resolution
 *   - connect_start → connect_end: total TCP + TLS handshake time
 *   - secure_connect_start → secure_connect_end: TLS handshake time alone
 *   - request_sent → response_headers_start: server first-byte latency (TTFB)
 *   - response_headers_start → response_headers_end: response header transfer
 *
 * Note: a CacheDataSource hit doesn't trigger an underlying OkHttp call, so nothing is marked here.
 */
internal class VideoPerfOkHttpEventListener(
    private val tag: String,
) : EventListener() {

    @Volatile
    private var callStartNs: Long = 0L

    private fun elapsed(): Long = (System.nanoTime() - callStartNs) / 1_000_000

    override fun callStart(call: Call) {
        callStartNs = System.nanoTime()
        VideoPerfTrace.markWith("http_call_start", "tag=$tag")
    }

    override fun dnsStart(call: Call, domainName: String) {
        VideoPerfTrace.markWith(
            "http_dns_start",
            "tag=$tag host=$domainName elapsedInCall=${elapsed()}",
        )
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
        VideoPerfTrace.markWith(
            "http_dns_end",
            "tag=$tag host=$domainName addresses=${inetAddressList.size} elapsedInCall=${elapsed()}",
        )
    }

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        VideoPerfTrace.markWith(
            "http_connect_start",
            "tag=$tag addr=$inetSocketAddress elapsedInCall=${elapsed()}",
        )
    }

    override fun secureConnectStart(call: Call) {
        VideoPerfTrace.markWith("http_secure_connect_start", "tag=$tag elapsedInCall=${elapsed()}")
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        VideoPerfTrace.markWith(
            "http_secure_connect_end",
            "tag=$tag tls=${handshake?.tlsVersion} elapsedInCall=${elapsed()}",
        )
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
    ) {
        VideoPerfTrace.markWith(
            "http_connect_end",
            "tag=$tag protocol=$protocol elapsedInCall=${elapsed()}",
        )
    }

    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException,
    ) {
        VideoPerfTrace.markWith(
            "http_connect_failed",
            "tag=$tag error=${ioe.javaClass.simpleName} elapsedInCall=${elapsed()}",
        )
    }

    override fun connectionAcquired(call: Call, connection: Connection) {
        VideoPerfTrace.markWith(
            "http_conn_acquired",
            "tag=$tag protocol=${connection.protocol()} elapsedInCall=${elapsed()}",
        )
    }

    override fun requestHeadersEnd(call: Call, request: Request) {
        VideoPerfTrace.markWith(
            "http_request_sent",
            "tag=$tag range=${request.header("Range") ?: "none"} elapsedInCall=${elapsed()}",
        )
    }

    override fun responseHeadersStart(call: Call) {
        VideoPerfTrace.markWith(
            "http_response_headers_start",
            "tag=$tag elapsedInCall=${elapsed()}",
        )
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        VideoPerfTrace.markWith(
            "http_response_headers_end",
            "tag=$tag code=${response.code} elapsedInCall=${elapsed()}",
        )
    }

    override fun callEnd(call: Call) {
        VideoPerfTrace.markWith("http_call_end", "tag=$tag elapsedInCall=${elapsed()}")
    }

    override fun callFailed(call: Call, ioe: IOException) {
        VideoPerfTrace.markWith(
            "http_call_failed",
            "tag=$tag error=${ioe.javaClass.simpleName} elapsedInCall=${elapsed()}",
        )
    }
}
