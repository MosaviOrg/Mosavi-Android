package io.mosavi.android.sdk.nostr.data.utils

import android.util.LruCache
import io.mosavi.android.sdk.util.toHexString
import java.security.MessageDigest

class SharedKeyCache {

    private val sharedKeyCache = LruCache<String, ByteArray>(200)

    fun clearCache() {
        sharedKeyCache.evictAll()
    }

    /** Cache key derived from both full keys, so different key pairs can't share an entry. */
    private fun cacheKey(
        privateKey: ByteArray,
        pubKey: ByteArray,
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(privateKey)
        digest.update(pubKey)
        return digest.digest().toHexString()
    }

    fun get(
        privateKey: ByteArray,
        pubKey: ByteArray,
    ): ByteArray? {
        return sharedKeyCache[cacheKey(privateKey, pubKey)]
    }

    fun add(
        privateKey: ByteArray,
        pubKey: ByteArray,
        secret: ByteArray,
    ) {
        sharedKeyCache.put(cacheKey(privateKey, pubKey), secret)
    }
}
