package io.mosavi.android.base.fragment.login

import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.R
import io.mosavi.android.base.databinding.FragmentLoginLoadingDialogBinding
import io.mosavi.android.base.fragment.BaseDialogFragment
import io.mosavi.android.base.ktx.isFragmentActive
import io.mosavi.android.base.manager.LoginSyncRelayManager
import io.mosavi.android.resource.LottieAssetNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class LoginLoadingDialogFragment : BaseDialogFragment<FragmentLoginLoadingDialogBinding>() {

    companion object {

        const val TAG = "LoginLoadingDialogFragment"

        fun newInstance(): LoginLoadingDialogFragment {
            return LoginLoadingDialogFragment()
        }


    }

    override fun obtainViewBinding(): FragmentLoginLoadingDialogBinding {
        return FragmentLoginLoadingDialogBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.loadingLottie.setAnimation(LottieAssetNames.LOADING)
        binding.loadingLottie.playAnimation()
        dialog?.setCanceledOnTouchOutside(false)
        dialog?.setCancelable(false)
        dialog?.window?.decorView?.setBackgroundColor(Color.TRANSPARENT)
        LoginSyncRelayManager.onLoadStepCallback = {
            if (this.isFragmentActive()) {
                val header =
                    getString(R.string.sign_in_keep_page_open_otherwise_login_may_fail_toast) + "\n" +
                        getString(R.string.sign_in_loading_profile_success) + "\n"
                val content = when (it) {
                    LoginSyncRelayManager.StepState.USER_LOADED ->
                        header + getString(R.string.sign_in_loading_contact_list_ing)

                    LoginSyncRelayManager.StepState.CONTACT_LOADED ->
                        header +
                            getString(R.string.sign_in_loading_contact_list_success) + "\n" +
                            getString(R.string.sign_in_loading_chat_list_ing)

                    LoginSyncRelayManager.StepState.CHAT_LOADED ->
                        header +
                            getString(R.string.sign_in_loading_contact_list_success) + "\n" +
                            getString(R.string.sign_in_loading_chat_list_success)
                }
                lifecycleScope.launch(Dispatchers.Main) {
                    binding.loadingText.text = content
                }
            }
        }
    }

    fun dismissSafe() {
        if (this.isAdded)
            dismissAllowingStateLoss()
    }
}