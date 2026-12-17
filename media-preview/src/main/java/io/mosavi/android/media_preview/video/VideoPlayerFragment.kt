package io.mosavi.android.media_preview.video

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import com.flyjingfish.openimagefulllib.GSYVideoController
import com.flyjingfish.openimagefulllib.OpenImageGSYVideoHelper
import com.flyjingfish.openimagelib.BaseImageFragment
import com.flyjingfish.openimagelib.OpenImageActivity
import com.flyjingfish.openimagelib.photoview.PhotoView
import com.flyjingfish.openimagelib.widget.LoadingView
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.mossFileLoad
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.PreviewActivity
import io.mosavi.android.media_preview.R
import io.mosavi.android.media_preview.databinding.OpenImageFragmentVideoBinding
import io.mosavi.android.media_preview.filetrasnfer.EncryptedVideoCache
import io.mosavi.android.media_preview.gallery.bindGalleryEntry
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.util.FileSaver
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.shuyu.gsyvideoplayer.listener.GSYSampleCallBack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VideoPlayerFragment : BaseImageFragment<LoadingView>() {
    protected var playerKey: String? = null
    protected var isPlayed: Boolean = false
    protected var isLoadImageFinish: Boolean = false
    protected var gsyVideoHelper: OpenImageGSYVideoHelper? = null
    private var registeredPreviewUrl: String? = null
    private var selfHealAttempted = false
    private lateinit var binding: OpenImageFragmentVideoBinding

    companion object {
        private var isMomentsLocal = false
        fun newInstance(isMomentsLocal: Boolean): VideoPlayerFragment {
            this.isMomentsLocal = isMomentsLocal
            return VideoPlayerFragment()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = OpenImageFragmentVideoBinding.inflate(inflater, container, false)
        binding.videoPlayer.coverImageView.isZoomable = false
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (isMomentsLocal) {
            binding.previewClose.gone()
            binding.previewDownload.gone()
        } else {
            binding.previewGallery.bindGalleryEntry(
                openImageUrl as? PreviewBean,
                (activity as? PreviewActivity)?.galleryEntryEnabled ?: false,
            )
        }
        binding.videoPlayer.setLifecycleOwner(viewLifecycleOwner)
        playerKey = binding.videoPlayer.videoKey
        binding.videoPlayer.goneAllWidget()
        binding.previewClose.setOnClickListener {
            if (activity is OpenImageActivity) {
                (activity as OpenImageActivity).onTouchClose(0f)
            }
        }
        try {
            activity?.let { act ->
                imageDetail?.videoUrl?.let { url ->
                    binding.previewDownload.setOnClickListener {
                        binding.previewDownloadHint.visible()
                        binding.videoPlayer.startViewChange(View.GONE)
                        val fileKey = (openImageUrl as? PreviewBean)?.fileKey
                        FileSaver.saveWithResultToast(
                            context = act,
                            url = url,
                            fileKey = fileKey,
                            isImage = false,
                            onCleanup = { act.runOnUiThread { downloadFinish() } },
                            onProgress = { percent, cur, total ->
                                L.d { "download percent: $percent cur: $cur total: $total" }
                                act.runOnUiThread {
                                    binding.previewDownloadHint.setData(percent, cur, total)
                                }
                            },
                        )
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    private fun downloadFinish() {
        binding.previewDownloadHint.clear()
        binding.previewDownloadHint.gone()
        binding.videoPlayer.startViewChange(View.VISIBLE)
    }

    override fun getSmallCoverImageView(): PhotoView {
        return binding.videoPlayer.smallCoverImageView
    }

    override fun getPhotoView(): PhotoView {
        return binding.videoPlayer.coverImageView
    }

    override fun getItemClickableView(): View {
        return binding.videoPlayer
    }

    /**
     * Replaces the tap-to-close click listener attached by the parent: tapping on the video page should toggle the GSY controls UI,
     * not close the activity. Covers videoPlayer / coverImageView / smallCoverImageView,
     * otherwise the cover (alpha=1, isZoomable=false) lets taps fall through to the parent's [onTouchClose].
     */
    override fun setOnListener() {
        super.setOnListener()
        binding.videoPlayer.setOnClickListener(null)
        binding.videoPlayer.coverImageView.setOnClickListener(null)
        binding.videoPlayer.smallCoverImageView.setOnClickListener(null)
    }

    /**
     * Takes over cover loading. The async success path of the parent's [BaseImageFragment.loadBigImage] / [loadSmallImage]
     * sets photoView alpha back to 0 and smallCoverImageView to GONE,
     * which disrupts the GSY state machine so preloaded pages only show the cover and can't play.
     */
    override fun loadBigImage() {
        val previewBean = openImageUrl as? PreviewBean
        val coverUrl = imageDetail?.coverImageUrl
        val fileKey = previewBean?.fileKey
        val photoView = binding.videoPlayer.coverImageView

        binding.videoPlayer.thumbImageViewLayout?.visibility = View.VISIBLE
        photoView.alpha = 1f
        loadImageFinish(true)

        if (coverUrl.isNullOrBlank()) return
        // Load everything through Coil. Encrypted covers trigger the decryption interceptor via X-MOSS-FILE-KEY,
        // consistent with the list/preview.
        photoView.mossFileLoad(coverUrl, fileKey)
    }

    override fun loadSmallImage() {
        // no-op: cover loading always goes through [loadBigImage]
    }

    override fun getLoadingView(): LoadingView {
        return binding.videoPlayer.loadingView as LoadingView
    }

    override fun hideLoading(pbLoading: LoadingView) {
        super.hideLoading(pbLoading)
        if (binding.videoPlayer.startButton != null) {
            binding.videoPlayer.startButton.visibility = View.VISIBLE
        }
    }

    override fun showLoading(pbLoading: LoadingView) {
        super.showLoading(pbLoading)
        if (binding.videoPlayer.startButton != null) {
            binding.videoPlayer.startButton.visibility = View.GONE
        }
    }

    override fun onTouchClose(scale: Float) {
        super.onTouchClose(scale)
        if (binding.videoPlayer.textureViewContainer != null) {
            binding.videoPlayer.textureViewContainer.visibility = View.GONE
        }
        binding.videoPlayer.goneAllWidget()
    }

    override fun onTouchScale(scale: Float) {
        super.onTouchScale(scale)
        binding.videoPlayer.goneAllWidget()
        if (scale == 1f) {
            binding.videoPlayer.showAllWidget()
        }
    }

    override fun loadImageFinish(isLoadImageSuccess: Boolean) {
        isLoadImageFinish = true
        tryStartIfActive()
    }

    override fun onTransitionEnd() {
        super.onTransitionEnd()
        tryStartIfActive()
    }

    /**
     * Only starts ExoPlayer when the fragment is RESUMED. Preloaded pages stay at STARTED,
     * and multiple concurrent players cause a PreviewActivity ANR. Switching back to an old page restarts playback in onResume.
     * Uses [isResumed] (Fragment.mState) rather than lifecycle.currentState: the latter is still STARTED inside the onResume()
     * callback and only advances after the callback returns.
     */
    private fun tryStartIfActive() {
        if (isTransitionEnd && isLoadImageFinish && !isPlayed && isResumed) {
            readyPlay()
            binding.videoPlayer.startPlayLogic()
            isPlayed = true
        }
    }

    private fun readyPlay() {
        val previewBean = openImageUrl as? PreviewBean
        val videoUrl = openImageUrl!!.videoUrl
        registeredPreviewUrl?.let { EncryptedPreviewPlaybackRegistry.clear(it) }
        registeredPreviewUrl = null
        val playbackConfig = VideoPreviewPlaybackSelector.buildPlaybackConfig(
            sourceUrl = videoUrl,
            fileKey = previewBean?.fileKey,
        )
        playbackConfig.previewContext?.let { context ->
            EncryptedPreviewPlaybackRegistry.register(context)
            registeredPreviewUrl = context.playbackUrl
        }
        val builder = OpenImageGSYVideoHelper.GSYVideoHelperBuilder().apply {
            setHideActionBar(true)
            setHideStatusBar(true)
            setHideKey(true)
            setUrl(playbackConfig.playbackUrl)
            setEnlargeImageRes(binding.videoPlayer.enlargeImageRes)
            setShrinkImageRes(binding.videoPlayer.shrinkImageRes)
            setAutoFullWithSize(true)
            setShowFullAnimation(true)
            setLockLand(true)
            setReleaseWhenLossAudio(false)
            setCacheWithPlay(playbackConfig.cacheWithPlay)
            setLooping(binding.videoPlayer.isLooping)
            setVideoAllCallBack(object : GSYSampleCallBack() {
                override fun onPlayError(url: String?, vararg objects: Any?) {
                    super.onPlayError(url, *objects)
                    L.e("VideoPlayerFragment onPlayError url=$url")
                    if (trySelfHealAndRetry(videoUrl)) return
                    // Player callbacks are dispatched asynchronously via a main-thread handler and may arrive after the fragment detaches,
                    // when getString would throw IllegalStateException; the page is already closed, so just drop it silently.
                    context ?: return
                    Toaster.show(getString(R.string.universal_chat_video_unplayable_maybe_device_unsupported))
                }
            })
        }
        gsyVideoHelper = binding.videoPlayer.playUrl(builder)
    }

    /**
     * Self-healing on playback failure: clears this video's local media cache and retries once in place.
     *
     * Targets cache poisoning -- older versions permanently cached the download API's 200+JSON error response as media content,
     * after which UnrecognizedInputFormatException always occurs with no further network requests; clearing the cache and retrying recovers.
     * Each fragment instance retries at most once; the user is notified only if the retry also fails.
     *
     * @return true if this error has been taken over (a retry was started; no error message this time).
     */
    @OptIn(UnstableApi::class)
    private fun trySelfHealAndRetry(videoUrl: String): Boolean {
        if (selfHealAttempted) return false
        if (!videoUrl.startsWith("http", ignoreCase = true)) return false
        // onPlayError is an async player callback that may arrive after onDestroyView: viewLifecycleOwner
        // would then throw IllegalStateException, so read safely via LiveData instead; likewise capture context safely first.
        val owner = viewLifecycleOwnerLiveData.value ?: return false
        val appContext = context?.applicationContext ?: return false
        selfHealAttempted = true
        owner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    EncryptedVideoCache.removeCachedResource(appContext, videoUrl)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                L.e(e, "self-heal cache purge failed url=$videoUrl")
            }
            L.d { "self-heal retry play url=$videoUrl" }
            isPlayed = false
            tryStartIfActive()
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        tryStartIfActive()
    }

    override fun onPause() {
        super.onPause()
        if (isPlayed && playerKey != null) {
            GSYVideoController.cancelByKeyAndDeleteKey(playerKey)
            isPlayed = false
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        registeredPreviewUrl?.let { EncryptedPreviewPlaybackRegistry.clear(it) }
        registeredPreviewUrl = null
        if (playerKey != null) {
            GSYVideoController.cancelByKeyAndDeleteKey(playerKey)
        }
    }

    override fun onKeyBackDown(): Boolean {
        if (gsyVideoHelper != null) {
            val isFull = gsyVideoHelper!!.isFull
            if (isFull) {
                gsyVideoHelper!!.doFullBtnLogic()
            }
            return !isFull
        }
        return super.onKeyBackDown()
    }
}
