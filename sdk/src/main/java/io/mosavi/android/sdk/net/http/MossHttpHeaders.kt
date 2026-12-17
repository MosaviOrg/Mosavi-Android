package io.mosavi.android.sdk.net.http

/**
 * HTTP header / cache marker constants shared across modules.
 *
 * These are protocol-level field names; the encryption itself is implemented in :base's
 * CryptoInterceptor / HeaderInterceptor. They live in :sdk so moments /
 * BaseRepository and other modules can reference them.
 */
object MossHttpHeaders {
    /** Local cache type marker header (value is HttpCacheType.type). */
    const val LOCAL_CACHE_TYPE = "LocalCache"

    /** Key exchange header for body encryption. */
    const val HEADER_CRYPTO_KEY = "x-content-ek"
}
