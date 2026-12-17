package io.mosavi.android.toolkit.videotrimmer.event

import androidx.media3.common.util.UnstableApi
import io.mosavi.android.toolkit.videotrimmer.model.FileExportResult

interface OnVideoEditedEvent {
    @UnstableApi
    fun getResult(result: FileExportResult)
    fun onError(message: String)
}