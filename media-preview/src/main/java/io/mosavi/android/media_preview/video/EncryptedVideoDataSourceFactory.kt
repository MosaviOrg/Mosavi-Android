package io.mosavi.android.media_preview.video

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import io.mosavi.android.media_preview.filetrasnfer.EncryptedVideoCache

@UnstableApi
class EncryptedVideoDataSourceFactory(
    private val context: Context,
    private val fileKeyBase64: String,
    private val upstreamFactory: DataSource.Factory? = null,
) : DataSource.Factory {

    override fun createDataSource(): DataSource {
        return EncryptedVideoDataSource(
            fileKeyBase64 = fileKeyBase64,
            requestExecutor = UpstreamRangeRequestExecutor(
                dataSourceFactory = EncryptedVideoCache.getCacheDataSourceFactory(
                    context = context,
                    upstreamFactory = upstreamFactory,
                ),
            ),
        )
    }
}
