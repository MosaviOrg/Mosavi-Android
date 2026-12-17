package io.mosavi.android.media_preview.select

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Environment
import android.widget.ImageView
import androidx.fragment.app.Fragment
import coil.Coil.imageLoader
import coil.imageLoader
import coil.load
import coil.request.ImageRequest
import coil.target.Target
import com.luck.picture.lib.config.PictureMimeType
import com.luck.picture.lib.engine.CropFileEngine
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnMediaEditInterceptListener
import com.luck.picture.lib.utils.ActivityCompatHelper
import com.luck.picture.lib.utils.DateUtils
import com.yalantis.ucrop.UCrop
import com.yalantis.ucrop.UCropImageEngine
import java.io.File


class ImageFileCropEngine(val isCrop: Boolean) : CropFileEngine {

    override fun onStartCrop(
        fragment: Fragment,
        srcUri: Uri,
        destinationUri: Uri,
        dataSource: ArrayList<String>,
        requestCode: Int,
    ) {
        val options: UCrop.Options = UCropOption.buildOptions(isCrop)
        val uCrop = UCrop.of(srcUri, destinationUri, dataSource)
        uCrop.withOptions(options)
        uCrop.setImageEngine(object : UCropImageEngine {
            override fun loadImage(context: Context, url: String, imageView: ImageView) {
                imageView.load(url)
            }

            override fun loadImage(
                context: Context,
                url: Uri,
                maxWidth: Int,
                maxHeight: Int,
                call: UCropImageEngine.OnCallbackListener<Bitmap>,
            ) {
                val request = ImageRequest.Builder(context).data(url).target(object : Target {
                    override fun onSuccess(result: Drawable) {
                        super.onSuccess(result)
                        call.onCall(drawableToBitmap(result))
                    }

                    override fun onError(error: Drawable?) {
                        super.onError(error)
                        call.onCall(null)
                    }
                }).build()
                imageLoader(context).enqueue(request)
            }
        })
        uCrop.start(fragment.requireActivity(), fragment, requestCode)
    }

    fun drawableToBitmap(drawable: Drawable): Bitmap? {
        return if (drawable is BitmapDrawable) {
            drawable.bitmap
        } else {
            null
        }
    }


}

object SandboxPath {
    fun getSandboxPath(context: Context?): String {
        context?.let {
            it.getExternalFilesDir(Environment.DIRECTORY_PICTURES)?.let { f ->
                if (!f.exists()) {
                    f.mkdirs()
                }
                return f.absolutePath + File.separator
            }
        }
        return ""
    }
}

object UCropOption {
    fun buildOptions(isAvatar: Boolean = false): UCrop.Options {
        val options = UCrop.Options()
        options.setShowCropFrame(true)
        options.setShowCropGrid(true)
        if (isAvatar) {
            options.withAspectRatio(1f, 1f)
        } else {
            options.withAspectRatio(-1f, -1f)
        }
        options.isCropDragSmoothToCenter(false)
        options.isForbidSkipMultipleCrop(true)
        options.setMaxScaleMultiplier(100f)
        return options
    }

    fun getNotSupportCrop(): Array<String> {
        return arrayOf(PictureMimeType.ofGIF(), PictureMimeType.ofWEBP())
    }
}

class MeOnMediaEditInterceptListener(
    private val outputCropPath: String,
    private val options: UCrop.Options,
) : OnMediaEditInterceptListener {
    override fun onStartMediaEdit(
        fragment: Fragment,
        currentLocalMedia: LocalMedia,
        requestCode: Int,
    ) {
        val currentEditPath = currentLocalMedia.availablePath
        val inputUri =
            if (PictureMimeType.isContent(currentEditPath)) Uri.parse(currentEditPath) else Uri.fromFile(
                File(currentEditPath)
            )
        val destinationUri = Uri.fromFile(
            File(outputCropPath, DateUtils.getCreateFileName("CROP_") + ".jpeg")
        )
        val uCrop = UCrop.of<Any>(inputUri, destinationUri)
        options.setHideBottomControls(false)
        options.setFreeStyleCropEnabled(true)
        uCrop.withOptions(options)
        uCrop.setImageEngine(object : UCropImageEngine {
            override fun loadImage(context: Context, url: String, imageView: ImageView) {
                if (!ActivityCompatHelper.assertValidRequest(context)) {
                    return
                }
                val target = ImageRequest.Builder(context).data(url).target(imageView).build()
                context.imageLoader.enqueue(target)
            }

            override fun loadImage(
                context: Context,
                url: Uri,
                maxWidth: Int,
                maxHeight: Int,
                call: UCropImageEngine.OnCallbackListener<Bitmap>,
            ) {
                val request = ImageRequest.Builder(context).data(url).target(object : Target {
                    override fun onSuccess(result: Drawable) {
                        super.onSuccess(result)
                        call.onCall(drawableToBitmap(result))
                    }

                    override fun onError(error: Drawable?) {
                        super.onError(error)
                        call.onCall(null)
                    }
                }).build()
                imageLoader(context).enqueue(request)
            }
        })
        uCrop.startEdit(fragment.requireActivity(), fragment, requestCode)
    }

    fun drawableToBitmap(drawable: Drawable): Bitmap? {
        return if (drawable is BitmapDrawable) {
            drawable.bitmap
        } else {
            null
        }
    }
}