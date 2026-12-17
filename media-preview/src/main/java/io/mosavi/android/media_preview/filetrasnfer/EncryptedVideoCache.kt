package io.mosavi.android.media_preview.filetrasnfer

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import io.mosavi.android.media_preview.video.VideoPerfOkHttpEventListener
import io.mosavi.android.media_preview.video.VideoPerfTrace
import io.mosavi.android.sdk.net.http.HttpModule
import java.io.File
import okhttp3.EventListener
import okhttp3.OkHttpClient

@UnstableApi
object EncryptedVideoCache {
    private const val CACHE_DIR_NAME = "encrypted_media"
    // 2 GiB limit: a single video is cached in chunks and shared by playback/download, leaving room for multiple videos.
    private const val CACHE_SIZE_BYTES = 2L * 1024 * 1024 * 1024

    @Volatile
    private var cacheInstance: SimpleCache? = null

    @Volatile
    private var instrumentedClient: OkHttpClient? = null

    private val perfEventListenerFactory = EventListener.Factory { call ->
        VideoPerfOkHttpEventListener(call.request().url.toString())
    }

    internal val pathOnlyKeyFactory = CacheKeyFactory { dataSpec: DataSpec ->
        cacheKeyOf(dataSpec.uri)
    }

    internal fun cacheKeyOf(uri: Uri): String = uri.encodedPath ?: uri.path ?: ""

    internal fun authenticatedUpstreamFactory(okHttpClient: OkHttpClient): DataSource.Factory {
        return OkHttpDataSource.Factory(instrumented(okHttpClient))
    }

    private fun instrumented(base: OkHttpClient): OkHttpClient {
        instrumentedClient?.let { return it }
        return synchronized(this) {
            instrumentedClient ?: base.newBuilder()
                .eventListenerFactory(perfEventListenerFactory)
                .build()
                .also { instrumentedClient = it }
        }
    }

    internal fun resolveUpstreamFactory(upstreamFactory: DataSource.Factory?): DataSource.Factory {
        return upstreamFactory ?: authenticatedUpstreamFactory(HttpModule.getFileClient())
    }

    fun getCacheDataSourceFactory(
        context: Context,
        upstreamFactory: DataSource.Factory? = null,
    ): DataSource.Factory {
        val upstream = resolveUpstreamFactory(upstreamFactory)
        return CacheDataSource.Factory()
            .setCache(getCache(context))
            // The download API returns 200+JSON on failure, which must be intercepted before CacheDataSource (the guard throws
            // on open); otherwise the error body is cached permanently as complete media and the video can never play again.
            .setUpstreamDataSourceFactory(
                DataSource.Factory { DownloadErrorResponseGuardDataSource(upstream.createDataSource()) },
            )
            .setCacheKeyFactory(pathOnlyKeyFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Removes all cached data for [sourceUrl] (the cache key matches [pathOnlyKeyFactory], using only the URL path).
     *
     * Used for self-healing after playback failure: clears bad responses (200+JSON cache poisoning) that older versions may have written to disk, so the next playback refetches from the source.
     * Involves disk IO; callers must run it on an IO thread.
     */
    fun removeCachedResource(context: Context, sourceUrl: String) {
        getCache(context).removeResource(cacheKeyOf(sourceUrl.toUri()))
    }

    fun getCache(context: Context): SimpleCache {
        cacheInstance?.let { return it }

        return synchronized(this) {
            cacheInstance?.let { return@synchronized it }

            VideoPerfTrace.mark("cache_init_start")

            val appContext = context.applicationContext
            val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME).apply {
                if (!exists()) {
                    mkdirs()
                }
            }
            val evictor = LeastRecentlyUsedCacheEvictor(CACHE_SIZE_BYTES)
            val databaseProvider = StandaloneDatabaseProvider(appContext)

            SimpleCache(cacheDir, evictor, databaseProvider).also {
                cacheInstance = it
                VideoPerfTrace.markWith("cache_init_end", "dir=${cacheDir.absolutePath}")
            }
        }
    }
}
