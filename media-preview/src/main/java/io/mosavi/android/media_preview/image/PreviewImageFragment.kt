package io.mosavi.android.media_preview.image

import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import coil.request.ImageRequest
import com.flyjingfish.openimagelib.BaseImageFragment
import com.flyjingfish.openimagelib.photoview.PhotoView
import com.flyjingfish.openimagelib.widget.LoadingView
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MossMediaResolver
import io.mosavi.android.base.util.coil.CoilUtils
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.mossFileKeyHeader
import io.mosavi.android.base.util.mossFileLoad
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.PreviewActivity
import io.mosavi.android.media_preview.databinding.FragmentPreviewImageBinding
import io.mosavi.android.media_preview.gallery.bindGalleryEntry
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.util.EncryptedFileDownloader
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.launch
import java.io.File

class PreviewImageFragment : BaseImageFragment<LoadingView>() {

    private lateinit var binding: FragmentPreviewImageBinding

    // Encryption key (Base64); non-empty means the image is encrypted
    private var fileKey: String? = null

    // Initial display source decided in onCreate (scheduled to run in onViewCreated)
    private var initialAction: InitialAction = InitialAction.None
    private var showBig = false
    private var showLoading = false

    // Whether the large (original) image is shown: true downloads the original, false downloads the current thumbnail
    private var showingOriginal = false

    private sealed class InitialAction {
        object None : InitialAction()
        data class LoadBigFile(val file: File) : InitialAction()
        data class LoadBigUri(val uri: String) : InitialAction()
        data class LoadCoverFile(val file: File) : InitialAction()
        data class LoadCoverUri(val uri: String) : InitialAction()
        /** Encrypted flow: download and decrypt the thumbnail */
        object DownloadEncryptedThumb : InitialAction()
    }

    companion object {
        private const val ARG_IS_MOMENTS_LOCAL = "arg_is_moments_local"

        fun newInstance(isMomentsLocal: Boolean = false): PreviewImageFragment {
            return PreviewImageFragment().apply {
                arguments = Bundle().apply {
                    putBoolean(ARG_IS_MOMENTS_LOCAL, isMomentsLocal)
                }
            }
        }
    }

    private val isMomentsLocal: Boolean
        get() = arguments?.getBoolean(ARG_IS_MOMENTS_LOCAL, false) ?: false

    @OptIn(ExperimentalCoilApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (imageDetail == null) return

        fileKey = (openImageUrl as? PreviewBean)?.fileKey
        val imgUrl = imageDetail?.imageUrl
        val coverUrl = imageDetail?.coverImageUrl

        // 1) Local File / content:// URI first (shared by encrypted and unencrypted)
        val localBigFile = safeFile(imgUrl)
        val localCoverFile = safeFile(coverUrl)

        if (localBigFile?.exists() == true) {
            initialAction = InitialAction.LoadBigFile(localBigFile)
            return
        }
        if (imgUrl?.startsWith("content://") == true) {
            initialAction = InitialAction.LoadBigUri(imgUrl)
            return
        }

        // Case 2: Coil has the original cached -> load it ourselves to get the failure callback (needed as a fallback for poisoned cache)
        if (!imgUrl.isNullOrEmpty() && FileUtils.tryReadCoilCacheFile(imgUrl) != null) {
            initialAction = InitialAction.LoadBigUri(imgUrl)
            return
        }

        // Case 3: Local thumbnail (including content://) -> show the thumbnail and the view original button
        showBig = true
        if (localCoverFile?.exists() == true) {
            initialAction = InitialAction.LoadCoverFile(localCoverFile)
            return
        }
        if (coverUrl?.startsWith("content://") == true) {
            initialAction = InitialAction.LoadCoverUri(coverUrl)
            return
        }

        // Case 4: Coil has the thumbnail cached -> load it ourselves to get the failure callback
        if (!coverUrl.isNullOrEmpty() && FileUtils.tryReadCoilCacheFile(coverUrl) != null) {
            initialAction = InitialAction.LoadCoverUri(coverUrl)
            return
        }

        // Case 5: Fallback: download the thumbnail
        if (fileKey.isNullOrEmpty()) {
            // Unencrypted: load it ourselves to get the failure callback
            if (!coverUrl.isNullOrEmpty()) {
                initialAction = InitialAction.LoadCoverUri(coverUrl)
            }
            return
        }
        // Encrypted: trigger loadEncryptedThumb
        showLoading = true
        initialAction = InitialAction.DownloadEncryptedThumb
    }

