package io.mosavi.android.base.ui.fragment

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.R
import io.mosavi.android.base.databinding.FragmentGroupLeaveBinding
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.sdk.nostr.model.ConversationRoomType

class GroupLeaveFragment : BaseBottomSheetFragment<FragmentGroupLeaveBinding>() {

    var roomType: ConversationRoomType? = null

    companion object {
        const val TAG = "GroupLeaveFragment"
        const val REQUEST_KEY = "GroupLeaveFragment"
        const val IS_LEAVE = "isLeave"
        const val IS_CLEAR_CHAT = "isClearChat"
        const val ARGS_TYPE = "args_type"
        const val ARGS_ROOM_TYPE = "roomType"

        const val TYPE_LEAVE = 1
        const val TYPE_DISBAND = 2
        const val TYPE_DELETE = 3

        fun newInstance(
            groupName: String?,
            type: Int,
            roomType: ConversationRoomType
        ): GroupLeaveFragment {
            return GroupLeaveFragment().apply {
                arguments = Bundle().apply {
                    putString("groupName", groupName)
                    putInt(ARGS_TYPE, type)
                    putSerializable(ARGS_ROOM_TYPE, roomType)
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentGroupLeaveBinding {
        return FragmentGroupLeaveBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        var isClearChatHistory = true
        val groupName = arguments?.getString("groupName")
        roomType = arguments?.getSerializable(ARGS_ROOM_TYPE) as? ConversationRoomType
        val isGroup = roomType == ConversationRoomType.PRIVATE_GROUP
        when (arguments?.getInt(ARGS_TYPE)) {
            TYPE_LEAVE -> {
                binding.groupDetailLeavePopupTitle.setText(if (isGroup) R.string.group_detail_leave_popup_desc else R.string.channel_profile_leave_channel_desc)
                binding.groupDetailLeavePopupLeave.setText(if (isGroup) R.string.group_detail_leave else R.string.channel_profile_leave_channel_label)
            }

            TYPE_DISBAND -> {
                binding.groupDetailLeavePopupTitle.setText(if (isGroup) R.string.group_manage_disband_popup_desc else R.string.channel_profile_manage_dissolve_channel_btn)
                binding.groupDetailClearChatHistoryLayout.gone()
                binding.groupDetailLeavePopupLeave.setText(R.string.group_manage_disband_popup_btn)
            }

            TYPE_DELETE -> {
                binding.groupDetailLeavePopupTitle.setText(R.string.group_detail_delete_chat_popup_desc)
                binding.groupDetailClearChatHistoryLayout.gone()
                binding.groupDetailLeavePopupLeave.setText(if (isGroup) R.string.group_detail_delete_chat else R.string.channel_profile_delete_channel_btn)
            }
        }
        binding.groupDetailLeavePopupTitle.append("\"${groupName}\"")
        binding.groupDetailLeavePopupCancel.setOnClickListener { dismiss() }
        binding.groupDetailLeavePopupLeave.setOnClickListener {
            setFragmentResult(REQUEST_KEY, Bundle().apply {
                putBoolean(IS_LEAVE, true)
                putBoolean(IS_CLEAR_CHAT, isClearChatHistory)
            })
            dismiss()
        }
        changeClearChatHistory(isClearChatHistory)
        binding.groupDetailClearChatHistory.setOnClickListener {
            isClearChatHistory = !isClearChatHistory
            changeClearChatHistory(isClearChatHistory)
        }
    }

    private fun changeClearChatHistory(isClearChatHistory: Boolean) {
        binding.groupDetailClearChatHistory.drawableStart(if (isClearChatHistory) io.mosavi.android.resource.R.drawable.ic_select_contact_selected else io.mosavi.android.resource.R.drawable.ic_select_contact)
    }

}