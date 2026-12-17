package io.mosavi.android.media_preview.image

import android.content.Context
import android.os.Build
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.imageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.size.Size
import com.flyjingfish.openimagelib.listener.BigImageHelper
import com.flyjingfish.openimagelib.listener.OnLoadBigImageListener

class BigImageHelper : BigImageHelper {
    override fun loadImage(
        context: Context,
        imageUrl: String?,
        onLoadBigImageListener: OnLoadBigImageListener,
    ) {
        CoilLoadImageUtils.loadImageForSize(
            context,
            imageUrl,
            object : OnLocalRealFinishListener {
                override fun onGoLoad(filePath: String?, maxImageSize: IntArray, isWeb: Boolean) {
                    if (isWeb) {
                        CoilLoadImageUtils.loadWebImage(
                            context,
                            imageUrl,
                            onLoadBigImageListener,
                            this
                        )
                    } else {
                        val imageLoader = context.imageLoader
                        val requestBuilder = ImageRequest.Builder(context)
                            .data(filePath)
                            .decoderFactory(
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                    ImageDecoderDecoder.Factory()
                                } else {
                                    GifDecoder.Factory()
                                }
                            )
                        if (maxImageSize[0] == Int.MIN_VALUE || maxImageSize[1] == Int.MIN_VALUE) {
                            requestBuilder.size(Size.ORIGINAL)
                        } else {
                            if (maxImageSize[0] > 0 || maxImageSize[1] > 0) {
                                requestBuilder.size(maxImageSize[0], maxImageSize[1])
                            }
                        }
                        val request = requestBuilder.listener(object : ImageRequest.Listener {
                            override fun onError(request: ImageRequest, result: ErrorResult) {
                                super.onError(request, result)
                                onLoadBigImageListener.onLoadImageFailed()
                            }
                        })
                            .target { drawable ->
                                onLoadBigImageListener.onLoadImageSuccess(drawable, filePath)
                            }
                            .build()
                        imageLoader.enqueue(request)
                    }
                }
            })
    }
}