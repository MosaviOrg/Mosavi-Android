package io.mosavi.android.toolkit.camera.extensions

import android.content.Context
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.luck.picture.lib.config.PictureMimeType
import com.luck.picture.lib.utils.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import top.zibin.luban.CompressionPredicate
import top.zibin.luban.Luban
import top.zibin.luban.OnNewCompressListener
import java.io.File
import kotlin.coroutines.resume

object ImageFileCompressor {

    /**
     * Coroutine-based image file compression (using Luban)
     *
     * @param context Context
     * @param source the original image file
     * @return the compressed file, or the original file on failure
     */
    suspend fun compressImageFile(
        context: Context,
        source: File
    ): File = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { continuation ->

            val lowerLimit = RemoteConfigUtils.getChatConfig().mediaCompressThreshold

            Luban.with(context)
                .load(source)
                .ignoreBy(lowerLimit)
                .setRenameListener { filePath ->
                    val indexOf = filePath.lastIndexOf(".")
                    val postfix = if (indexOf != -1) filePath.substring(indexOf) else ".jpg"
                    DateUtils.getCreateFileName("CMP_") + postfix
                }
                .filter(CompressionPredicate { path ->
                    if (PictureMimeType.isUrlHasImage(path) && !PictureMimeType.isHasHttp(path)) {
                        return@CompressionPredicate true
                    }
                    !PictureMimeType.isUrlHasGif(path)
                })
                .setCompressListener(object : OnNewCompressListener {
                    override fun onStart() {
                    }

                    override fun onSuccess(message: String, compressFile: File) {
                        L.d("ImageFileCompressor onSuccess() message: $message, current thread: ${Thread.currentThread().name}")
                        if (continuation.isActive) {
                            continuation.resume(compressFile)
                        }
                    }

                    override fun onError(error: String?, e: Throwable?) {
                        if (continuation.isActive) {
                            continuation.resume(source)
                        }
                    }
                })
                .launch()
        }
    }
}