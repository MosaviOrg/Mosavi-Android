package io.mosavi.android.media_preview.video

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import io.mosavi.android.sdk.util.FileEncryptUtils
import io.mosavi.android.sdk.util.L
import java.io.IOException
import java.util.Base64
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask

/**
 * Lazy streaming DataSource for Moss encrypted video files.
 *
 * Key design:
 * - [open] only fetches the 32-byte header, validates it, and returns plaintext length.
 * - [read] lazily fetches and decrypts one plaintext chunk at a time as ExoPlayer requests bytes.
 * - Once the current chunk is available, the next PREFETCH_CHUNK_COUNT chunks are prefetched in
 *   the background to reduce stalls without delaying first-frame playback.
 * - The encrypted transport path can use a shared disk cache outside this class.
 */
@UnstableApi
class EncryptedVideoDataSource(
    private val fileKeyBase64: String,
    private val requestExecutor: EncryptedVideoRequestExecutor,
) : BaseDataSource(/* isNetwork= */ true) {

    companion object {
        private const val PREFETCH_CHUNK_COUNT = 4
        private val PREFETCH_EXECUTOR: ExecutorService = Executors.newFixedThreadPool(PREFETCH_CHUNK_COUNT)
    }

    // Cached across open/close for same URI
    private var cachedHeader: FileEncryptUtils.FileHeader? = null
    private var cachedHeaderUri: Uri? = null
    private var cachedFileKey: ByteArray? = null
    private val dataSourceId = Integer.toHexString(System.identityHashCode(this))
    private var currentDebugKey: EncryptedVideoChunkRegistry.DebugKey? = null
    private var retainedStream = false

    // Per-open state
    private var currentUri: Uri? = null
    private var opened = false
    private var layout: EncryptedVideoRangeLayout? = null
    private var plaintextPosition: Long = 0L
    private var plaintextEnd: Long = 0L // exclusive

    private val loggedCacheHits = ConcurrentHashMap.newKeySet<Int>()
    private var firstReadLogged = false

    override fun open(dataSpec: DataSpec): Long {
        if (opened) {
            throw IOException("DataSource already opened")
        }
        VideoPerfTrace.markWith(
            "data_source_open_start",
            "dataSourceId=$dataSourceId position=${dataSpec.position} length=${dataSpec.length}",
        )
        transferInitializing(dataSpec)
        val requestUri = dataSpec.uri

        try {
            val fileKey = try {
                cachedFileKey ?: decodeFileKey(fileKeyBase64).also { cachedFileKey = it }
            } catch (e: Exception) {
                throw IOException("Invalid file key", e)
            }

            val headerCached = cachedHeader != null && cachedHeaderUri == requestUri
            // Combined prefetch condition: position=0 and the header isn't cached locally. Other paths (seeking for moov / cached resume)
            // keep plain header-only fetches.
            val shouldCombinePreload = !headerCached && dataSpec.position == 0L
            var preloadedChunk0Plaintext: ByteArray? = null
            val headerFetchStartNs = System.nanoTime()
            val header = try {
                when {
                    headerCached -> cachedHeader ?: throw IOException("Missing cached header")
                    shouldCombinePreload -> {
                        clearLocalChunkState()
                        val (h, chunk0) = fetchHeaderAndChunk0(requestUri, fileKey)
                        cachedHeader = h
                        cachedHeaderUri = requestUri
                        preloadedChunk0Plaintext = chunk0
                        h
                    }
                    else -> {
                        clearLocalChunkState()
                        fetchHeader(requestUri).also {
                            cachedHeader = it
                            cachedHeaderUri = requestUri
                        }
                    }
                }
            } catch (e: Exception) {
                throw IOException("Failed to load encrypted header", e)
            }
            val headerFetchMs = (System.nanoTime() - headerFetchStartNs) / 1_000_000
            VideoPerfTrace.markWith(
                "header_ready",
                "cached=$headerCached fetchMs=$headerFetchMs combinedPreload=$shouldCombinePreload chunk0Preloaded=${preloadedChunk0Plaintext != null} totalChunks=${header.totalChunks} chunkSize=${header.chunkSize}",
            )

            try {
                validateHeader(header)
            } catch (e: Exception) {
                throw IOException("Invalid encrypted header", e)
            }

            val currentLayout = EncryptedVideoRangeLayout(
                chunkSize = header.chunkSize,
                totalChunks = header.totalChunks,
                originalSize = header.originalSize,
            )

            val plaintextLength = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
                header.originalSize - dataSpec.position
            } else {
                minOf(dataSpec.length, header.originalSize - dataSpec.position)
            }

            // Commit state only after all validation succeeded.
            currentUri = requestUri
            layout = currentLayout
            plaintextPosition = dataSpec.position
            plaintextEnd = dataSpec.position + plaintextLength
            currentDebugKey = EncryptedVideoChunkRegistry.debugKey(requestUri, fileKeyBase64)
            clearLocalChunkState()
            firstReadLogged = false
            EncryptedVideoChunkRegistry.retain(requestUri, fileKeyBase64)
            retainedStream = true
            opened = true
            transferStarted(dataSpec)

            preloadedChunk0Plaintext?.let { plaintext ->
                seedChunk0(requestUri, plaintext)
                VideoPerfTrace.markWith(
                    "chunk_zero_preloaded",
                    "size=${plaintext.size}",
                )
            }

            VideoPerfTrace.markWith("data_source_open_end", "plaintextLength=$plaintextLength")
            return plaintextLength
        } catch (e: IOException) {
            releaseRetainedStream()
            currentUri = null
            layout = null
            plaintextPosition = 0L
            plaintextEnd = 0L
            currentDebugKey = null
            clearLocalChunkState()
            opened = false
            throw e
        } catch (e: Exception) {
            releaseRetainedStream()
            currentUri = null
            layout = null
            plaintextPosition = 0L
            plaintextEnd = 0L
            currentDebugKey = null
            clearLocalChunkState()
            opened = false
            throw IOException("Failed to open encrypted video data source", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (plaintextPosition >= plaintextEnd) return C.RESULT_END_OF_INPUT

        val currentLayout = layout ?: return C.RESULT_END_OF_INPUT
        val header = cachedHeader ?: return C.RESULT_END_OF_INPUT
        val fileKey = cachedFileKey ?: return C.RESULT_END_OF_INPUT
        val uri = currentUri ?: return C.RESULT_END_OF_INPUT

        val isFirstRead = !firstReadLogged
        if (isFirstRead) {
            firstReadLogged = true
            VideoPerfTrace.markWith(
                "first_read_start",
                "plaintextPosition=$plaintextPosition length=$length",
            )
        }

        var totalRead = 0
        while (totalRead < length && plaintextPosition < plaintextEnd) {
            val chunkIndex = (plaintextPosition / currentLayout.chunkSize).toInt()
            val decryptedChunk = getOrFetchChunk(uri, chunkIndex, currentLayout, header, fileKey)
            val offsetInChunk = (plaintextPosition % currentLayout.chunkSize).toInt()
            val availableInChunk = decryptedChunk.size - offsetInChunk
            if (availableInChunk <= 0) {
                throw IOException("Invalid decrypted chunk size for chunkIndex=$chunkIndex")
            }
            val remainingInRequest = length - totalRead
            val remainingInDataSource = (plaintextEnd - plaintextPosition).toInt()
            val toRead = minOf(remainingInRequest, availableInChunk, remainingInDataSource)
            System.arraycopy(decryptedChunk, offsetInChunk, buffer, offset + totalRead, toRead)
            plaintextPosition += toRead
            totalRead += toRead
        }

        if (totalRead > 0) {
            bytesTransferred(totalRead)
            if (isFirstRead) {
                VideoPerfTrace.markWith("first_read_return", "bytes=$totalRead")
            }
            return totalRead
        }
        return C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        if (!opened) return
        VideoPerfTrace.markWith(
            "data_source_close",
            "plaintextPosition=$plaintextPosition plaintextEnd=$plaintextEnd",
        )
        // Close the in-flight upstream socket so the prefetch thread wakes from blocking IO immediately and releases thread/resources.
        // Waiters on the shared future re-fetch on their own via the fallback path in [getOrFetchChunk].
        requestExecutor.cancel()
        releaseRetainedStream()
        opened = false
        currentUri = null
        layout = null
        plaintextPosition = 0L
        plaintextEnd = 0L
        currentDebugKey = null
        clearLocalChunkState()
        firstReadLogged = false
        transferEnded()
    }

    private fun getOrFetchChunk(
        uri: Uri,
        chunkIndex: Int,
        layout: EncryptedVideoRangeLayout,
        header: FileEncryptUtils.FileHeader,
        fileKey: ByteArray,
    ): ByteArray {
        val debugKey = currentDebugKey ?: EncryptedVideoChunkRegistry.debugKey(uri, fileKeyBase64)
        EncryptedVideoChunkRegistry.getCachedChunk(uri, fileKeyBase64, chunkIndex)?.let { cachedChunk ->
            if (loggedCacheHits.add(chunkIndex)) {
                L.d {
                    "EncryptedVideoDataSource cache hit " +
                        "dataSourceId=$dataSourceId chunkIndex=$chunkIndex " +
                        "uri=${debugKey.uri} fileKeyHash=${debugKey.fileKeyHash}"
                }
            }
            schedulePrefetch(uri, chunkIndex, layout, header, fileKey)
            return cachedChunk
        }

        val handle = EncryptedVideoChunkRegistry.acquireChunk(
            uri = uri,
            fileKeyBase64 = fileKeyBase64,
            chunkIndex = chunkIndex,
        ) {
            loadChunk(uri, chunkIndex, layout, header, fileKey)
        }

        val plaintextChunk = when (handle) {
            is EncryptedVideoChunkRegistry.ChunkHandle.Cached -> {
                if (loggedCacheHits.add(chunkIndex)) {
                    L.d {
                        "EncryptedVideoDataSource cache hit " +
                            "dataSourceId=$dataSourceId chunkIndex=$chunkIndex " +
                            "uri=${debugKey.uri} fileKeyHash=${debugKey.fileKeyHash}"
                    }
                }
                handle.chunk
            }
            is EncryptedVideoChunkRegistry.ChunkHandle.InFlight -> {
                if (handle.created) {
                    L.d {
                        "EncryptedVideoDataSource sync load " +
                            "dataSourceId=$dataSourceId chunkIndex=$chunkIndex " +
                            "registry=inflight-created uri=${debugKey.uri} " +
                            "fileKeyHash=${debugKey.fileKeyHash}"
                    }
                    handle.future.run()
                    waitForChunk(uri, chunkIndex, handle.future)
                } else {
                    L.d {
                        "EncryptedVideoDataSource wait prefetched " +
                            "dataSourceId=$dataSourceId chunkIndex=$chunkIndex " +
                            "registry=inflight-existing uri=${debugKey.uri} " +
                            "fileKeyHash=${debugKey.fileKeyHash}"
                    }
                    // The owner of the shared future may have closed -> cancel makes the loader fail. On failure, fetch again
                    // on our own executor, so we aren't dragged down by the upstream release.
                    try {
                        waitForChunk(uri, chunkIndex, handle.future)
                    } catch (e: IOException) {
                        L.w(e, "EncryptedVideoDataSource shared prefetch failed, refetching chunkIndex=$chunkIndex")
                        loadChunk(uri, chunkIndex, layout, header, fileKey)
                    }
                }
            }
        }
        schedulePrefetch(uri, chunkIndex, layout, header, fileKey)
        return plaintextChunk
    }

    private fun schedulePrefetch(
        uri: Uri,
        currentChunkIndex: Int,
        layout: EncryptedVideoRangeLayout,
        header: FileEncryptUtils.FileHeader,
        fileKey: ByteArray,
    ) {
        val debugKey = currentDebugKey ?: EncryptedVideoChunkRegistry.debugKey(uri, fileKeyBase64)
        val lastChunkIndex = minOf(layout.totalChunks - 1, currentChunkIndex + PREFETCH_CHUNK_COUNT)
        for (chunkIndex in currentChunkIndex + 1..lastChunkIndex) {
            val handle = EncryptedVideoChunkRegistry.acquireChunk(
                uri = uri,
                fileKeyBase64 = fileKeyBase64,
                chunkIndex = chunkIndex,
            ) {
                val startNs = System.nanoTime()
                L.d { "EncryptedVideoDataSource prefetch start chunkIndex=$chunkIndex" }
                val loaded = loadChunk(uri, chunkIndex, layout, header, fileKey)
                val totalMs = (System.nanoTime() - startNs) / 1_000_000
                L.d {
                    "EncryptedVideoDataSource prefetch ready chunkIndex=$chunkIndex totalMs=$totalMs"
                }
                loaded
            }
            when (handle) {
                is EncryptedVideoChunkRegistry.ChunkHandle.Cached -> Unit
                is EncryptedVideoChunkRegistry.ChunkHandle.InFlight -> {
                    if (!handle.created) {
                        continue
                    }
                    L.d {
                        "EncryptedVideoDataSource prefetch schedule " +
                            "dataSourceId=$dataSourceId " +
                            "currentChunkIndex=$currentChunkIndex targetChunkIndex=$chunkIndex " +
                            "registry=inflight-created uri=${debugKey.uri} " +
                            "fileKeyHash=${debugKey.fileKeyHash}"
                    }
                    PREFETCH_EXECUTOR.execute {
                        try {
                            handle.future.run()
                            val chunk = waitForChunk(uri, chunkIndex, handle.future)
                            L.d {
                                "EncryptedVideoDataSource prefetch complete " +
                                    "chunkIndex=$chunkIndex size=${chunk.size}"
                            }
                        } catch (_: CancellationException) {
                            L.d { "EncryptedVideoDataSource prefetch cancelled chunkIndex=$chunkIndex" }
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            L.d { "EncryptedVideoDataSource prefetch interrupted chunkIndex=$chunkIndex" }
                        } catch (_: Exception) {
                            L.d { "EncryptedVideoDataSource prefetch failed chunkIndex=$chunkIndex" }
                        }
                    }
                }
            }
        }
    }

    private fun waitForChunk(uri: Uri, chunkIndex: Int, future: FutureTask<ByteArray>): ByteArray {
        return try {
            val chunk = future.get()
            EncryptedVideoChunkRegistry.complete(uri, fileKeyBase64, chunkIndex, future, chunk)
            chunk
        } catch (e: InterruptedException) {
            EncryptedVideoChunkRegistry.fail(uri, fileKeyBase64, chunkIndex, future)
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while waiting for prefetched chunkIndex=$chunkIndex", e)
        } catch (e: Exception) {
            EncryptedVideoChunkRegistry.fail(uri, fileKeyBase64, chunkIndex, future)
            throw IOException("Failed to read prefetched chunkIndex=$chunkIndex", e)
        }
    }

    private fun loadChunk(
        uri: Uri,
        chunkIndex: Int,
        layout: EncryptedVideoRangeLayout,
        header: FileEncryptUtils.FileHeader,
        fileKey: ByteArray,
    ): ByteArray {
        val offset = layout.encryptedOffsetForChunk(chunkIndex)
        val length = layout.encryptedSizeForChunk(chunkIndex)
        VideoPerfTrace.markWith(
            "chunk_load_start",
            "chunkIndex=$chunkIndex offset=$offset length=$length",
        )
        val fetchStartNs = System.nanoTime()
        val encryptedBytes = requestExecutor.execute(
            uri = uri,
            position = offset,
            length = length,
        )
        val fetchMs = (System.nanoTime() - fetchStartNs) / 1_000_000
        VideoPerfTrace.markWith(
            "chunk_fetch_done",
            "chunkIndex=$chunkIndex bytes=${encryptedBytes.size} fetchMs=$fetchMs",
        )
        val decryptStartNs = System.nanoTime()
        val plaintext = decryptChunkRange(
            encryptedBytes = encryptedBytes,
            chunkIndex = chunkIndex,
            header = header,
            fileKey = fileKey,
        )
        val decryptMs = (System.nanoTime() - decryptStartNs) / 1_000_000
        VideoPerfTrace.markWith(
            "chunk_decrypt_done",
            "chunkIndex=$chunkIndex bytes=${plaintext.size} decryptMs=$decryptMs",
        )
        return plaintext
    }

    private fun decryptChunkRange(
        encryptedBytes: ByteArray,
        chunkIndex: Int,
        header: FileEncryptUtils.FileHeader,
        fileKey: ByteArray,
    ): ByteArray {
        val nonce = FileEncryptUtils.deriveChunkNonce(header.baseNonce, chunkIndex)
        return FileEncryptUtils.aesGcmDecrypt(encryptedBytes, fileKey, nonce)
    }

    private fun fetchHeader(uri: Uri): FileEncryptUtils.FileHeader {
        val headerBytes = requestExecutor.execute(uri, 0L, FileEncryptUtils.HEADER_BYTES.toLong())
        if (headerBytes.size != FileEncryptUtils.HEADER_BYTES) {
            throw IOException("Failed to read header: expected=${FileEncryptUtils.HEADER_BYTES} actual=${headerBytes.size}")
        }
        return FileEncryptUtils.parseHeader(headerBytes)
    }

    /**
     * Combined prefetch: one Range request fetches the header + chunk 0 ciphertext, saving one RTT/TTFB.
     *
     * The optimistic length is estimated from the default chunk size (1 MiB by [FileEncryptUtils.CHUNK_SIZE]).
     * The actual chunkSize is only known after parsing the header:
     * - If the actual chunkSize ≤ the default and enough bytes were returned for the chunk 0 cipher: decrypt and return the plaintext, which the caller seeds into the registry.
     * - If too few bytes were returned / decryption fails: return (header, null), and chunk 0 is fetched later by read() itself.
     *
     * @throws IOException when the upstream short-reads under the header threshold.
     * @throws IllegalArgumentException when [FileEncryptUtils.parseHeader] rejects the header bytes,
     *   or when [requestExecutor] rejects the requested range parameters.
     */
    private fun fetchHeaderAndChunk0(
        uri: Uri,
        fileKey: ByteArray,
    ): Pair<FileEncryptUtils.FileHeader, ByteArray?> {
        val optimisticLength = FileEncryptUtils.HEADER_BYTES.toLong() +
            FileEncryptUtils.CHUNK_SIZE +
            FileEncryptUtils.GCM_TAG_BYTES
        val bytes = requestExecutor.executeUpToLength(uri, 0L, optimisticLength)
        if (bytes.size < FileEncryptUtils.HEADER_BYTES) {
            throw IOException(
                "Failed to read header in combined fetch: expected at least ${FileEncryptUtils.HEADER_BYTES} bytes, got ${bytes.size}"
            )
        }
        val headerBytes = bytes.copyOfRange(0, FileEncryptUtils.HEADER_BYTES)
        val header = FileEncryptUtils.parseHeader(headerBytes)

        // Plaintext size of chunk 0: originalSize when totalChunks==1 (may be < chunkSize), otherwise chunkSize.
        val chunk0PlainSize = if (header.totalChunks == 1) {
            header.originalSize
        } else {
            header.chunkSize.toLong()
        }
        val chunk0EncryptedSize = chunk0PlainSize + FileEncryptUtils.GCM_TAG_BYTES
        val availableCipher = (bytes.size - FileEncryptUtils.HEADER_BYTES).toLong()
        if (availableCipher < chunk0EncryptedSize || chunk0EncryptedSize > Int.MAX_VALUE.toLong()) {
            return Pair(header, null)
        }

        val chunk0CipherEnd = FileEncryptUtils.HEADER_BYTES + chunk0EncryptedSize.toInt()
        val chunk0Cipher = bytes.copyOfRange(FileEncryptUtils.HEADER_BYTES, chunk0CipherEnd)
        val plaintext = try {
            val nonce = FileEncryptUtils.deriveChunkNonce(header.baseNonce, 0)
            FileEncryptUtils.aesGcmDecrypt(chunk0Cipher, fileKey, nonce)
        } catch (e: Exception) {
            L.w(e, "EncryptedVideoDataSource combined chunk 0 decrypt failed; falling back to per-read fetch")
            return Pair(header, null)
        }
        return Pair(header, plaintext)
    }

    /**
     * Injects the chunk 0 plaintext decrypted by [fetchHeaderAndChunk0] into the stream-level chunk registry,
     * so later [getOrFetchChunk] calls hit the cache instead of the network.
     *
     * Must be called after the stream `retain` -- the registry's cache is stream-scoped.
     */
    private fun seedChunk0(uri: Uri, plaintext: ByteArray) {
        val handle = EncryptedVideoChunkRegistry.acquireChunk(
            uri = uri,
            fileKeyBase64 = fileKeyBase64,
            chunkIndex = 0,
        ) { plaintext }
        when (handle) {
            is EncryptedVideoChunkRegistry.ChunkHandle.Cached -> Unit
            is EncryptedVideoChunkRegistry.ChunkHandle.InFlight -> {
                if (handle.created) {
                    handle.future.run()
                    try {
                        val chunk = handle.future.get()
                        EncryptedVideoChunkRegistry.complete(uri, fileKeyBase64, 0, handle.future, chunk)
                    } catch (e: Exception) {
                        EncryptedVideoChunkRegistry.fail(uri, fileKeyBase64, 0, handle.future)
                        L.w(e, "EncryptedVideoDataSource seedChunk0 complete failed")
                    }
                }
                // Otherwise another data source already has the same chunk 0 in flight; just let it finish.
            }
        }
    }

    private fun decodeFileKey(fileKeyBase64: String): ByteArray {
        val key = Base64.getDecoder().decode(fileKeyBase64)
        if (key.size != 32) {
            throw IOException("file_key must be 32 bytes, got ${key.size}")
        }
        return key
    }

    private fun validateHeader(header: FileEncryptUtils.FileHeader) {
        if (header.version != 1) throw IOException("Unsupported encrypted header version=${header.version}")
        if (header.chunkSize <= 0) throw IOException("Invalid chunkSize=${header.chunkSize}")
        if (header.totalChunks <= 0) throw IOException("Invalid totalChunks=${header.totalChunks}")
        if (header.originalSize < 0L) throw IOException("Invalid originalSize=${header.originalSize}")
        if (header.baseNonce.size != 12) throw IOException("Invalid baseNonce size=${header.baseNonce.size}")
        val expectedTotalChunks =
            if (header.originalSize == 0L) 1L else ((header.originalSize - 1) / header.chunkSize) + 1L
        if (expectedTotalChunks != header.totalChunks.toLong()) {
            throw IOException(
                "Invalid totalChunks=${header.totalChunks}, expected=$expectedTotalChunks " +
                    "for originalSize=${header.originalSize} chunkSize=${header.chunkSize}",
            )
        }
    }

    private fun clearLocalChunkState() {
        loggedCacheHits.clear()
    }

    private fun releaseRetainedStream() {
        if (!retainedStream) return
        val uri = currentUri ?: return
        EncryptedVideoChunkRegistry.release(uri, fileKeyBase64)
        retainedStream = false
    }
}

/**
 * Abstraction for fetching encrypted byte ranges (typically via HTTP Range).
 *
 * Contract:
 * - [execute] must return exactly [length] bytes starting at [position], or throw.
 * - [executeUpToLength] is a lenient variant: may return fewer than [length] bytes when the
 *   upstream reaches EOF before reading [length] bytes. Used by the open-time combined
 *   header + chunk 0 prefetch path to tolerate files smaller than the optimistic read window.
 */
interface EncryptedVideoRequestExecutor {
    fun execute(uri: Uri, position: Long, length: Long): ByteArray

    fun executeUpToLength(uri: Uri, position: Long, length: Long): ByteArray =
        execute(uri, position, length)

    /**
     * Aborts all in-flight upstream fetches (closes sockets so blocking reads throw IOException immediately),
     * used by [EncryptedVideoDataSource.close] to release prefetch thread resources.
     *
     * Side effect: if a prefetch FutureTask held by the cancelled executor has been
     * shared with other DataSources by [EncryptedVideoChunkRegistry], those waiters' `future.get()`
     * also gets an ExecutionException. The `InFlight !created` branch of [EncryptedVideoDataSource.getOrFetchChunk]
     * has its own fallback: on failure it re-fetches on its own executor.
     */
    fun cancel() {}
}
