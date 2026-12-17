package io.mosavi.android.home.conversation

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.home.databinding.FragmentMessageDeleteDialogBinding

class MessageDeleteDialogFragment : BaseBottomSheetFragment<FragmentMessageDeleteDialogBinding>() {

    private var isConfirm = false

    companion object {

        const val TAG = "MessageDeleteDialogFragment"
        const val REQUEST_KEY = "message_delete_key"
        const val ARGS_IS_CONFIRM = "isConfirm"
        const val ARGS_HINT_CONTENT_RES = "hintContentRes"

        fun newInstance(hintContentRes: Int): MessageDeleteDialogFragment {
            return MessageDeleteDialogFragment().apply {
                arguments = Bundle().apply {
                    putInt(ARGS_HINT_CONTENT_RES, hintContentRes)
                }
            }
        }

    }

    override fun obtainViewBinding(): FragmentMessageDeleteDialogBinding {
        return FragmentMessageDeleteDialogBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        arguments?.getInt(ARGS_HINT_CONTENT_RES)?.let {
            binding.deleteMsgContent.text = getString(it)
        }
        binding.btnConfirm.setOnClickListener {
            isConfirm = true
            dismiss()
        }
        binding.btnCancel.setOnClickListener {
            isConfirm = false
            dismiss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        setFragmentResult(REQUEST_KEY, Bundle().apply { putBoolean(ARGS_IS_CONFIRM, isConfirm) })
    }
}