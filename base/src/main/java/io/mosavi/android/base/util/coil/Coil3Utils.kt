package io.mosavi.android.base.util.coil

import android.app.Application
import android.os.Build
import coil3.EventListener
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.network.cachecontrol.CacheControlCacheStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.NullRequestData
import coil3.request.SuccessResult
import io.mosavi.android.base.util.coil.Coil3Utils.newImageLoader
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.launch
import okio.Path.Companion.toPath

/**
 * Coil 3 singleton ImageLoader config, reusing the decrypt / signing interceptors from [CoilUtils.buildImageOkHttpClient].
 * Compose's `AsyncImage` uses the Coil 3 singleton, which must share the same image pipeline as Coil 2 (View system).
 *
 * The disk cache directory is separate from Coil 2 (Coil forbids two ImageLoaders sharing a directory, otherwise it crashes).
 * VideoFrameDecoder is skipped: the coil-video dependency isn't included, and Compose doesn't need video frames yet.
 *
 * Doesn't call `setSafe` proactively: App implements `coil3.SingletonImageLoader.Factory` and calls [newImageLoader] here,
 * so it's created lazily on coil3's first `get` (AsyncImage / load, etc.). Otherwise, if setSafe ran after the first coil3 API call,
 * it would throw "The singleton image loader has already been created".
 */
object Coil3Utils {

    /**
     * Final image load result logging, consistent with CoilUtils' Coil 2 listener (prefixed Coil3 to distinguish the pipeline):
     * on onSuccess the image has been delivered to the target, which can be taken as "actually displayed"; onError covers all load failures
     * (cancellation goes to onCancel and isn't misreported); memory cache hits are skipped to avoid log spam.
     */
    private val imageEventListener = object : EventListener() {
        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            if (result.dataSource == DataSource.MEMORY_CACHE) return
            L.i("Coil3 onSuccess url=${request.data} dataSource=${result.dataSource}")
        }

        override fun onError(request: ImageRequest, result: ErrorResult) {
            // Consistent with the Coil 2 side: when no image is set, data is null / empty and always fails, so don't spam
            if (request.data == NullRequestData || request.data == "") return
            L.e(result.throwable, "Coil3 onError url=${request.data}")
        }
    }

    // Constructing CacheControlCacheStrategy needs kotlin.time.Clock (experimental API), so opt in as well
    @OptIn(ExperimentalCoilApi::class, kotlin.time.ExperimentalTime::class)
    fun newImageLoader(context: Application): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { CoilUtils.buildImageOkHttpClient(context) },
                        // Coil 3's default strategy ignores response cache headers and also writes error responses like 404/410 to disk, then always hits them
                        // (DefaultCacheStrategy.read always returns the disk entry), so it never recovers even after the server is fixed.
                        // Switch to the official CacheControlCacheStrategy, which decides freshness by Cache-Control,
                        // consistent with Coil 2 (respectCacheHeaders defaults to true). Only affects the Coil 3 singleton.
                        cacheStrategy = { CacheControlCacheStrategy() },
                    ),
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .diskCache {
                DiskCache.Builder()
                    .directory("${context.cacheDir}/image_cache_v3".toPath())
                    .maxSizeBytes(1024 * 1024 * 1000)
                    .build()
            }
            .memoryCache {
                MemoryCache.Builder().maxSizePercent(context, 0.25).build()
            }
            .eventListener(imageEventListener)
            .build()

    /** @see CoilUtils.evictDiskCache */
    @OptIn(ExperimentalCoilApi::class)
    fun evictDiskCache(url: String?) {
        if (url.isNullOrEmpty()) return
        MossSDK.appScope.launch {
            MossSDK.getContext().imageLoader.diskCache?.remove(url)
        }
    }
}
