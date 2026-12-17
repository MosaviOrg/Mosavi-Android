package io.mosavi.android.toolkit.qr

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.openAppSetting
import io.mosavi.android.base.util.requestPermission
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.media_preview.select.ImageFileCompressEngine
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.MeOnMediaEditInterceptListener
import io.mosavi.android.media_preview.select.SandboxPath
import io.mosavi.android.media_preview.select.UCropOption
import io.mosavi.android.media_preview.select.UiStyle
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.databinding.ActivityQrScanBinding
import io.mosavi.android.toolkit.qr.barcodescanner.BarcodeScannerProcessor
import io.mosavi.android.toolkit.qr.barcodescanner.VisionImageProcessor
import io.mosavi.android.toolkit.qr.vm.QRScanVM
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnResultCallbackListener
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

class QRScanActivity : BaseVMActivity<QRScanVM, ActivityQrScanBinding>() {

    @AttrValueAutowiredAnno
    internal var isForResult = false

    @AttrValueAutowiredAnno
    var hideMyQrImg = false

    companion object {
        const val RESULT_DATA = "result_data"

        fun intent(
            context: Context,
            isForResult: Boolean = false,
            hideMyQrImg: Boolean = false
        ): Intent {
            return Intents.Builder()
                .setClass(context, QRScanActivity::class.java)
                .add("isForResult", isForResult)
                .add("hideMyQrImg", hideMyQrImg)
                .toIntent()
        }
    }

    private lateinit var cameraSelector: CameraSelector
    private var cameraProvider: ProcessCameraProvider? = null
    private var previewUseCase: Preview? = null
    private var camera: Camera? = null
    private var analysisUseCase: ImageAnalysis? = null
    private var cameraProcessor: VisionImageProcessor? = null
    private var imageProcessor: VisionImageProcessor? = null

    private var needUpdateGraphicOverlayImageSourceInfo = false

    override fun obtainViewBinding(): ActivityQrScanBinding {
        return ActivityQrScanBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): QRScanVM {
        return createViewModel<QRScanVM>().value
    }

    override fun loadData() {
        isForResult = intent.getBooleanExtra("isForResult", false)
        cameraSelector =
            CameraSelector.Builder().requireLensFacing(CameraSelector.LENS_FACING_BACK).build()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            cameraProvider = it.data
                            bindAllCameraUseCases()
                        }

                        is UiState.Error -> {
                            finish()
                        }

