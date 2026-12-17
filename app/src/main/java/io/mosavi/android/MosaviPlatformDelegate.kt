package io.mosavi.android

import io.mosavi.android.base.net.CryptoInterceptor
import io.mosavi.android.base.net.HeaderInterceptor
import io.mosavi.android.sdk.MossPlatformDelegate
import okhttp3.Interceptor

/** App wiring of [MossPlatformDelegate]: signs and encrypts API requests; no crash or analytics reporting. */
class MosaviPlatformDelegate : MossPlatformDelegate {

    /** Decrypts the optional event_rule asset with mosavi.eventRuleKey; null keeps a plaintext asset readable. */
    override var credential: MossPlatformDelegate.AppCredential? =
        BuildConfig.EVENT_RULE_KEY.takeIf { it.isNotEmpty() }?.let {
            MossPlatformDelegate.AppCredential(MossPlatformDelegate.EventRule(it))
        }

    private val headerInterceptor = HeaderInterceptor()
    private val cryptoInterceptor = CryptoInterceptor()

    override fun signInterceptor(): Interceptor = headerInterceptor

    override fun encryptInterceptor(): Interceptor = cryptoInterceptor
}
