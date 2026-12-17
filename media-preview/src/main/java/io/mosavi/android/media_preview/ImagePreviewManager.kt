package io.mosavi.android.media_preview


import android.content.Context
import android.widget.ImageView
import com.flyjingfish.openimagefulllib.GSYVideoPlayer
import com.flyjingfish.openimagelib.OpenImage
import com.flyjingfish.openimagelib.OpenImageActivity
import com.flyjingfish.openimagelib.OpenImageConfig
import io.mosavi.android.base.dialog.PermissionReasonDialog
import io.mosavi.android.base.util.openAppSetting
import io.mosavi.android.media_preview.image.BigImageHelper
import io.mosavi.android.media_preview.image.ImageFragmentImpl
import io.mosavi.android.media_preview.model.PreviewBean
import io.mosavi.android.media_preview.video.VideoFragmentCreateImpl
import com.luck.picture.lib.interfaces.OnPermissionDeniedListener

object ImagePreviewManager {

    /**
     * Loads pages of photos/videos in a conversation on demand. Used both when the preview reaches the list boundary and when the grid gallery page scrolls.
     * Passed in by the launcher (the conversation page) in preview(); other entries leave it null, which disables the feature.
     *
     * This doesn't go through interface/ + KComponent routing because the return type PreviewBean is defined in this module,
     * and interface/ only depends on sdk, so it can't declare this signature; instead the launcher injects a callback.
     */
    fun interface MediaHistoryLoader {

        /**
         * @param roomId Conversation id
         * @param createdAt Creation time (seconds) of the boundary item; the result excludes that timestamp itself;
         *                  pass [Long.MAX_VALUE] to fetch the latest page of the conversation
         * @param older true fetches an older page, false fetches a newer page
         * @return A page of data in ascending time order; empty means no more data in that direction. Runs on the IO thread.
         */
        fun load(roomId: String, createdAt: Long, older: Boolean, size: Int): List<PreviewBean>
    }

    /** Written only on the main thread (preview()) and read only on the main thread (captured when the preview page is constructed); no concurrency protection needed. */
    var historyLoader: MediaHistoryLoader? = null
        private set

    /**
     * Persistent default loader, set up once at startup by the module that owns conversation data (see `HomeApp.onCreate`).
     *
     * Stored separately from historyLoader: the latter is overwritten by every preview() call (entries like Moments/avatar pass null
     * to disable paging), so using it as the default would get it cleared; the grid page needs "page whenever there is a conversation id", regardless of who
     * last opened the preview, so it falls back to this field, which is never overwritten.
     */
    var defaultHistoryLoader: MediaHistoryLoader? = null
        private set

    /** Sets defaultHistoryLoader; call only on the main thread. */
    fun installHistoryLoader(loader: MediaHistoryLoader) {
        defaultHistoryLoader = loader
    }

    /**
     * Whether the preview toolbar shows the "All Photos/Videos" grid entry.
     * Hidden for previews opened from the grid page itself (the user came from there); shown for other conversation entries.
     * Like historyLoader, read and written only on the main thread; no concurrency protection needed.
     */
    var galleryEntryEnabled: Boolean = true
        private set

    fun cameraPermission(): OnPermissionDeniedListener {
        return OnPermissionDeniedListener { fragment, permissions, requestCode, callback ->
            fragment.activity?.let { a ->
                PermissionReasonDialog(a).show(PermissionReasonDialog.CAMERA) {
                    if (it) {
                        a.openAppSetting()
                    }
                }
            }
        }
    }

    fun imagePermission(): OnPermissionDeniedListener {
        return OnPermissionDeniedListener { fragment, permissions, requestCode, callback ->
            fragment.activity?.let { a ->
                PermissionReasonDialog(a).show(PermissionReasonDialog.ALBUM) {
                    if (it) {
                        a.openAppSetting()
                    }
                    a.onBackPressedDispatcher.onBackPressed()
                }
            }
        }
    }

    fun preview(
        context: Context,
        clickPosition: Int,
        isMute: Boolean,
        previews: List<PreviewBean>,
        activityCls: Class<out OpenImageActivity>? = null,
        historyLoader: MediaHistoryLoader? = null,
        showGalleryEntry: Boolean = true,
    ) {
        if (previews.isEmpty())
            return
        this.historyLoader = historyLoader
        this.galleryEntryEnabled = showGalleryEntry
        val hasCustomActivity = activityCls != null
        OpenImageConfig.getInstance().bigImageHelper = BigImageHelper()
        GSYVideoPlayer.mute = isMute
        OpenImage.with(context)
            .setOpenImageActivityCls(activityCls ?: PreviewActivity::class.java)
            .setImageFragmentCreate(ImageFragmentImpl(hasCustomActivity))
            .setVideoFragmentCreate(VideoFragmentCreateImpl(hasCustomActivity))
            .setNoneClickView()
            .setAutoScrollScanPosition(false)
            .setSrcImageViewScaleType(ImageView.ScaleType.CENTER_CROP, true)
            .setImageUrlList(previews).setWechatExitFillInEffect(true)
            .setOpenImageStyle(io.mosavi.android.resource.R.style.DefaultPhotosTheme)
            .setClickPosition(if (clickPosition >= previews.size) 0 else clickPosition).show()
    }

    fun preview(
        context: Context,
        previews: List<PreviewBean>,
        historyLoader: MediaHistoryLoader? = null,
    ) {
        if (previews.isEmpty())
            return
        this.historyLoader = historyLoader
        // This path has no need to disable the grid entry, so it's always on; assign explicitly to avoid inheriting the value written by the previous preview()
        this.galleryEntryEnabled = true
        OpenImageConfig.getInstance().bigImageHelper = BigImageHelper()
        OpenImage.with(context).setOpenImageActivityCls(PreviewActivity::class.java)
            .setImageFragmentCreate(ImageFragmentImpl())
            .setVideoFragmentCreate(VideoFragmentCreateImpl())
            .setAutoScrollScanPosition(false)
            .setNoneClickView()
            .setSrcImageViewScaleType(ImageView.ScaleType.CENTER_CROP, true)
            .setImageUrlList(previews).setWechatExitFillInEffect(true)
            .setOpenImageStyle(io.mosavi.android.resource.R.style.DefaultPhotosTheme).show()
    }

}