package io.mosavi.android.sdk.util

import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * File upload encryption utility.
 *
 * Flow:
 *   file_hash  → HKDF → file_key (32B) + base_nonce (12B)
 *   file_hash  → SHA-256("file-id:v1" + chunkSize_be8 + file_hash_bytes) → file_id (sent to the server)
 *   per-chunk  → base_nonce XOR chunkIndex(4B BE, right-aligned) → chunk_nonce
 *   per-chunk  → AES-256-GCM(plaintext, file_key, chunk_nonce) → ciphertext + 16B tag
 *   chunk 0    → 32B Header + ciphertext + tag
 *   chunk N>0  → ciphertext + tag
 */
object FileEncryptUtils {

    /** Default chunk size: 5 MB */
    const val CHUNK_SIZE = 5L * 1024 * 1024

    /** AES-GCM authentication tag size (bytes) */
    const val GCM_TAG_BYTES = 16

    /** Header size: 1 + 4 + 4 + 8 + 12 + 3 = 32 bytes */
    const val HEADER_BYTES = 32

    /** Reserved field size (bytes), at offset 29, currently filled with 0x00 */
    private const val RESERVED_BYTES = 3

    private val SALT = "file:salt:v1".toByteArray(Charsets.UTF_8)
    private val KEY_INFO_PREFIX = "file-key:v1".toByteArray(Charsets.UTF_8)
    private val NONCE_INFO_PREFIX = "file-nonce:v1".toByteArray(Charsets.UTF_8)
    private val FILE_ID_PREFIX = "file-id:v1".toByteArray(Charsets.UTF_8)

    // ── Key derivation ────────────────────────────────────────────────────────

    /**
     * file_id = SHA-256("file-id:v1" + chunkSize_be8 + file_hash_bytes)
     * Used for instant-upload checks and as the server identifier (contains no plaintext hash info).
     */
    fun computeFileId(
        fileHashBytes: ByteArray,
        chunkSize: Long = CHUNK_SIZE,
        clientKeySaltBytes: ByteArray,
    ): String {
        val chunkSizeBe8 = chunkSizeToBe8(chunkSize)
        val saltBytes = requireClientKeySaltBytes(clientKeySaltBytes)
        return sha256(FILE_ID_PREFIX + chunkSizeBe8 + saltBytes + fileHashBytes).toHex()
    }

    /**
     * file_key = HKDF(ikm=fileHashBytes, salt="file:salt:v1",
     *                  info="file-key:v1" + chunkSize_be8, len=32)
     */
    fun deriveFileKey(
        fileHashBytes: ByteArray,
        chunkSize: Long = CHUNK_SIZE,
        clientKeySaltBytes: ByteArray,
    ): ByteArray {
        val info = KEY_INFO_PREFIX + chunkSizeToBe8(chunkSize)
        return hkdf(
            ikm = fileHashBytes,
            salt = SALT + requireClientKeySaltBytes(clientKeySaltBytes),
            info = info,
            length = 32,
        )
    }

    /**
     * base_nonce = HKDF(ikm=fileHashBytes, salt="file:salt:v1",
     *                    info="file-nonce:v1" + chunkSize_be8, len=12)
     */
    fun deriveBaseNonce(
        fileHashBytes: ByteArray,
        chunkSize: Long = CHUNK_SIZE,
        clientKeySaltBytes: ByteArray,
    ): ByteArray {
        val info = NONCE_INFO_PREFIX + chunkSizeToBe8(chunkSize)
        return hkdf(
            ikm = fileHashBytes,
            salt = SALT + requireClientKeySaltBytes(clientKeySaltBytes),
            info = info,
            length = 12,
        )
    }

