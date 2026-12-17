package io.mosavi.android.media_preview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import androidx.annotation.IntDef
import androidx.core.graphics.drawable.toBitmap
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import coil.request.ImageRequest
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.databinding.FragmentSelectPhotoBinding
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.media_preview.select.ImageFileCompressEngine
import io.mosavi.android.media_preview.select.ImageFileCropEngine
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.MeOnMediaEditInterceptListener
import io.mosavi.android.media_preview.select.SandboxPath
import io.mosavi.android.media_preview.select.UCropOption
import io.mosavi.android.media_preview.select.UiStyle
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.media_preview.util.QrUtils
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import io.mosavi.android.service_interface.conversation.ForwardMessageParam
import io.mosavi.android.service_interface.conversation.MessageForwardService
import com.xiaojinzi.component.impl.service.service
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.hjq.toast.Toaster
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnResultCallbackListener

@Retention(AnnotationRetention.SOURCE)
@IntDef(
    SelectPhotoBottomSheetFragment.ALL,
    SelectPhotoBottomSheetFragment.PHOTO,
    SelectPhotoBottomSheetFragment.ALBUM,
    SelectPhotoBottomSheetFragment.NONE

)
annotation class SelectType

class SelectPhotoBottomSheetFragment : BaseBottomSheetFragment<FragmentSelectPhotoBinding>() {

    /**
     * Only used for the chat photo/video preview entry; not a persisted field:
     * OpenImage's PreviewActivity doesn't restore from savedInstanceState, which matches this lifecycle.
     * When null, the "Forward" button is hidden.
     */
    var forwardContext: ForwardMessageParam? = null
        private set

    companion object {
        const val TAG = "SelectPhotoBottomSheetFragment"

        private const val FILE_MAX_SIZE = 1024
        const val MAX_SELECT_NUM = "maxSelectNum"
        const val REQUEST_KEY = "selectPhotoBottomSheetFragment"
        const val ARGS_FILE_PATHS = "filePaths"
        private const val FILE_COMPRESS_MAX_SIZE = "fileCompressMaxSize"
        private const val IS_ORIGIN_IMAGE = "isOriginImage"
        private const val SELECT_TYPE = "selectType"
        private const val SAVE_IMAGE_URL = "saveImgUrl"
        private const val IS_CROP_IMAGE = "isOriginImage"
        private const val LOCAL_FILE_PATH = "localFilePath"
        private const val FILE_KEY = "fileKey"
        private const val IS_IMAGE = "isImage"


        const val ALL = 0
        const val PHOTO = 1
        const val ALBUM = 2
        const val NONE = 3

        fun newInstance(
            @SelectType selectType: Int = ALL,
            saveImgUrl: String? = null,
            maxSelectNum: Int = 1,
            fileCompressMaxSize: Int = FILE_MAX_SIZE,
            isOriginImage: Boolean = true,
            isCropImage: Boolean = false,
            localFilePath: String? = null,
            forwardContext: ForwardMessageParam? = null,
            fileKey: String? = null,
            isImage: Boolean = true,
        ) = SelectPhotoBottomSheetFragment().apply {
            arguments = Bundle().apply {
                putInt(MAX_SELECT_NUM, maxSelectNum)
                putInt(SELECT_TYPE, selectType)
                putInt(FILE_COMPRESS_MAX_SIZE, fileCompressMaxSize)
                putBoolean(IS_ORIGIN_IMAGE, isOriginImage)
                putString(SAVE_IMAGE_URL, saveImgUrl)
                putBoolean(IS_CROP_IMAGE, isCropImage)
                putString(LOCAL_FILE_PATH, localFilePath)
                putString(FILE_KEY, fileKey)
                putBoolean(IS_IMAGE, isImage)
            }
            this.forwardContext = forwardContext
        }
    }

