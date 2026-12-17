package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import androidx.core.graphics.Insets
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import coil.size.Size
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.MossMediaRef
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.uniLoad
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.filetrasnfer.FileRepository
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.select.ImageFileCompressEngine
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.MeOnMediaEditInterceptListener
import io.mosavi.android.media_preview.select.SandboxPath
import io.mosavi.android.media_preview.select.UCropOption
import io.mosavi.android.media_preview.select.UiStyle
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityFeedbackBinding
import io.mosavi.android.my.settings.vm.FeedbackVM
import io.mosavi.android.sdk.model.UiState
import com.hjq.toast.Toaster
import com.luck.picture.lib.basic.PictureSelector
import com.luck.picture.lib.config.SelectMimeType
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.interfaces.OnResultCallbackListener
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.My.Feedback.PATH)
class FeedbackActivity : BaseVMActivity<FeedbackVM, ActivityFeedbackBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, FeedbackActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel(): FeedbackVM {
        return createViewModel<FeedbackVM>().value
    }

    override fun loadData() {
        binding.feedbackToolbar.setRightMenu(R.string.universal_send_button)
        binding.feedbackToolbar.initToolbar(R.string.settings_feedback, false, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            showLoadingDialog()
            viewModel.sendFeedback(binding.feedbackInput.text.toString())
        })
        binding.feedbackInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {

            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val e = s.toString().trim().isNotEmpty()
                binding.feedbackToolbar.setConfirmEnable(e)
            }

            override fun afterTextChanged(s: Editable?) {
                if (s.toString().trim().isEmpty()) {
                    s?.clear()
                }
            }
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Success -> {
                            dismissLoadingDialog()
                            onBackPressedDispatcher.onBackPressed()
                            startActivity(
                                FeedbackSuccessActivity.intent(this@FeedbackActivity)
                            )
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                            if (it.e.code == 4803) {
                                Toaster.show(R.string.settings_feedback_limit_popup)
                            }
                        }

                        is UiState.Loading -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        val size = 48.dp2px()
        binding.feedbackImg.setOnClickListener {
            if (binding.feedbackImgRemove.isVisible) {
                if (viewModel.localMedia?.mimeType?.contains("image") == true) {
                    startActivity(
                        AvatarPreviewActivity.intentByImagePreview(
                            this, viewModel.localMedia?.realPath
                        )
                    )
                } else {
                    ImagePreviewManager.preview(this, listOf(PreviewBean().apply {
                        type = PreviewBean.VIDEO
                        val path = viewModel.localMedia?.path ?: ""
                        videoRef = MossMediaRef(path, null, false)
                        coverRef = MossMediaRef(path, null, false)
                    }))
                }
            } else {
                PictureSelector.create(this).openGallery(SelectMimeType.ofAll())
                    .isDisplayCamera(false)
                    .setSelectMaxFileSize(1024 * FileRepository.getFileMaxSizeByMB().toLong())
                    .setSelectorUIStyle(UiStyle.createUiStyle()).setMaxSelectNum(1)
                    .isOriginalControl(false).setCompressEngine(ImageFileCompressEngine())
                    .setImageEngine(ImageLoaderEngine()).isPageSyncAlbumCount(true)
                    .setSkipCropMimeType(*UCropOption.getNotSupportCrop())
                    .setPermissionDeniedListener(ImagePreviewManager.imagePermission())
                    .setEditMediaInterceptListener(
                        MeOnMediaEditInterceptListener(
                            SandboxPath.getSandboxPath(this), UCropOption.buildOptions()
                        )
                    ).isPreviewFullScreenMode(true).isPreviewZoomEffect(true).isPreviewImage(true)
                    .isGif(true).forResult(object : OnResultCallbackListener<LocalMedia?> {
                        override fun onResult(result: ArrayList<LocalMedia?>) {
                            val media = result.getOrNull(0)
                            val path = media?.realPath
                            showLoadingDialog(false)
                            viewModel.uploadFile(media) {
                                dismissLoadingDialog()
                            }
                            binding.feedbackImg.uniLoad(path, Size(size, size)) {}
                            binding.feedbackImg.foreground = null
                            binding.feedbackImgRemove.visible()
                        }

                        override fun onCancel() {

                        }
                    })
            }
        }
        binding.feedbackImgRemove.setOnClickListener {
            viewModel.clearImageUrl()
            binding.feedbackImgRemove.gone()
            binding.feedbackImg.load(io.mosavi.android.resource.R.drawable.bg_conversation_profile_add)
            binding.feedbackImg.foreground =
                getDrawable(io.mosavi.android.resource.R.drawable.ic_conversation_profile_add)
        }
    }

    override fun obtainViewBinding(): ActivityFeedbackBinding {
        return ActivityFeedbackBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.root.setPadding(0, systemBars.top, 0, 0)
        return Insets.of(0, 0, 0, 0)
    }

}