package io.mosavi.android.media_preview.video

import androidx.media3.common.C
import io.mosavi.android.sdk.util.FileEncryptUtils

data class EncryptedVideoRangeLayout(
    val chunkSize: Int,
    val totalChunks: Int,
    val originalSize: Long,
) {
    init {
        require(chunkSize > 0) { "chunkSize must be > 0, got $chunkSize" }
        require(totalChunks > 0) { "totalChunks must be > 0, got $totalChunks" }
        require(originalSize >= 0L) { "originalSize must be >= 0, got $originalSize" }
    }

    fun resolve(position: Long, length: Long): EncryptedVideoRange {
        require(position in 0..originalSize) { "position out of bounds: $position" }
        require(length == C.LENGTH_UNSET.toLong() || length >= 0L) {
            "length must be non-negative or LENGTH_UNSET, got $length"
        }

        val plaintextLength = if (length == C.LENGTH_UNSET.toLong()) {
            originalSize - position
        } else {
            minOf(length, originalSize - position)
        }

        val startChunkLong = (position / chunkSize.toLong()).coerceAtMost((totalChunks - 1).toLong())
        require(startChunkLong <= Int.MAX_VALUE.toLong()) {
            "startChunkIndex too large: $startChunkLong"
        }
        val startChunkIndex = startChunkLong.toInt()
        if (plaintextLength == 0L) {
            val emptyEncryptedStart = encryptedChunkStart(startChunkIndex) - 1L
            return EncryptedVideoRange(
                startChunkIndex = startChunkIndex,
                endChunkIndex = startChunkIndex,
                encryptedStart = emptyEncryptedStart,
                encryptedEnd = emptyEncryptedStart - 1L,
                plaintextOffsetInFirstChunk = 0,
                plaintextLength = 0L,
            )
        }

        val endChunkLong = (position + plaintextLength - 1) / chunkSize.toLong()
        require(endChunkLong <= Int.MAX_VALUE.toLong()) {
            "endChunkIndex too large: $endChunkLong"
        }
        val endChunkIndex = endChunkLong.toInt()

        require(endChunkIndex in startChunkIndex until totalChunks) {
            "resolved chunk range out of bounds: $startChunkIndex..$endChunkIndex"
        }

        return EncryptedVideoRange(
            startChunkIndex = startChunkIndex,
            endChunkIndex = endChunkIndex,
            encryptedStart = encryptedChunkStart(startChunkIndex),
            encryptedEnd = encryptedChunkEnd(endChunkIndex),
            plaintextOffsetInFirstChunk = (position % chunkSize).toInt(),
            plaintextLength = plaintextLength,
        )
    }

    fun encryptedOffsetForChunk(chunkIndex: Int): Long {
        return FileEncryptUtils.HEADER_BYTES.toLong() + chunkIndex.toLong() * (chunkSize.toLong() + FileEncryptUtils.GCM_TAG_BYTES)
    }

    fun encryptedSizeForChunk(chunkIndex: Int): Long {
        return plainChunkSize(chunkIndex) + FileEncryptUtils.GCM_TAG_BYTES
    }

    fun plainChunkSize(chunkIndex: Int): Long {
        return if (chunkIndex < totalChunks - 1) {
            chunkSize.toLong()
        } else {
            val consumed = chunkSize.toLong() * (totalChunks - 1)
            (originalSize - consumed).coerceAtLeast(0L)
        }
    }

    private fun encryptedChunkStart(chunkIndex: Int): Long {
        return encryptedOffsetForChunk(chunkIndex)
    }

    private fun encryptedChunkEnd(chunkIndex: Int): Long {
        return encryptedOffsetForChunk(chunkIndex) + encryptedSizeForChunk(chunkIndex) - 1L
    }
}

data class EncryptedVideoRange(
    val startChunkIndex: Int,
    val endChunkIndex: Int,
    val encryptedStart: Long,
    val encryptedEnd: Long,
    val plaintextOffsetInFirstChunk: Int,
    val plaintextLength: Long,
)
