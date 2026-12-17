package io.mosavi.android.media_preview.video

import android.net.Uri
import androidx.media3.datasource.DataSpec
import io.mosavi.android.sdk.util.FileEncryptUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class EncryptedVideoDataSourceTest {

    @After
    fun tearDown() {
        EncryptedVideoChunkRegistry.clearForTest()
    }

    @Test
    fun `read first chunk prefetches next four chunks`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val dataSpec = DataSpec.Builder()
            .setUri(fixture.uri)
            .build()

        dataSource.open(dataSpec)
        val buffer = ByteArray(1)
        val read = dataSource.read(buffer, 0, 1)

        assertEquals(1, read)
        // chunk 0 is loaded by open()'s combined prefetch and seeded into the registry instead of a separate chunk fetch,
        // so requestedChunkIndexes() (which counts requests aligned to a chunk start) doesn't include 0.
        waitUntil(timeoutMs = 1000) {
            fixture.executor.requestedChunkIndexes().containsAll(listOf(1, 2, 3, 4))
        }
        assertTrue(fixture.executor.requestedChunkIndexes().containsAll(listOf(1, 2, 3, 4)))
        assertEquals(0, fixture.executor.requestedChunkIndexes().count { it == 0 })

        dataSource.close()
    }

    @Test
    fun `close keeps shared prefetched chunk available for later session`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        fixture.executor.blockChunk(1)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val dataSpec = DataSpec.Builder()
            .setUri(fixture.uri)
            .build()

        dataSource.open(dataSpec)
        val buffer = ByteArray(1)
        assertEquals(1, dataSource.read(buffer, 0, 1))
        waitUntil(timeoutMs = 1000) { fixture.executor.requestedChunkIndexes().contains(1) }

        dataSource.close()
        fixture.executor.releaseChunk(1)

        val secondSession = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        secondSession.open(dataSpec)
        waitUntil(timeoutMs = 1000) {
            fixture.executor.requestedChunkIndexes().count { it == 1 } == 1
        }
        assertEquals(1, secondSession.read(buffer, 0, 1))

        secondSession.close()
    }

    @Test
    fun `reopen from seek position rebuilds prefetch window from new chunk`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 8, chunkSize = 4)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )

        dataSource.open(
            DataSpec.Builder()
                .setUri(fixture.uri)
                .build()
        )
        assertEquals(1, dataSource.read(ByteArray(1), 0, 1))
        waitUntil(timeoutMs = 1000) {
            fixture.executor.requestedChunkIndexes().containsAll(listOf(1, 2, 3, 4))
        }
        dataSource.close()

        val seekedDataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        seekedDataSource.open(
            DataSpec.Builder()
                .setUri(fixture.uri)
                .setPosition(4L * 4L)
                .build()
        )
        assertEquals(1, seekedDataSource.read(ByteArray(1), 0, 1))
        waitUntil(timeoutMs = 1000) {
            fixture.executor.requestedChunkIndexes().containsAll(listOf(4, 5, 6, 7))
        }

        seekedDataSource.close()
    }

    @Test
    fun `two data sources share prefetched chunk request`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        fixture.executor.blockChunk(1)
        val first = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val second = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val dataSpec = DataSpec.Builder()
            .setUri(fixture.uri)
            .build()

        first.open(dataSpec)
        second.open(dataSpec)
        assertEquals(1, first.read(ByteArray(1), 0, 1))
        waitUntil(timeoutMs = 1000) { fixture.executor.requestedChunkIndexes().count { it == 1 } == 1 }

        val secondReadDone = CountDownLatch(1)
        val secondReadThread = Thread {
            assertEquals(1, second.read(ByteArray(1), 0, 1))
            secondReadDone.countDown()
        }
        secondReadThread.start()

        Thread.sleep(100)
        assertEquals(1, fixture.executor.requestedChunkIndexes().count { it == 1 })

        fixture.executor.releaseChunk(1)
        assertTrue(secondReadDone.await(1, TimeUnit.SECONDS))

        first.close()
        second.close()
    }

    @Test
    fun `closing source cancels its prefetch but waiter still completes`() {
        // first triggers the chunk 1 prefetch (blocked); first.close calls cancel, making the chunk 1 fetch throw.
        // second re-fetches chunk 1 via the fallback path of [EncryptedVideoDataSource.getOrFetchChunk],
        // and should read 4 bytes normally without being dragged down by the cancel.
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        fixture.executor.blockChunk(1)
        val first = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val second = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val dataSpec = DataSpec.Builder()
            .setUri(fixture.uri)
            .build()

        first.open(dataSpec)
        second.open(dataSpec)
        assertEquals(1, first.read(ByteArray(1), 0, 1))
        waitUntil(timeoutMs = 1000) { fixture.executor.requestedChunkIndexes().count { it == 1 } == 1 }

        first.close()

        assertEquals(4, second.read(ByteArray(4), 0, 4))

        second.close()
    }

    @Test
    fun `registry acquire returns cached chunk instead of creating duplicate future`() {
        val uri = Uri.parse("https://example.com/video")
        val fileKeyBase64 = "key"
        val chunk = byteArrayOf(1, 2, 3)
        val handle = EncryptedVideoChunkRegistry.acquireChunk(
            uri = uri,
            fileKeyBase64 = fileKeyBase64,
            chunkIndex = 3,
        ) { chunk }
        assertTrue(handle is EncryptedVideoChunkRegistry.ChunkHandle.InFlight)
        val future = (handle as EncryptedVideoChunkRegistry.ChunkHandle.InFlight).future
        future.run()

        EncryptedVideoChunkRegistry.complete(uri, fileKeyBase64, 3, future, chunk)

        val result = EncryptedVideoChunkRegistry.acquireChunk(
            uri = uri,
            fileKeyBase64 = fileKeyBase64,
            chunkIndex = 3,
        ) { error("should not create new future when cache exists") }

        assertTrue(result is EncryptedVideoChunkRegistry.ChunkHandle.Cached)
        assertEquals(chunk.toList(), (result as EncryptedVideoChunkRegistry.ChunkHandle.Cached).chunk.toList())
    }

    @Test
    fun `open at position zero issues combined header plus chunk zero request`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )

        dataSource.open(DataSpec.Builder().setUri(fixture.uri).build())

        val ranges = fixture.executor.requestedRanges()
        // open() must trigger exactly one network request (combined header + chunk 0), starting at 0 with length > HEADER_BYTES.
        assertEquals(
            "expected exactly one combined fetch from open(), got ranges=$ranges",
            1,
            ranges.size,
        )
        val combined = ranges.first()
        assertEquals(0L, combined.first)
        assertTrue(
            "combined range should request more than just the header bytes, got=$combined",
            (combined.last - combined.first + 1L) > FileEncryptUtils.HEADER_BYTES.toLong(),
        )
        // chunk 0 is seeded into the registry by the combined request and shouldn't trigger a separate chunk fetch.
        assertEquals(0, fixture.executor.requestedChunkIndexes().count { it == 0 })

        // The first byte of the chunk 0 plaintext read should come from the registry cache: fixture plaintext=[1,1,1,1].
        val buffer = ByteArray(1)
        assertEquals(1, dataSource.read(buffer, 0, 1))
        assertEquals(1.toByte(), buffer[0])
        assertEquals(0, fixture.executor.requestedChunkIndexes().count { it == 0 })

        dataSource.close()
    }

    @Test
    fun `open at non-zero position fetches header only`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )

        dataSource.open(
            DataSpec.Builder()
                .setUri(fixture.uri)
                .setPosition(8L)
                .build()
        )

        val ranges = fixture.executor.requestedRanges()
        assertEquals(1, ranges.size)
        val headerOnly = ranges.first()
        assertEquals(0L, headerOnly.first)
        assertEquals(
            FileEncryptUtils.HEADER_BYTES.toLong(),
            headerOnly.last - headerOnly.first + 1L,
        )
        // chunk 0 should not have been prefetched in any way.
        assertEquals(0, fixture.executor.requestedChunkIndexes().count { it == 0 })

        dataSource.close()
    }

    @Test
    fun `reopen with cached header skips network entirely`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val dataSpec = DataSpec.Builder().setUri(fixture.uri).build()

        dataSource.open(dataSpec)
        val rangesAfterFirstOpen = fixture.executor.requestedRanges().size
        dataSource.close()

        dataSource.open(dataSpec)
        // Second open on the same instance: cachedHeader hits, so open() shouldn't send any range request.
        assertEquals(rangesAfterFirstOpen, fixture.executor.requestedRanges().size)

        dataSource.close()
    }

    @Test
    fun `combined preload handles short file with single chunk smaller than chunk size`() {
        // Small single-chunk file (originalSize < chunkSize): the combined prefetch should still seed chunk 0.
        val fixture = EncryptedVideoFixture.create(
            totalChunks = 1,
            chunkSize = 8,
            lastChunkPlaintextSize = 3,
        )
        val dataSource = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )

        dataSource.open(DataSpec.Builder().setUri(fixture.uri).build())

        val buffer = ByteArray(3)
        assertEquals(3, dataSource.read(buffer, 0, 3))
        assertEquals(1.toByte(), buffer[0])
        assertEquals(1.toByte(), buffer[1])
        assertEquals(1.toByte(), buffer[2])
        // chunk 0 is seeded by the combined request; read doesn't trigger a separate chunk fetch.
        assertEquals(0, fixture.executor.requestedChunkIndexes().count { it == 0 })

        dataSource.close()
    }

    @Test
    fun `close releases shared stream cache when last data source closes`() {
        val fixture = EncryptedVideoFixture.create(totalChunks = 6, chunkSize = 4)
        val dataSpec = DataSpec.Builder()
            .setUri(fixture.uri)
            .build()
        val first = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )
        val second = EncryptedVideoDataSource(
            fileKeyBase64 = fixture.fileKeyBase64,
            requestExecutor = fixture.executor,
        )

        first.open(dataSpec)
        second.open(dataSpec)
        assertEquals(1, first.read(ByteArray(1), 0, 1))
        waitUntil(timeoutMs = 1000) {
            EncryptedVideoChunkRegistry.streamCountForTest() == 1
        }

        first.close()
        assertEquals(1, EncryptedVideoChunkRegistry.streamCountForTest())

        second.close()
        assertEquals(0, EncryptedVideoChunkRegistry.streamCountForTest())
    }

    private fun waitUntil(timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) {
                return
            }
            Thread.sleep(10)
        }
        assertTrue(condition())
    }

    private class RecordingExecutor(
        private val uri: Uri,
        private val fileBytes: ByteArray,
        private val chunkRanges: List<IntRange>,
    ) : EncryptedVideoRequestExecutor {
        private val calls = CopyOnWriteArrayList<Int>()
        private val rangeCalls = CopyOnWriteArrayList<LongRange>()
        private val blockedChunks = ConcurrentHashMap<Int, CountDownLatch>()
        // On cancel, add the "currently blocked" chunk; it's removed after sliceFile hits, so the next fetch of the same chunk
        // (fallback re-fetch) goes through normally, simulating production's "a new socket isn't affected by the old cancel".
        private val pendingFailureChunks =
            java.util.Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())

        override fun execute(uri: Uri, position: Long, length: Long): ByteArray {
            val bytes = sliceFile(uri, position, length, allowShortRead = false)
            check(bytes.size.toLong() == length) {
                "execute() must read exactly length bytes, expected=$length actual=${bytes.size}"
            }
            return bytes
        }

        override fun executeUpToLength(uri: Uri, position: Long, length: Long): ByteArray {
            return sliceFile(uri, position, length, allowShortRead = true)
        }

        private fun sliceFile(
            uri: Uri,
            position: Long,
            length: Long,
            allowShortRead: Boolean,
        ): ByteArray {
            require(uri == this.uri)
            rangeCalls += position until (position + length)
            // Only requests whose start aligns exactly with chunk N's start count as a chunk N fetch;
            // the header request (position=0, length<HEADER_BYTES) and the combined prefetch (position=0, length>HEADER_BYTES)
            // are not separate chunk fetches -- the former shows up in rangeCalls, the latter both in rangeCalls and via chunk 0's
            // seed-into-registry.
            val matchedChunk = chunkRanges.indexOfFirst { it.first.toLong() == position }
            if (matchedChunk >= 0) {
                calls += matchedChunk
                blockedChunks[matchedChunk]?.await(1, TimeUnit.SECONDS)
                if (pendingFailureChunks.remove(matchedChunk)) {
                    throw IOException("Executor cancelled while fetching chunk=$matchedChunk")
                }
            }

            val start = position.toInt()
            val available = fileBytes.size - start
            if (!allowShortRead && available < length) {
                throw IllegalStateException(
                    "short read not allowed: position=$position length=$length fileSize=${fileBytes.size}"
                )
            }
            val take = minOf(length.toInt(), available.coerceAtLeast(0))
            return fileBytes.copyOfRange(start, start + take)
        }

        fun requestedChunkIndexes(): List<Int> = calls.toList()

        fun requestedRanges(): List<LongRange> = rangeCalls.toList()

        fun blockChunk(chunkIndex: Int) {
            blockedChunks[chunkIndex] = CountDownLatch(1)
        }

        fun releaseChunk(chunkIndex: Int) {
            blockedChunks.remove(chunkIndex)?.countDown()
        }

        override fun cancel() {
            blockedChunks.entries.toList().forEach { (idx, latch) ->
                pendingFailureChunks.add(idx)
                latch.countDown()
            }
        }
    }

    private data class EncryptedVideoFixture(
        val uri: Uri,
        val fileKeyBase64: String,
        val executor: RecordingExecutor,
    ) {
        companion object {
            fun create(
                totalChunks: Int,
                chunkSize: Int,
                lastChunkPlaintextSize: Int = chunkSize,
            ): EncryptedVideoFixture {
                require(lastChunkPlaintextSize in 1..chunkSize) {
                    "lastChunkPlaintextSize must be in 1..chunkSize"
                }
                val uri = Uri.parse("https://example.com/video")
                val baseNonce = ByteArray(12) { index -> (index + 1).toByte() }
                val fileKey = ByteArray(32) { index -> index.toByte() }
                val originalSize = (chunkSize.toLong() * (totalChunks - 1)) + lastChunkPlaintextSize
                val headerBytes = FileEncryptUtils.buildHeader(
                    chunkSize = chunkSize.toLong(),
                    totalChunks = totalChunks,
                    originalSize = originalSize,
                    baseNonce = baseNonce,
                )
                val encryptedChunks = buildList {
                    repeat(totalChunks) { chunkIndex ->
                        val plainSize = if (chunkIndex == totalChunks - 1) lastChunkPlaintextSize else chunkSize
                        val plaintext = ByteArray(plainSize) { (chunkIndex + 1).toByte() }
                        val nonce = FileEncryptUtils.deriveChunkNonce(baseNonce, chunkIndex)
                        add(FileEncryptUtils.aesGcmEncrypt(plaintext, fileKey, nonce))
                    }
                }
                val fileBytes = ByteArray(
                    headerBytes.size + encryptedChunks.sumOf { it.size }
                )
                var cursor = 0
                System.arraycopy(headerBytes, 0, fileBytes, cursor, headerBytes.size)
                cursor += headerBytes.size
                val chunkRanges = encryptedChunks.map { encryptedChunk ->
                    val start = cursor
                    System.arraycopy(encryptedChunk, 0, fileBytes, cursor, encryptedChunk.size)
                    cursor += encryptedChunk.size
                    start until cursor
                }
                return EncryptedVideoFixture(
                    uri = uri,
                    fileKeyBase64 = Base64.getEncoder().encodeToString(fileKey),
                    executor = RecordingExecutor(uri, fileBytes, chunkRanges),
                )
            }
        }
    }
}
