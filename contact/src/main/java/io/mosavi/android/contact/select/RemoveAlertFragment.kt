package io.mosavi.android.contact.select

import android.os.Bundle
import android.view.View
import androidx.annotation.StringRes
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.contact.R

class RemoveAlertFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    companion object {
        const val TAG = "RemoveAlertFragment"
        const val REQUEST_KEY = "request_remove_alert_key"
        const val IS_DONE = "is_done"
        private const val ARG_DESC_RES = "arg_desc_res"

        /**
         * @param descRes string resource id for the popup description; defaults to the description for removing from a group.
         *   New scenarios (e.g. removing channel members) can pass their own resource so the text fits the context.
         */
        fun newInstance(
            @StringRes descRes: Int = R.string.group_select_member_confirm_remove_desc,
        ): RemoveAlertFragment {
            return RemoveAlertFragment().apply {
                arguments = Bundle().apply { putInt(ARG_DESC_RES, descRes) }
            }
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val descRes = arguments?.getInt(ARG_DESC_RES, R.string.group_select_member_confirm_remove_desc)
            ?: R.string.group_select_member_confirm_remove_desc
        binding.dialogAlertTitle.setText(R.string.universal_notice)
        binding.dialogAlertContent.setText(descRes)
        binding.dialogAlertConfirm.setOnClickListener {
            setFragmentResult(REQUEST_KEY, Bundle().apply { putBoolean(IS_DONE, true) })
            dismiss()
        }
        binding.dialogAlertConfirm.setText(R.string.group_select_member_confirm_remove_button)
        binding.dialogAlertConfirm.setTextColor(resources.getColor(io.mosavi.android.resource.R.color.error_color))
        binding.dialogAlertCancel.setOnClickListener { dismiss() }
    }
}