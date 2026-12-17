package io.mosavi.android.toolkit.videotrimmer.model

import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ExportResult


@UnstableApi
data class FileExportResult(
    val exportResult: ExportResult,
    val outputPath: String
)
