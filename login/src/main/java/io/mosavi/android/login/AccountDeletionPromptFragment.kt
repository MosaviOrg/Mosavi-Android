package io.mosavi.android.login

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.login.databinding.FragmentAccountDeletionPromptBinding
import io.mosavi.android.sdk.model.req.account.User

class AccountDeletionPromptFragment : BaseDialogFragment<FragmentAccountDeletionPromptBinding>() {

    var clearAccountUser: User? = null

    var clearAccountListener: OnClearAccountListener? = null

    companion object {
        const val TAG = "AccountDeletionPromptFragment"
        fun newInstance(
        ): AccountDeletionPromptFragment {
            return AccountDeletionPromptFragment()
        }
    }

    override fun obtainViewBinding(): FragmentAccountDeletionPromptBinding {
        return FragmentAccountDeletionPromptBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.dialogAlertContent.text =
            "${getString(R.string.multi_account_edit_accounts_clear_popup_desc)}\n${clearAccountUser?.getShowName()}"
        binding.dialogAlertCancel.setOnClickListener {
            dismiss()
        }
        binding.dialogAlertConfirm.setOnClickListener {
            clearAccountListener?.onClearAccount(clearAccountUser)
            dismiss()
        }
    }


    interface OnClearAccountListener {
        fun onClearAccount(clearAccountUser: User?)
    }
}