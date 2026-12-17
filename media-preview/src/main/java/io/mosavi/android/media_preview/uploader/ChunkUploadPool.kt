package io.mosavi.android.media_preview.uploader

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class ChunkUploadPool(
    val maxConcurrency: Int,
) {
    private val semaphore = Semaphore(maxConcurrency)

    suspend fun <T> withSlot(block: suspend () -> T): T {
        return semaphore.withPermit {
            block()
        }
    }
}
