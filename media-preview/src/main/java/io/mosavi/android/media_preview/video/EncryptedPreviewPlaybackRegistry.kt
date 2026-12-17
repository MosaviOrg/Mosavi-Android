package io.mosavi.android.media_preview.video

import java.util.concurrent.ConcurrentHashMap

/**
 * Preview playback context. Carries the remote video to play on the preview page, encrypted or not.
 *
 * A null [fileKeyBase64] means an unencrypted video: the interceptor then chooses the "plaintext authenticated cache source" instead of the decryption source.
 * Both go through this context into media3 + the [io.mosavi.android.sdk.net.http.HttpModule] authenticated upstream,
 * bypassing the danikula proxy, which doesn't carry auth headers.
 */
data class EncryptedPreviewPlaybackContext(
    val playbackUrl: String,
    val sourceUrl: String,
    val fileKeyBase64: String?,
)

/**
 * Registry for current preview playback contexts (encrypted or not).
 *
 * This is intentionally minimal: the only supported operations are
 * - register(context)
 * - peek(url)
 * - clear(url)
 */
object EncryptedPreviewPlaybackRegistry {
    private val contextsByUrl = ConcurrentHashMap<String, EncryptedPreviewPlaybackContext>()

    fun register(context: EncryptedPreviewPlaybackContext) {
        contextsByUrl[context.playbackUrl] = context
    }

    fun peek(url: String): EncryptedPreviewPlaybackContext? {
        return contextsByUrl[url]
    }

    fun clear(url: String) {
        contextsByUrl.remove(url)
    }
}
