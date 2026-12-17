package io.mosavi.android.sdk.kv

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal object KeyStoreHelper {

    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    const val AES_MODE = "AES/GCM/NoPadding"
    const val GCM_TAG_LENGTH_BITS = 128

    private val cachedKeys = ConcurrentHashMap<String, SecretKey>()

    @Synchronized
    fun getOrCreateSecretKey(alias: String): SecretKey {
        cachedKeys[alias]?.let { return it }
        val existingKey = loadSecretKey(alias)
        if (existingKey != null) {
            cachedKeys[alias] = existingKey
            return existingKey
        }
        return createSecretKey(alias)
    }

    fun isKeyInvalidated(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (
                current is KeyPermanentlyInvalidatedException ||
                current is InvalidKeyException ||
                current is UnrecoverableKeyException
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    @Synchronized
    fun clearCachedSecretKey(alias: String) {
        cachedKeys.remove(alias)
    }

    @Synchronized
    fun deleteSecretKey(alias: String) {
        clearCachedSecretKey(alias)
        val keyStore = loadKeyStore()
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    @Synchronized
    fun recreateSecretKey(alias: String): SecretKey {
        deleteSecretKey(alias)
        return createSecretKey(alias)
    }

    private fun loadSecretKey(alias: String): SecretKey? {
        val keyStore = loadKeyStore()
        return (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun loadKeyStore(): KeyStore {
        return KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
    }

    private fun createSecretKey(alias: String): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        val parameterSpec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(parameterSpec)
        return keyGenerator.generateKey().also { cachedKeys[alias] = it }
    }
}
