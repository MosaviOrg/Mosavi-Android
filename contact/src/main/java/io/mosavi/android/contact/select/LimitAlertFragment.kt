package io.mosavi.android.contact.select

import android.os.Bundle
import android.view.View
import androidx.core.content.ContextCompat
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.getStr
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class LimitAlertFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    @AttrValueAutowiredAnno
    var hintTitle: String = io.mosavi.android.sdk.model.getStr(R.string.universal_notice)

    @AttrValueAutowiredAnno
    var hintContent: String =
        io.mosavi.android.sdk.model.getStr(R.string.group_group_size_limit_desc)

    @AttrValueAutowiredAnno
    var confirmText: String =
        io.mosavi.android.sdk.model.getStr(R.string.group_group_size_limit_desc)

    @AttrValueAutowiredAnno
    var contentColorId: Int = io.mosavi.android.resource.R.color.text_color_placeholder

    @AttrValueAutowiredAnno
    var isShowTitle: Boolean = true

    @AttrValueAutowiredAnno
    var isShowCancel: Boolean = false

    companion object {
        const val TAG = "LimitAlertFragment"
        fun newInstance(
            hintTitle: String = getStr(R.string.universal_notice),
            hintContent: String = getStr(R.string.group_group_size_limit_desc),
            confirmText: String = getStr(R.string.group_group_size_limit_desc),
            contentColorId: Int = io.mosavi.android.resource.R.color.text_color_placeholder,
            isShowTitle: Boolean = false,
            isShowCancel: Boolean = false,
        ): LimitAlertFragment {
            return LimitAlertFragment().apply {
                arguments = Bundle().apply {
                    putString("hintTitle", hintTitle)
                    putString("hintContent", hintContent)
                    putString("confirmText", confirmText)
                    putInt("contentColorId", contentColorId)
                    putBoolean("isShowTitle", isShowTitle)
                    putBoolean("isShowCancel", isShowCancel)
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (isShowTitle) {
            binding.dialogAlertTitle.text = hintTitle
        } else {
            binding.dialogAlertTitle.gone()
        }

        binding.dialogAlertContent.text = hintContent
        binding.dialogAlertContent.setTextColor(ContextCompat.getColor(requireContext(),contentColorId))

        binding.dialogAlertConfirm.text = confirmText
        binding.dialogAlertConfirm.setOnClickListener {
            dismiss()
        }

        if (isShowCancel) {
            binding.dialogAlertCancel.visible()
            binding.dialogBottomDivider.visible()
            binding.dialogAlertCancel.setOnClickListener {
                dismiss()
            }
        } else {
            binding.dialogAlertCancel.gone()
            binding.dialogBottomDivider.gone()
        }
    }

}