    private fun safeFile(path: String?): File? {
        if (path.isNullOrEmpty() || path.startsWith("content://")) return null
        return try {
            File(path)
        } catch (e: Exception) {
            L.e(e)
            null
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        setLoadBigImage(false)
        binding = FragmentPreviewImageBinding.inflate(inflater, container, false)
        smallCoverImageView = binding.ivCoverFg
        photoView = binding.photoView
        loadingView = binding.loadingView
        return binding.root
    }

    override fun loadImageFinish(isLoadImageSuccess: Boolean) {
        hideLoading(binding.loadingView)
        if (!isLoadImageSuccess) {
            showLoadErrorState()
        }
    }

    private fun showLoadErrorState(isCoverFailure: Boolean = false) {
        smallCoverImageView.gone()
        if (!isCoverFailure) {
            // Original failed: viewing/downloading the original is pointless
            binding.previewOrigin.gone()
            binding.previewDownload.gone()
        }
        binding.photoView.visible()
        binding.photoView.setImageResource(
            io.mosavi.android.resource.R.drawable.ic_error_placeholder
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (isMomentsLocal) {
            binding.previewBottom.gone()
        }
        if (showLoading) {
            showLoading(binding.loadingView)
        }
        binding.previewOrigin.visible(showBig)
        binding.previewGallery.bindGalleryEntry(
            openImageUrl as? PreviewBean,
            (activity as? PreviewActivity)?.galleryEntryEnabled ?: false,
        )

        binding.previewDownload.setOnClickListener {
            val bean = openImageUrl as? PreviewBean ?: return@setOnClickListener
            // Download the original when showing the original, the thumbnail when showing the thumbnail
            val ref = (if (showingOriginal) bean.imgRef else bean.coverRef)
                ?: return@setOnClickListener
            val src = MossMediaResolver.resolve(ref)
            val url = src.data ?: return@setOnClickListener
            val act = activity ?: return@setOnClickListener
            showLoading(binding.loadingView)
            FileSaver.saveWithResultToast(
                context = act,
                url = url,
                fileKey = ref.fileKey,
                isImage = true,
                onCleanup = { act.runOnUiThread { hideLoading(binding.loadingView) } },
                cacheKey = src.cacheKey,
            )
        }

        // Display according to the initial action decided in onCreate
        when (val action = initialAction) {
            is InitialAction.LoadBigFile -> {
                loadAsBigImage(action.file, action.file.absolutePath)
            }

            is InitialAction.LoadBigUri -> {
                loadAsBigImage(action.uri, null)
            }

            is InitialAction.LoadCoverFile -> {
                showCover()
                smallCoverImageView.mossFileLoad(
                    data = action.file,
                    onError = { showLoadErrorState(isCoverFailure = true) },
                )
            }

            is InitialAction.LoadCoverUri -> {
                showCover()
                smallCoverImageView.mossFileLoad(
                    data = action.uri,
                    fileKey = fileKey,
                    onError = { showLoadErrorState(isCoverFailure = true) },
                )
            }

            InitialAction.DownloadEncryptedThumb -> {
                loadEncryptedThumb()
            }

            InitialAction.None -> {
                /* Defer to the parent's default flow */
            }
        }

        binding.previewOrigin.setOnClickListener {
            if (!fileKey.isNullOrEmpty()) {
                loadEncryptedOrigin()
            } else {
                loadOriginUrl()
            }
        }
    }

    private fun showCover() {
        smallCoverImageView.visible()
        // When there is no cover/smallCover drawable (non-clicked items, items added by paging), the parent sets it to alpha 0
        smallCoverImageView.alpha = 1f
    }

    override fun getSmallCoverImageView(): PhotoView = binding.ivCoverFg

    override fun getPhotoView(): PhotoView = binding.photoView

    override fun getItemClickableView(): View = binding.photoView

    override fun getLoadingView(): LoadingView = binding.loadingView

    /**
     * Encrypted flow: download and decrypt the thumbnail.
     * After decryption, the temp file path is written to FileCacheManager under a cache key derived from coverUrl,
     * so the next time the preview opens, the model layer's `ImageConversationMessage.getThumbImagePath()` hits the local path directly.
     */
    private fun loadEncryptedThumb() {
        val coverUrl = imageDetail?.coverImageUrl ?: return
        val key = fileKey ?: return
        val mapKey = (openImageUrl as? PreviewBean)?.coverRef?.let { MossMediaResolver.resolve(it).cacheKey }
        showLoading(binding.loadingView)
        viewLifecycleOwner.lifecycleScope.launch {
            val tempFile = EncryptedFileDownloader.downloadAndDecrypt(coverUrl, key, "dec_cover_")
                ?: run {
                    hideLoading(binding.loadingView)
                    showLoadErrorState(isCoverFailure = true)
                    return@launch
                }
            if (!mapKey.isNullOrEmpty()) {
                FileCacheManager.writeFileMap(mapKey, tempFile.absolutePath)
            }
            hideLoading(binding.loadingView)
            showCover()
            smallCoverImageView.mossFileLoad(
                data = tempFile,
                onError = { showLoadErrorState(isCoverFailure = true) },
            )
        }
    }

    /**
     * Encrypted flow: tap "View Original" to download and decrypt the original image.
     * After decryption, the temp file path is written to FileCacheManager under a cache key derived from imgUrl,
     * so the next time the preview opens, the model layer's `ImageConversationMessage.getImagePath()` hits the local path directly,
     * and the parent success callback runs via [onImageSuccess], so photoView interactions (pinch zoom) work correctly.
     */
    private fun loadEncryptedOrigin() {
        val imgUrl = imageDetail?.imageUrl ?: return
        val key = fileKey ?: return
        val mapKey = (openImageUrl as? PreviewBean)?.imgRef?.let { MossMediaResolver.resolve(it).cacheKey }
        showLoading(binding.loadingView)
        viewLifecycleOwner.lifecycleScope.launch {
            val tempFile = EncryptedFileDownloader.downloadAndDecrypt(imgUrl, key, "dec_img_")
                ?: run {
                    hideLoading(binding.loadingView)
                    showLoadErrorState()
                    return@launch
                }
            if (!mapKey.isNullOrEmpty()) {
                FileCacheManager.writeFileMap(mapKey, tempFile.absolutePath)
            }
            loadAsBigImage(tempFile, tempFile.absolutePath)
        }
    }

    /**
     * Decodes [data] asynchronously via Coil (File / String / Uri all work),
     * then calls the parent [onImageSuccess] on success, so photoView's zoom gestures,
     * cover animation, and states like isLoadSuccess/isInitImage are initialized correctly.
     */
    @OptIn(ExperimentalCoilApi::class)
    private fun loadAsBigImage(data: Any, filePath: String?) {
        val ctx = context ?: return
        showLoading(binding.loadingView)
        val request = ImageRequest.Builder(ctx)
            .data(data)
            .mossFileKeyHeader(data, fileKey)
            .target(
                onSuccess = { drawable ->
                    onImageSuccess(drawable, filePath)
                },
                onError = {
                    hideLoading(binding.loadingView)
                    CoilUtils.evictDiskCache(data as? String)
                    showLoadErrorState()
                }
            )
            .build()
        ctx.imageLoader.enqueue(request)
    }

    private fun loadOriginUrl() {
        showLoading(binding.loadingView)
        loadBigImage()
    }

    override fun onImageSuccess(drawable: Drawable?, filePath: String?) {
        super.onImageSuccess(drawable, filePath)
        showingOriginal = true
        binding.previewOrigin.visible(false)
    }
}
