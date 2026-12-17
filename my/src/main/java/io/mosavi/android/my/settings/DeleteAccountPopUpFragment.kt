package io.mosavi.android.my.settings

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.FragmentDeleteAccountPopupBinding
import io.mosavi.android.my.model.TerminateUserReq
import io.mosavi.android.my.settings.vm.DeleteAccountVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DeleteAccountPopUpFragment :
    BaseVMBottomSheetFragment<DeleteAccountVM, FragmentDeleteAccountPopupBinding>() {

    companion object {
        const val TAG = "DeleteAccountPopUpFragment"
        fun newInstance() = DeleteAccountPopUpFragment()
    }

    override fun obtainViewModel(): DeleteAccountVM {
        return createFragmentViewModel<DeleteAccountVM>().value
    }

    override fun loadData() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            UserManager.getCurrentUserProfile()?.let { user ->
                                try {
                                    UserManager.logout {
                                        // Prevent clearing user info when clearing the DB didn't succeed
                                        DB.removeDB(user.pubkey, { exception ->
                                            L.e(exception)
                                            Toaster.show(getStr(R.string.universal_operation_failed_toast))
                                        }, {
                                            lifecycleScope.launch(Dispatchers.Main) {
                                                ActivityManager.removeAllButLastActivity()
                                                UserManager.deleteUser(user)
                                                ActivityManager.removeAllButLastActivity()
                                                Router.with(activity).host(RouterMap.App.HOST)
                                                    .path(RouterMap.App.PATH).forward { _ ->
                                                        dismissLoadingDialog()
                                                        activity?.finish()
                                                    }
                                            }
                                        })
                                    }
                                } catch (e: Exception) {
                                    L.e(e)
                                }
                            }
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                            Toaster.show(R.string.delete_account_failed_retry_later_toast)
                        }

                        else -> {}
                    }
                }
            }
        }

        binding.logoutBtnCancel.setOnClickListener {
            dismiss()
        }

        binding.btnDeleteAccount.setOnClickListener {
            MossSDK.keys?.let { keys ->
                val name = "nobody"
                val m = AccountMetadata(
                    name = name,
                    displayName = name,
                    about = "account deleted",
                    deleted = true,
                )
                val event = Event.createMetadataEvent(
                    metadata = m,
                    keys = keys,
                )
                viewModel.deleteAccount(TerminateUserReq(event))
            }
        }
    }

    override fun obtainViewBinding(): FragmentDeleteAccountPopupBinding {
        return FragmentDeleteAccountPopupBinding.inflate(layoutInflater)
    }

}