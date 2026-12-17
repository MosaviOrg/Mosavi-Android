package io.mosavi.android.toolkit.camera.fragments

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.net.toFile
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import coil.load
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.camera.CaptureResult
import io.mosavi.android.toolkit.camera.MediaSize
import io.mosavi.android.toolkit.camera.extensions.ImageFileCompressor
import io.mosavi.android.toolkit.camera.extensions.adjustBy
import io.mosavi.android.toolkit.databinding.FragmentImageViewerBinding
import io.mosavi.android.toolkit.camera.utils.ByteUtils
import io.mosavi.android.toolkit.camera.utils.FileUriUtils
import io.mosavi.android.toolkit.camera.extensions.applyTopMarginFromSystemBars
import io.mosavi.android.toolkit.camera.extensions.imageSize
import io.mosavi.android.toolkit.camera.extensions.updateConstraintDimensionRatio
import io.mosavi.android.toolkit.camera.utils.MediaSaver
import kotlinx.coroutines.launch

class ImageViewerFragment : Fragment() {

    interface OnPhotoCapturedListener {
        fun onPhotoCaptured(result: CaptureResult.ImageResult)
    }

    private var callback: OnPhotoCapturedListener? = null

    private var _binding: FragmentImageViewerBinding? = null
    private val binding get() = _binding!!

    private val args: ImageViewerFragmentArgs by navArgs()

    override fun onAttach(context: Context) {
        super.onAttach(context)
        callback = context as? OnPhotoCapturedListener
    }

    override fun onDetach() {
        super.onDetach()
        callback = null
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentImageViewerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val imageUri: Uri = args.uri
        binding.imageViewer.load(imageUri)
        binding.imageViewer.updateConstraintDimensionRatio(
            aspectRatio = args.aspectRatio,
            isLandscape = args.isLandscape
        )

        binding.buttonBack.applyTopMarginFromSystemBars()

        binding.buttonBack.setOnClickListener {
            lifecycleScope.launch {
                findNavController().navigateUp()
            }
        }

        binding.buttonComplete.setOnClickListener {
            val fileSize = FileUriUtils.getFileSizeFromFileUri(imageUri) ?: 0L
            val formattedSize = ByteUtils.formatBytes(fileSize)
            L.d("ImageViewer origin fileSize: $fileSize, formattedSize: $formattedSize")
            val mediaSize = MediaSize(args.width, args.height)
            L.i("ImageViewer origin size: $mediaSize")
            lifecycleScope.launch {
                val srcFile = imageUri.toFile()
                val compressedFile = ImageFileCompressor.compressImageFile(requireContext(), srcFile)
                val compressedSize = compressedFile.imageSize
                L.d("ImageViewer compressedSize: $compressedSize")
//                val finalSize = mediaSize adjustBy compressedSize
                L.d("ImageViewer compressed fileSize: ${compressedFile.length()}, " +
                        "formattedSize: ${ByteUtils.formatBytes(compressedFile.length())}")
                MediaSaver.saveImageAsync(requireContext(), srcFile)?.let { uri ->
                    callback?.onPhotoCaptured(
                        CaptureResult.ImageResult.of(
                            srcFile = compressedFile,
                            uri = uri,
                            sizeInBytes = fileSize,
                            formattedSize = formattedSize,
                            mediaSize = compressedSize
                        )
                    )
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
