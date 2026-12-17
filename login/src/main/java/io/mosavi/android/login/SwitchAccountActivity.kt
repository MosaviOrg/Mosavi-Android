package io.mosavi.android.login

import android.content.Intent
import android.os.Build
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.fragment.login.LoginLoadingDialogFragment
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.LoginSyncRelayManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.util.setAppTheme
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.login.adapter.SwitchAccountAdapter
import io.mosavi.android.login.databinding.ActivitySwitchAccountBinding
import io.mosavi.android.login.vm.SwitchAccountVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.MossError
import io.mosavi.android.sdk.model.NostrError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Login.SwitchAccount.PATH)
class SwitchAccountActivity : BaseVMActivity<SwitchAccountVM, ActivitySwitchAccountBinding>() {
    @AttrValueAutowiredAnno
    var isLogout: Boolean = false // Whether this is a logout
    private var isManager = false // Whether in manage mode
    private lateinit var listener: AccountDeletionPromptFragment.OnClearAccountListener
    private var loadingDialogFragment: LoginLoadingDialogFragment? = null
    private var fallbackUser: User? = null // Previous user, restored when switching fails
    private lateinit var adapter: SwitchAccountAdapter
    override fun loadData() {
        binding.ivBack.isVisible = !isLogout
        adapter = SwitchAccountAdapter(this, binding.rvAccount)
        adapter.adapter.models = getShowData()

        listener = object : AccountDeletionPromptFragment.OnClearAccountListener {
            override fun onClearAccount(clearAccountUser: User?) {
                clearAccountUser?.let { clearUser ->
                    lifecycleScope.launch(Dispatchers.IO) {
                        try {
                            // Prevent clearing user info when clearing the DB did not succeed
                            DB.removeDB(clearUser.pubkey, {
                                L.e(it)
                                Toaster.show(getStr(R.string.universal_operation_failed_toast))
                            }, {
                                lifecycleScope.launch(Dispatchers.Main) {
                                    UserManager.deleteUser(clearUser)
                                    val showData = getShowData()
                                    if (showData.size > 1) {
                                        controlManageBtn(adapter)
                                        adapter.adapter.models = showData
                                    } else {
                                        ActivityManager.removeAllButLastActivity()
                                        Router.with(this@SwitchAccountActivity)
                                            .host(RouterMap.Login.HOST)
                                            .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                            .path(RouterMap.Login.Introduction.PATH).forward {
                                                finish()
                                            }
                                    }
                                }
                            })
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            dismissLoadingDialog()
                            if (it.l.type == 0) {
                                showLoadingDialog(false)
                            } else {
                                if (loadingDialogFragment != null) {
                                    loadingDialogFragment?.dismissSafe()
                                    loadingDialogFragment = null
                                }
                                loadingDialogFragment =
                                    LoginLoadingDialogFragment.Companion.newInstance()
                                loadingDialogFragment?.show(
                                    supportFragmentManager, LoginLoadingDialogFragment.Companion.TAG
                                )
                            }
                        }

                        is UiState.Success -> {
                            BurnCountdownManager.start()
                            ActivityManager.removeAllButLastActivity()
                            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                                setAppTheme(it.data.uiMode)
                            }
                            MossSDK.loginCallback?.invoke(it.data.pubkey)
                            Router.with(this@SwitchAccountActivity).host(RouterMap.App.HOST)
                                .path(RouterMap.App.PATH).forward { _ ->
                                    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                                        setAppTheme(it.data.uiMode)
                                    }
                                    dismissLoadingDialog()
                                    loadingDialogFragment?.dismissSafe()
                                    finish()
                                }
                        }

                        is UiState.Error -> {
                            fallbackUser?.let { user -> // Login failed: switch data back to the previous account
                                UserManager.loginFailed(user)
                                fallbackUser = null
                            }
                            dismissLoadingDialog()
                            loadingDialogFragment?.dismissSafe()
                            L.d(it.e.message)
                            when (it.e) {
                                is NostrError.DeletedAccountError -> {
                                    Toaster.show(it.e.message)
                                }

                                is MossError.PrivateKeyError -> {
                                }

                                else -> {
                                    Toaster.show(R.string.toast_network_error)
                                }
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
        binding.ivBack.setOnClickListener { finish() }
        binding.tvSwitchAccountManage.setOnClickListener {
            controlManageBtn(adapter)
        }
    }

    private fun getShowData(): MutableList<Any> {
        val users = UserManager.loadUsers().also {
            it.sortBy { user -> user.loginTime }
            it.reverse()
        }
        val list = mutableListOf<Any>()
        if (users.isNotEmpty()) {
            list.addAll(users)
        }
        list.add(EmptyItem(R.string.multi_account_switch))
        return list
    }

    private fun controlManageBtn(adapter: SwitchAccountAdapter) {
        if (isManager) {
            isManager = false
            binding.tvSwitchAccountManage.text = getString(R.string.multi_account_manage)
            binding.tvSwitchAccountWarn.text = getString(R.string.multi_account_switch_desc)
            binding.tvSwitchAccountClearDesc.isVisible = false
            adapter.controlShowClear(false)
        } else {
            isManager = true
            binding.tvSwitchAccountManage.text = getString(R.string.universal_cancel_button)
            binding.tvSwitchAccountWarn.text = getString(R.string.multi_account_edit_accounts)
            binding.tvSwitchAccountClearDesc.isVisible = true
            adapter.controlShowClear(true)
        }
    }

    fun login(pubKey: String, secretKey: String) {
        if (MossSDK.hasCallingRoom()) {
            Toaster.show(R.string.video_call_toast_feature_block)
        } else if (!KeyUtils.isValidPrivkeyHex(secretKey)) {
            // Empty when reading the local private key fails (e.g. Keystore decryption failure): don't log out the current account, just show a message
            Toaster.show(io.mosavi.android.resource.R.string.sign_in_invalid_key_value)
        } else {
            lifecycleScope.launch {
                showLoadingDialog(false)
                // Same as iOS: the current account stays logged in when its push token can't be unregistered
                if (!UserManager.unregisterPushBeforeLogout()) {
                    dismissLoadingDialog()
                    Toaster.show(R.string.toast_network_error)
                    return@launch
                }
                fallbackUser = UserManager.getCurrentUserProfile()?.takeIf { it.isLoginSuccess }
                viewModel.switchAccount(secretKey)
            }
        }
    }

    fun showBottom(isLimit: Boolean) {
        if (MossSDK.hasCallingRoom()) {
            Toaster.show(R.string.video_call_toast_feature_block)
        } else {
            val fragment = AddAccountPopUpFragment.newInstance(isLogout, isLimit)
            fragment.show(supportFragmentManager, AddAccountPopUpFragment.TAG)
        }
    }

    fun showClearWarn(clearAccount: User) {
        val fragment = AccountDeletionPromptFragment.newInstance()
        fragment.clearAccountUser = clearAccount
        fragment.clearAccountListener = listener
        fragment.show(supportFragmentManager, AccountDeletionPromptFragment.TAG)
    }

    override fun obtainViewModel(): SwitchAccountVM {
        return createViewModel<SwitchAccountVM>().value
    }

    override fun obtainViewBinding(): ActivitySwitchAccountBinding {
        return ActivitySwitchAccountBinding.inflate(layoutInflater)
    }

    override fun onDestroy() {
        super.onDestroy()
        LoginSyncRelayManager.onLoadStepCallback = null
    }
}