package io.mosavi.android.moments.ui.moments.interactive

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.moments.databinding.FragmentInteractiveBottomSheetBinding

class InteractiveBottomSheetFragment :
    BaseBottomSheetFragment<FragmentInteractiveBottomSheetBinding>() {

    companion object {
        const val TAG = "InteractiveBottomSheetFragment"
        fun newInstance() = InteractiveBottomSheetFragment()
    }

    override fun obtainViewBinding(): FragmentInteractiveBottomSheetBinding {
        return FragmentInteractiveBottomSheetBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.interactiveAllMessage.setOnSingleClickListener {
            activity?.let { activity ->
                startActivity(MomentsInteractiveActivity.intentByAllInteractive(activity))
                dismiss()
            }
        }
        binding.interactiveCancel.setOnSingleClickListener { dismiss() }
    }
}