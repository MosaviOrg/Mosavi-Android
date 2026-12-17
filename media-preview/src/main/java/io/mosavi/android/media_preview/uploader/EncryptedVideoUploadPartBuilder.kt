package io.mosavi.android.media_preview.uploader

import io.mosavi.android.sdk.util.FileEncryptUtils
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal object EncryptedVideoUploadPartBuilder {

    fun build(
        inputStream: InputStream,
        plan: EncryptedVideoUploadPlan,
        partNumber: Int,
        originalSize: Long,
        header: ByteArray,
        fileKey: ByteArray,
        baseNonce: ByteArray,
    ): ByteArray {
        val cryptoChunkRange = plan.cryptoChunkRangeForUploadPart(partNumber)
        require(!cryptoChunkRange.isEmpty()) {
            "No crypto chunks for partNumber=$partNumber totalCryptoChunks=${plan.totalCryptoChunks}"
        }

        val output = ByteArrayOutputStream()
        if (cryptoChunkRange.first == 0) {
            output.write(header)
        }

        val firstChunkOffset = cryptoChunkRange.first.toLong() * plan.cryptoChunkSize
        ChunkReader.skipBytes(inputStream, firstChunkOffset)

        for (chunkIndex in cryptoChunkRange) {
            val chunkOffset = chunkIndex.toLong() * plan.cryptoChunkSize
            val plaintextSize = minOf(plan.cryptoChunkSize, originalSize - chunkOffset).coerceAtLeast(0L)
            val plaintext = ChunkReader.readNextData(inputStream, plaintextSize)
            val chunkNonce = FileEncryptUtils.deriveChunkNonce(baseNonce, chunkIndex)
            val encrypted = FileEncryptUtils.aesGcmEncrypt(plaintext, fileKey, chunkNonce)
            output.write(encrypted)
        }

        return output.toByteArray()
    }
}
