package io.mosavi.android.sdk.kv

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import io.mosavi.android.sdk.util.L
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec


object UserSecretStore {

    private const val KEY_ALIAS = "moss.user.secret.master_key"
    private const val PREF_NAME = "moss_user_secret_store"

    fun save(context: Context, pubkey: String, secretKey: String): Boolean {
        if (pubkey.isBlank() || secretKey.isBlank()) return false
        return runCatching {
            persistSecret(context, pubkey, secretKey, KeyStoreHelper.getOrCreateSecretKey(KEY_ALIAS))
            true
        }.recoverCatching {
            if (!KeyStoreHelper.isKeyInvalidated(it)) {
                throw it
            }
            L.reportLog("user secret master key invalidated, recreating")
            clearAllEncryptedEntries(context)
            persistSecret(context, pubkey, secretKey, KeyStoreHelper.recreateSecretKey(KEY_ALIAS))
            true
        }.onFailure {
            L.reportLog("save user secret failed ${it.stackTraceToString()}")
        }.getOrDefault(false)
    }

    fun get(context: Context, pubkey: String): String? {
        if (pubkey.isBlank()) return null
        val prefs = getPrefs(context)
        val encrypted = prefs.getString(getEncryptedKey(pubkey), null) ?: return null
        val iv = prefs.getString(getIvKey(pubkey), null) ?: return null
        return try {
            val cipher = Cipher.getInstance(KeyStoreHelper.AES_MODE)
            cipher.init(
                Cipher.DECRYPT_MODE,
                KeyStoreHelper.getOrCreateSecretKey(KEY_ALIAS),
                GCMParameterSpec(KeyStoreHelper.GCM_TAG_LENGTH_BITS, Base64.decode(iv, Base64.NO_WRAP))
            )
            cipher.updateAAD(pubkey.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            if (KeyStoreHelper.isKeyInvalidated(e)) {
                L.reportLog("user secret key permanently invalidated for $pubkey")
                KeyStoreHelper.deleteSecretKey(KEY_ALIAS)
                clearAllEncryptedEntries(context)
            } else {
                L.reportLog("read user secret failed (transient), keeping encrypted data: ${e.javaClass.simpleName}")
            }
            null
        }
    }

    fun delete(context: Context, pubkey: String) {
        if (pubkey.isBlank()) return
        clearEncryptedEntry(context, pubkey)
    }

    private fun persistSecret(context: Context, pubkey: String, secretKey: String, masterKey: SecretKey) {
        val cipher = Cipher.getInstance(KeyStoreHelper.AES_MODE)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        cipher.updateAAD(pubkey.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(secretKey.toByteArray(Charsets.UTF_8))
        getPrefs(context).edit {
            putString(getEncryptedKey(pubkey), Base64.encodeToString(encrypted, Base64.NO_WRAP))
            putString(getIvKey(pubkey), Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        }
    }

    private fun clearEncryptedEntry(context: Context, pubkey: String) {
        getPrefs(context).edit {
            remove(getEncryptedKey(pubkey))
            remove(getIvKey(pubkey))
        }
    }

    private fun clearAllEncryptedEntries(context: Context) {
        val prefs = getPrefs(context)
        val keysToRemove = prefs.all.keys.filter {
            it.startsWith("user_secret_")
        }
        prefs.edit {
            keysToRemove.forEach { key ->
                remove(key)
            }
        }
    }

    private fun getPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    private fun getEncryptedKey(pubkey: String): String = "user_secret_$pubkey"

    private fun getIvKey(pubkey: String): String = "user_secret_iv_$pubkey"
}
