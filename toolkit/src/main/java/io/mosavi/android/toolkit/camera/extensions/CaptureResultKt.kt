package io.mosavi.android.toolkit.camera.extensions

import io.mosavi.android.toolkit.camera.CaptureResult

val CaptureResult.mimeType: String
    get() = when (this) {
        is CaptureResult.ImageResult -> "image/jpeg"
        is CaptureResult.VideoResult -> "video/mp4"
    }
