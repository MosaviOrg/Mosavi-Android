package io.mosavi.android.media_preview.video

import android.net.Uri
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.FutureTask

internal object EncryptedVideoChunkRegistry {

    private const val MAX_CACHED_CHUNKS_PER_STREAM = 12

    private data class StreamKey(
        val uri: String,
        val fileKeyBase64: String,
    )

    internal data class DebugKey(
        val uri: String,
        val fileKeyHash: String,
    )

    private class StreamState {
        private val lock = Any()
        private val cachedChunks = HashMap<Int, ByteArray>()
        private val accessOrder = LinkedHashMap<Int, Unit>(16, 0.75f, true)
        private val inFlightChunks = HashMap<Int, FutureTask<ByteArray>>()
        private var refCount: Int = 0

        fun getCachedChunk(chunkIndex: Int): ByteArray? = synchronized(lock) {
            cachedChunks[chunkIndex]?.also {
                accessOrder[chunkIndex] = Unit
            }
        }

        fun acquireChunk(
            chunkIndex: Int,
            loader: () -> ByteArray,
        ): ChunkHandle = synchronized(lock) {
            cachedChunks[chunkIndex]?.let {
                accessOrder[chunkIndex] = Unit
                return ChunkHandle.Cached(it)
            }
            inFlightChunks[chunkIndex]?.let { return ChunkHandle.InFlight(future = it, created = false) }
            val future = FutureTask(loader)
            inFlightChunks[chunkIndex] = future
            ChunkHandle.InFlight(future = future, created = true)
        }

        fun complete(chunkIndex: Int, future: FutureTask<ByteArray>, chunk: ByteArray) = synchronized(lock) {
            if (inFlightChunks[chunkIndex] !== future) return
            inFlightChunks.remove(chunkIndex)
            cachedChunks[chunkIndex] = chunk
            accessOrder[chunkIndex] = Unit
            trimCacheLocked()
        }

        fun fail(chunkIndex: Int, future: FutureTask<ByteArray>) = synchronized(lock) {
            if (inFlightChunks[chunkIndex] === future) {
                inFlightChunks.remove(chunkIndex)
            }
        }

        fun retain() = synchronized(lock) {
            refCount += 1
            refCount
        }

        fun release() = synchronized(lock) {
            refCount -= 1
            refCount
        }

        fun isEmpty(): Boolean = synchronized(lock) {
            cachedChunks.isEmpty() && inFlightChunks.isEmpty()
        }

        private fun trimCacheLocked() {
            while (cachedChunks.size > MAX_CACHED_CHUNKS_PER_STREAM) {
                val iterator = accessOrder.entries.iterator()
                if (!iterator.hasNext()) return
                val eldest = iterator.next().key
                accessOrder.remove(eldest)
                cachedChunks.remove(eldest)
            }
        }
    }

    private val streams = ConcurrentHashMap<StreamKey, StreamState>()

    sealed class ChunkHandle {
        class Cached(val chunk: ByteArray) : ChunkHandle()
        class InFlight(
            val future: FutureTask<ByteArray>,
            val created: Boolean,
        ) : ChunkHandle()
    }

    fun retain(uri: Uri, fileKeyBase64: String) {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        streams.compute(streamKey) { _, state ->
            (state ?: StreamState()).also { it.retain() }
        }
    }

    fun release(uri: Uri, fileKeyBase64: String) {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        streams.compute(streamKey) { _, state ->
            when {
                state == null -> null
                state.release() <= 0 -> null
                else -> state
            }
        }
    }

    fun getCachedChunk(uri: Uri, fileKeyBase64: String, chunkIndex: Int): ByteArray? {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        return streams[streamKey]?.getCachedChunk(chunkIndex)
    }

    fun acquireChunk(
        uri: Uri,
        fileKeyBase64: String,
        chunkIndex: Int,
        loader: () -> ByteArray,
    ): ChunkHandle {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        val state = streams.computeIfAbsent(streamKey) { StreamState() }
        return state.acquireChunk(chunkIndex, loader)
    }

    fun complete(
        uri: Uri,
        fileKeyBase64: String,
        chunkIndex: Int,
        future: FutureTask<ByteArray>,
        chunk: ByteArray,
    ) {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        val state = streams[streamKey] ?: return
        state.complete(chunkIndex, future, chunk)
    }

    fun fail(
        uri: Uri,
        fileKeyBase64: String,
        chunkIndex: Int,
        future: FutureTask<ByteArray>,
    ) {
        val streamKey = StreamKey(uri.toString(), fileKeyBase64)
        val state = streams[streamKey] ?: return
        state.fail(chunkIndex, future)
        if (state.isEmpty()) {
            streams.remove(streamKey, state)
        }
    }

    internal fun debugKey(uri: Uri, fileKeyBase64: String): DebugKey {
        val normalizedUri = uri.toString()
        val fileKeyHash = fileKeyBase64.hashCode().toUInt().toString(16)
        return DebugKey(uri = normalizedUri, fileKeyHash = fileKeyHash)
    }

    internal fun clearForTest() {
        streams.clear()
    }

    internal fun streamCountForTest(): Int = streams.size
}
