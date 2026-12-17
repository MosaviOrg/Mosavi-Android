package io.mosavi.android.media_preview.gallery

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import androidx.core.graphics.Insets
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import com.drake.brv.item.ItemHover
import com.drake.brv.utils.grid
import com.drake.brv.utils.models
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.StatusBarUtil
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.mossMediaLoad
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.ImagePreviewManager
import io.mosavi.android.media_preview.R
import io.mosavi.android.media_preview.databinding.ActivityMediaGalleryBinding
import io.mosavi.android.media_preview.databinding.RecyclerItemMediaGalleryHeaderBinding
import io.mosavi.android.media_preview.databinding.RecyclerItemMediaGalleryMediaBinding
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Group header item. Implementing [ItemHover] makes BRV's HoverGridLayoutManager pin it automatically. */
data class MediaGroupHeader(val title: String) : ItemHover {
    override var itemHover: Boolean = true
}

/**
 * "Photos and Videos" gallery page for a conversation: a three-column grid with sticky time group headers.
 *
 * Data comes from [ImagePreviewManager.historyLoader] (injected when the conversation page calls preview()), falling back to
 * [ImagePreviewManager.defaultHistoryLoader] (set up at startup) when absent -- entries like the search page come here without going through the preview page,
 * so they rely on the latter. Only when both are null is paging truly impossible.
 */
class MediaGalleryActivity : BaseActivity<ActivityMediaGalleryBinding>() {

    // Capture the loader on entry, like PreviewActivity, so it can't be overwritten midway by preview() from another entry.
    private val historyLoader =
        ImagePreviewManager.historyLoader ?: ImagePreviewManager.defaultHistoryLoader

    private val roomId: String by lazy { intent.getStringExtra(ARG_ROOM_ID).orEmpty() }

    /** All loaded media in ascending time order (oldest first, newest at the bottom of the list). */
    private val medias = mutableListOf<PreviewBean>()

    /** The grouping reference time is captured on entry, so crossing midnight while paging doesn't make groups jump. */
    private val nowMillis = System.currentTimeMillis()

    private var loading = false
    private var noMore = false

