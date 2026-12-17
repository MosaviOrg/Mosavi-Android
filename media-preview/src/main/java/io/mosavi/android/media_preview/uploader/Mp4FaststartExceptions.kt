package io.mosavi.android.media_preview.uploader

internal sealed class Mp4FaststartException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

internal class Mp4ParseException(
    message: String,
    cause: Throwable? = null,
) : Mp4FaststartException(message, cause)

internal class Mp4MultipleMdatException(
    val count: Int,
) : Mp4FaststartException("Multiple mdat boxes not supported: count=$count")

internal class Mp4Stco32bitOverflowException(
    val maxShiftedOffset: Long,
    val delta: Long,
) : Mp4FaststartException(
    "stco offset overflow after faststart shift: maxShiftedOffset=$maxShiftedOffset delta=$delta",
)
