package io.mosavi.android.sdk.kv

import android.content.Context
import android.util.Base64
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import io.mosavi.android.sdk.kv.NormalKVKeyStore.MAX_RESOLVE_FAIL
import io.mosavi.android.sdk.util.L
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

internal object NormalKVKeyStore {

    private const val KEY_ALIAS = "moss.normal.kv.master_key"
    private const val PREF_NAME = "moss_normal_kv_keystore"
    private const val PREF_ENCRYPTED_KEY = "encrypted_key"
    private const val PREF_ENCRYPTED_KEY_IV = "encrypted_key_iv"
    private const val MMKV_KEY_SIZE_BYTES = 32
    private const val PREF_RESOLVE_FAIL_COUNT = "resolve_fail_count"

    /** When decryption for a migrated user fails this many times in a row, the blob is deemed permanently corrupted and the store is reset, avoiding endless startup crashes. */
    private const val MAX_RESOLVE_FAIL = 2

    /**
     * Resolves (or on first launch creates) the encryption key of the "mmkv" normal KV.
     *
     * - Persisted random key: decrypted with the Keystore master key and returned (retried once in-process on failure).
     * - Fresh install / invalidated master key: generate and persist a random key.
     *
     * A new key that fails to persist is never returned (the next launch would open the file with a different key); the failure is rethrown so this launch fails and the next one retries.
     *
     * When decryption fails, it increments a cross-launch failure count: below
     * [MAX_RESOLVE_FAIL] the exception is rethrown so this launch fails and a later one self-heals; once reached, the blob is deemed permanently corrupted and the store is reset.
     *
     * @throws javax.crypto.AEADBadTagException Rethrown when the persisted wrapped key still fails to decrypt after retry and consecutive failures are below
     *         [MAX_RESOLVE_FAIL] (corrupted ciphertext or master key mismatch); this launch fails and the next can recover.
     * @throws java.security.ProviderException Rethrown when a Keystore runtime fault persists after retry and consecutive failures are below [MAX_RESOLVE_FAIL], same semantics as above;
     *         or when a Keystore runtime fault occurs while persisting a new key.
     * @throws java.security.InvalidKeyException When the master key is still invalid after being rebuilt while persisting a new key.
     */
    fun resolveOrCreate(context: Context): String {
        val wrapped = loadWrappedCryptKey(context)
        if (wrapped != null) {
            try {
                return decryptWithRetry(wrapped).also { clearResolveFailCount(context) }
            } catch (e: Exception) {
                // Transient failure that isn't master key invalidation: increment the cross-launch count and rethrow below the limit, so this launch fails and the blob is kept to self-heal next time
                if (!KeyStoreHelper.isKeyInvalidated(e)) {
                    val failCount = bumpResolveFailCount(context)
                    if (!shouldReset(failCount)) {
                        L.reportLog("decrypt normal kv cryptKey failed ($failCount/$MAX_RESOLVE_FAIL), retry next launch: ${e.javaClass.simpleName}")
                        throw e
                    }
                }
                // Master key invalidated (old random key unrecoverable) or consecutive failures hit the limit (blob permanently corrupted): reset, then fall through to rebuild with a new key.
                L.reportLog("normal kv cryptKey unrecoverable, resetting store: ${e.javaClass.simpleName}")
                resetKeyMaterial(context)
            }
        }

        // Fresh install or rebuild after master key invalidation: persist the new key directly; a persistence failure is rethrown
        val newCryptKey = generateCryptKey()
        persistWrappedCryptKey(context, newCryptKey)
        return newCryptKey
    }

    private fun persistWrappedCryptKey(context: Context, cryptKey: String) {
        try {
            persistWrappedCryptKeyOnce(context, cryptKey, recreateKey = false)
        } catch (e: Exception) {
            if (KeyStoreHelper.isKeyInvalidated(e)) {
                L.reportLog("persist normal kv cryptKey failed with invalid master key, recreating")
                persistWrappedCryptKeyOnce(context, cryptKey, recreateKey = true)
                return
            }
            throw e
        }
    }

