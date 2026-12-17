package io.mosavi.android.media_preview

import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.ChromeUtils
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.finishOrBackActivity
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.sdk.model.getStr

class ScanUrlFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    companion object {
        const val TAG = "ScanUrlFragment"
        /**
         * @param finishHost Whether to also close the host page after opening the link. The scan page needs this (leave after scanning),
         * the image preview page doesn't, so the caller decides rather than the dialog itself.
         */
        fun newInstance(url: String, finishHost: Boolean = false) = ScanUrlFragment().apply {
            arguments = Bundle().apply {
                putString("urlString", url)
                putBoolean("finishHost", finishHost)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val urlString = arguments?.getString("urlString")
        if (urlString.isNullOrEmpty()) {
            dismiss()
            return
        }
        val finishHost = arguments?.getBoolean("finishHost") == true
        binding.dialogAlertTitle.gone()
        binding.dialogAlertContent.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                io.mosavi.android.resource.R.color.text_color_primary
            )
        )
        binding.dialogAlertContent.text = urlString
        binding.dialogAlertCancel.text =
            getStr(io.mosavi.android.base.R.string.chat_message_menu_copy)
        binding.dialogAlertCancel.visible()
        binding.dialogAlertConfirm.text =
            getStr(R.string.share_qr_code_open_builtin_browser_tip)
        binding.dialogAlertConfirm.visible()
        binding.dialogAlertConfirm.setOnClickListener {
            activity?.let { act ->
                ChromeUtils.tryOpenShareUrl(act, urlString)
            } ?: run {
                ChromeUtils.startChromeTab(requireContext(), urlString)
            }
            dismiss()
            if (finishHost) {
                activity?.finishOrBackActivity()
            }
        }
        binding.dialogAlertCancel.setOnClickListener {
            ClipboardUtils.write(urlString) {
                ToasterExt.copySuccess()
            }
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

}