package io.mosavi.android.media_preview.video

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.core.net.toUri
import io.mosavi.android.media_preview.filetrasnfer.EncryptedVideoCache
import tv.danmaku.ijk.media.exo2.ExoMediaSourceInterceptListener
import tv.danmaku.ijk.media.exo2.ExoSourceManager
import java.io.File

/**
 * GSY Exo2 media source interceptor for Moss encrypted video preview playback.
 *
 * - If the requested URL is registered in [EncryptedPreviewPlaybackRegistry], return a
 *   [ProgressiveMediaSource] backed by [EncryptedVideoDataSourceFactory].
 * - Otherwise return null to keep GSY default behavior unchanged.
 */
@UnstableApi
class EncryptedPreviewMediaSourceInterceptor @JvmOverloads constructor(
    context: Context,
    private val delegate: ExoMediaSourceInterceptListener? = null,
) : ExoMediaSourceInterceptListener {

    private val appContext: Context = context.applicationContext

    override fun getMediaSource(
        dataSource: String,
        preview: Boolean,
        cacheEnable: Boolean,
        isLooping: Boolean,
        cacheDir: File?,
    ): MediaSource? {
        val playbackContext = EncryptedPreviewPlaybackRegistry.peek(dataSource)
        if (playbackContext == null) {
            VideoPerfTrace.mark("media_source_delegate_non_encrypted")
            return delegate?.getMediaSource(dataSource, preview, cacheEnable, isLooping, cacheDir)
        }
        VideoPerfTrace.mark("media_source_build_encrypted")

        val uri = playbackContext.sourceUrl.toUri()
        val mediaItem = MediaItem.fromUri(uri)
        val userAgent = Util.getUserAgent(appContext, "ExoSourceManager")
        val connectTimeout = ExoSourceManager.getHttpConnectTimeout()
        val readTimeout = ExoSourceManager.getHttpReadTimeout()
        val listener = DefaultBandwidthMeter.Builder(appContext).build()
        val upstreamFactory = delegate?.getHttpDataSourceFactory(
            userAgent,
            listener,
            if (connectTimeout > 0) connectTimeout else DefaultHttpDataSource.DEFAULT_CONNECT_TIMEOUT_MILLIS,
            if (readTimeout > 0) readTimeout else DefaultHttpDataSource.DEFAULT_READ_TIMEOUT_MILLIS,
            emptyMap(),
            false,
        )

        val dataSourceFactory: DataSource.Factory = if (playbackContext.fileKeyBase64 != null) {
            EncryptedVideoDataSourceFactory(
                context = appContext,
                fileKeyBase64 = playbackContext.fileKeyBase64,
                upstreamFactory = upstreamFactory,
            )
        } else {
            // Unencrypted video: reuse the media3 cache + HttpModule.getFileClient() authenticated upstream, without decryption.
            EncryptedVideoCache.getCacheDataSourceFactory(appContext)
        }

        val mediaSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(mediaItem)
        VideoPerfTrace.mark("media_source_built")
        return mediaSource
    }

    override fun getHttpDataSourceFactory(
        userAgent: String,
        listener: TransferListener?,
        connectTimeoutMillis: Int,
        readTimeoutMillis: Int,
        mapHeadData: Map<String, String>?,
        allowCrossProtocolRedirects: Boolean,
    ): DataSource.Factory? {
        return delegate?.getHttpDataSourceFactory(
            userAgent,
            listener,
            connectTimeoutMillis,
            readTimeoutMillis,
            mapHeadData,
            allowCrossProtocolRedirects,
        )
    }

    override fun cacheWriteDataSinkFactory(CachePath: String?, url: String?): DataSink.Factory? {
        return delegate?.cacheWriteDataSinkFactory(CachePath, url)
    }
}
