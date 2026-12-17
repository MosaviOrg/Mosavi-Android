package io.mosavi.android.media_preview

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.flyjingfish.openimagelib.OpenImageActivity
import com.flyjingfish.openimagelib.widget.TouchCloseLayout
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.media_preview.databinding.ActivityPreviewBinding
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PreviewActivity : OpenImageActivity() {

    private lateinit var rootBinding: ActivityPreviewBinding

    // Capture the loader on entry so it can't be overwritten midway by preview() from another entry.
    private val historyLoader = ImagePreviewManager.historyLoader

    /**
     * Likewise capture the grid entry flag: Fragments get recycled and recreated by ViewPager2,
     * and reading the singleton in onViewCreated would pick up a value written by a later preview(), making the icon appear/disappear unexpectedly.
     */
    internal val galleryEntryEnabled = ImagePreviewManager.galleryEntryEnabled

    private var loadingOlder = false
    private var loadingNewer = false
    private var noMoreOlder = false
    private var noMoreNewer = false
    private var historyLoaded = false

    override fun getContentView(): View {
        rootBinding = ActivityPreviewBinding.inflate(layoutInflater)
        return rootBinding.getRoot()
    }

    override fun getBgView(): View {
        return rootBinding.vBg
    }

    override fun getViewPager2Container(): FrameLayout {
        return rootBinding.flTouchView
    }

    override fun getViewPager2(): ViewPager2 {
        return rootBinding.viewPager
    }

    override fun getTouchCloseLayout(): TouchCloseLayout {
        return rootBinding.root
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            // With gesture navigation, tappableElement.bottom is 0 and content extends to the bottom of the screen;
            // with 3-button navigation it equals the navigation bar height, so the bottom indicator/download button isn't covered by the navigation bar.
            // Can't use systemBars.bottom: it includes the gesture handle too, which would always leave blank space.
            val bottom = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            v.setPadding(systemBars.left, 0, systemBars.right, 0)
            rootBinding.root.setPadding(systemBars.left, 0, systemBars.right, bottom)
            insets
        }
        setupHistoryPaging()
        try {
            addOnItemLongClickListener { _, openImageUrl, _ ->
                val bean = openImageUrl as? PreviewBean ?: return@addOnItemLongClickListener
                val sheet = when (bean.type) {
                    PreviewBean.IMAGE -> {
                        val url = bean.imageUrl.takeIf { it.isNotEmpty() }
                            ?: return@addOnItemLongClickListener
                        val cacheFile = FileUtils.tryReadCoilCacheFile(bean.coverImageUrl)
                        val localFilePath =
                            if (url.startsWith("http")) cacheFile?.absolutePath else url
                        SelectPhotoBottomSheetFragment.newInstance(
                            saveImgUrl = url,
                            selectType = SelectPhotoBottomSheetFragment.NONE,
                            fileCompressMaxSize = 1000,
                            localFilePath = localFilePath,
                            forwardContext = bean.forwardContext,
                            fileKey = bean.fileKey,
                            isImage = true,
                        )
                    }

                    PreviewBean.VIDEO -> {
                        val url = bean.videoUrl.takeIf { it.isNotEmpty() }
                            ?: return@addOnItemLongClickListener
                        SelectPhotoBottomSheetFragment.newInstance(
                            saveImgUrl = url,
                            selectType = SelectPhotoBottomSheetFragment.NONE,
                            fileCompressMaxSize = 1000,
                            localFilePath = null,
                            forwardContext = bean.forwardContext,
                            fileKey = bean.fileKey,
                            isImage = false,
                        )
                    }

                    else -> return@addOnItemLongClickListener
                }

                if (!supportFragmentManager.isDestroyed && !supportFragmentManager.isStateSaved
                    && !sheet.isAdded
                ) {
                    lifecycleScope.launch {
                        repeatOnLifecycle(Lifecycle.State.RESUMED) {// Run once the page is visible
                            try {
                                sheet.showNow(
                                    supportFragmentManager, SelectPhotoBottomSheetFragment.TAG
                                )
                            } catch (e: IllegalStateException) {
                                L.reportLog(e.message ?: "")
                            } finally {
                                this@launch.cancel() // Run only once
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    /**
     * In the conversation entry, loads older/newer photos and videos on demand when reaching the start/end of the list.
     * super.onCreate has already called setCurrentItem, so check the current position once after registering.
     */
    private fun setupHistoryPaging() {
        if (historyLoader == null) return
        rootBinding.viewPager.registerOnPageChangeCallback(object :
            ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                checkLoadMore(position)
            }
        })
        checkLoadMore(rootBinding.viewPager.currentItem)
    }

    private fun checkLoadMore(position: Int) {
        val count = openImageAdapter?.itemCount ?: return
        if (position <= PRELOAD_THRESHOLD) loadMore(older = true)
        if (position >= count - 1 - PRELOAD_THRESHOLD) loadMore(older = false)
    }

    private fun loadMore(older: Boolean) {
        val loader = historyLoader ?: return
        if (older) {
            if (loadingOlder || noMoreOlder) return
        } else {
            if (loadingNewer || noMoreNewer) return
        }
        val anchor = anchorBean(older) ?: return
        val roomId = anchor.roomId ?: return
        if (older) loadingOlder = true else loadingNewer = true
        lifecycleScope.launch {
            val data = try {
                withContext(Dispatchers.IO) {
                    loader.load(roomId, anchor.createdAt, older, PAGE_SIZE)
                }
            } catch (e: CancellationException) {
                // Leaving the preview midway is a normal cancellation and must propagate; otherwise it would be reported as an error
                throw e
            } catch (e: Exception) {
                L.e(e)
                emptyList()
            }
            val adapter = openImageAdapter
            if (data.isEmpty() || adapter == null) {
                if (older) noMoreOlder = true else noMoreNewer = true
            } else {
                if (older) adapter.addFrontData(data) else adapter.addData(data)
                historyLoaded = true
                hideIndicator()
            }
            if (older) loadingOlder = false else loadingNewer = false
        }
    }

    /** Picks the boundary item: the first item when paging backward, the last item when paging forward. */
    private fun anchorBean(older: Boolean): PreviewBean? {
        val beans = openImageAdapter?.data?.filterIsInstance<PreviewBean>() ?: return null
        return if (older) beans.firstOrNull() else beans.lastOrNull()
    }

    override fun showMoreView() {
        super.showMoreView()
        // super resets the indicator to VISIBLE, so hide it again after paging
        if (historyLoaded) hideIndicator()
    }

    /**
     * Once history has been loaded the total keeps changing, so the bottom indicator (dots / "1/N" counter) is meaningless; hide it.
     * The library's indicatorView field is package-private, so it can only be identified among rootView's direct children:
     * the dot style is a bare RecyclerView added directly, and the text style is tv_show_pos from open_image_indicator_text.
     *
     * Assumption: this app never adds a RecyclerView to rootView via OpenImage.addMoreView,
     * so the only direct RecyclerView child of rootView is the dot indicator. If an overlay is added later, update this check.
     */
    private fun hideIndicator() {
        val root = rootBinding.root
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is RecyclerView || child.id == com.flyjingfish.openimagelib.R.id.tv_show_pos) {
                child.visibility = View.GONE
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20

        /** Number of items left before the start/end of the list at which prefetching begins. */
        const val PRELOAD_THRESHOLD = 1
    }
}