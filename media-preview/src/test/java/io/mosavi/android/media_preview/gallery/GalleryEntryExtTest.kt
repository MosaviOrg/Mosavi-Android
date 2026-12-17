package io.mosavi.android.media_preview.gallery

import android.view.View
import android.widget.ImageView
import io.mosavi.android.media_preview.model.PreviewBean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class GalleryEntryExtTest {

    @Test
    fun `shown and clickable when both conditions hold`() {
        val view = entry()

        view.bindGalleryEntry(bean(roomId = ROOM_ID), enabled = true)

        assertEquals(View.VISIBLE, view.visibility)
        assertTrue(view.hasOnClickListeners())
    }

    @Test
    fun `preview opened from the grid page hides the entry`() {
        val view = entry()

        view.bindGalleryEntry(bean(roomId = ROOM_ID), enabled = false)

        assertEquals(View.GONE, view.visibility)
        assertFalse(view.hasOnClickListeners())
    }

    @Test
    fun `non-chat entry bean without roomId hides the entry`() {
        val view = entry()

        view.bindGalleryEntry(bean(roomId = null), enabled = true)

        assertEquals(View.GONE, view.visibility)
        assertFalse(view.hasOnClickListeners())
    }

    @Test
    fun `empty roomId is treated as missing`() {
        val view = entry()

        view.bindGalleryEntry(bean(roomId = ""), enabled = true)

        assertEquals(View.GONE, view.visibility)
        assertFalse(view.hasOnClickListeners())
    }

    @Test
    fun `null bean hides the entry`() {
        val view = entry()

        view.bindGalleryEntry(null, enabled = true)

        assertEquals(View.GONE, view.visibility)
        assertFalse(view.hasOnClickListeners())
    }

    /** ViewHolder / Fragment reuse the same View, so hiding must also remove the click listener attached last time. */
    @Test
    fun `switching from shown to hidden clears the old click listener`() {
        val view = entry()
        view.bindGalleryEntry(bean(roomId = ROOM_ID), enabled = true)

        view.bindGalleryEntry(bean(roomId = ROOM_ID), enabled = false)

        assertEquals(View.GONE, view.visibility)
        assertFalse(view.hasOnClickListeners())
    }

    private fun entry() = ImageView(RuntimeEnvironment.getApplication())

    private fun bean(roomId: String?) = PreviewBean().apply {
        type = PreviewBean.IMAGE
        this.roomId = roomId
    }

    private companion object {
        const val ROOM_ID = "dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd"
    }
}
