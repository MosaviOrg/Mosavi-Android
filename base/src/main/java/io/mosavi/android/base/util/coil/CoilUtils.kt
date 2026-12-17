package io.mosavi.android.base.util.coil

import android.app.Application
import android.os.Build
import coil.Coil
import coil.EventListener
import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.NullRequestData
import coil.request.SuccessResult
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.isSuccess
import io.mosavi.android.sdk.util.FileDecryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okio.Path.Companion.toPath
import okio.buffer
import okio.source
import java.io.File


object CoilUtils {

    /** Custom header: carries the Base64-encoded file_key; the decrypt interceptor reads it and removes it before sending */
    const val HEADER_MOSS_FILE_KEY = "X-MOSS-FILE-KEY"

    /**
     * Asynchronously clears the Coil disk cache for [url] (poisoned cache fallback), in both the Coil 2 and Coil 3 caches.
     *
     * Coil's onError callback runs on the main thread while [DiskCache.remove] is synchronous disk I/O,
     * so it runs on the process-level IO [MossSDK.appScope] to avoid blocking the main thread. Returns immediately if [url] is empty.
     */
    @OptIn(ExperimentalCoilApi::class)
    fun evictDiskCache(url: String?) {
        if (url.isNullOrEmpty()) return
        MossSDK.appScope.launch {
            MossSDK.getContext().imageLoader.diskCache?.remove(url)
        }
        Coil3Utils.evictDiskCache(url)
    }

    /**
     * Final image load result logging: when onSuccess is called the drawable has been set on the target,
     * which can be taken as "the image was actually displayed"; onError covers all load failures such as network, decryption and decoding failures
     * (canceled requests go to onCancel and aren't misreported as failures).
     * Memory cache hits are skipped: the first display already logged a NETWORK/DISK success, so repeated hits would only spam.
     */
    private val imageEventListener = object : EventListener {
        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            if (result.dataSource == DataSource.MEMORY_CACHE) return
            L.i("Coil onSuccess url=${request.data} dataSource=${result.dataSource}")
        }

        override fun onError(request: ImageRequest, result: ErrorResult) {
            // When no image is set, data is an empty string and always fails, so don't spam (e.g. users without an avatar on the home page)
            if (request.data == NullRequestData || request.data == "") return
            L.e(result.throwable, "Coil onError url=${request.data}")
        }
    }

    fun initCoil(context: Application, isDebug: Boolean) {
        Coil.setImageLoader(
            ImageLoader.Builder(context)
                .okHttpClient { buildImageOkHttpClient(context) }
                .eventListener(imageEventListener)
                .diskCache {
                    DiskCache.Builder().directory("${context.cacheDir}/image_cache".toPath())
                        .maxSizeBytes(1024 * 1024 * 1000).build()
                }.memoryCache {
                    MemoryCache.Builder(context).maxSizePercent(0.25).build()
                }.components {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        add(ImageDecoderDecoder.Factory())
                    } else {
                        add(GifDecoder.Factory())
                    }
                    add(VideoFrameDecoder.Factory())
                }.build()
        )
        // The Coil 3 singleton isn't setSafe here; instead App implements SingletonImageLoader.Factory for lazy loading,
        // avoiding a "singleton already created" crash when setSafe runs after the first coil3 API call. See Coil3Utils.
    }

    /**
     * Builds the OkHttpClient for image loading: encrypted file decrypt interceptor + API signing.
     * Coil 2 (initCoil) and Coil 3 ([Coil3Utils.initCoil3]) share the same interceptor logic.
     */
    internal fun buildImageOkHttpClient(context: Application): OkHttpClient {
        val builder = OkHttpClient.Builder()
        // Encrypted file decrypt interceptor: recognizes the X-MOSS-FILE-KEY header, stream-decrypts to a temp file,
        // and hands Coil a ResponseBody wrapping a FileSource; peak memory is O(chunkSize), independent of file size.
        builder.addInterceptor { chain ->
            val originalRequest = chain.request()
            val fileKey = originalRequest.header(HEADER_MOSS_FILE_KEY)
            if (fileKey.isNullOrEmpty()) {
                return@addInterceptor chain.proceed(originalRequest)
            }
            // Custom headers aren't sent to the server
            val cleanReq = originalRequest.newBuilder()
                .removeHeader(HEADER_MOSS_FILE_KEY)
                .build()
            val response = chain.proceed(cleanReq)
            if (!response.isSuccessful) return@addInterceptor response
            val encBody = response.body
            val contentType = encBody.contentType()
            val isJsonResponse =
                contentType?.subtype?.contains("json", ignoreCase = true) == true
            if (isJsonResponse) {
                val bodyString = response.peekBody(64 * 1024).string()
                val apiResponse = bodyString.fromJson<ApiResponse<Any?>>()
                if (apiResponse != null && !apiResponse.isSuccess()) {
                    throw java.io.IOException(
                        "Encrypted download returned ApiResponse error " +
                                "code=${apiResponse.code} msg=${apiResponse.msg} url=${originalRequest.url}"
                    )
                }
            }

            // Decrypt to a temp file under cacheDir/decrypt_tmp/, deleted automatically when Coil finishes reading and calls close()
            val tmpDir =
                File(context.cacheDir, "decrypt_tmp").apply { if (!exists()) mkdirs() }
            val tmpFile = File.createTempFile("dec_", ".bin", tmpDir)
            try {
                encBody.byteStream().use { input ->
                    tmpFile.outputStream().buffered().use { output ->
                        FileDecryptUtils.decryptFile(input, output, fileKey)
                    }
                }
            } catch (e: Exception) {
                L.e(e, "Coil decrypt interceptor failed url=${originalRequest.url}")
                tmpFile.delete()
                throw e
            }

            val length = tmpFile.length()
            val decryptedSource = tmpFile.source().buffer()
            val newBody: ResponseBody = object : ResponseBody() {
                override fun contentType() = contentType
                override fun contentLength(): Long = length
                override fun source() = decryptedSource
                override fun close() {
                    super.close()
                    decryptedSource.close()
                    tmpFile.delete()
                }
            }
            response.newBuilder().body(newBody).build()
        }
        // The API signing interceptor (Timestamp/Pubkey/Sign/Device-ID/UA) is injected by the app via platformDelegate;
        // it's required when our own chunked files and encrypted files connect directly to the server, so it can't be gated on debug.
        // Matches HttpModule: only the logging interceptor follows the isDebug switch.
        // Media loads straight from its own URL, so only requests to our server are signed: third-party hosts
        // must not receive account or device headers.
        MossSDK.platformDelegate.signInterceptor()?.let { signInterceptor ->
            builder.addInterceptor { chain ->
                if (chain.request().url.host == MossSDK.BASE_URL.toHttpUrlOrNull()?.host) {
                    signInterceptor.intercept(chain)
                } else {
                    chain.proceed(chain.request())
                }
            }
        }
        return builder.build()
    }
}
