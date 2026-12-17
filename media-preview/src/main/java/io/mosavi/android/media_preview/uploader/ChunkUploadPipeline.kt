package io.mosavi.android.media_preview.uploader

import io.mosavi.android.media_preview.model.PresignedUrlData
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

internal suspend fun uploadWithChunkPipeline(
    presignedUrls: List<PresignedUrlData>,
    chunkUploadPool: ChunkUploadPool,
    prepareChunk: suspend (PresignedUrlData) -> PreparedChunk,
    uploadChunk: suspend (PreparedChunk) -> Unit,
    onChunkUploaded: (completedCount: Int) -> Unit = {},
) {
    if (presignedUrls.isEmpty()) return

    coroutineScope {
        val channel = Channel<PreparedChunk>(capacity = 1)
        val completedCount = AtomicInteger(0)
        val consumerCount = presignedUrls.size.coerceAtMost(chunkUploadPool.maxConcurrency)

        launch {
            try {
                for (urlData in presignedUrls) {
                    ensureActive()
                    channel.send(prepareChunk(urlData))
                }
            } finally {
                channel.close()
            }
        }

        repeat(consumerCount) {
            launch {
                for (preparedChunk in channel) {
                    chunkUploadPool.withSlot {
                        uploadChunk(preparedChunk)
                    }
                    onChunkUploaded(completedCount.incrementAndGet())
                }
            }
        }
    }
}
