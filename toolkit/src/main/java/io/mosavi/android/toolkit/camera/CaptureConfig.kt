package io.mosavi.android.toolkit.camera

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class CaptureConfig(
    val maxDurationMillis: Long = DEFAULT_MAX_DURATION,
    val minDurationMillis: Long = DEFAULT_MIN_DURATION,
    val captureMode: CaptureMode = CaptureMode.BOTH
): Parcelable {
    companion object {
        /**
         * Default maximum recording duration: 60 seconds
         */
        const val DEFAULT_MAX_DURATION = 60_000L

        /**
         * Default minimum recording duration: 2 seconds
         */
        const val DEFAULT_MIN_DURATION = 2_000L

        @JvmStatic
        fun photoOnly(
        ): CaptureConfig = CaptureConfig(captureMode = CaptureMode.PHOTO_ONLY)

        @JvmStatic
        fun videoOnly(
            maxDurationMillis: Long = DEFAULT_MAX_DURATION,
            minDurationMillis: Long = DEFAULT_MIN_DURATION
        ): CaptureConfig = CaptureConfig(
            maxDurationMillis = maxDurationMillis,
            minDurationMillis = minDurationMillis,
            captureMode = CaptureMode.VIDEO_ONLY
        )

        @JvmStatic
        fun default(
            maxDurationMillis: Long = DEFAULT_MAX_DURATION,
            minDurationMillis: Long = DEFAULT_MIN_DURATION
        ): CaptureConfig = CaptureConfig(
            maxDurationMillis = maxDurationMillis,
            minDurationMillis = minDurationMillis,
            captureMode = CaptureMode.BOTH
        )
    }
    enum class CaptureMode {
        PHOTO_ONLY,
        VIDEO_ONLY,
        BOTH
    }

    val isPhotoOnly: Boolean
        get() = captureMode == CaptureMode.PHOTO_ONLY

    val isVideoOnly: Boolean
        get() = captureMode == CaptureMode.VIDEO_ONLY

    val isBothSupported: Boolean
        get() = captureMode == CaptureMode.BOTH
}
