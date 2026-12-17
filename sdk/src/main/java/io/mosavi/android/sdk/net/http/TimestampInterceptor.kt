package io.mosavi.android.sdk.net.http

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import io.mosavi.android.sdk.util.TimeUtils.TimestampHolder
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Fetches the server time before the first request and updates the local timestamp;
 * the gateway checks the time window via the Timestamp header; on 408 we only re-sync time without resending, and this 408 is returned as is.
 */
class TimestampInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        if (TimestampHolder.interval == null) {
            L.i("HeaderInterceptor timestamp")
            syncServerTime(chain)
        }
        val response = proceed(chain)
        if (response.code != 408) return response
        // On 408 only re-sync time, don't resend: resending could submit non-idempotent requests twice; later requests are signed with the new time
        L.i("TimestampInterceptor 408, resync timestamp")
        // A new request can't be sent on the same call while the previous response is open, so buffer the body before closing
        val body = response.peekBody(Long.MAX_VALUE)
        response.close()
        syncServerTime(chain)
        return response.newBuilder().body(body).build()
    }

    private fun syncServerTime(chain: Interceptor.Chain) {
        val request =
            chain.request().newBuilder().url(MossSDK.BASE_URL + "/v1/timestamp").get().build()
        val response = chain.proceed(request)
        TimeUtils.saveServerTime(response)
        response.close()
    }

    private fun proceed(chain: Interceptor.Chain): Response {
        return try {
            chain.proceed(chain.request())
        } catch (e: Exception) {
            L.e(e.toString())
            throw e
        }
    }
}
