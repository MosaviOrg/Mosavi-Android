package io.mosavi.android.sdk.kv

import android.content.Context
import io.mosavi.android.sdk.util.L
import com.getkeepsafe.relinker.ReLinker
import com.tencent.mmkv.MMKV

object MossKV {

    private lateinit var secretKV: AbsKV
    private lateinit var normalKV: AbsKV
    private var currentSecretId: String? = null

    /** Removed accounts whose MMKV instance was still held by [secretKV]; their files are deleted once another account's KV replaces it */
    private val pendingRemoveIds = mutableSetOf<String>()

    /**
     * Opens the account KV, encrypted with a key derived from [secret] ([KVCipherKey]), never with the private key itself.
     *
     * @throws IllegalArgumentException If [secret] is empty or not valid hex.
     */
    fun initSecret(pubKey: String, secret: String) {
        val kv = MMKV.mmkvWithID(pubKey, MMKV.SINGLE_PROCESS_MODE, KVCipherKey.derive(secret, pubKey))
        kv.enableAutoKeyExpire(MMKV.ExpireNever)
        secretKV = SecretKV(kv)
        currentSecretId = pubKey
        // Same account signed in again: its storage is in use, so it must not be deleted
        pendingRemoveIds.remove(pubKey)
        pendingRemoveIds.forEach { MMKV.removeStorage(it) }
        pendingRemoveIds.clear()
    }

    fun getSecretKV(): AbsKV {
        return secretKV
    }

    fun isInitSecret(): Boolean {
        return ::secretKV.isInitialized
    }

    /**
     * Deletes the account's KV. Needs no key, so it also works for an account whose private key is lost
     * (e.g. the Keystore entry is gone and the stored secret is empty).
     *
     * - Other accounts: [MMKV.removeStorage] deletes the files without opening or decrypting them.
     * - Current account: its instance is already open in [secretKV], so it is cleared there. removeStorage destroys the
     *   native instance, so its files are deleted after the next [initSecret].
     */
    fun removeTargetSecretKv(pubKey: String) {
        if (pubKey == currentSecretId && ::secretKV.isInitialized) {
            secretKV.clear()
            pendingRemoveIds += pubKey
        } else {
            MMKV.removeStorage(pubKey)
        }
    }

    fun initNormal(context: Context) {
        try {
            MMKV.initialize(context) { libName ->
                try {
                    ReLinker.loadLibrary(context, libName)
                } catch (e: Exception) {
                    L.e(e)
                    L.reportLog("load mmkv so error ${e.message}")
                    System.loadLibrary(libName)
                }
            }
        } catch (e: Exception) {
            L.e(e)
            L.reportLog("load mmkv error ${e.message}")
            MMKV.initialize(context)
        }
        normalKV = NormalKV(NormalKVKeyStore.resolveOrCreate(context))
    }

    fun getNormalKV(): AbsKV {
        return normalKV
    }

}

/**
 * Central place for MossKV's common key names (Keys)
 */
object MossKVKeys {

    /** Whether the app is in the foreground (Boolean) */
    const val APP_IS_FRONT = "app_is_front"

    /** Whether this is the first channel creation */
    const val ALREADY_CREATED_CHANNEL_KEY = "first_created_channel_key"
}