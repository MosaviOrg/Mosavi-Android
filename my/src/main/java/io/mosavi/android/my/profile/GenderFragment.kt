package io.mosavi.android.my.profile

import android.content.DialogInterface
import android.os.Bundle
import android.view.View
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.my.databinding.FragmentGenderBinding
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.nostr.model.Gender


class GenderFragment : BaseBottomSheetFragment<FragmentGenderBinding>() {


    private var currentGender: String? = null
    private var isSave = false

    companion object {
        const val REQUEST_KEY = "genderFragment"
        const val ARGS_GENDER = "gender"
        const val TAG = "GenderFragment"
        fun newInstance(gender: String) = GenderFragment().apply {
            arguments = Bundle().apply {
                putString(
                    ARGS_GENDER, gender
                )
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val gender = arguments?.getString(
            ARGS_GENDER
        )
        renderGender(gender)
        binding.genderMale.setOnClickListener {
            val g = if (currentGender == Gender.male.name) {
                null
            } else {
                Gender.male.name
            }
            renderGender(g)
        }
        binding.genderFemale.setOnClickListener {
            val g = if (currentGender ==
                Gender.female.name
            ) {
                null
            } else {
                Gender.female.name
            }
            renderGender(g)
        }
        binding.genderCancel.setOnClickListener {
            currentGender = gender
            dismiss()
        }
        binding.genderConfirm.setOnClickListener {
            isSave = true
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentGenderBinding {
        return FragmentGenderBinding.inflate(layoutInflater)
    }

    private fun renderGender(gender: String?) {
        when (gender) {
            Gender.female.name -> {
                binding.genderFemale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    0, 0, R.drawable.ic_selected, 0
                )
                binding.genderMale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    null,
                    null
                )
            }

            Gender.male.name -> {
                binding.genderMale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    0, 0, R.drawable.ic_selected, 0
                )
                binding.genderFemale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    null,
                    null
                )
            }

            else -> {
                binding.genderFemale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    null,
                    null
                )
                binding.genderMale.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    null,
                    null,
                    null,
                    null
                )
            }
        }
        currentGender = gender
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        if (isSave) {
            parentFragmentManager.setFragmentResult(REQUEST_KEY, Bundle().apply {
                putString(ARGS_GENDER, currentGender)
            })
        }
    }

}