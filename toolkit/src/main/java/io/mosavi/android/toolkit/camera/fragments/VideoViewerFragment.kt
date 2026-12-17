package io.mosavi.android.toolkit.camera.fragments

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.core.net.toFile
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import io.mosavi.android.base.fragment.BaseFragment
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.camera.CaptureResult
import io.mosavi.android.toolkit.camera.CompressedVideo
import io.mosavi.android.toolkit.camera.MediaSize
import io.mosavi.android.toolkit.camera.extensions.applyTopMarginFromSystemBars
import io.mosavi.android.toolkit.camera.extensions.updateConstraintDimensionRatio
import io.mosavi.android.toolkit.camera.utils.ByteUtils
import io.mosavi.android.toolkit.camera.utils.MediaSaver
import io.mosavi.android.toolkit.camera.utils.VideoCompressor
import io.mosavi.android.toolkit.databinding.FragmentVideoViewerBinding
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch
import java.io.File

/**
 * VideoViewerFragment: Simple VideoView to display the just captured video
 *      Accept MediaStore URI and play it with VideoView (Also displaying file size and location)
 *      Note: Might be good to retrieve the encoded file mime type (not based on file type)
 */
class VideoViewerFragment : BaseFragment<FragmentVideoViewerBinding>() {
    interface OnVideoCapturedListener {
        fun onVideoCaptured(result: CaptureResult.VideoResult)
    }

    private val args: VideoViewerFragmentArgs by navArgs()

    private var player: ExoPlayer? = null

    private var callback: OnVideoCapturedListener? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callback = context as? OnVideoCapturedListener
    }

    override fun onDetach() {
        super.onDetach()
        callback = null
    }

    override fun obtainViewBinding(): FragmentVideoViewerBinding {
        return FragmentVideoViewerBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        initView()
        showVideo(args.uri)
    }

    override fun onResume() {
        super.onResume()
        player?.let {
            if (!it.isPlaying) {
                it.play()
            }
        }
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.stop()
        player?.release()
        player = null
    }

    private fun initView() {
        binding.buttonBack.applyTopMarginFromSystemBars()
        binding.videoViewer.updateConstraintDimensionRatio(
            aspectRatio = args.aspectRatio,
            isLandscape = args.isLandscape
        )

        // Handle back button press
        binding.buttonBack.setOnClickListener {
            lifecycleScope.launch {
                findNavController().navigateUp()
            }
        }

        binding.imageTrim.visible(args.duration >= 2000L)
        binding.imageTrim.setOnClickListener {
            val action = VideoViewerFragmentDirections
                .actionVideoViewerToVideoTrimming(args.uri)
            findNavController().navigate(action)
        }

        binding.buttonComplete.setOnClickListener {
            L.d("VideoPreview args.uri: ${args.uri}, " +
                    "args.fileSize: ${args.fileSize}, " +
                    "args.formattedSize: ${args.formattedSize}")
            VideoCompressor.compressIfNeeded(
                context = requireContext(),
                inputUri = args.uri,
                fileSizeBytes = args.fileSize,
                onStartCompression = {
                    showLoadingDialog()
                },
                onCompressionSuccess = { result: CompressedVideo ->
                    dismissLoadingDialog()
                    val size = result.file.length()
                    saveVideo(
                        srcFile = result.file,
                        durationMillis = result.durationMillis,
                        sizeInBytes = size,
                        formattedSize = ByteUtils.formatBytes(size),
                        mediaSize = MediaSize(0, 0)
                    )
                },
                onSkipCompression = {
                    val srcFile = args.uri.toFile()
                    saveVideo(
                        srcFile = srcFile,
                        durationMillis = args.duration,
                        sizeInBytes = args.fileSize,
                        formattedSize = args.formattedSize,
                        mediaSize = MediaSize(args.width, args.height)
                    )
                },
                onCompressionError = {
                    dismissLoadingDialog()
                    Toaster.show(R.string.universal_operation_error_retry)
                },
                onTooLarge = {
                    dismissLoadingDialog()
                    Toaster.show(R.string.chat_panel_camera_video_too_large_toast)
                }
            )
        }
    }

    private fun showVideo(uri: Uri) {
        if (player == null) {
            player = ExoPlayer.Builder(requireContext())
                .build().also { exoPlayer ->
                    binding.videoViewer.player = exoPlayer
                    val mediaItem = MediaItem.Builder()
                        .setUri(uri)
                        .build()
                    exoPlayer.setMediaItem(mediaItem)
                    exoPlayer.repeatMode = ExoPlayer.REPEAT_MODE_ONE
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }
        }
    }

    private fun saveVideo(
        srcFile: File,
        durationMillis: Long,
        sizeInBytes: Long,
        formattedSize: String,
        mediaSize: MediaSize
    ) {
        lifecycleScope.launch {
            MediaSaver.saveVideoAsync(requireContext(), srcFile)?.let { savedUri ->
                callback?.onVideoCaptured(
                    CaptureResult.VideoResult.of(
                        srcFile = srcFile,
                        uri = savedUri,
                        durationMillis = durationMillis,
                        sizeInBytes = sizeInBytes,
                        formattedSize = formattedSize,
                        size = mediaSize
                    )
                )
            }
        }
    }
}