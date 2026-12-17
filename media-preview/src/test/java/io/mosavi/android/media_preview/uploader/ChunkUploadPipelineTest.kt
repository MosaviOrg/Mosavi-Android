package io.mosavi.android.media_preview.uploader

import io.mosavi.android.media_preview.model.PresignedUrlData
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkUploadPipelineTest {

    @Test
    fun `chunk pipeline respects global upload pool concurrency`() = runBlocking {
        val pool = ChunkUploadPool(maxConcurrency = 2)
        val activeUploads = AtomicInteger(0)
        val maxObservedConcurrency = AtomicInteger(0)
        val uploadedParts = CopyOnWriteArrayList<Int>()
        val urls = (1..4).map { partNumber ->
            PresignedUrlData(partNumber = partNumber, url = "https://example.com/$partNumber", expiresIn = 60)
        }

        uploadWithChunkPipeline(
            presignedUrls = urls,
            chunkUploadPool = pool,
            prepareChunk = { urlData ->
                PreparedChunk(
                    partNumber = urlData.partNumber,
                    presignedUrl = urlData.url,
                    data = byteArrayOf(urlData.partNumber.toByte()),
                )
            },
            uploadChunk = { preparedChunk ->
                val current = activeUploads.incrementAndGet()
                maxObservedConcurrency.updateAndGet { maxOf(it, current) }
                delay(50)
                uploadedParts += preparedChunk.partNumber
                activeUploads.decrementAndGet()
            },
        )

        assertEquals(listOf(1, 2, 3, 4), uploadedParts.sorted())
        assertTrue(maxObservedConcurrency.get() <= 2)
    }
}
