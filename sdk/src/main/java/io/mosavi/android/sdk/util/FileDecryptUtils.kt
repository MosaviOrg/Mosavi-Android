package io.mosavi.android.sdk.util

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * File download decryption utility.
 *
 * Decryption flow:
 *   1. Decode file_key (32B) from extra.file_key (Base64)
 *   2. Read the first 32-byte header and parse base_nonce, chunkSize, totalChunks, originalSize
 *   3. Read the ciphertext chunk by chunk (chunkSize + GCM_TAG_BYTES), deriving chunk_nonce as base_nonce XOR chunkIndex
 *   4. Decrypt each chunk with AES-256-GCM and output the plaintext
 */
object FileDecryptUtils {
    private const val SUPPORTED_VERSION = 1


    /**
     * Streaming decryption: reads the encrypted stream from [input], decrypts chunk by chunk and writes to [output].
     * Peak memory ≈ 2 × chunkSize (one ciphertext buf + one plaintext buf), independent of total file size.
     * The caller is responsible for closing [input] and [output].
     *
     * @param input          Input stream of the encrypted file (header + encrypted chunks)
     * @param output         Plaintext output stream (FileOutputStream / ByteArrayOutputStream etc.)
     * @param fileKeyBase64  Base64-encoded file_key (32B)
     *
     * @throws IllegalArgumentException when the decoded file key or encrypted header is invalid.
     * @throws IOException when the encrypted stream is truncated or cannot be fully read.
     * @throws Exception when AES-GCM decryption fails because the ciphertext or authentication tag is invalid.
     */
    fun decryptFile(input: InputStream, output: OutputStream, fileKeyBase64: String) {
        val fileKey = Base64.decode(fileKeyBase64, Base64.NO_WRAP)
        require(fileKey.size == 32) { "file_key must be 32 bytes, got ${fileKey.size}" }

        // 1. Read and parse the header
        val headerBytes = ByteArray(FileEncryptUtils.HEADER_BYTES)
        input.readFully(headerBytes)
        val header = FileEncryptUtils.parseHeader(headerBytes)
        val headerHex = headerBytes.joinToString("") { "%02x".format(it) }
        L.i(
            "FileDecryptUtils decryptFile() headerHex=$headerHex version=${header.version} " +
                    "chunkSize=${header.chunkSize} totalChunks=${header.totalChunks} " +
                    "originalSize=${header.originalSize} baseNonce=" +
                    header.baseNonce.joinToString("") { "%02x".format(it) }
        )
        validateHeader(header, headerHex)

        // 2. Decrypt and write out chunk by chunk
        for (chunkIndex in 0 until header.totalChunks) {
            // The last chunk may be smaller than chunkSize
            val isLastChunk = chunkIndex == header.totalChunks - 1
            val expectedPlainSize = if (isLastChunk) {
                val remainder = header.originalSize % header.chunkSize
                if (remainder == 0L) header.chunkSize.toLong() else remainder
            } else {
                header.chunkSize.toLong()
            }
            val expectedEncSize = (expectedPlainSize + FileEncryptUtils.GCM_TAG_BYTES).toInt()

            val encryptedChunk = ByteArray(expectedEncSize)
            input.readFully(encryptedChunk)

            val chunkNonce = FileEncryptUtils.deriveChunkNonce(header.baseNonce, chunkIndex)
            val plaintext = FileEncryptUtils.aesGcmDecrypt(encryptedChunk, fileKey, chunkNonce)
            output.write(plaintext)
        }
        output.flush()
    }

    /**
     * Convenience method: decrypts into an in-memory ByteArray. Only for small files (a few MB at most);
     * for large files use the decryptFile above that writes directly to an OutputStream/File to avoid OOM.
     *
     * @throws IllegalArgumentException when the decoded file key or encrypted header is invalid.
     * @throws IOException when the encrypted stream is truncated or cannot be fully read.
     * @throws Exception when AES-GCM decryption fails because the ciphertext or authentication tag is invalid.
     */
    fun decryptFile(inputStream: InputStream, fileKeyBase64: String): ByteArray {
        val output = ByteArrayOutputStream()
        decryptFile(inputStream, output, fileKeyBase64)
        return output.toByteArray()
    }

    /**
     * Reads exactly the given number of bytes from an InputStream.
     */
    private fun InputStream.readFully(buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val bytesRead = read(buffer, offset, buffer.size - offset)
            if (bytesRead == -1) {
                throw IOException("Unexpected end of stream: expected ${buffer.size} bytes, got $offset")
            }
            offset += bytesRead
        }
    }

    private fun validateHeader(header: FileEncryptUtils.FileHeader, headerHex: String) {
        require(header.version == SUPPORTED_VERSION) {
            "Invalid encrypted file header version=${header.version} headerHex=$headerHex"
        }
        require(header.chunkSize in 1..FileEncryptUtils.CHUNK_SIZE.toInt()) {
            "Invalid encrypted file chunkSize=${header.chunkSize} headerHex=$headerHex"
        }
        require(header.totalChunks > 0) {
            "Invalid encrypted file totalChunks=${header.totalChunks} headerHex=$headerHex"
        }
        require(header.originalSize >= 0L) {
            "Invalid encrypted file originalSize=${header.originalSize} headerHex=$headerHex"
        }

        val expectedTotalChunks =
            if (header.originalSize == 0L) 1 else ((header.originalSize - 1) / header.chunkSize) + 1
        require(expectedTotalChunks == header.totalChunks.toLong()) {
            "Invalid encrypted file chunk metadata expectedTotalChunks=$expectedTotalChunks " +
                    "actual=${header.totalChunks} headerHex=$headerHex"
        }
    }
}
