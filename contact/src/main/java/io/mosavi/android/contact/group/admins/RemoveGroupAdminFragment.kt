package io.mosavi.android.contact.group.admins

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.model.eventbus.RemoveGroupManagerEvent
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.FragmentRemoveGroupAdminBinding

class RemoveGroupAdminFragment : BaseBottomSheetFragment<FragmentRemoveGroupAdminBinding>() {

    val memberPubkey = "memberPubkey"
    val memberName = "memberName"

    companion object {
        const val TAG = "RemoveGroupManagerFragment"
        fun newInstance(pubkey: String?, name: String?): RemoveGroupAdminFragment {
            return RemoveGroupAdminFragment().apply {
                arguments = Bundle().apply {
                    putString(memberPubkey, pubkey)
                    putString(memberName, name)
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val pubkey = arguments?.getString(memberPubkey) ?: ""
        val name = arguments?.getString(memberName) ?: ""
        binding.tvRemoveGroupAdminTitle.text =
            getString(R.string.group_manage_admin_remove_confirm_tip, name)
        if (pubkey.isBlank()) {
            dismiss()
            return
        }
        binding.cancel.setOnClickListener {
            dismiss()
        }

        binding.removeGroupAdmin.setOnClickListener {
            CoroutineEventBus.tryPost(RemoveGroupManagerEvent(pubkey))
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentRemoveGroupAdminBinding {
        return FragmentRemoveGroupAdminBinding.inflate(layoutInflater)
    }

}