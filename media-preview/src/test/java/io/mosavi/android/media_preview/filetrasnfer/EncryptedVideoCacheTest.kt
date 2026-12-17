package io.mosavi.android.media_preview.filetrasnfer

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import okhttp3.OkHttpClient

@RunWith(RobolectricTestRunner::class)
class EncryptedVideoCacheTest {

    @Test
    fun `cache key strips host query and fragment`() {
        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse("https://cdn.example.com/api/v2/files/abc?sig=xxx#playback-uuid"))
            .build()

        val cacheKey = EncryptedVideoCache.pathOnlyKeyFactory.buildCacheKey(dataSpec)

        assertEquals("/api/v2/files/abc", cacheKey)
    }

    @Test
    fun `resolve upstream factory keeps provided factory`() {
        val upstreamFactory = DataSource.Factory { error("unused in unit test") }

        val resolved = EncryptedVideoCache.resolveUpstreamFactory(upstreamFactory)

        assertSame(upstreamFactory, resolved)
    }

    @Test
    fun `authenticated upstream factory uses okhttp datasource`() {
        val resolved = EncryptedVideoCache.authenticatedUpstreamFactory(OkHttpClient())

        assertTrue(resolved::class.java.name.contains("OkHttpDataSource"))
    }

    @Test
    fun `removeCachedResource drops cached spans for the url path`() {
        val context = RuntimeEnvironment.getApplication()
        val cache = EncryptedVideoCache.getCache(context)
        val key = "/api/v2/download/files/poisoned.mp4"
        val poisonedBody = byteArrayOf(1, 2, 3)

        val holeSpan = cache.startReadWrite(key, 0, C.LENGTH_UNSET.toLong())
        val spanFile = cache.startFile(key, 0, poisonedBody.size.toLong())
        spanFile.writeBytes(poisonedBody)
        cache.commitFile(spanFile, poisonedBody.size.toLong())
        cache.releaseHoleSpan(holeSpan)
        assertTrue(cache.getCachedSpans(key).isNotEmpty())

        EncryptedVideoCache.removeCachedResource(
            context,
            "https://example.com/api/v2/download/files/poisoned.mp4?sig=1#moss-preview-x",
        )

        assertTrue(cache.getCachedSpans(key).isEmpty())
    }
}
