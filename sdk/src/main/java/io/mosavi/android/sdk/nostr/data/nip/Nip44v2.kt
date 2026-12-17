/**
 * Copyright (c) 2024 Vitor Pamplona
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the
 * Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 * FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR
 * COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN
 * AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION
 * WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package io.mosavi.android.sdk.nostr.data.nip

import android.util.Log
import io.mosavi.android.sdk.nostr.data.utils.Hkdf
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.SharedKeyCache
import io.mosavi.android.sdk.util.L
import com.goterl.lazysodium.LazySodiumAndroid
import com.goterl.lazysodium.SodiumAndroid
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import kotlin.math.floor
import kotlin.math.log2

object Nip44v2 {
    private val sharedKeyCache = SharedKeyCache()
    private val libSodium = SodiumAndroid()
    private val lazySodium = LazySodiumAndroid(libSodium)
    private val hkdf = Hkdf()
    private val random = SecureRandom()

    private val h02 = fr.acinq.secp256k1.Hex.decode("02")
    private val saltPrefix = "nip44-v2".toByteArray(Charsets.UTF_8)
    private val hashLength = 32

    private val minPlaintextSize: Int = 0x0001 // 1b msg => padded to 32b
    private val maxPlaintextSize: Int = 0xffff // 65535 (64kb-1) => padded to 64kb

    private val newmaxPlaintextSize: Int = 0x400000 // 4 MB

    fun clearCache() {
        sharedKeyCache.clearCache()
    }

    fun encrypt(
        msg: String,
        privateKey: String,
        pubKey: String,
    ): String {
        try {
            return if (msg.isEmpty()) {
                ""
            } else {
                encrypt(msg, getConversationKey(privateKey, pubKey)).encodePayload()
            }
        } catch (e: Exception) {
            L.e(e)
            return ""
        }
    }

    fun encryptWithByteArray(
        msg: ByteArray,
        privateKey: String,
        pubKey: String,
    ): String {
        try {
            return encryptByteArray(msg, getConversationKey(privateKey, pubKey)).encodePayload()
        } catch (e: Exception) {
            L.e(e)
            return ""
        }
    }

    fun encrypt(
        plaintext: String,
        conversationKey: ByteArray,
    ): EncryptedInfo {
        val nonce = ByteArray(hashLength)
        random.nextBytes(nonce)
        return encryptWithNonce(plaintext, conversationKey, nonce)
    }

    fun encryptByteArray(
        msg: ByteArray,
        conversationKey: ByteArray,
    ): EncryptedInfo {
        val nonce = ByteArray(hashLength)
        random.nextBytes(nonce)
        return encryptWithNonceByteArray(msg, conversationKey, nonce)
    }

    fun encryptWithNonce(
        plaintext: String,
        conversationKey: ByteArray,
        nonce: ByteArray,
    ): EncryptedInfo {
        val messageKeys = getMessageKeys(conversationKey, nonce)
        val padded = pad(plaintext)

        val ciphertext = ByteArray(padded.size)

        lazySodium.cryptoStreamChaCha20IetfXor(
            ciphertext,
            padded,
            padded.size.toLong(),
            messageKeys.chachaNonce,
            messageKeys.chachaKey,
        )

        val mac = hmacAad(messageKeys.hmacKey, ciphertext, nonce)

        return EncryptedInfo(
            nonce = nonce,
            ciphertext = ciphertext,
            mac = mac,
        )
    }

    fun encryptWithNonceByteArray(
        plaintext: ByteArray,
        conversationKey: ByteArray,
        nonce: ByteArray,
    ): EncryptedInfo {
        val messageKeys = getMessageKeys(conversationKey, nonce)
        val padded = padWithByteArray(plaintext)

        val ciphertext = ByteArray(padded.size)

        lazySodium.cryptoStreamChaCha20IetfXor(
            ciphertext,
            padded,
            padded.size.toLong(),
            messageKeys.chachaNonce,
            messageKeys.chachaKey,
        )

        val mac = hmacAad(messageKeys.hmacKey, ciphertext, nonce)

        return EncryptedInfo(
            nonce = nonce,
            ciphertext = ciphertext,
            mac = mac,
        )
    }

    fun decrypt(
        payload: String,
        privateKey: String,
        pubKey: String,
    ): String? {
        try {
            if (payload.isEmpty()) {
                return null
            }
            return decrypt(payload, getConversationKey(privateKey, pubKey))
        } catch (e: Exception) {
            L.e(e)
            return null
        }
    }

    fun decryptByteArray(
        payload: String,
        privateKey: String,
        pubKey: String,
        errorCb: ((String) -> Unit)? = null,
    ): ByteArray? {
        try {
            return decryptByteArray(payload, getConversationKey(privateKey, pubKey))
        } catch (e: Exception) {
            L.e(e)
            errorCb?.invoke(e.message ?: "Unknown error during decryption")
            return null
        }
    }

    fun decrypt(
        decoded: EncryptedInfo,
        privateKey: String,
        pubKey: String,
    ): String? {
        return decrypt(decoded, getConversationKey(privateKey, pubKey))
    }

    fun decrypt(
        payload: String,
        conversationKey: ByteArray,
    ): String? {
        val decoded = EncryptedInfo.decodePayload(payload) ?: return null
        return decrypt(decoded, conversationKey)
    }

    fun decryptByteArray(
        payload: String,
        conversationKey: ByteArray,
    ): ByteArray? {
        val decoded = EncryptedInfo.decodePayload(payload) ?: return null
        return decryptByteArray(decoded, conversationKey)
    }

    fun decrypt(
        decoded: EncryptedInfo,
        conversationKey: ByteArray,
    ): String {
        val messageKey = getMessageKeys(conversationKey, decoded.nonce)
        val calculatedMac = hmacAad(messageKey.hmacKey, decoded.ciphertext, decoded.nonce)

        check(calculatedMac.contentEquals(decoded.mac)) {
            "Invalid Mac: Calculated ${fr.acinq.secp256k1.Hex.encode(calculatedMac)}, decoded: ${
                fr.acinq.secp256k1.Hex.encode(
                    decoded.mac
                )
            }"
        }

        val mLen = decoded.ciphertext.size.toLong()
        val padded = ByteArray(decoded.ciphertext.size)

        lazySodium.cryptoStreamChaCha20IetfXor(
            padded,
            decoded.ciphertext,
            mLen,
            messageKey.chachaNonce,
            messageKey.chachaKey,
        )

        return unpad(padded)
    }


    fun decryptByteArray(
        decoded: EncryptedInfo,
        conversationKey: ByteArray,
    ): ByteArray {
        val messageKey = getMessageKeys(conversationKey, decoded.nonce)
        val calculatedMac = hmacAad(messageKey.hmacKey, decoded.ciphertext, decoded.nonce)

        check(calculatedMac.contentEquals(decoded.mac)) {
            "Invalid Mac: Calculated ${fr.acinq.secp256k1.Hex.encode(calculatedMac)}, decoded: ${
                fr.acinq.secp256k1.Hex.encode(
                    decoded.mac
                )
            }"
        }

        val mLen = decoded.ciphertext.size.toLong()
        val padded = ByteArray(decoded.ciphertext.size)

        lazySodium.cryptoStreamChaCha20IetfXor(
            padded,
            decoded.ciphertext,
            mLen,
            messageKey.chachaNonce,
            messageKey.chachaKey,
        )

        return unpadByteArray(padded)
    }

    fun getConversationKey(
        privateKey: String,
        pubKey: String,
    ): ByteArray {
        val priH = fr.acinq.secp256k1.Hex.decode(privateKey)
        val pubH = fr.acinq.secp256k1.Hex.decode(pubKey)
        val preComputed = sharedKeyCache.get(priH, pubH)
        if (preComputed != null) return preComputed

        val computed = computeConversationKey(priH, pubH)
        sharedKeyCache.add(priH, pubH, computed)
        return computed
    }

    fun calcPaddedLen(len: Int): Int {
        check(len > 0) { "expected positive integer" }
        if (len <= 32) return 32
        val nextPower = 1 shl (floor(log2(len - 1f)) + 1).toInt()
        val chunk = if (nextPower <= 256) 32 else nextPower / 8
        return chunk * (floor((len - 1f) / chunk).toInt() + 1)
    }

    fun padWithByteArray(unpadded: ByteArray): ByteArray {
        val unpaddedLen = unpadded.size

        check(unpaddedLen > 0) { "Message is empty ($unpaddedLen)" }

        val prefix = if (unpaddedLen <= maxPlaintextSize) {
            ByteBuffer.allocate(2).order(ByteOrder.BIG_ENDIAN).putShort(unpaddedLen.toShort())
                .array()
        } else if (unpaddedLen <= newmaxPlaintextSize) {
            intTo4BytesBigEndian(unpaddedLen)
        } else {
            throw Exception("Message is too long ($unpaddedLen)")
        }

        val suffix = ByteArray(calcPaddedLen(unpaddedLen) - unpaddedLen)
        return ByteBuffer.wrap(prefix + unpadded + suffix).array()
    }

    fun pad(plaintext: String): ByteArray {
        val unpadded = plaintext.toByteArray(Charsets.UTF_8)
        return padWithByteArray(unpadded)
    }

    private fun intTo4BytesBigEndian(value: Int): ByteArray =
        byteArrayOf(
            (value shr 24).toByte(),
            (value shr 16).toByte(),
            (value shr 8).toByte(),
            (value and 0xFF).toByte(),
        )

    private fun bytesToInt(
        byte1: Byte,
        byte2: Byte,
        bigEndian: Boolean,
    ): Int {
        return if (bigEndian) {
            (byte1.toInt() and 0xFF shl 8 or (byte2.toInt() and 0xFF))
        } else {
            (byte2.toInt() and 0xFF shl 8 or (byte1.toInt() and 0xFF))
        }
    }

    private fun bytesToInt(
        b1: Byte,
        b2: Byte,
        b3: Byte,
        b4: Byte,
        bigEndian: Boolean,
    ): Int {
        return if (bigEndian) {
            (b1.toInt() and 0xFF shl 24) or
                    (b2.toInt() and 0xFF shl 16) or
                    (b3.toInt() and 0xFF shl 8) or
                    (b4.toInt() and 0xFF)
        } else {
            (b4.toInt() and 0xFF shl 24) or
                    (b3.toInt() and 0xFF shl 16) or
                    (b2.toInt() and 0xFF shl 8) or
                    (b1.toInt() and 0xFF)
        }
    }

    fun unpad(padded: ByteArray): String {
        return String(unpadByteArray(padded), Charsets.UTF_8)
    }

    fun unpadByteArray(padded: ByteArray): ByteArray {
        require(padded.size >= 2) { "Padded data too short" }

        val twoByteLen = bytesToInt(padded[0], padded[1], true)
        val expectedTwoByteSize =
            if (twoByteLen in minPlaintextSize..maxPlaintextSize) 2 + calcPaddedLen(twoByteLen) else -1

        val (headerSize, msgLen) =
            if (expectedTwoByteSize == padded.size) {
                2 to twoByteLen
            } else {
                require(padded.size >= 4) { "Padded data too short for 4-byte header" }
                val fourByteLen = bytesToInt(padded[0], padded[1], padded[2], padded[3], true)
                require(fourByteLen in (maxPlaintextSize + 1)..newmaxPlaintextSize) {
                    "Invalid 4-byte message length $fourByteLen"
                }
                val expectedFourByteSize = 4 + calcPaddedLen(fourByteLen)
                require(expectedFourByteSize == padded.size) {
                    "Invalid padding: header=4, msgLen=$fourByteLen, expected=$expectedFourByteSize but got ${padded.size}"
                }
                4 to fourByteLen
            }

        val end = headerSize + msgLen
        require(end <= padded.size) { "Invalid unpad: length out of bounds" }

        val unpadded = padded.copyOfRange(headerSize, end)
        val expectedTotalLen = headerSize + calcPaddedLen(msgLen)
        require(expectedTotalLen == padded.size) {
            "Invalid padding: header=$headerSize, msgLen=$msgLen, expected=$expectedTotalLen but got ${padded.size}"
        }
        return unpadded
    }

    fun hmacAad(
        key: ByteArray,
        message: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        check(aad.size == hashLength) {
            "AAD associated data must be 32 bytes, but it was ${aad.size} bytes"
        }

        return hkdf.extract(aad + message, key)
    }

    fun getMessageKeys(
        conversationKey: ByteArray,
        nonce: ByteArray,
    ): MessageKey {
        val keys = hkdf.expand(conversationKey, nonce, 76)
        return MessageKey(
            chachaKey = keys.copyOfRange(0, 32),
            chachaNonce = keys.copyOfRange(32, 44),
            hmacKey = keys.copyOfRange(44, 76),
        )
    }

    class MessageKey(
        val chachaKey: ByteArray,
        val chachaNonce: ByteArray,
        val hmacKey: ByteArray,
    )

    /** @return 32B shared secret */
    fun computeConversationKey(
        privateKey: ByteArray,
        pubKey: ByteArray,
    ): ByteArray {
        val sharedX =
            SchnorrUtils.secp256k1.pubKeyTweakMul(h02 + pubKey, privateKey).copyOfRange(1, 33)
        return hkdf.extract(sharedX, saltPrefix)
    }

    class EncryptedInfo(
        val nonce: ByteArray,
        val ciphertext: ByteArray,
        val mac: ByteArray,
    ) {
        companion object {
            const val V: Int = 2

            fun decodePayload(payload: String): EncryptedInfo? {
                check(payload.length >= 132 || payload.length <= 87472) {
                    "Invalid payload length ${payload.length} for $payload"
                }
                check(payload[0] != '#') { "Unknown encryption version ${payload.get(0)}" }

                return try {
                    val byteArray = java.util.Base64.getDecoder().decode(payload)
                    check(byteArray[0].toInt() == V)
                    return EncryptedInfo(
                        nonce = byteArray.copyOfRange(1, 33),
                        ciphertext = byteArray.copyOfRange(33, byteArray.size - 32),
                        mac = byteArray.copyOfRange(byteArray.size - 32, byteArray.size),
                    )
                } catch (e: Exception) {
                    Log.w("NIP44v2", "Unable to Parse encrypted payload: $payload")
                    null
                }
            }
        }

        fun encodePayload(): String {
            return java.util.Base64.getEncoder()
                .encodeToString(
                    byteArrayOf(V.toByte()) + nonce + ciphertext + mac,
                )
        }
    }
}