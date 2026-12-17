package io.mosavi.android.contact.group

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.contact.R
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class GroupNoticeAlertFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    @AttrValueAutowiredAnno
    var isEmpty = false

    companion object {
        const val TAG = "GroupNoticeAlertFragment"
        const val REQUEST_KEY = "request_notice_key"
        const val IS_DONE = "isDone"
        fun newInstance(isClear: Boolean): GroupNoticeAlertFragment {
            return GroupNoticeAlertFragment().apply {
                arguments = Bundle().apply {
                    putBoolean("isEmpty", isClear)
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (isEmpty) {
            binding.dialogAlertTitle.setText(R.string.group_notice_clear_desc)
            binding.dialogAlertConfirm.setText(R.string.group_notice_clear_button)
            binding.dialogAlertConfirm.setTextColor(resources.getColor(io.mosavi.android.resource.R.color.error_color))
        } else {
            binding.dialogAlertConfirm.setText(R.string.group_notice_post_button)
            binding.dialogAlertTitle.setText(R.string.group_notice_post_desc)
        }
        binding.dialogAlertContent.gone()
        binding.dialogAlertConfirm.setOnClickListener {
            setFragmentResult(REQUEST_KEY, Bundle().apply { putBoolean(IS_DONE, true) })
            dismiss()
        }
        binding.dialogAlertCancel.setOnClickListener { dismiss() }
    }
}