package io.mosavi.android.media_preview.uploader

import io.mosavi.android.sdk.util.FileEncryptUtils

internal data class EncryptedVideoUploadPlan(
    val cryptoChunkSize: Long,
    val totalCryptoChunks: Int,
    val cryptoChunksPerUploadPart: Int,
    val encryptedSize: Long,
) {
    val encryptedFullCryptoChunkSize: Long = cryptoChunkSize + FileEncryptUtils.GCM_TAG_BYTES
    val regularUploadPartSize: Long = cryptoChunksPerUploadPart * encryptedFullCryptoChunkSize
    val initPartSize: Long = FileEncryptUtils.HEADER_BYTES + regularUploadPartSize

    fun cryptoChunkRangeForUploadPart(partNumber: Int): IntRange {
        require(partNumber >= 1) { "partNumber must be >= 1, got $partNumber" }
        val start = (partNumber - 1) * cryptoChunksPerUploadPart
        if (start >= totalCryptoChunks) {
            return IntRange.EMPTY
        }
        val endExclusive = minOf(start + cryptoChunksPerUploadPart, totalCryptoChunks)
        return start until endExclusive
    }

    companion object {
        const val S3_MIN_UPLOAD_PART_SIZE = 5L * 1024 * 1024

        fun create(
            originalSize: Long,
            cryptoChunkSize: Long,
        ): EncryptedVideoUploadPlan {
            require(originalSize >= 0L) { "originalSize must be >= 0, got $originalSize" }
            require(cryptoChunkSize > 0L) { "cryptoChunkSize must be > 0, got $cryptoChunkSize" }
            require(cryptoChunkSize <= Int.MAX_VALUE) {
                "cryptoChunkSize must fit header int, got $cryptoChunkSize"
            }

            val totalCryptoChunks = ceilDiv(originalSize, cryptoChunkSize).coerceAtLeast(1L)
            require(totalCryptoChunks <= Int.MAX_VALUE) {
                "totalCryptoChunks must fit int, got $totalCryptoChunks"
            }

            val encryptedFullCryptoChunkSize = cryptoChunkSize + FileEncryptUtils.GCM_TAG_BYTES
            val cryptoChunksPerUploadPart = ceilDiv(
                S3_MIN_UPLOAD_PART_SIZE,
                encryptedFullCryptoChunkSize,
            ).coerceAtLeast(1L)
            require(cryptoChunksPerUploadPart <= Int.MAX_VALUE) {
                "cryptoChunksPerUploadPart must fit int, got $cryptoChunksPerUploadPart"
            }

            return EncryptedVideoUploadPlan(
                cryptoChunkSize = cryptoChunkSize,
                totalCryptoChunks = totalCryptoChunks.toInt(),
                cryptoChunksPerUploadPart = cryptoChunksPerUploadPart.toInt(),
                encryptedSize = FileEncryptUtils.computeEncryptedSize(
                    originalSize = originalSize,
                    totalChunks = totalCryptoChunks.toInt(),
                ),
            )
        }

        private fun ceilDiv(value: Long, divisor: Long): Long {
            return if (value == 0L) 0L else ((value - 1L) / divisor) + 1L
        }
    }
}
