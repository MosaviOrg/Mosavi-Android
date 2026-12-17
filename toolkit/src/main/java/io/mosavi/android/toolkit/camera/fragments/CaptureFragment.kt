package io.mosavi.android.toolkit.camera.fragments

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.OrientationEventListener
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.concurrent.futures.await
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.util.Consumer
import androidx.core.view.isGone
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.camera.CaptureConfig
import io.mosavi.android.toolkit.camera.MediaSize
import io.mosavi.android.toolkit.camera.extensions.adjustForOrientation
import io.mosavi.android.toolkit.camera.extensions.applyTopMarginFromSystemBars
import io.mosavi.android.toolkit.camera.extensions.getNameString
import io.mosavi.android.toolkit.camera.extensions.updateConstraintDimensionRatio
import io.mosavi.android.toolkit.camera.utils.ByteUtils
import io.mosavi.android.toolkit.camera.utils.CameraUtils
import io.mosavi.android.toolkit.camera.widget.CaptureButton
import io.mosavi.android.toolkit.databinding.FragmentCaptureBinding
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Simple demo app showing video recording using CameraX Recorder with behavior similar to WeChat:
 *
 * - User long-presses the capture button to start recording;
 * - Releasing the button stops the recording;
 * - UI selections are disabled during recording;
 * - Once stopped, CameraX triggers the Finalize event to confirm recording completion;
 * - The app then starts the VideoViewer fragment to preview the recorded video.
 */
class CaptureFragment : Fragment() {
    // Camera UI  states and inputs
    private enum class UiState {
        IDLE,       // Not recording, all UI controls are active.
        RECORDING,  // Camera is recording, only display Pause/Resume & Stop button.
        FINALIZED,  // Recording just completes, disable all RECORDING UI controls.
    }

    // UI with ViewBinding
    private var _captureViewBinding: FragmentCaptureBinding? = null
    private val captureViewBinding get() = _captureViewBinding!!

    private var imageCapture: ImageCapture? = null
    private var imageAnalyzer: ImageAnalysis? = null

    private var videoCapture: VideoCapture<Recorder>? = null
    private var currentRecording: Recording? = null
    private var recordingState: VideoRecordEvent? = null

    private var audioEnabled = true
    private var lensFacing: Int = CameraSelector.LENS_FACING_BACK

    private val mainThreadExecutor by lazy {
        ContextCompat.getMainExecutor(requireContext())
    }

    private var currentState = CAMERA_STATE_TAKE_PHOTO
    private var showCaptureTips = true

    @Suppress("DEPRECATION")
    private val config: CaptureConfig? by lazy {
        activity?.intent?.getParcelableExtra("capture_config")
    }

    private var currentRotation = Surface.ROTATION_0
    private var isLandscape = false
    private var currentButtonRotation = 0f
    private var isRecordingCancelled = false

    private val orientationEventListener by lazy {
        object : OrientationEventListener(requireContext()) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) {
                    return
                }

                val rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }

