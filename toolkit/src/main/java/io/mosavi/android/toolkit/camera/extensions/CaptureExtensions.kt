package io.mosavi.android.toolkit.camera.extensions

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.activity.result.ActivityResultCaller
import io.mosavi.android.toolkit.camera.CaptureConfig
import io.mosavi.android.toolkit.camera.CaptureContract
import io.mosavi.android.toolkit.camera.CaptureLauncher
import io.mosavi.android.toolkit.camera.CaptureResult

/**
 * Register a general capture launcher that supports both photo and video capture.
 *
 * @param config Capture configuration settings
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with capture result
 */
fun FragmentActivity.registerCaptureLauncher(
    config: CaptureConfig = CaptureConfig(),
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult) -> Unit,
): CaptureLauncher = createCaptureLauncher(this, config, onCancelled) { result ->
    result?.let(onResult)
}

/**
 * Register a general capture launcher that supports both photo and video capture.
 *
 * @param config Capture configuration settings
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with capture result
 */
fun Fragment.registerCaptureLauncher(
    config: CaptureConfig = CaptureConfig(),
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult?) -> Unit
): CaptureLauncher = createCaptureLauncher(this, config, onCancelled) { result ->
    result?.let(onResult)
}

/**
 * Register a photo-only capture launcher with type-safe ImageResult callback.
 *
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with ImageResult on success
 */
fun FragmentActivity.registerPhotoCaptureLauncher(
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult.ImageResult) -> Unit,
): CaptureLauncher = createCaptureLauncher(
    this,
    CaptureConfig.photoOnly(),
    onCancelled
) { result ->
    (result as? CaptureResult.ImageResult)?.let(onResult)
}

/**
 * Register a photo-only capture launcher with type-safe ImageResult callback.
 *
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with ImageResult on success
 */
fun Fragment.registerPhotoCaptureLauncher(
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult.ImageResult) -> Unit,
): CaptureLauncher = createCaptureLauncher(
    this,
    CaptureConfig.photoOnly(),
    onCancelled
) { result ->
    (result as? CaptureResult.ImageResult)?.let(onResult)
}

/**
 * Register a video-only capture launcher with type-safe VideoResult callback.
 *
 * @param maxDurationMillis Maximum video duration in milliseconds
 * @param minDurationMillis Minimum video duration in milliseconds
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with VideoResult on success
 */
fun FragmentActivity.registerVideoCaptureLauncher(
    maxDurationMillis: Long = CaptureConfig.DEFAULT_MAX_DURATION,
    minDurationMillis: Long = CaptureConfig.DEFAULT_MIN_DURATION,
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult.VideoResult) -> Unit,
): CaptureLauncher = createCaptureLauncher(
    this,
    CaptureConfig.videoOnly(maxDurationMillis, minDurationMillis),
    onCancelled
) { result ->
    (result as? CaptureResult.VideoResult)?.let(onResult)
}

/**
 * Register a video-only capture launcher with type-safe VideoResult callback.
 *
 * @param maxDurationMillis Maximum video duration in milliseconds
 * @param minDurationMillis Minimum video duration in milliseconds
 * @param onCancelled Callback invoked when user cancels the capture
 * @param onResult Callback invoked with VideoResult on success
 */
fun Fragment.registerVideoCaptureLauncher(
    maxDurationMillis: Long = CaptureConfig.DEFAULT_MAX_DURATION,
    minDurationMillis: Long = CaptureConfig.DEFAULT_MIN_DURATION,
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult.VideoResult) -> Unit
): CaptureLauncher = createCaptureLauncher(
    this,
    CaptureConfig.videoOnly(maxDurationMillis, minDurationMillis),
    onCancelled
) { result ->
    (result as? CaptureResult.VideoResult)?.let(onResult)
}

/**
 * Create a capture launcher instance.
 *
 * @param caller Activity result caller
 * @param config Capture configuration
 * @param onCancelled Callback invoked when user cancels
 * @param onResult Result callback
 */
private fun createCaptureLauncher(
    caller: ActivityResultCaller,
    config: CaptureConfig,
    onCancelled: (() -> Unit)? = null,
    onResult: (CaptureResult?) -> Unit
): CaptureLauncher {
    val launcher = caller.registerForActivityResult(CaptureContract(onCancelled), onResult)
    return CaptureLauncher.Builder(launcher)
        .config(config)
        .build()
}