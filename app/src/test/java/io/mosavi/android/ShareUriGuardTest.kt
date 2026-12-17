package io.mosavi.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareUriGuardTest {

    private val ownAuthorities = setOf(
        "com.example.app", "com.example.app.fileprovider", "com.example.app.provider", "com.example.app.luckProvider",
    )

    @Test
    fun allowsOtherAppsContentUri() {
        assertTrue(isForeignShareUri("content", "com.android.providers.media.documents", ownAuthorities))
        assertTrue(isForeignShareUri("content", "media", ownAuthorities))
        assertTrue(isForeignShareUri("content", "com.example.app.otherprovider", ownAuthorities))
    }

    @Test
    fun blocksFileUri() {
        assertFalse(isForeignShareUri("file", null, ownAuthorities))
        assertFalse(isForeignShareUri("file", "", ownAuthorities))
    }

    @Test
    fun blocksOwnProviders() {
        assertFalse(isForeignShareUri("content", "com.example.app.fileprovider", ownAuthorities))
        assertFalse(isForeignShareUri("content", "com.example.app.provider", ownAuthorities))
        assertFalse(isForeignShareUri("content", "com.example.app", ownAuthorities))
    }

    @Test
    fun blocksOwnProvidersWithUserId() {
        assertFalse(isForeignShareUri("content", "0@com.example.app.fileprovider", ownAuthorities))
        assertFalse(isForeignShareUri("content", "0@com.example.app.luckProvider", ownAuthorities))
        assertFalse(isForeignShareUri("content", "10@com.example.app.provider", ownAuthorities))
        assertFalse(isForeignShareUri("content", "0@com.example.app", ownAuthorities))
        assertFalse(isForeignShareUri("content", "0@io.mosavi.android.luckProvider", setOf("io.mosavi.android.luckProvider")))
    }

    @Test
    fun blocksOwnProvidersWithUnrelatedAuthorityPrefix() {
        listOf("io.mosavi.android.debug", "com.example.app.debug").forEach { pkg ->
            val authority = "com.example.thirdparty.fileprovider.$pkg"
            val authorities = setOf(authority)
            assertFalse(isForeignShareUri("content", authority, authorities))
            assertFalse(isForeignShareUri("content", "0@$authority", authorities))
            assertFalse(isForeignShareUri("content", "10@$authority", authorities))
        }
    }

    @Test
    fun allowsOtherAppsProvidersWithUserId() {
        assertTrue(isForeignShareUri("content", "0@media", ownAuthorities))
        assertTrue(isForeignShareUri("content", "10@com.android.providers.media.documents", ownAuthorities))
    }

    @Test
    fun blocksMissingSchemeOrAuthority() {
        assertFalse(isForeignShareUri(null, "media", ownAuthorities))
        assertFalse(isForeignShareUri("content", null, ownAuthorities))
        assertFalse(isForeignShareUri("content", "", ownAuthorities))
        assertFalse(isForeignShareUri("content", "0@", ownAuthorities))
    }
}
