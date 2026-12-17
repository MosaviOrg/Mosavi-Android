package io.mosavi.android.toolkit.camera.utils

import android.content.Context
import android.util.Log
import androidx.camera.core.AspectRatio
import io.mosavi.android.base.util.dp2px

object CameraUtils {

    fun getSuitableAspectRatio(context: Context): Int {
        val metrics = context.resources.displayMetrics
        val width = metrics.widthPixels
        val height = metrics.heightPixels

        val minRequiredSpacePx = 100.dp2px()

        // Compute how much height the preview area takes with a 16:9 preview
        val previewHeight = width * 16 / 9f
        val remainingHeight = height - previewHeight

        Log.d("CaptureLog", "getSuitableAspectRatio() " +
                "width: $width, height: $height, " +
                "remainingHeight: $remainingHeight, " +
                "minRequiredSpacePx: $minRequiredSpacePx")

        return if (remainingHeight >= minRequiredSpacePx) {
            AspectRatio.RATIO_16_9
        } else {
            AspectRatio.RATIO_4_3
        }
    }
}