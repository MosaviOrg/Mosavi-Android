package io.mosavi.android.login

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.login.databinding.FragmentAddAccountPopupBinding
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router

class AddAccountPopUpFragment : BaseBottomSheetFragment<FragmentAddAccountPopupBinding>() {

    @AttrValueAutowiredAnno
    var isLogout: Boolean = false

    @AttrValueAutowiredAnno
    var isLimit: Boolean = false

    companion object {
        const val TAG = "AddAccountPopUpFragment"
        fun newInstance(isLogout: Boolean = false, isLimit: Boolean = false) =
            AddAccountPopUpFragment().apply {
                arguments = Bundle().apply {
                    putBoolean("isLogout", isLogout)
                    putBoolean("isLimit", isLimit)
                }
            }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (isLimit) {
            binding.tvAddLimitDesc.isVisible = true
            binding.tvAddLimitDesc.text =
                getString(R.string.multi_account_limit_reached_popup_content_android, "5")
            binding.loginBtn.isVisible = false
            binding.signupBtn.isVisible = false
            binding.divider.isVisible = false
        } else {
            binding.loginBtn.setOnClickListener {
                val host =
                    Router.with(activity).host(RouterMap.Login.HOST).path(RouterMap.Login.PATH)
                if (isLogout)
                    host.putBoolean(RouterMap.Login.Params.IS_SWITCH_ACCOUNT, false)
                else
                    host.putBoolean(RouterMap.Login.Params.IS_SWITCH_ACCOUNT, true)
                host.forward()
                dismiss()
            }
            binding.signupBtn.setOnClickListener {
                val host = Router.with(activity).host(RouterMap.Login.HOST)
                    .path(RouterMap.Login.Signup.PATH)
                if (isLogout)
                    host.putBoolean(RouterMap.Login.Signup.Params.IS_SWITCH_ACCOUNT, false)
                else
                    host.putBoolean(RouterMap.Login.Signup.Params.IS_SWITCH_ACCOUNT, true)
                host.forward()
                dismiss()
            }
        }

        binding.logoutBtnCancel.setOnClickListener {
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentAddAccountPopupBinding {
        return FragmentAddAccountPopupBinding.inflate(layoutInflater)
    }

}