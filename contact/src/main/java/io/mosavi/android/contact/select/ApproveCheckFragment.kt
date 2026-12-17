package io.mosavi.android.contact.select

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.contact.R

class ApproveCheckFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    companion object {
        const val TAG = "ApproveCheckFragment"
        const val REQUEST_KEY = "request_group_join_request_key"
        const val IS_DONE = "is_done"
        fun newInstance(): ApproveCheckFragment {
            return ApproveCheckFragment()
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.dialogAlertTitle.setText(R.string.group_select_member_confirm_approve_desc)
        binding.dialogAlertContent.gone()
        binding.dialogAlertConfirm.setOnClickListener {
            setFragmentResult(REQUEST_KEY, Bundle().apply { putBoolean(IS_DONE, true) })
            dismiss()
        }
        binding.dialogAlertConfirm.setText(R.string.group_select_member_confirm_approve_button)
        binding.dialogAlertCancel.setOnClickListener { dismiss() }
    }
}