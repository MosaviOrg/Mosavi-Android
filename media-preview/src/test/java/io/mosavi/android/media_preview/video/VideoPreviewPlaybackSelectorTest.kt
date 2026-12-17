package io.mosavi.android.media_preview.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPreviewPlaybackSelectorTest {

    @Test
    fun `non-http sources keep GSY default chain and no preview context`() {
        // content:// is a local URI that OkHttpDataSource can't open, so it must keep GSY's default pipeline instead of the authenticated upstream.
        listOf(
            "content://media/external/video/media/123",
            "file:///data/user/0/app/cache/clip.mp4",
            "/storage/emulated/0/DCIM/clip.mp4",
        ).forEach { source ->
            val config = VideoPreviewPlaybackSelector.buildPlaybackConfig(
                sourceUrl = source,
                fileKey = null,
            )

            assertEquals(source, config.playbackUrl)
            assertTrue(config.cacheWithPlay)
            assertNull(config.previewContext)
        }
    }

    @Test
    fun `encrypted remote video routes through interceptor carrying file key`() {
        val source = "https://example.com/api/v2/download/files/abc.mp4"
        val config = VideoPreviewPlaybackSelector.buildPlaybackConfig(
            sourceUrl = source,
            fileKey = "key-base64",
        )

        // Goes through the interceptor: GSY's outer CacheFactory (danikula) is kept out.
        assertFalse(config.cacheWithPlay)
        val ctx = config.previewContext
        assertNotNull(ctx)
        assertEquals(source, ctx!!.sourceUrl)
        assertEquals("key-base64", ctx.fileKeyBase64)
        assertEquals(ctx.playbackUrl, config.playbackUrl)
        assertTrue(config.playbackUrl.startsWith("$source#moss-preview-"))
    }

    @Test
    fun `non-encrypted remote video routes through interceptor with null file key`() {
        val source = "https://example.com/api/v2/download/files/abc.mp4"
        val config = VideoPreviewPlaybackSelector.buildPlaybackConfig(
            sourceUrl = source,
            fileKey = null,
        )

        assertFalse(config.cacheWithPlay)
        val ctx = config.previewContext
        assertNotNull(ctx)
        assertEquals(source, ctx!!.sourceUrl)
        // null file key => the interceptor picks the plaintext authenticated cache source, bypassing danikula, which has no auth headers.
        assertNull(ctx.fileKeyBase64)
        assertEquals(ctx.playbackUrl, config.playbackUrl)
        assertTrue(config.playbackUrl.startsWith("$source#moss-preview-"))
    }

    @Test
    fun `blank file key is normalized to null`() {
        val config = VideoPreviewPlaybackSelector.buildPlaybackConfig(
            sourceUrl = "https://example.com/api/v2/download/files/abc.mp4",
            fileKey = "",
        )

        assertNull(config.previewContext?.fileKeyBase64)
    }
}
