package io.mosavi.android.home.conversation.profile

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.databinding.FragmentDialogAlertBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.home.R

class GroupNormalAlertUserFragment : BaseDialogFragment<FragmentDialogAlertBinding>() {

    companion object {
        const val TAG = "RemoveAlertFragment"
        fun newInstance(): GroupNormalAlertUserFragment {
            return GroupNormalAlertUserFragment()
        }
    }

    override fun obtainViewBinding(): FragmentDialogAlertBinding {
        return FragmentDialogAlertBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.dialogAlertTitle.setText(R.string.group_notice_reject_edit)
        binding.dialogAlertContent.gone()
        binding.dialogBottomDivider.gone()
        binding.dialogAlertCancel.gone()
        binding.dialogAlertConfirm.setOnClickListener {
            dismiss()
        }
        binding.dialogAlertConfirm.setText(R.string.settings_notification_pop_up_ok)
    }
}