    override fun obtainViewBinding(): ActivityMediaGalleryBinding =
        ActivityMediaGalleryBinding.inflate(layoutInflater)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (historyLoader == null || roomId.isEmpty()) {
            // With the persistent loader as a fallback, process recreation usually recovers; this guards against cases where paging is truly impossible,
            // such as a lost roomId or the module that sets it up not having started.
            // Don't show the empty state here: the conversation does have media, so "No photos or videos" would be false; just finish and return to the page below.
            // Finish before rendering to skip a frame of an empty dark page.
            finish()
            return
        }
        // The page is forced dark (Figma: "no day/night distinction"), so status bar icons are white
        StatusBarUtil.setLightStatus(this, true)
        initToolbar()
        initRecycler()
        loadMore()
    }

    /**
     * Content extends to the bottom of the screen and the navigation bar height becomes the list's bottom padding (with clipToPadding=false,
     * thumbnails can scroll behind the navigation bar while the last row still rests above it). Consistent with GroupsActivity and similar pages.
     */
    override fun getEdge(systemBars: Insets): Insets {
        binding.galleryRecycler.setPadding(0, 0, 0, systemBars.bottom)
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

    private fun initToolbar() {
        binding.galleryToolbar.setTitleColor(io.mosavi.android.resource.R.color.white_1)
        binding.galleryToolbar.setBackIcon(io.mosavi.android.resource.R.drawable.ic_back_white)
        binding.galleryToolbar.initToolbar(R.string.chat_media_gallery_title, true) {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun initRecycler() {
        val recycler = binding.galleryRecycler
        recycler.grid(SPAN_COUNT).setup {
            addType<MediaGroupHeader>(R.layout.recycler_item_media_gallery_header)
            addType<PreviewBean>(R.layout.recycler_item_media_gallery_media)
            onBind {
                when (val m = getModel<Any>()) {
                    is MediaGroupHeader -> {
                        getBinding<RecyclerItemMediaGalleryHeaderBinding>()
                            .galleryGroupTitle.text = m.title
                    }

                    is PreviewBean -> bindMedia(getBinding(), m)
                }
            }
            onClick(R.id.gallery_media_thumb) {
                val index = medias.indexOf(getModel<PreviewBean>())
                if (index < 0) return@onClick
                // medias is in ascending time order like the preview page, so indices pass through directly
                ImagePreviewManager.preview(
                    context = this@MediaGalleryActivity,
                    clickPosition = index,
                    isMute = false,
                    previews = medias.toList(),
                    historyLoader = historyLoader,
                    // The user came from the grid page, so the large image view doesn't offer an entry back to the grid
                    showGalleryEntry = false,
                )
            }
        }
        (recycler.layoutManager as? GridLayoutManager)?.spanSizeLookup =
            object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (recycler.models?.getOrNull(position) is MediaGroupHeader) SPAN_COUNT else 1
            }
        recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                // Newest at the bottom, older ones above: only scrolling up needs more data
                if (dy >= 0) return
                val lm = rv.layoutManager as? GridLayoutManager ?: return
                if (lm.findFirstVisibleItemPosition() <= PRELOAD_THRESHOLD) loadMore()
            }
        })
    }

    private fun bindMedia(binding: RecyclerItemMediaGalleryMediaBinding, m: PreviewBean) {
        // Fall back to the original image when the cover is missing (thumbRef already does the same fallback for image messages without a separate cover)
        val ref = m.coverRef ?: m.imgRef
        // Clear first: Coil is async, and without clearing a recycled ViewHolder briefly shows the previous cell's image
        binding.galleryMediaThumb.setImageDrawable(null)
        if (ref != null) {
            // Shares Coil's disk cache with the conversation list (key is the original URL), so already loaded images hit locally
            binding.galleryMediaThumb.mossMediaLoad(ref)
        } else {
            // Old requests are only cancelled automatically when a new one is issued: if a recycled ViewHolder still has an in-flight request,
            // it would paste its image into this cell that should stay empty once completed
            binding.galleryMediaThumb.dispose()
        }
        val isVideo = m.type == PreviewBean.VIDEO
        binding.galleryMediaPlay.visible(isVideo)
        val durationMs = m.durationMs?.takeIf { isVideo && it > 0 }
        if (durationMs == null) {
            binding.galleryMediaDuration.gone()
        } else {
            binding.galleryMediaDuration.visible()
            binding.galleryMediaDuration.text = TimeUtils.formatMilliseconds(durationMs)
        }
    }

    private fun loadMore() {
        // onCreate already handles a null loader; this is just defensive
        val loader = historyLoader ?: return
        if (loading || noMore) return
        loading = true
        // medias is always ascending, so the first item is the earliest loaded; the first screen fetches backward from a point "newer than any message"
        val topAnchor = medias.firstOrNull()
        val cursor = topAnchor?.createdAt ?: Long.MAX_VALUE
        lifecycleScope.launch {
            var failed = false
            val page = try {
                withContext(Dispatchers.IO) { loader.load(roomId, cursor, true, PAGE_SIZE) }
            } catch (e: CancellationException) {
                // Leaving midway is a normal cancellation and must propagate; otherwise it would be reported as an error
                throw e
            } catch (e: Exception) {
                L.e(e)
                failed = true
                emptyList()
            }
            // Failures must not be merged into "no more": setting noMore permanently disables paging for this session,
            // and one sporadic DB read error would make the user think they reached the end of history. Keep noMore=false so scrolling to the top retries naturally.
            if (!failed) {
                // Filter out non-photo/video items: SQL only filters by type, and media messages with an incompatible protocol are
                // mapped to Incompatible by toIConversationMessage, becoming NONE beans with createdAt=0;
                // including them would render blank cells and an extra "January 1970" group.
                // Also set noMore when an entire page is filtered out: the paging cursor comes from medias, so otherwise it would keep fetching the same page.
                val media = page.filter { it.type != PreviewBean.NONE }
                if (media.isEmpty()) {
                    noMore = true
                } else {
                    // The grid guarantees ascending order itself rather than relying on the loader's return direction:
                    // this also smooths out out-of-order same-second messages at page boundaries (stable sort keeps insertion order within the same second)
                    medias.addAll(media)
                    medias.sortBy { it.createdAt }
                    renderGroups(topAnchor)
                }
            }
            loading = false
            renderEmptyState(failed)
        }
    }

    /**
     * Fallback display when the list is empty.
     *
     * Failure and "truly no media" need different text: saying "No photos or videos" on failure would be false.
     * The failure state must also allow retry -- if the first screen fails the list has zero items and can't scroll, so the scroll listener never triggers loadMore again,
     * and without a retry entry the page would be stuck blank.
     */
    private fun renderEmptyState(failed: Boolean) {
        val show = medias.isEmpty()
        binding.galleryEmpty.visible(show)
        if (!show) return
        binding.galleryEmpty.setTipNoImg(
            R.string.chat_media_gallery_empty_state
        )
        if (failed) {
            finish()
        } else {
            binding.galleryEmpty.setOnClickListener(null)
            binding.galleryEmpty.isClickable = false
        }
    }

    /**
     * Groups are fully recomputed and reset as a whole each time.
     * Good enough for the media volume of a single conversation; if paging ever lags with tens of thousands of items, switch to recomputing only the leading groups.
     *
     * @param topAnchor The topmost media in the list before this insertion; null means the first screen.
     */
    private fun renderGroups(topAnchor: PreviewBean?) {
        val models = MediaGalleryGrouping.buildModels(medias, nowMillis) {
            MediaGroupHeader(groupTitle(it))
        }
        val recycler = binding.galleryRecycler
        recycler.models = models
        if (topAnchor == null) {
            // Newest at the bottom: the first screen scrolls straight to the last item, and scrolling up shows older items
            recycler.scrollToPosition((models.size - 1).coerceAtLeast(0))
        } else {
            // Paging up inserts data at the head of the list; realign the previous top item to avoid viewport jumps
            models.indexOf(topAnchor).takeIf { it >= 0 }?.let { recycler.scrollToPosition(it) }
        }
    }

    private fun groupTitle(group: MediaGroup): String = when (group) {
        MediaGroup.ThisWeek -> getString(R.string.chat_media_gallery_section_this_week)
        MediaGroup.ThisMonth -> getString(R.string.chat_media_gallery_section_this_month)
        // Let the system render the year/month per locale: "2026年7月" in Chinese, "July 2026" in English
        is MediaGroup.Month -> DateUtils.formatDateTime(
            this,
            group.startMillis,
            DateUtils.FORMAT_NO_MONTH_DAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR,
        )
    }

    companion object {
        private const val ARG_ROOM_ID = "room_id"

        private const val SPAN_COUNT = 3

        /** About 5 rows per screen; fetch 4 screens at a time. */
        private const val PAGE_SIZE = 60

        /** Number of items left before the top of the list at which the older page is prefetched. */
        private const val PRELOAD_THRESHOLD = SPAN_COUNT * 3

        fun intent(context: Context, roomId: String): Intent =
            Intents.Builder().setClass(context, MediaGalleryActivity::class.java)
                .add(ARG_ROOM_ID, roomId)
                .toIntent()
    }
}