    override fun obtainViewBinding(): FragmentSelectPhotoBinding {
        return FragmentSelectPhotoBinding.inflate(layoutInflater)
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val maxSelectNum = arguments?.getInt(MAX_SELECT_NUM, 1) ?: 1
        val fileCompressMaxSize =
            arguments?.getInt(FILE_COMPRESS_MAX_SIZE, FILE_MAX_SIZE) ?: FILE_MAX_SIZE
        val isOriginImage = arguments?.getBoolean(IS_ORIGIN_IMAGE, false) ?: false
        val selectType = arguments?.getInt(SELECT_TYPE, ALL) ?: ALL
        val isCropImage = arguments?.getBoolean(IS_CROP_IMAGE, false) ?: false
        val localFilePath = arguments?.getString(LOCAL_FILE_PATH, null)
        val fileKey = arguments?.getString(FILE_KEY, null)
        val isImage = arguments?.getBoolean(IS_IMAGE, true) ?: true
        when (selectType) {
            ALL -> {
                binding.photoCamera.visible()
                binding.photoAlbum.visible()
                binding.saveDivider.gone()
            }

            PHOTO -> {
                binding.cameraDivider.gone()
                binding.photoCamera.visible()
                binding.saveDivider.gone()
                binding.photoAlbum.visible()
            }

            ALBUM -> {
                binding.cameraDivider.gone()
                binding.saveDivider.gone()
                binding.photoAlbum.visible()
            }

            NONE -> {
                binding.cameraDivider.gone()
                binding.saveDivider.gone()
                binding.photoCamera.gone()
                binding.photoAlbum.gone()
            }
        }
        val saveImgUrl = arguments?.getString(SAVE_IMAGE_URL, null)
        if (saveImgUrl.isNullOrEmpty()) {
            binding.photoSave.gone()
        } else {
            binding.photoSave.visible()
            if (selectType != NONE) {
                binding.saveDivider.visible()
            }
            if (isImage) {
                if (localFilePath.isNullOrEmpty()) {
                    activity?.let {
                        val imageLoader = it.imageLoader
                        if (saveImgUrl.startsWith("http")) {
                            val request = ImageRequest.Builder(it).data(saveImgUrl).target { drawable ->
                                val bitmap = drawable.toBitmap()
                                scanImage(bitmap)
                            }.build()
                            imageLoader.enqueue(request)
                        } else if (saveImgUrl.startsWith("file")) {
                            BitmapFactory.decodeFile(saveImgUrl)?.let { b ->
                                scanImage(b)
                            }
                        }
                    }
                } else {
                    BitmapFactory.decodeFile(localFilePath)?.let { b ->
                        scanImage(b)
                    }
                }
            }
        }
        binding.photoSave.setOnClickListener {
            showLoadingDialog()
            val act = activity ?: return@setOnClickListener
            val url = saveImgUrl ?: return@setOnClickListener
            FileSaver.saveWithResultToast(act, url, fileKey, isImage, {
                act.runOnUiThread {
                    dismissLoadingDialog()
                    safeDismiss()
                }
            }, { percent, _, _ ->
                L.d("$percent")
            })
        }
        val cropEngine = if (isCropImage) {
            ImageFileCropEngine(isCropImage)
        } else {
            null
        }

        binding.photoCamera.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
                return@setOnClickListener
            }
            PictureSelector.create(this).openCamera(SelectMimeType.ofImage())
                .setCompressEngine(ImageFileCompressEngine())
                .isOriginalControl(isOriginImage).isCameraRotateImage(true)
                .isCameraRotateImage(true).setCropEngine(if (isCropImage) cropEngine else null)
                .setPermissionDeniedListener(ImagePreviewManager.cameraPermission())
                .forResult(object : OnResultCallbackListener<LocalMedia?> {
                    override fun onResult(result: ArrayList<LocalMedia?>) {
                        L.i("onResult: ${result.toJson()}")
                        setResult(result)
                    }

                    override fun onCancel() {
                        safeDismiss()
                    }
                })
        }
        binding.photoAlbum.setOnClickListener {
            PictureSelector.create(this).openGallery(SelectMimeType.ofImage())
                .setSelectorUIStyle(UiStyle.createUiStyle()).isDisplayCamera(false)
                .setSelectMaxFileSize(1024 * FileRepository.getFileMaxSizeByMB().toLong())
                .setMaxSelectNum(maxSelectNum)
                .isOriginalControl(isOriginImage)
                .setCompressEngine(ImageFileCompressEngine())
                .setImageEngine(ImageLoaderEngine())
                .setCropEngine(if (isCropImage) cropEngine else null).isPageSyncAlbumCount(true)
                .setPermissionDeniedListener(ImagePreviewManager.imagePermission())
                .setSkipCropMimeType(*UCropOption.getNotSupportCrop())
                .setEditMediaInterceptListener(
                    MeOnMediaEditInterceptListener(
                        SandboxPath.getSandboxPath(activity), UCropOption.buildOptions(isCropImage)
                    )
                ).isPreviewFullScreenMode(true).isPreviewZoomEffect(true).isPreviewImage(true)
                .isGif(false).forResult(object : OnResultCallbackListener<LocalMedia?> {
                    override fun onResult(result: ArrayList<LocalMedia?>) {
                        L.i("onResult: ${result.toJson()}")
                        setResult(result)
                    }

                    override fun onCancel() {
                        safeDismiss()
                    }
                })
        }
        binding.photoCancel.setOnClickListener {
            safeDismiss()
        }
        bindForwardButton()
    }

    private fun bindForwardButton() {
        val param = forwardContext
        if (param == null) {
            binding.photoForward.gone()
            binding.photoForwardDivider.gone()
            return
        }
        binding.photoForward.visible()
        binding.photoForwardDivider.visible()
        binding.photoForward.setOnClickListener {
            activity?.let { act ->
                MessageForwardService::class.service()?.forward(act, param)
            }
            safeDismiss()
        }
    }

    private fun scanImage(bitmap: Bitmap) {
        var content: String? = null
        val builder = BarcodeScannerOptions.Builder()
        BarcodeScanning.getClient(builder.build()).process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { barcodes ->
                barcodes.getOrNull(0)?.let { barcode ->
                    barcode.rawValue?.let { c ->
                        content = c
                        binding.qrCodeScan.visible()
                        binding.qrCodeDivider.visible()
                    }
                }
                L.e("${barcodes.size}")
            }.addOnFailureListener {
                L.d(it)
            }
        binding.qrCodeScan.setOnClickListener {
            activity?.let { act ->
                content?.let { c ->
                    QrUtils.open(act, c)
                    safeDismiss()
                }
            }
        }
    }

    private fun setResult(result: java.util.ArrayList<LocalMedia?>) {
        activity?.supportFragmentManager?.setFragmentResult(REQUEST_KEY, Bundle().apply {
            val paths = ArrayList<String>()
            result.forEach {
                it?.let { p ->
                    paths.add(FileSaver.getLocalMediaPath(p))
                }
            }
            if (paths.isEmpty()) {
                return
            }
            putStringArrayList(ARGS_FILE_PATHS, paths)
        })
        safeDismiss()
    }

}