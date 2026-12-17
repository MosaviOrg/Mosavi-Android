package io.mosavi.android.media_preview

import android.app.Activity
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.media_preview.select.ImageFileCompressEngine
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.MeOnMediaEditInterceptListener
import io.mosavi.android.media_preview.select.SandboxPath
import io.mosavi.android.media_preview.select.UCropOption
import io.mosavi.android.media_preview.select.UiStyle
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnResultCallbackListener

object ImageSelectManager {

    fun moments(
        activity: Activity,
        selectedSize: Int = 0,
        onResultCb: (ArrayList<LocalMedia?>) -> Unit
    ) {
        PictureSelector.create(activity)
            .openGallery(if (selectedSize > 0) SelectMimeType.TYPE_IMAGE else SelectMimeType.ofAll())
            .setSelectorUIStyle(UiStyle.createUiStyle()).setMaxVideoSelectNum(1)
            .setMaxSelectNum(9 - selectedSize).isDisplayCamera(false).setSelectMaxFileSize(
                1024 * FileRepository.getFileMaxSizeByMB().toLong()
            ).isOriginalControl(false).setCompressEngine(ImageFileCompressEngine())
            .setImageEngine(ImageLoaderEngine()).isPageSyncAlbumCount(true)
            .setPermissionDeniedListener(ImagePreviewManager.imagePermission())
            .isWithSelectVideoImage(false)
            .setSkipCropMimeType(*UCropOption.getNotSupportCrop())
            .setEditMediaInterceptListener(
                MeOnMediaEditInterceptListener(
                    SandboxPath.getSandboxPath(activity), UCropOption.buildOptions()
                )
            ).isPreviewFullScreenMode(true).isPreviewZoomEffect(true).isPreviewImage(true)
            .isGif(true).forResult(object : OnResultCallbackListener<LocalMedia?> {
                override fun onResult(result: ArrayList<LocalMedia?>) {
                    L.i("onResult: ${result.toJson()}")
                    onResultCb(result)
                }

                override fun onCancel() {
                    onResultCb(arrayListOf())
                }
            })
    }

}