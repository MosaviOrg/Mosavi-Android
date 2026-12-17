package io.mosavi.android.contact.channel

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.FragmentRevokeChannelAdminBinding

/**
 * Confirmation BottomSheet for revoking a channel admin.
 *
 * Triggered by the "Remove" button on a ChannelAdminActivity list row; on confirm, passes the pubkey to the host via the Fragment Result API,
 * and the host calls ChannelRepository.revokeAdmins.
 *
 * Design: Figma 37697:54061.
 */
class RevokeChannelAdminFragment : BaseBottomSheetFragment<FragmentRevokeChannelAdminBinding>() {

    companion object {
        const val TAG = "RevokeChannelAdminFragment"
        const val REQUEST_KEY = "request_revoke_channel_admin_key"
        const val IS_CONFIRMED = "is_confirmed"
        const val RESULT_PUBKEY = "pubkey"
        private const val ARG_PUBKEY = "arg_pubkey"
        private const val ARG_NAME = "arg_name"

        fun newInstance(pubkey: String, name: String): RevokeChannelAdminFragment {
            return RevokeChannelAdminFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_PUBKEY, pubkey)
                    putString(ARG_NAME, name)
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentRevokeChannelAdminBinding =
        FragmentRevokeChannelAdminBinding.inflate(layoutInflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val pubkey = arguments?.getString(ARG_PUBKEY).orEmpty()
        val name = arguments?.getString(ARG_NAME).orEmpty()
        if (pubkey.isEmpty()) {
            dismiss()
            return
        }
        binding.tvRevokeChannelAdminTitle.text =
            getString(R.string.channel_profile_manage_admin_remove_confirm_tip, name)
        binding.btnRevokeChannelAdmin.setOnClickListener {
            setFragmentResult(
                REQUEST_KEY,
                Bundle().apply {
                    putBoolean(IS_CONFIRMED, true)
                    putString(RESULT_PUBKEY, pubkey)
                },
            )
            dismiss()
        }
        binding.btnCancel.setOnClickListener { dismiss() }
    }
}
