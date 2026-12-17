package io.mosavi.android.sdk.net.http

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.net.http.convert.MoshiConverterFactory
import io.mosavi.android.sdk.net.http.convert.SortKotlinJsonAdapterFactory
import io.mosavi.android.sdk.util.L
import com.squareup.moshi.Moshi
import com.squareup.moshi.adapters.Rfc3339DateJsonAdapter
import okhttp3.Dns
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object HttpModule {

    private var innerClient: OkHttpClient? = null
    private var innerEncryptClient: OkHttpClient? = null
    private var retrofits = ConcurrentHashMap<String, Retrofit>()
    private val moshiBuild: Moshi =
        Moshi.Builder().add(Date::class.java, Rfc3339DateJsonAdapter().nullSafe())
            .add(SortKotlinJsonAdapterFactory()).build()
    private var profileRetrofit: Retrofit? = null

    private const val DEBUG_IS_DIAGNOSTICS = "debug_is_network_diagnostics"
    fun isDiagnosticsApi(): Boolean {
        return MossKV.getNormalKV().getBoolean(DEBUG_IS_DIAGNOSTICS, false)
    }

    /**
     * For testing only
     */
    fun isDiagnosticsApi(isDiagnosticsApi: Boolean) {
        MossKV.getNormalKV().putBoolean(DEBUG_IS_DIAGNOSTICS, isDiagnosticsApi)
    }

    fun getRetrofit(baseUrl: String): Retrofit {
        return retrofits[baseUrl] ?: synchronized(this) {
            retrofits[baseUrl] ?: createRetrofit(baseUrl)
        }
    }

    private fun createRetrofit(baseUrl: String): Retrofit {
        val r = Retrofit.Builder().baseUrl(baseUrl).addConverterFactory(
            MoshiConverterFactory.create(
                moshiBuild
            )
        ).client(getEncryptOkHttpClient()).build()
        retrofits[baseUrl] = r
        return r
    }

    fun getProfileRetrofit(baseUrl: String): Retrofit {
        return profileRetrofit ?: synchronized(this) {
            if (profileRetrofit == null) {
                profileRetrofit = createProfileRetrofit(baseUrl)
            }
            profileRetrofit!!
        }
    }

    private fun createProfileRetrofit(baseUrl: String): Retrofit {
        return Retrofit.Builder().baseUrl(baseUrl).addConverterFactory(
            MoshiConverterFactory.create(
                moshiBuild
            )
        ).client(getEncryptOkHttpClient()).build()
    }

    @Synchronized
    fun getOkHttpClient(): OkHttpClient {
        if (innerClient == null) {
            innerClient = client()
        }
        return innerClient!!
    }

    /**
     * Client dedicated to file / media downloads
     * Avoids buffering the whole response body into an okio Buffer, which causes OOM (large video/file downloads).
     */
    @Synchronized
    fun getFileClient(): OkHttpClient {
        return getOkHttpClient()
    }

    @Synchronized
    fun getEncryptOkHttpClient(): OkHttpClient {
        if (innerEncryptClient == null) {
            innerEncryptClient = client(withEncrypt = true)
        }
        return innerEncryptClient!!
    }

    private fun client(withEncrypt: Boolean = false): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .dns { hostname -> // Prefer IPv4
                val all = Dns.SYSTEM.lookup(hostname)
                val ipv4 = all.filterIsInstance<Inet4Address>()
                val ipv6 = all.filterIsInstance<Inet6Address>()
                ipv4 + ipv6
            }
            .addInterceptor(TimestampInterceptor())
        // Encryption / API signing interceptors are injected by the app via platformDelegate
        if (withEncrypt) {
            MossSDK.platformDelegate.encryptInterceptor()?.let { builder.addInterceptor(it) }
        }
        MossSDK.platformDelegate.signInterceptor()?.let { builder.addInterceptor(it) }
        builder.connectTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true).followSslRedirects(true)

        if (isDiagnosticsApi()) {
            builder.eventListener(DiagnosticsEventListener())
        }
        return builder.build()
    }

    /**
     * Releases the whole network module
     */
    @Synchronized
    fun release() {
        L.i("release http module")
        profileRetrofit = null
        retrofits.clear()
        innerClient?.dispatcher?.cancelAll()
        innerClient = null
        innerEncryptClient?.dispatcher?.cancelAll()
        innerEncryptClient = null
    }
}