                        else -> {}
                    }
                }
            }
        }
        val scanAnimation = AnimationUtils.loadAnimation(
            applicationContext, io.mosavi.android.resource.R.anim.qr_scan
        )
        binding.qrScanMask.startAnimation(scanAnimation)

        binding.ivBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.tvSettings.setOnClickListener {
            openAppSetting()
        }

        binding.tvShowMyQrcode.visible(!hideMyQrImg)
        binding.tvShowMyQrcode.setOnClickListener {
            startActivity(QRCodeActivity.intent(this, QRCodeActivity.EXTRA_TYPE_USER))
        }

        binding.tvAlbum.setOnClickListener {
            PictureSelector.create(this).openGallery(SelectMimeType.ofImage())
                .isDisplayCamera(false)
                .setSelectMaxFileSize(1024 * FileRepository.getFileMaxSizeByMB().toLong())
                .setSelectorUIStyle(UiStyle.createUiStyle())
                .setMaxSelectNum(1).isOriginalControl(true)
                .setCompressEngine(ImageFileCompressEngine())
                .setImageEngine(ImageLoaderEngine())
                .isPageSyncAlbumCount(true).setSkipCropMimeType(*UCropOption.getNotSupportCrop())
                .setPermissionDeniedListener(ImagePreviewManager.imagePermission())
                .setEditMediaInterceptListener(
                    MeOnMediaEditInterceptListener(
                        SandboxPath.getSandboxPath(this), UCropOption.buildOptions()
                    )
                ).isPreviewFullScreenMode(true).isPreviewZoomEffect(true).isPreviewImage(true)
                .isGif(false).forResult(object : OnResultCallbackListener<LocalMedia?> {
                    override fun onResult(result: ArrayList<LocalMedia?>) {
                        imageProcessor = BarcodeScannerProcessor(this@QRScanActivity, null)
                        imageProcessor?.processBitmap(
                            BitmapFactory.decodeFile(result[0]?.realPath), binding.graphicOverlay
                        )
                    }

                    override fun onCancel() {
                    }
                })
        }
    }

    private fun requestCameraPermission() {
        requestPermission(Manifest.permission.CAMERA) {
            if (it) {
                binding.llPermission.visible(false)
                binding.qrScanMask.visible(true)
                viewModel.scan(applicationContext)
            } else {
                binding.llPermission.visible(true)
                binding.qrScanMask.visible(false)
            }
        }
    }

    private fun bindAllCameraUseCases() {
        if (cameraProvider == null) {
            return
        }
        try {
            cameraProvider?.unbindAll()
            bindPreviewUseCase()
            bindAnalysisUseCase()
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun bindPreviewUseCase() {
        if (cameraProvider == null) {
            return
        }
        if (previewUseCase != null) {
            cameraProvider!!.unbind(previewUseCase)
        }
        val builder = Preview.Builder()
        previewUseCase = builder.build()
        previewUseCase?.surfaceProvider = binding.previewView.surfaceProvider
        camera = cameraProvider!!.bindToLifecycle(
            this, cameraSelector, previewUseCase
        )
    }

    private fun bindAnalysisUseCase() {
        if (cameraProvider == null) {
            return
        }
        if (analysisUseCase != null) {
            cameraProvider?.unbind(analysisUseCase)
        }
        cameraProcessor?.stop()
        val weakCamera: WeakReference<Camera?> = WeakReference(camera)
        cameraProcessor = try {
            val zoomCallback = ZoomSuggestionOptions.ZoomCallback { zoomLevel: Float ->
                L.i("Set zoom ratio $zoomLevel")
                weakCamera.get()?.cameraControl?.setZoomRatio(zoomLevel)
                true
            }
            BarcodeScannerProcessor(this, zoomCallback)
        } catch (e: Exception) {
            L.e("Can not create image processor: " + e.localizedMessage)
            return
        }

        val builder = ImageAnalysis.Builder()
        analysisUseCase = builder.build()

        needUpdateGraphicOverlayImageSourceInfo = true

        analysisUseCase?.setAnalyzer(
            // imageProcessor.processImageProxy will use another thread to run the detection underneath,
            // thus we can just runs the analyzer itself on main thread.
            ContextCompat.getMainExecutor(this)
        ) { imageProxy: ImageProxy ->
            if (needUpdateGraphicOverlayImageSourceInfo) {
                val isImageFlipped = false
                val rotationDegrees = imageProxy.imageInfo.rotationDegrees
                if (rotationDegrees == 0 || rotationDegrees == 180) {
                    binding.graphicOverlay.setImageSourceInfo(
                        imageProxy.width, imageProxy.height, isImageFlipped
                    )
                } else {
                    binding.graphicOverlay.setImageSourceInfo(
                        imageProxy.height, imageProxy.width, isImageFlipped
                    )
                }
                needUpdateGraphicOverlayImageSourceInfo = false
            }
            try {
                cameraProcessor?.processImageProxy(imageProxy, binding.graphicOverlay)
            } catch (e: MlKitException) {
                L.e("Failed to process image. Error: " + e.localizedMessage)
            }
        }
        cameraProvider?.bindToLifecycle(
            this, cameraSelector, analysisUseCase
        )
    }

    override fun onStart() {
        super.onStart()
        L.d("${System.currentTimeMillis()}")
        requestCameraPermission()
    }

    override fun onPause() {
        super.onPause()
        cameraProcessor?.stop()
        imageProcessor?.stop()
    }

    public override fun onDestroy() {
        super.onDestroy()
        cameraProvider?.unbindAll()
        analysisUseCase?.clearAnalyzer()
        cameraProcessor?.stop()
        imageProcessor?.stop()
        viewModel.onCleared()
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.ivBack.layoutParams =
            (binding.ivBack.layoutParams as ViewGroup.MarginLayoutParams).apply {
                topMargin = systemBars.top
            }
        binding.llBtnImageGroup.layoutParams =
            (binding.llBtnImageGroup.layoutParams as ViewGroup.MarginLayoutParams).apply {
                bottomMargin = systemBars.bottom + 24.dp2px().toInt()
            }
        return Insets.NONE
    }
}