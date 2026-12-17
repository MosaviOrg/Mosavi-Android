package io.mosavi.android.base.net

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.net.http.DeviceManager
import io.mosavi.android.sdk.nostr.data.utils.Md5Utils
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.Keys
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import fr.acinq.secp256k1.Hex
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * API request signing interceptor, injected into the :sdk OkHttp chain through MossPlatformDelegate.signInterceptor().
 * 1. Replaces the User-Agent
 * 2. Signs the request with the account key (Timestamp / Pubkey / Sign headers)
 */
class HeaderInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var request: Request? = null
        val oldRequest = chain.request()
        val key = resolveRequestKeys(oldRequest.url)
        try {
            val requestBuilder = oldRequest.newBuilder().removeHeader("User-Agent").addHeader(
                "User-Agent", UserAgent.getUA()
            )
            var path = oldRequest.url.encodedPath
            if (key != null) {
                val httpMethod = oldRequest.method.uppercase()
                val pubkey = key.pubkey
                val timestamp = MossSDK.getTimestamp()
                oldRequest.url.encodedQuery?.let {
                    path = "$path?$it"
                }
                var data = "{}"
                oldRequest.body?.let {
                    val buffer = Buffer()
                    it.writeTo(buffer)
                    val content = buffer.readString(StandardCharsets.UTF_8)
                    val contentType = it.contentType()?.toString()
                    if ((contentType?.lowercase()?.contains("application/json") == true
                                || contentType?.lowercase()?.contains("text/plain") == true)
                        && content.isNotEmpty()
                    ) {
                        data = content
                    }
                }
                val token = MossSDK.apiToken
                val message =
                    "Data=$data&Method=$httpMethod&Path=$path&Pubkey=$pubkey&Timestamp=$timestamp&Token=$token"
                val md5Hash = Md5Utils.digest(message.toByteArray(Charsets.UTF_8))
                val sha256Hash = Sha256Utils.digest(
                    URLEncoder.encode(md5Hash.toHexString(), "UTF-8").toByteArray()
                )
                val sign = SchnorrUtils.sign(sha256Hash, Hex.decode(key.privkey))
                requestBuilder.addHeader("Timestamp", timestamp.toString())
                    .addHeader("Pubkey", pubkey).addHeader("Sign", sign.toHexString())
                    .addHeader("Device-ID", DeviceManager.getDeviceId().toString())
            }
            val traceId = UUID.randomUUID().toString()
            requestBuilder.addHeader("Trace-Id", traceId)
                .addHeader("Root-Trace-Id", ROOT_TRACE_ID)
            L.i("http request: $path traceId: $traceId")
            request = requestBuilder.build()
        } catch (e: Exception) {
            L.e(e.toString())
        }
        return if (request != null) {
            chain.proceed(request)
        } else {
            chain.proceed(chain.request())
        }
    }
}

private val ROOT_TRACE_ID = UUID.randomUUID().toString()

/**
 * Keys used to sign the current request.
 * When not logged in (MossSDK.keys is null), the version check and lease/lookup endpoints fall back to the group keys;
 * other endpoints return null. The server guarantees no other endpoint will reuse these two paths.
 * Path segments are matched exactly so external requests whose path merely contains the same substring are not signed with the group key.
 */
internal fun resolveRequestKeys(url: HttpUrl): Keys? {
    MossSDK.keys?.let { return it }
    val segments = url.encodedPathSegments
    val isFallbackPath = segments.contains("version_update") ||
            segments.zipWithNext().any { it == "lease" to "lookup" }
    return if (isFallbackPath) Keys(MossSDK.groupPubKey, MossSDK.groupPrivateKey) else null
}
