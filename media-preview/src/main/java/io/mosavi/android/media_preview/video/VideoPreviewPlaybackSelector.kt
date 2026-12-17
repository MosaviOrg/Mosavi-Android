package io.mosavi.android.media_preview.video

import java.util.UUID

object VideoPreviewPlaybackSelector {

    data class PlaybackConfig(
        val playbackUrl: String,
        val cacheWithPlay: Boolean,
        val previewContext: EncryptedPreviewPlaybackContext?,
    )

    /**
     * Remote http videos (encrypted or not) all go through [EncryptedPreviewMediaSourceInterceptor]:
     * media3 cache + HttpModule authenticated upstream, bypassing the danikula proxy, which doesn't carry auth headers.
     * So [PlaybackConfig.cacheWithPlay] is always false -- GSY's outer CacheFactory is kept out,
     * and disk caching is done by the CacheDataSource inside the interceptor, avoiding double caching.
     *
     * Only http(s) remote videos use the new pipeline; everything else (content:// / file:// / local paths, etc.) keeps GSY's default pipeline
     * ([PlaybackConfig.previewContext] is null). A whitelist is used rather than a blacklist: local URIs such as content://
     * can't be opened by OkHttpDataSource, so misclassifying them as remote would break local video playback.
     */
    fun buildPlaybackConfig(
        sourceUrl: String,
        fileKey: String?,
    ): PlaybackConfig {
        if (!sourceUrl.isRemoteHttpUrl()) {
            return PlaybackConfig(
                playbackUrl = sourceUrl,
                cacheWithPlay = true,
                previewContext = null,
            )
        }
        val token = UUID.randomUUID().toString()
        val previewContext = EncryptedPreviewPlaybackContext(
            playbackUrl = "$sourceUrl#moss-preview-$token",
            sourceUrl = sourceUrl,
            fileKeyBase64 = fileKey?.takeIf { it.isNotEmpty() },
        )
        return PlaybackConfig(
            playbackUrl = previewContext.playbackUrl,
            cacheWithPlay = false,
            previewContext = previewContext,
        )
    }

    private fun String.isRemoteHttpUrl(): Boolean {
        return startsWith("http://", ignoreCase = true) ||
            startsWith("https://", ignoreCase = true)
    }
}
