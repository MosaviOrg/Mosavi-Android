package io.mosavi.android.moments.ui.moments.create

import android.app.Activity
import android.os.Bundle
import android.view.View
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.CreateMomentsMedia
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.media_preview.ImageSelectManager
import io.mosavi.android.moments.databinding.FragmentCreateMomentsModeBinding
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.toolkit.camera.CaptureConfig
import io.mosavi.android.toolkit.camera.CaptureLauncher
import io.mosavi.android.toolkit.camera.CaptureResult
import io.mosavi.android.toolkit.camera.extensions.mimeType
import io.mosavi.android.toolkit.camera.extensions.registerCaptureLauncher
import io.mosavi.android.toolkit.camera.extensions.registerPhotoCaptureLauncher
import com.luck.picture.lib.entity.LocalMedia
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router

class CreateMomentsModeFragment : BaseBottomSheetFragment<FragmentCreateMomentsModeBinding>() {

    @AttrValueAutowiredAnno
    var selectedSize: Int = 0

    @AttrValueAutowiredAnno
    var from: String = FROM_SQUARE

    private var captureLauncher: CaptureLauncher? = null

    companion object {

        const val FROM_SQUARE = "from_square"
        const val FROM_CREATE = "from_create"

        const val TAG: String = "CreateMomentsModeFragment"
        const val REQUEST_KEY = "create_moments_mode_fragment_key"

        fun newInstance(from: String? = FROM_SQUARE, selectedSize: Int = 0) =
            CreateMomentsModeFragment().apply {
                arguments = Bundle().apply {
                    putInt("selectedSize", selectedSize)
                    putString("from", from)
                }
            }
    }

    override fun obtainViewBinding(): FragmentCreateMomentsModeBinding {
        return FragmentCreateMomentsModeBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        captureLauncher = if (selectedSize > 0) {
            registerPhotoCaptureLauncher({
                dismissAllowingStateLoss()
            }) { captureResult ->
                captureResult(captureResult)
            }
        } else {
            registerCaptureLauncher(
                CaptureConfig(), { dismissAllowingStateLoss() }) { captureResult ->
                captureResult(captureResult)
            }
        }
    }

    private fun captureResult(captureResult: CaptureResult?) {
        if (captureResult == null) {
            safeDismiss()
            return
        }
        val localMedia = LocalMedia().apply {
            sandboxPath = captureResult.srcFile.path
            path = captureResult.srcFile.path
            mimeType = captureResult.mimeType
            if (captureResult is CaptureResult.VideoResult) {
                duration = captureResult.durationMillis
            }
            width = captureResult.mediaSize.width
            height = captureResult.mediaSize.height
        }
        val act = activity
        if (act != null) {
            startCreateMoments(arrayListOf(localMedia), act)
        } else {
            safeDismiss()
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.createMomentsModeCamera.setOnSingleClickListener {
            captureLauncher?.launch()
        }
        binding.createMomentsModeAlbum.setOnSingleClickListener {
            activity?.let { act ->
                ImageSelectManager.moments(act, selectedSize) { result ->
                    startCreateMoments(result, act)
                }
            }
        }
        binding.btnCancel.setOnSingleClickListener {
            dismiss()
        }
    }

    private fun isFromCreate(): Boolean {
        return from == FROM_CREATE
    }

    private fun startCreateMoments(
        result: ArrayList<LocalMedia?>, act: Activity
    ) {
        if (result.isNotEmpty()) {
            val res = ArrayList<CreateMomentsMedia>()
            result.mapNotNull { it }.forEach { i ->
                res.add(MomentsUtils.convertCreateMomentsMedia(i))
            }
            if (isFromCreate()) {
                parentFragmentManager.setFragmentResult(
                    REQUEST_KEY, Bundle().apply {
                        putParcelableArrayList(RouterMap.Moments.Create.Params.MEDIA_LIST, res)
                    })
                safeDismiss()
            } else {
                Router.with(act).host(RouterMap.Moments.HOST).path(RouterMap.Moments.Create.PATH)
                    .putParcelableArrayList(RouterMap.Moments.Create.Params.MEDIA_LIST, res)
                    .forward {
                        safeDismiss()
                    }
            }
        } else {
            safeDismiss()
        }
    }

}