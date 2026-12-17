package io.mosavi.android.sdk

/**
 * Injection point for app-provided behavior (request signing and encryption, event rule credential);
 * [MossSDK.platformDelegate] must be injected before [MossSDK.init]. Every hook is a no-op by default.
 */
interface MossPlatformDelegate {

    /**
     * Event rule credential provided by the app; null when not configured.
     *
     * Abstract rather than with a default implementation: with a default `set(_) {}`, a missing override in the implementation silently drops assignments,
     * with no compile-time warning and always reading null at runtime.
     */
    var credential: AppCredential?

    /**
     * API signing interceptor (UA / Timestamp / Pubkey / Sign / Device-ID), provided by the app.
     * No signing by default.
     */
    fun signInterceptor(): okhttp3.Interceptor? = null

    /**
     * Body encryption interceptor, provided by the app. No encryption by default.
     */
    fun encryptInterceptor(): okhttp3.Interceptor? = null

    fun getConfigPayload(configKey: String): Any? {
        return null
    }

    fun reset() {}

    data class AppCredential(
        val eventRule: EventRule
    )

    data class EventRule(val key: String)
}

/** Open-source default implementation: all behavior is no-op; used when no [MossPlatformDelegate] is injected. */
object DefaultMossPlatformDelegate : MossPlatformDelegate {
    // The singleton is shared by three default parameters; a backing field would make one stray write visible process-wide and never reset across init.
    // The default implementation means "always null", so assignments are dropped explicitly. The interface property is abstract, so a missing override still fails to compile.
    override var credential: MossPlatformDelegate.AppCredential?
        get() = null
        set(_) {}
}