//                L.d("CaptureFragment onOrientationChanged() rotation: $rotation")
                handleOrientationChanged(rotation)
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) = view?.let { view ->
            L.d("CaptureFragment onDisplayChanged() displayId: $displayId")
            if (view.display?.displayId == displayId) {
                view.display?.rotation?.let { rotation ->
                    L.d("CaptureFragment onDisplayChanged() rotation: $rotation")
                    handleOrientationChanged(rotation)
                }
            }
        } ?: Unit
    }

    private fun handleOrientationChanged(rotation: Int) {
        if (rotation != currentRotation) {
            rotateCameraSwitch(rotation)
        }

        currentRotation = rotation

        updateTargetRotation(rotation)
    }

    private fun updateTargetRotation(rotation: Int) {
        imageAnalyzer?.targetRotation = rotation
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
    }

    private fun getRotationAngle(rotation: Int): Float {
        return when (rotation) {
            Surface.ROTATION_0 -> 0f      // Portrait
            Surface.ROTATION_90 -> -90f   // Rotated 90 degrees right (counterclockwise)
            Surface.ROTATION_180 -> 180f  // Upside down
            Surface.ROTATION_270 -> 90f   // Rotated 90 degrees left (clockwise)
            else -> 0f
        }
    }

    private fun rotateCameraSwitch(rotation: Int) {
        val targetRotation = getRotationAngle(rotation)

        if (targetRotation == currentButtonRotation) {
            return
        }

        // Compute the shortest rotation path
        var deltaRotation = targetRotation - currentButtonRotation

        // Handle crossing the 180-degree boundary by choosing the shortest path
        if (deltaRotation > 180f) {
            deltaRotation -= 360f
        } else if (deltaRotation < -180f) {
            deltaRotation += 360f
        }

        val finalRotation = currentButtonRotation + deltaRotation

        captureViewBinding.cameraSwitch.animate()
            .rotation(finalRotation)
            .setDuration(300)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                currentButtonRotation = finalRotation % 360f
                if (currentButtonRotation < 0) {
                    currentButtonRotation += 360f
                }
            }
            .start()
    }

    /** Declare and bind preview, capture and analysis use cases */
    @Suppress("DEPRECATION")
    private suspend fun bindImageCaptureUseCases() {
        // CameraProvider
        val cameraProvider = ProcessCameraProvider.getInstance(requireContext()).await()

        // CameraSelector
        val cameraSelector = CameraSelector
            .Builder()
            .requireLensFacing(lensFacing)
            .build()

        val rotation = captureViewBinding.previewView.display?.rotation ?: Surface.ROTATION_0
        val aspectRatio = CameraUtils.getSuitableAspectRatio(requireContext())
        L.i("CaptureFragment bindImageCaptureUseCases() rotation: $rotation")
        // Preview
        val preview = Preview.Builder()
            // We request aspect ratio but no resolution
            .setTargetAspectRatio(aspectRatio)
            // Set initial target rotation
            .setTargetRotation(rotation)
            .build().apply {
                surfaceProvider = captureViewBinding.previewView.surfaceProvider
            }

        // ImageCapture
        imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            // We request aspect ratio but no resolution to match preview config, but letting
            // CameraX optimize for whatever specific resolution best fits our use cases
            .setTargetAspectRatio(aspectRatio)
            // Set initial target rotation, we will have to call this again if rotation changes
            // during the lifecycle of this use case
            .setTargetRotation(rotation)
            .build()

        // ImageAnalysis
        imageAnalyzer = ImageAnalysis.Builder()
            // We request aspect ratio but no resolution
            .setTargetAspectRatio(aspectRatio)
            // Set initial target rotation, we will have to call this again if rotation changes
            // during the lifecycle of this use case
            .setTargetRotation(rotation)
            .build()
            // The analyzer can then be assigned to the instance
            .also {
                it.setAnalyzer(mainThreadExecutor, LuminosityAnalyzer { luma ->
                    // Values returned from our analyzer are passed to the attached listener
                    // We log image analysis results here - you should do something useful
                    // instead!
                })
            }

        // Must unbind the use-cases before rebinding them
        cameraProvider.unbindAll()

        try {
            // A variable number of use-cases can be passed here -
            // camera provides access to CameraControl & CameraInfo
            cameraProvider.bindToLifecycle(
                this, cameraSelector, preview, imageCapture, imageAnalyzer
            )
        } catch (exc: Exception) {
            L.e(exc, "CaptureFragment Use case binding failed")
        }
    }

    /**
     *   Always bind preview + video capture use case combinations in this sample
     *   (VideoCapture can work on its own). The function should always execute on
     *   the main thread.
     */
    @Suppress("DEPRECATION")
    private suspend fun bindVideoCaptureUseCase() {
        val cameraProvider = ProcessCameraProvider.getInstance(requireContext()).await()

        val cameraSelector = CameraSelector.Builder()
            .requireLensFacing(lensFacing)
            .build()

        // create the user required QualitySelector (video resolution): we know this is
        // supported, a valid qualitySelector will be created.
        val quality = Quality.HD
        val qualitySelector =
            QualitySelector.from(quality, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))

        val rotation = captureViewBinding.previewView.display?.rotation ?: Surface.ROTATION_0
        val aspectRatio = CameraUtils.getSuitableAspectRatio(requireContext())
        L.i("CaptureFragment bindVideoCaptureUseCase() rotation: $rotation")
        val preview = Preview.Builder()
            .setTargetAspectRatio(aspectRatio)
            .setTargetRotation(rotation)
            .build().apply {
                surfaceProvider = captureViewBinding.previewView.surfaceProvider
            }

        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .setTargetVideoEncodingBitRate(5_000_000)
            .setAspectRatio(aspectRatio)
            .build()

        videoCapture = VideoCapture.withOutput(recorder)

        try {
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                viewLifecycleOwner,
                cameraSelector,
                videoCapture,
                preview
            )
        } catch (exc: Exception) {
            // we are on main thread, let's reset the controls on the UI.
            L.e("CaptureFragment Use case binding failed", exc)
            resetUIAndState("bindToLifecycle failed: $exc")
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        isLandscape = isLandscapeRotation(currentRotation)

        val name = "camerax-recording-" +
                SimpleDateFormat(FILENAME_FORMAT, Locale.US)
                    .format(System.currentTimeMillis()) + ".mp4"
        val context = requireContext()
        val videoDir = File(context.cacheDir, VIDEO_DIR).apply {
            if (!exists()) {
                mkdirs()
            }
        }
        val videoFile = File(videoDir, name)

        val fileOutputOptions = FileOutputOptions.Builder(videoFile).build()

        // configure Recorder and Start recording to the mediaStoreOutput.
        currentRecording =
            videoCapture?.output?.prepareRecording(requireActivity(), fileOutputOptions)?.apply {
                if (audioEnabled) {
                    withAudioEnabled()
                }
            }?.start(mainThreadExecutor, captureListener)
        L.i("CaptureFragment Recording started")
    }

    fun takePhoto(
        onSuccess: (Uri, Int, Int) -> Unit = { _, _, _ -> },
        onError: (ImageCaptureException) -> Unit = {}
    ) {
        isLandscape = isLandscapeRotation(currentRotation)

        val context: Context = requireContext()

        val name = SimpleDateFormat(FILENAME_FORMAT, Locale.US)
            .format(System.currentTimeMillis())

        val photoDir = File(context.cacheDir, PHOTO_DIR).apply {
            if (!exists()) {
                mkdirs()
            }
        }
        val photoFile = File(photoDir, "$name.jpg")

        val outputOptions = ImageCapture.OutputFileOptions
            .Builder(photoFile)
            .build()

        imageCapture?.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exc: ImageCaptureException) {
                    L.e("CaptureFragment Photo capture failed: ${exc.message}", exc)
                    onError(exc)
                }

                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    output.savedUri?.let { savedUri ->
                        val resolution = imageCapture?.resolutionInfo?.resolution
                        val size = MediaSize(
                            resolution?.width ?: 1920,
                            resolution?.height ?: 1080
                        ).adjustForOrientation(isLandscape)

                        L.d("CaptureFragment resolution: ${resolution ?: "default"}")
                        onSuccess(savedUri, size.width, size.height)
                    }
                    L.d("CaptureFragment onImageSaved() savedUri: ${output.savedUri}")
                }
            }
        )
    }

    /**
     * CaptureEvent listener.
     */
    private val captureListener = Consumer<VideoRecordEvent> { event ->
        if (!isAdded) {
            return@Consumer
        }
        // cache the recording state
        if (event !is VideoRecordEvent.Status) {
            recordingState = event
        }

        updateUI(event)

        if (event is VideoRecordEvent.Finalize && !isRecordingCancelled) {
            val aspectRatio = CameraUtils.getSuitableAspectRatio(requireContext())
            // display the captured video
            @SuppressLint("RestrictedApi")
            val size = videoCapture?.attachedSurfaceResolution?.let {
                MediaSize(it.width, it.height).adjustForOrientation(isLandscape)
            } ?: MediaSize(1920, 1080).adjustForOrientation(isLandscape)
            L.i("CaptureFragment Recording finished size: $size")

            findNavController().navigate(
                CaptureFragmentDirections.actionCaptureToVideoViewer(
                    uri = event.outputResults.outputUri,
                    duration = TimeUnit.NANOSECONDS.toMillis(event.recordingStats.recordedDurationNanos),
                    fileSize = event.recordingStats.numBytesRecorded,
                    formattedSize = ByteUtils.formatBytes(event.recordingStats.numBytesRecorded),
                    aspectRatio = aspectRatio,
                    isLandscape = isLandscape,
                    width = size.width,
                    height = size.height
                )
            )
        }
    }

    private fun initCameraFragment() {
        initializeUI()
        bindCaptureUseCases()
    }

    private fun bindCaptureUseCases(onComplete: () -> Unit = {}) {
        lifecycleScope.launch {
            try {
                if (currentState == CAMERA_STATE_TAKE_PHOTO) {
                    bindImageCaptureUseCases()
                } else {
                    bindVideoCaptureUseCase()
                }
            } catch (e: Exception) {
                L.e(e)
            }
            onComplete()
        }
    }

    private fun prepareCameraState(state: Int, onReady: () -> Unit) {
        if (currentState != state) {
            currentState = state
            bindCaptureUseCases(onReady)
        } else {
            onReady()
        }
    }

    private fun resetCameraState() {
        showUI(UiState.IDLE)
        currentState = CAMERA_STATE_TAKE_PHOTO
    }

    private fun initializeUI() {
        val displayManager = getSystemService(requireContext(), DisplayManager::class.java)
        displayManager?.registerDisplayListener(displayListener, null)

        val aspectRatio = CameraUtils.getSuitableAspectRatio(requireContext())
        captureViewBinding.textCaptureTips.isGone = !showCaptureTips
        captureViewBinding.imageClose.applyTopMarginFromSystemBars()
        captureViewBinding.previewView.updateConstraintDimensionRatio(aspectRatio)

        captureViewBinding.imageClose.setOnClickListener {
            requireActivity().finish()
        }

        captureViewBinding.buttonCapture.apply {
            config?.let {
                setMinimumVideoDuration(it.minDurationMillis)
                setMaxVideoDuration(it.maxDurationMillis)

                val (tipsResId, photoEnabled, videoEnabled) = when {
                    it.isPhotoOnly -> Triple(
                        R.string.chat_panel_camera_tap_photo_only,
                        true,
                        false
                    )

                    it.isVideoOnly -> Triple(
                        R.string.chat_panel_camera_tap_video_only,
                        false,
                        true
                    )

                    else -> Triple(
                        R.string.chat_panel_camera_tap_photo_hold_video,
                        true,
                        true
                    )
                }

                captureViewBinding.textCaptureTips.text =
                    io.mosavi.android.sdk.model.getStr(tipsResId)
                enablePhotoTaking(photoEnabled)
                enableVideoRecording(videoEnabled)
            }

            actionListener = object : CaptureButton.ActionListener {
                override fun onDown() {
                    L.d("CaptureFragment onDown()")
                    showCaptureTips = false
                    captureViewBinding.textCaptureTips.isGone = true
                }

                override fun onStartRecord() {
                    L.d("CaptureFragment onStartRecord() start recording video")
                    prepareCameraState(CAMERA_STATE_CAPTURE_VIDEO) {
                        startRecording()
                    }
                }

                override fun onEndRecord() {
                    L.v("CaptureFragment onEndRecord() stop recording video")
                    stopRecording(isCancelled = false)
                }

                override fun onDurationTooShortError() {
                    L.d("CaptureFragment onDurationTooShortError() too short!")
                    prepareCameraAndTakePhoto()
                    cancelRecording()
                }

                override fun onSingleTap() {
                    L.d("CaptureFragment onSingleTap() take photo here")
                    prepareCameraAndTakePhoto()
                }

                override fun onCancelled() {
                    L.v("CaptureFragment onCancelled()")
                    stopRecording(isCancelled = true)
                }
            }
        }

        // switch the camera lens
        captureViewBinding.cameraSwitch.apply {
            setOnClickListener {
                lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                    CameraSelector.LENS_FACING_FRONT
                } else {
                    CameraSelector.LENS_FACING_BACK
                }
                bindCaptureUseCases()
            }
        }
    }

    private fun prepareCameraAndTakePhoto() {
        prepareCameraState(CAMERA_STATE_TAKE_PHOTO) {
            takePhoto(onSuccess = { uri, width, height ->
                openImageViewer(uri, width, height)
            })
        }
    }

    private fun stopRecording(isCancelled: Boolean = false) {
        isRecordingCancelled = isCancelled
        val recording = currentRecording
        if (recording != null) {
            recording.stop()
            currentRecording = null
        }
        resetCameraState()
    }

    private fun updateUI(event: VideoRecordEvent) {
        val state = if (event is VideoRecordEvent.Status) recordingState?.getNameString()
        else event.getNameString()
        when (event) {
            is VideoRecordEvent.Status -> {
                // placeholder: we update the UI with new status after this when() block,
                // nothing needs to do here.
            }

            is VideoRecordEvent.Start -> {
                showUI(UiState.RECORDING)
            }

            is VideoRecordEvent.Finalize -> {
                // nothing to do now
            }

            is VideoRecordEvent.Pause -> {
                // nothing to do now
            }

            is VideoRecordEvent.Resume -> {
                // nothing to do now
            }
        }

        val stats = event.recordingStats
        val size = ByteUtils.formatBytes(stats.numBytesRecorded)
        val time = TimeUnit.NANOSECONDS.toSeconds(stats.recordedDurationNanos)
        var text = "${state}: recorded ${size}MB, in ${time}second"
        if (event is VideoRecordEvent.Finalize) {
            text = "${text}\nFile saved to: ${event.outputResults.outputUri}"
        }

        L.d("CaptureFragment recording event: $text")
    }

    private fun showUI(state: UiState) {
        if (_captureViewBinding == null) {
            return
        }
        captureViewBinding.let {
            when (state) {
                UiState.IDLE -> {
                    it.cameraSwitch.visibility = View.VISIBLE
                }

                UiState.RECORDING -> {
                    it.cameraSwitch.visibility = View.INVISIBLE
                }

                UiState.FINALIZED -> {
                }
            }
        }
    }

    /**
     * ResetUI (restart):
     *    in case binding failed, let's give it another change for re-try. In future cases
     *    we might fail and user get notified on the status
     */
    private fun resetUIAndState(reason: String = "") {
        L.d("CaptureFragment resetUIAndState: $reason")
        showUI(UiState.IDLE)
    }

    private fun openImageViewer(imageUri: Uri, width: Int, height: Int) {
        L.d("CaptureFragment openImageViewer() current thread: ${Thread.currentThread().name}")
        val aspectRatio = CameraUtils.getSuitableAspectRatio(requireContext())
        val action = CaptureFragmentDirections
            .actionCaptureToImageViewer(
                uri = imageUri,
                aspectRatio = aspectRatio,
                isLandscape = isLandscape,
                width = width,
                height = height
            )
        findNavController().navigate(action)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _captureViewBinding = FragmentCaptureBinding.inflate(inflater, container, false)
        return captureViewBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initCameraFragment()
    }

    override fun onDestroyView() {
        _captureViewBinding = null
        super.onDestroyView()
        val displayManager = getSystemService(requireContext(), DisplayManager::class.java)
        displayManager?.unregisterDisplayListener(displayListener)
    }

    override fun onStart() {
        super.onStart()
        orientationEventListener.enable()
    }

    override fun onStop() {
        super.onStop()
        orientationEventListener.disable()
    }

    private fun isLandscapeRotation(rotation: Int): Boolean {
        return rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
    }

    /**
     * Our custom image analysis class.
     *
     * <p>All we need to do is override the function `analyze` with our desired operations. Here,
     * we compute the average luminosity of the image by looking at the Y plane of the YUV frame.
     */
    private class LuminosityAnalyzer(listener: LumaListener? = null) : ImageAnalysis.Analyzer {
        private val frameRateWindow = 8
        private val frameTimestamps = ArrayDeque<Long>(5)
        private val listeners = ArrayList<LumaListener>().apply { listener?.let { add(it) } }
        private var lastAnalyzedTimestamp = 0L
        var framesPerSecond: Double = -1.0
            private set

        /**
         * Helper extension function used to extract a byte array from an image plane buffer
         */
        private fun ByteBuffer.toByteArray(): ByteArray {
            rewind()    // Rewind the buffer to zero
            val data = ByteArray(remaining())
            get(data)   // Copy the buffer into a byte array
            return data // Return the byte array
        }

        /**
         * Analyzes an image to produce a result.
         *
         * <p>The caller is responsible for ensuring this analysis method can be executed quickly
         * enough to prevent stalls in the image acquisition pipeline. Otherwise, newly available
         * images will not be acquired and analyzed.
         *
         * <p>The image passed to this method becomes invalid after this method returns. The caller
         * should not store external references to this image, as these references will become
         * invalid.
         *
         * @param image image being analyzed VERY IMPORTANT: Analyzer method implementation must
         * call image.close() on received images when finished using them. Otherwise, new images
         * may not be received or the camera may stall, depending on back pressure setting.
         *
         */
        override fun analyze(image: ImageProxy) {
            // If there are no listeners attached, we don't need to perform analysis
            if (listeners.isEmpty()) {
                image.close()
                return
            }

            // Keep track of frames analyzed
            val currentTime = System.currentTimeMillis()
            frameTimestamps.push(currentTime)

            // Compute the FPS using a moving average
            while (frameTimestamps.size >= frameRateWindow) frameTimestamps.removeLast()
            val timestampFirst = frameTimestamps.peekFirst() ?: currentTime
            val timestampLast = frameTimestamps.peekLast() ?: currentTime
            framesPerSecond = 1.0 / ((timestampFirst - timestampLast) /
                    frameTimestamps.size.coerceAtLeast(1).toDouble()) * 1000.0

            // Analysis could take an arbitrarily long amount of time
            // Since we are running in a different thread, it won't stall other use cases

            lastAnalyzedTimestamp = frameTimestamps.first

            // Since format in ImageAnalysis is YUV, image.planes[0] contains the luminance plane
            val buffer = image.planes[0].buffer

            // Extract image data from callback object
            val data = buffer.toByteArray()

            // Convert the data into an array of pixel values ranging 0-255
            val pixels = data.map { it.toInt() and 0xFF }

            // Compute average luminance for the image
            val luma = pixels.average()

            // Call all listeners with new value
            listeners.forEach { it(luma) }

            image.close()
        }
    }

    companion object {
        private const val FILENAME_FORMAT = "yyyy-MM-dd-HH-mm-ss-SSS"
        private const val PHOTO_DIR = "Pictures"
        private const val VIDEO_DIR = "Videos"
        private const val CAMERA_STATE_TAKE_PHOTO = 0
        private const val CAMERA_STATE_CAPTURE_VIDEO = 1
    }
}

/** Helper type alias used for analysis use case callbacks */
typealias LumaListener = (luma: Double) -> Unit