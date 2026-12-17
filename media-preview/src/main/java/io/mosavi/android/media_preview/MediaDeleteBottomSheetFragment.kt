package io.mosavi.android.media_preview

import android.os.Bundle
import android.view.View
import androidx.fragment.app.setFragmentResult
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.media_preview.databinding.FragmentBottomSheetMediaDeleteBinding

class MediaDeleteBottomSheetFragment :
    BaseBottomSheetFragment<FragmentBottomSheetMediaDeleteBinding>() {

    companion object {
        const val TAG = "MediaDeleteBottomSheetFragment"
        const val RESULT_DELETE_KEY = "result_delete_key"
        fun newInstance() = MediaDeleteBottomSheetFragment()
    }

    override fun obtainViewBinding(): FragmentBottomSheetMediaDeleteBinding {
        return FragmentBottomSheetMediaDeleteBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.btnCancel.setOnSingleClickListener {
            dismiss()
        }
        binding.btnDelete.setOnSingleClickListener {
            setFragmentResult(TAG, Bundle().apply { putBoolean(RESULT_DELETE_KEY, true) })
            dismiss()
        }
    }
}