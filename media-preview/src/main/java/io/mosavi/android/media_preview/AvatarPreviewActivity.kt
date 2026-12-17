package io.mosavi.android.media_preview

import android.content.Context
import android.content.Intent
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.graphics.Insets
import androidx.core.net.toUri
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.StatusBarUtil
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.databinding.ActivityAvatarImagePreviewBinding
import io.mosavi.android.media_preview.select.ImageLoaderEngine
import io.mosavi.android.media_preview.select.ImagePreviewFragment
import io.mosavi.android.media_preview.vm.AvatarPreviewVM
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.luck.picture.lib.adapter.holder.BasePreviewHolder
import com.luck.picture.lib.config.SelectorConfig
import com.luck.picture.lib.config.SelectorProviders
import com.luck.picture.lib.entity.LocalMedia
import com.luck.picture.lib.style.PictureSelectorStyle
import com.luck.picture.lib.style.TitleBarStyle
import kotlinx.coroutines.launch
import java.io.File


class AvatarPreviewActivity : BaseVMActivity<AvatarPreviewVM, ActivityAvatarImagePreviewBinding>() {

    private var url: String? = null
    private var isSelf: Boolean = true

    companion object {
        const val ARGS_URL = "url"
        const val ARGS_IS_PREVIEW = "is_preview"
        const val ARGS_IS_MOMENTS = "is_moments"
        private const val ARGS_SHOW_MORE_MENU = "show_more_menu"
        fun intent(
            context: Context,
            url: String?,
            isSelf: Boolean = true,
            showMoreMenu: Boolean = true,
        ): Intent {
            return Intents.Builder().setClass(context, AvatarPreviewActivity::class.java)
                .add(ARGS_URL, url)
                .add("isSelf", isSelf)
                .add(ARGS_SHOW_MORE_MENU, showMoreMenu)
                .toIntent()
        }

        fun intentByImagePreview(context: Context, url: String?): Intent {
            return Intents.Builder().setClass(context, AvatarPreviewActivity::class.java)
                .add(ARGS_URL, url)
                .add(ARGS_IS_PREVIEW, true)
                .add("isSelf", false).toIntent()
        }

        fun intentByMoments(context: Context, url: String?, isSelf: Boolean = true): Intent {
            return Intents.Builder().setClass(context, AvatarPreviewActivity::class.java)
                .add(ARGS_URL, url)
                .add(ARGS_IS_MOMENTS, true)
                .add("isSelf", isSelf).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityAvatarImagePreviewBinding {
        return ActivityAvatarImagePreviewBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): AvatarPreviewVM {
        return createViewModel<AvatarPreviewVM>().value
    }

    override fun loadData() {
        StatusBarUtil.setLightStatus(this, true)
        url = intent.getStringExtra("url")
        isSelf = intent.getBooleanExtra("isSelf", false)
        val isPreview = intent.getBooleanExtra(ARGS_IS_PREVIEW, false)
        val isMoments = intent.getBooleanExtra(ARGS_IS_MOMENTS, false)
        val showMoreMenu = intent.getBooleanExtra(ARGS_SHOW_MORE_MENU, true)
        val m = LocalMedia()
        if (url.isNullOrEmpty()) {
            if (isMoments) {
                m.originalPath =
                    ("android.resource://${packageName}/" + io.mosavi.android.resource.R.drawable.moments_list_default_bg).toUri()
                        .toString()
            } else {
                m.originalPath =
                    ("android.resource://${packageName}/" + io.mosavi.android.resource.R.drawable.ic_save_default_avatar).toUri()
                        .toString()
            }
        } else {
            // Same as the upload-success branch (getLocalPath ?: filePath): when a local original file mapping exists, use it directly,
            // so a cold load by URL doesn't leave the image blank
            m.originalPath = FileCacheManager.getLocalPath(url ?: "") ?: url
        }
        m.isOriginal = true
        binding.previewToolbar.setBackIcon(io.mosavi.android.resource.R.drawable.ic_back_white) {
            onBackPressedDispatcher.onBackPressed()
        }
        var filePath = ""
        binding.previewToolbar.setTitleColor(io.mosavi.android.resource.R.color.white_1)
        if (isPreview) {
            binding.previewToolbar.initToolbar("", false) {
                onBackPressedDispatcher.onBackPressed()
            }
        } else {
            binding.previewToolbar.initToolbar(R.string.image_preview_title, false) {
                onBackPressedDispatcher.onBackPressed()
            }
            if (showMoreMenu) {
                binding.previewToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_menu_more_white) {
                    val selectType = if (isSelf) {
                        SelectPhotoBottomSheetFragment.ALL
                    } else {
                        SelectPhotoBottomSheetFragment.NONE
                    }
                    val selectPhotoBottomSheetFragment = SelectPhotoBottomSheetFragment.newInstance(
                        selectType = selectType,
                        saveImgUrl = m.originalPath,
                        fileCompressMaxSize = 1000,
                        isCropImage = true
                    )
                    selectPhotoBottomSheetFragment.show(
                        supportFragmentManager, SelectPhotoBottomSheetFragment.TAG
                    )
                    supportFragmentManager.setFragmentResultListener(
                        SelectPhotoBottomSheetFragment.REQUEST_KEY, this
                    ) { requestKey, result ->
                        if (requestKey == SelectPhotoBottomSheetFragment.REQUEST_KEY) {
                            result.getStringArrayList(SelectPhotoBottomSheetFragment.ARGS_FILE_PATHS)
                                ?.let {
                                    lifecycleScope.launch {
                                        addFragment(m)
                                        filePath = it[0]
                                        viewModel.uploadFile(File(it[0]))
                                    }
                                }
                        }
                    }
                }
            }
        }
        // Use our own SelectorConfig instance instead of mutating the shared getLast(), so flags like isExternalPreviewFinishHost don't stick to later previews
        val selectionConfig = SelectorConfig()
        selectionConfig.imageEngine = ImageLoaderEngine()
        val selectStyle = PictureSelectorStyle()
        val titleBarStyle = TitleBarStyle()
        titleBarStyle.isHideTitleBar = true
        selectStyle.titleBarStyle = titleBarStyle
        selectionConfig.selectorStyle = selectStyle
        selectionConfig.isPreviewFullScreenMode = true
        // Avatar preview is opened directly via Intent with no zoom origin; disable zoom so backToMin on return doesn't shrink content toward a nonexistent origin and expose a black background for hundreds of milliseconds
        selectionConfig.isPreviewZoomEffect = false
        // On return from external preview the library finishes this host Activity (target 36 predictive back reaches here through the library's OnBackPressedCallback)
        selectionConfig.isExternalPreviewFinishHost = true
        SelectorProviders.getInstance().addSelectorConfigQueue(selectionConfig)
        addFragment(m)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (filePath.isNotEmpty()) {
                                setResult(RESULT_OK, Intent().apply {
                                    putExtra(ARGS_URL, it.data.filePath)
                                })
                                m.originalPath =
                                    FileCacheManager.getLocalPath(it.data.filePath ?: "")
                                        ?: it.data.filePath
                                addFragment(m)
                            }
                        }

                        is UiState.Error -> {
                            addFragment(m)
                            Toaster.show(io.mosavi.android.base.R.string.toast_network_error)
                            dismissLoadingDialog()
                        }

                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.fileProgressState.collect {
                    when (it) {
                        is UiState.Success -> {
                            L.d { "upload progress " + it.data }
                        }

                        is UiState.Error -> {
                            L.d { "dismiss error" }
                        }

                        is UiState.Loading -> {
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    private fun addFragment(m: LocalMedia) {
        val previewFragment = ImagePreviewFragment.newInstance()
        val previewData: ArrayList<LocalMedia> = ArrayList()
        previewData.add(m)
        previewFragment.setOnPreviewEventListener(object :
            BasePreviewHolder.OnPreviewEventListener {
            override fun onBackPressed() {
            }

            override fun onPreviewVideoTitle(p0: String?) {
            }

            override fun onLongPressDownload(p0: LocalMedia?) {
                val selectPhotoBottomSheetFragment = SelectPhotoBottomSheetFragment.newInstance(
                    saveImgUrl = m.originalPath,
                    selectType = SelectPhotoBottomSheetFragment.NONE,
                    fileCompressMaxSize = 1000
                )
                selectPhotoBottomSheetFragment.show(
                    supportFragmentManager, SelectPhotoBottomSheetFragment.TAG
                )
                supportFragmentManager.setFragmentResultListener(
                    SelectPhotoBottomSheetFragment.REQUEST_KEY, this@AvatarPreviewActivity
                ) { requestKey, result ->
                    if (requestKey == SelectPhotoBottomSheetFragment.REQUEST_KEY) {
                        result.getStringArrayList(SelectPhotoBottomSheetFragment.ARGS_FILE_PATHS)
                            ?.let {

                            }
                    }
                }
            }
        })
        previewFragment.setExternalPreviewData(0, previewData.size, previewData)
        supportFragmentManager.commitNow(true) {
            replace(
                R.id.preview_container, previewFragment
            )
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        (binding.previewToolbar.layoutParams as MarginLayoutParams).apply {
            topMargin = systemBars.top
        }
        return Insets.NONE
    }

}