    private fun persistWrappedCryptKeyOnce(
        context: Context,
        cryptKey: String,
        recreateKey: Boolean
    ) {
        val cipher = Cipher.getInstance(KeyStoreHelper.AES_MODE)
        val secretKey = if (recreateKey) {
            KeyStoreHelper.recreateSecretKey(KEY_ALIAS)
        } else {
            KeyStoreHelper.getOrCreateSecretKey(KEY_ALIAS)
        }
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val encrypted = cipher.doFinal(cryptKey.toByteArray(Charsets.UTF_8))
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit {
            putString(PREF_ENCRYPTED_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            putString(PREF_ENCRYPTED_KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        }
    }

    private fun loadWrappedCryptKey(context: Context): WrappedCryptKey? {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val encryptedKey = prefs.getString(PREF_ENCRYPTED_KEY, null) ?: return null
        val iv = prefs.getString(PREF_ENCRYPTED_KEY_IV, null) ?: return null
        return WrappedCryptKey(
            encryptedKey = Base64.decode(encryptedKey, Base64.NO_WRAP),
            iv = Base64.decode(iv, Base64.NO_WRAP)
        )
    }

    private fun clearWrappedCryptKey(context: Context) {
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit { clear() }
    }

    /**
     * Decrypts the persisted random cryptKey; transient exceptions other than master key invalidation are retried once in-process.
     *
     * @throws javax.crypto.AEADBadTagException Rethrown when decryption still fails after retry (corrupted ciphertext or master key mismatch).
     * @throws java.security.ProviderException Rethrown when a Keystore runtime fault persists after retry.
     * @throws java.security.InvalidKeyException Rethrown directly when the master key is invalidated (no retry; the caller rebuilds).
     */
    private fun decryptWithRetry(wrapped: WrappedCryptKey): String {
        return try {
            decrypt(wrapped.encryptedKey, wrapped.iv)
        } catch (e: Exception) {
            if (KeyStoreHelper.isKeyInvalidated(e)) throw e
            L.reportLog("decrypt normal kv cryptKey failed, retrying once: ${e.javaClass.simpleName}")
            decrypt(wrapped.encryptedKey, wrapped.iv)
        }
    }

    /** Deletes the master key and clears this store's SharedPrefs (including the wrapped blob and failure count); the caller then rebuilds with a new key. */
    private fun resetKeyMaterial(context: Context) {
        KeyStoreHelper.deleteSecretKey(KEY_ALIAS)
        clearWrappedCryptKey(context) // clear() also resets the failure count
    }

    /** Whether the incremented consecutive failure count has reached the reset threshold. A pure function so unit tests can pin the off-by-one boundary. */
    @VisibleForTesting
    internal fun shouldReset(failCount: Int): Boolean = failCount >= MAX_RESOLVE_FAIL

    /**
     * Increments the failure count, persists it **synchronously**, and returns the new value.
     *
     * Must use commit: the caller may throw right after and crash Application.onCreate, and apply's async write might not land in time,
     * so the count would never reach [MAX_RESOLVE_FAIL], degrading into an endless crash loop.
     */
    private fun bumpResolveFailCount(context: Context): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val next = prefs.getInt(PREF_RESOLVE_FAIL_COUNT, 0) + 1
        prefs.edit(commit = true) { putInt(PREF_RESOLVE_FAIL_COUNT, next) }
        return next
    }

    /** Resets the failure count after successful decryption; writes only when a count exists, so the normal startup hot path costs nothing. */
    private fun clearResolveFailCount(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        if (prefs.contains(PREF_RESOLVE_FAIL_COUNT)) {
            prefs.edit { remove(PREF_RESOLVE_FAIL_COUNT) }
        }
    }

    private fun decrypt(encryptedKey: ByteArray, iv: ByteArray): String {
        val cipher = Cipher.getInstance(KeyStoreHelper.AES_MODE)
        cipher.init(
            Cipher.DECRYPT_MODE,
            KeyStoreHelper.getOrCreateSecretKey(KEY_ALIAS),
            GCMParameterSpec(KeyStoreHelper.GCM_TAG_LENGTH_BITS, iv)
        )
        return String(cipher.doFinal(encryptedKey), Charsets.UTF_8)
    }

    private fun generateCryptKey(): String {
        val data = ByteArray(MMKV_KEY_SIZE_BYTES)
        SecureRandom().nextBytes(data)
        return Base64.encodeToString(data, Base64.NO_WRAP)
    }

    private class WrappedCryptKey(
        val encryptedKey: ByteArray,
        val iv: ByteArray
    )
}

