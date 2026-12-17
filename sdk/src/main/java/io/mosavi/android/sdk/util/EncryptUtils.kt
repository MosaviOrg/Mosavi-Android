package io.mosavi.android.sdk.util

import android.util.Base64
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object EncryptUtils {

    // Returns the encrypted byte[]
    fun encryptSha256(key: String, data: String): ByteArray {
        val algorithm = "HmacSHA256"
        val secretKeySpec = SecretKeySpec(key.toByteArray(Charsets.UTF_8), algorithm)
        val mac = Mac.getInstance(algorithm)
        mac.init(secretKeySpec)
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    // Returns the encrypted base64 string
    fun decryptSha256Base64(key: String, data: String): String {
        val hash = encryptSha256(key, data)
        return Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    // Returns the encrypted hex string (handy for debugging)
    fun decryptSha256Hex(key: String, data: String): String {
        return encryptSha256(key, data).joinToString("") {
            "%02x".format(it)
        }
    }

    fun genAESKey(): SecretKey {
        val aesKeyGen = KeyGenerator.getInstance("AES")
        aesKeyGen.init(256)
        return aesKeyGen.generateKey()
    }

    fun aesEncrypt(aesKey: SecretKey, iv: ByteArray, data: String): String {
        val ivSpec = IvParameterSpec(iv)
        val aesCipherEnc = Cipher.getInstance("AES/CBC/PKCS5Padding")
        aesCipherEnc.init(Cipher.ENCRYPT_MODE, aesKey, ivSpec)
        return Base64.encodeToString(aesCipherEnc.doFinal(data.toByteArray()), Base64.NO_WRAP)
    }

    fun aesEncryptNotBase64(aesKey: SecretKey, iv: ByteArray, data: String): ByteArray {
        val ivSpec = IvParameterSpec(iv)
        val aesCipherEnc = Cipher.getInstance("AES/CBC/PKCS5Padding")
        aesCipherEnc.init(Cipher.ENCRYPT_MODE, aesKey, ivSpec)
        return aesCipherEnc.doFinal(data.toByteArray())
    }

    fun aesDecryptNotBase64(
        aesKey: ByteArray,
        data: ByteArray,
        errorCb: ((String) -> Unit)? = null
    ): String? {
        try {
            val secretKey = SecretKeySpec(aesKey, "AES")
            val iv = aesKey.copyOfRange(0, 16)
            val aesCipherDec = Cipher.getInstance("AES/CBC/PKCS5Padding")
            aesCipherDec.init(Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(iv))
            return aesCipherDec.doFinal(data)
                .toString(StandardCharsets.UTF_8)
        } catch (e: Exception) {
            errorCb?.invoke(e.message ?: "aesDecrypt error")
            return null
        }
    }

    fun aesDecrypt(aesKey: ByteArray, data: String, errorCb: ((String) -> Unit)? = null): String? {
        try {
            val secretKey = SecretKeySpec(aesKey, "AES")
            val iv = aesKey.copyOfRange(0, 16)
            val aesCipherDec = Cipher.getInstance("AES/CBC/PKCS5Padding")
            aesCipherDec.init(Cipher.DECRYPT_MODE, secretKey, IvParameterSpec(iv))
            return aesCipherDec.doFinal(Base64.decode(data, Base64.NO_WRAP))
                .toString(StandardCharsets.UTF_8)
        } catch (e: Exception) {
            errorCb?.invoke(e.message ?: "aesDecrypt error")
            return null
        }
    }

    fun wsDecryptData(secKey: String, data: JSONObject): JSONObject {
        return if (secKey.isNotEmpty()) {
            val rootData = data.getString("data")
            val priKey = MossSDK.keys?.privkey ?: return data
            if (MossSDK.getBotKey().isEmpty()) return data
            val decryptKey =
                Nip44v2.decryptByteArray(secKey, priKey, MossSDK.getBotKey()) { msg ->
                    L.e("decrypt ws key failed: $msg")
                } ?: return data
            val decryptData =
                aesDecrypt(decryptKey, rootData) { msg ->
                    L.e("decrypt ws data failed: $msg")
                } ?: return data
            L.d { "CallSocket $decryptData" }
            JSONObject(decryptData)
        } else {
            data.getJSONObject("data")
        }
    }



    /**
     * AES-GCM encryption
     * @param aesKey  256-bit SecretKey
     * @param data    Plaintext string
     * @return        Base64(iv[12 bytes] + cipherText + authTag[16 bytes]), concatenated for easy transport
     */
    fun aesGcmEncrypt(aesKey: SecretKey, data: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }   // GCM recommends a 12-byte nonce
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // GCM tag defaults to 128 bits (16 bytes)
        cipher.init(Cipher.ENCRYPT_MODE, aesKey, GCMParameterSpec(128, iv))
        val cipherTextWithTag = cipher.doFinal(data.toByteArray(StandardCharsets.UTF_8))
        // Concatenate: iv(12) + cipherText+tag(n+16)
        val combined = iv + cipherTextWithTag
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * AES-GCM decryption
     * @param aesKey     256-bit SecretKey (or a ByteArray converted to SecretKeySpec)
     * @param base64Data Base64(iv[12 bytes] + cipherText + authTag[16 bytes])
     * @return           Decrypted plaintext string; throws AEADBadTagException on authentication failure
     */
    fun aesGcmDecrypt(aesKey: ByteArray, base64Data: String): String {
        val combined = Base64.decode(base64Data, Base64.NO_WRAP)
        // Split iv from ciphertext+tag
        val iv = combined.copyOfRange(0, 12)
        val cipherTextWithTag = combined.copyOfRange(12, combined.size)

        val secretKey = SecretKeySpec(aesKey, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val plainBytes = cipher.doFinal(cipherTextWithTag)   // Throws automatically on authentication failure
        return String(plainBytes, StandardCharsets.UTF_8)
    }

}