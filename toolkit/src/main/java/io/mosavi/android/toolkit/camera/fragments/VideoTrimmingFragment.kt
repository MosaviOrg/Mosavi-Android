package io.mosavi.android.toolkit.camera.fragments

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.annotation.OptIn
import androidx.core.net.toFile
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import io.mosavi.android.base.fragment.BaseFragment
import io.mosavi.android.base.ktx.isFragmentInactive
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.camera.CaptureResult
import io.mosavi.android.toolkit.camera.CompressedVideo
import io.mosavi.android.toolkit.camera.MediaSize
import io.mosavi.android.toolkit.camera.utils.ByteUtils
import io.mosavi.android.toolkit.camera.utils.MediaSaver
import io.mosavi.android.toolkit.camera.utils.VideoCompressor
import io.mosavi.android.toolkit.databinding.FragmentVideoTrimmingBinding
import io.mosavi.android.toolkit.videotrimmer.event.OnVideoEditedEvent
import io.mosavi.android.toolkit.videotrimmer.model.FileExportResult
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch
import java.io.File

class VideoTrimmingFragment : BaseFragment<FragmentVideoTrimmingBinding>(), OnVideoEditedEvent {

    interface OnVideoTrimmedListener {
        fun onVideoTrimmed(result: CaptureResult.VideoResult)
    }

    private val args: VideoTrimmingFragmentArgs by navArgs()

    override fun obtainViewBinding(): FragmentVideoTrimmingBinding {
        return FragmentVideoTrimmingBinding.inflate(layoutInflater)
    }

    private var callback: OnVideoTrimmedListener? = null

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callback = context as? OnVideoTrimmedListener
    }

    override fun onDetach() {
        super.onDetach()
        callback = null
    }

    @OptIn(UnstableApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val savedFile = File(requireContext().filesDir, "cropped-videos")
        if (!savedFile.exists()) {
            savedFile.mkdir()
        }

        binding.videoTrimmer.apply {
            setOnTrimVideoListener(this@VideoTrimmingFragment)
            setVideoURI(args.uri)
            setDestinationPath(savedFile.path)
            setVideoInformationVisibility(false)
            setMaxDuration(60)
            setMinDuration(0)
        }

        binding.buttonCancel.setOnClickListener {
            findNavController().popBackStack()
        }

        binding.buttonComplete.setOnClickListener {
            with(binding.videoTrimmer) {
                showLoadingDialog()
                saveVideoFromSeekBar()
            }
        }
    }

    @UnstableApi
    override fun getResult(result: FileExportResult) {
        if (isFragmentInactive()) {
            return
        }
        val resultUri = Uri.fromFile(File(result.outputPath))
        val videoMediaSize = with(result.exportResult) {
            MediaSize(width, height)
        }
        VideoCompressor.compressIfNeeded(
            context = requireContext(),
            inputUri = resultUri,
            onCompressionSuccess = { compressed: CompressedVideo ->
                dismissLoadingDialog()
                val size =  compressed.file.length()
                saveVideo(
                    srcFile = compressed.file,
                    sizeInBytes = size,
                    durationMillis = compressed.durationMillis,
                    formattedSize = ByteUtils.formatBytes(size),
                    mediaSize = compressed.size
                )
            },
            onSkipCompression = {
                dismissLoadingDialog()
                val srcFile = resultUri.toFile()
                val size = srcFile.length()
                saveVideo(
                    srcFile = srcFile,
                    sizeInBytes = size,
                    durationMillis = result.exportResult.durationMs,
                    formattedSize = ByteUtils.formatBytes(size),
                    mediaSize = videoMediaSize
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

    override fun onError(message: String) {
        dismissLoadingDialog()
        Toaster.show(R.string.universal_operation_error_retry)
    }

    private fun saveVideo(
        srcFile: File,
        durationMillis: Long = 0L,
        sizeInBytes: Long = 0L,
        formattedSize: String = "",
        mediaSize: MediaSize
    ) {
        val context = MossSDK.getContext()
        lifecycleScope.launch {
            MediaSaver.saveVideoAsync(context, srcFile)?.let { savedUri ->
                callback?.onVideoTrimmed(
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