    /**
     * chunk_nonce = base_nonce XOR chunkIndex (4 bytes BE, right-aligned to 12 bytes)
     * i.e. [0,0,0,0,0,0,0,0, b0,b1,b2,b3] XOR base_nonce
     */
    fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        val nonce = baseNonce.copyOf()
        val idx = ByteBuffer.allocate(4).putInt(chunkIndex).array()
        // XOR the last 4 bytes (right-aligned)
        for (i in 0..3) {
            nonce[8 + i] = (nonce[8 + i].toInt() xor idx[i].toInt()).toByte()
        }
        return nonce
    }

    // ── Header ───────────────────────────────────────────────────────────────

    /**
     * Builds the 32-byte header (prepended only to chunk 0):
     * [version=0x01 (1B)] [chunkSize (4B BE)] [totalChunks (4B BE)] [originalSize (8B BE)] [base_nonce (12B)] [reserved (3B)]
     */
    fun buildHeader(
        chunkSize: Long,
        totalChunks: Int,
        originalSize: Long,
        baseNonce: ByteArray,
    ): ByteArray {
        require(baseNonce.size == 12) { "base_nonce must be 12 bytes, got ${baseNonce.size}" }
        return ByteBuffer.allocate(HEADER_BYTES).apply {
            put(0x01.toByte())         // version
            putInt(chunkSize.toInt())  // chunkSize (4B BE)
            putInt(totalChunks)        // totalChunks (4B BE)
            putLong(originalSize)      // originalSize (8B BE)
            put(baseNonce)             // base_nonce (12B)
            put(ByteArray(RESERVED_BYTES)) // reserved (3B, 0x00)
        }.array()
    }

    // ── Header parsing ──────────────────────────────────────────────────────

    /**
     * Parses the 32-byte header and returns the result.
     * [version (1B)] [chunkSize (4B BE)] [totalChunks (4B BE)] [originalSize (8B BE)] [base_nonce (12B)] [reserved (3B)]
     */
    data class FileHeader(
        val version: Int,
        val chunkSize: Int,
        val totalChunks: Int,
        val originalSize: Long,
        val baseNonce: ByteArray,
    )

    /**
     * Parses the 32-byte file header.
     *
     * @throws IllegalArgumentException when [header] is shorter than HEADER_BYTES.
     */
    fun parseHeader(header: ByteArray): FileHeader {
        require(header.size >= HEADER_BYTES) { "Header must be at least $HEADER_BYTES bytes, got ${header.size}" }
        val buf = ByteBuffer.wrap(header)
        val version = buf.get().toInt() and 0xFF
        val chunkSize = buf.getInt()
        val totalChunks = buf.getInt()
        val originalSize = buf.getLong()
        val baseNonce = ByteArray(12)
        buf.get(baseNonce)
        // skip 3 bytes reserved
        return FileHeader(version, chunkSize, totalChunks, originalSize, baseNonce)
    }

    // ── Encryption / Decryption ─────────────────────────────────────────────

    /**
     * AES-256-GCM encryption.
     * Returns: ciphertext + 16-byte GCM authentication tag (appended automatically by Java Cipher).
     */
    fun aesGcmEncrypt(plaintext: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BYTES * 8, nonce),
        )
        return cipher.doFinal(plaintext)
    }

    /**
     * AES-256-GCM decryption.
     * Input: ciphertext + 16-byte GCM tag.
     * Returns: plaintext.
     */
    fun aesGcmDecrypt(ciphertext: ByteArray, key: ByteArray, nonce: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BYTES * 8, nonce),
        )
        return cipher.doFinal(ciphertext)
    }

    // ── Size helpers ─────────────────────────────────────────────────────────

    /**
     * Total size after encryption:
     * = HEADER_BYTES + originalSize + totalChunks * GCM_TAG_BYTES
     */
    fun computeEncryptedSize(originalSize: Long, totalChunks: Int): Long =
        HEADER_BYTES + originalSize + totalChunks.toLong() * GCM_TAG_BYTES

    // ── Utilities ─────────────────────────────────────────────────────────────

    /**
     * Lowercase hex → ByteArray.
     *
     * @throws IllegalStateException when [hex] has an odd length.
     * @throws NumberFormatException when [hex] contains non-hex characters.
     */
    fun hexToBytes(hex: String): ByteArray {
        check(hex.length % 2 == 0) { "Invalid hex length: ${hex.length}" }
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    /**
     * Parses the client key salt hex provided by the server/env config.
     *
     * @throws IllegalArgumentException when [hex] is blank, has invalid hex format,
     * or does not decode to exactly 32 bytes.
     * @throws IllegalStateException when [hex] has an odd length.
     */
    fun parseClientKeySaltHex(hex: String): ByteArray {
        require(hex.isNotBlank()) { "client key salt hex is blank" }
        val saltBytes = hexToBytes(hex)
        return requireClientKeySaltBytes(saltBytes)
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    // ── HKDF (RFC 5869) ───────────────────────────────────────────────────────

    /**
     * HKDF-Extract + HKDF-Expand (HmacSHA256).
     * Supports info of any length.
     */
    private fun hkdf(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        // Extract: PRK = HMAC-SHA256(salt, IKM)
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        // Expand: OKM = T(1) || T(2) || ...
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        val hashLen = 32
        val n = (length + hashLen - 1) / hashLen
        val okm = ByteArray(n * hashLen)
        var t = ByteArray(0)
        for (i in 1..n) {
            mac.reset()
            mac.update(t)
            mac.update(info)
            mac.update(i.toByte())
            t = mac.doFinal()
            System.arraycopy(t, 0, okm, (i - 1) * hashLen, hashLen)
        }
        return okm.copyOf(length)
    }

    private fun sha256(data: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(data)

    private fun chunkSizeToBe8(chunkSize: Long): ByteArray =
        ByteBuffer.allocate(8).putLong(chunkSize).array()

    private fun requireClientKeySaltBytes(clientKeySaltBytes: ByteArray): ByteArray {
        require(clientKeySaltBytes.size == 32) {
            "client key salt must be 32 bytes, got ${clientKeySaltBytes.size}"
        }
        return clientKeySaltBytes
    }
}
