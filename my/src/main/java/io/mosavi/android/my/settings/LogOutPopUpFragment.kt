package io.mosavi.android.my.settings

import android.os.Bundle
import android.view.View
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.FragmentLogoutPopupBinding
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class LogOutPopUpFragment : BaseBottomSheetFragment<FragmentLogoutPopupBinding>() {

    companion object {
        const val TAG = "LogOutPopUpFragment"
        fun newInstance() = LogOutPopUpFragment()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.logoutBtnCancel.setOnClickListener {
            dismiss()
        }

        binding.logoutBtn.setOnClickListener {
            lifecycleScope.launch {
                showLoadingDialog()
                // Same as iOS: the account stays logged in when its push token can't be unregistered
                if (!UserManager.unregisterPushBeforeLogout()) {
                    dismissLoadingDialog()
                    Toaster.show(R.string.toast_network_error)
                    return@launch
                }
                ActivityManager.removeAllButLastActivity()
                UserManager.logout {
                    Router.with(activity).host(RouterMap.App.HOST)
                        .path(RouterMap.App.PATH).forward {
                            activity?.finish()
                            dismiss()
                        }
                }
            }
        }
    }

    override fun obtainViewBinding(): FragmentLogoutPopupBinding {
        return FragmentLogoutPopupBinding.inflate(layoutInflater)
    }

}
