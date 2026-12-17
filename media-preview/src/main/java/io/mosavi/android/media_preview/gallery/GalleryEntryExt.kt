package io.mosavi.android.media_preview.gallery

import android.widget.ImageView
import io.mosavi.android.base.util.visible
import io.mosavi.android.media_preview.model.PreviewBean

/**
 * Attaches the "All Photos/Videos" grid entry to the full-screen preview toolbar.
 *
 * Shown only when both conditions hold:
 * - [PreviewBean] has a roomId -- only beans built by the chat entry have one; the button stays hidden for entries like Moments;
 * - [enabled] is true -- disabled for previews opened from the grid page itself, to avoid looping back to the same page.
 *
 * @param enabled Captured by the host Activity at construction and passed in, rather than reading the singleton here (see
 *   [io.mosavi.android.media_preview.PreviewActivity.galleryEntryEnabled]).
 */
fun ImageView.bindGalleryEntry(bean: PreviewBean?, enabled: Boolean) {
    val roomId = bean?.roomId?.takeIf { it.isNotEmpty() && enabled }
    visible(roomId != null)
    if (roomId == null) {
        setOnClickListener(null)
        return
    }
    setOnClickListener { context.startActivity(MediaGalleryActivity.intent(context, roomId)) }
}
