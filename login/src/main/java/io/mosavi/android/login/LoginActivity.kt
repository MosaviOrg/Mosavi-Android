package io.mosavi.android.login

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.Editable
import android.text.SpannableString
import android.text.TextWatcher
import android.view.View.GONE
import android.view.View.VISIBLE
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.spannable.movement.ClickableMovementMethod
import com.drake.spannable.replaceSpan
import com.drake.spannable.setSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.fragment.login.LoginLoadingDialogFragment
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.LoginSyncRelayManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.ClipboardUtils
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setAppTheme
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.login.databinding.ActivityLoginBinding
import io.mosavi.android.login.vm.LoginVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.MossError
import io.mosavi.android.sdk.model.NostrError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.toolkit.web.WebActivity
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

@RouterAnno(path = RouterMap.Login.PATH)
class LoginActivity : BaseVMActivity<LoginVM, ActivityLoginBinding>() {

    @AttrValueAutowiredAnno
    var isSwitchAccount: Boolean = false // Whether this comes from a switch account (not logout)
    private var navBottom = 0
    private var fallbackUser: User? = null // Previous user, restored when login fails
    private var loadingDialogFragment: LoginLoadingDialogFragment? = null

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, LoginActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel(): LoginVM {
        return createViewModel<LoginVM>().value
    }

    override fun loadData() {
        binding.llTopHeader.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.btnNext.setOnSingleClickListener {
            login()
        }
        binding.etLoginPrivateKey.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s.isNullOrEmpty()) {
                    binding.tvInvalidKeyError.gone()
                    binding.btnNext.isEnabled = false
                } else {
                    EncodingUtils.nsecToHex(s.toString())?.let { h ->
                        val isValid = KeyUtils.isValidPrivkeyHex(h)
                        binding.btnNext.isEnabled = isValid
                    }
                    binding.tvInvalidKeyError.visible(!binding.btnNext.isEnabled)
                }
            }

            override fun afterTextChanged(s: Editable?) {
            }

        })

        binding.btnPaste.setOnClickListener {
            val clipboardContent = ClipboardUtils.read()
            if (!clipboardContent.isNullOrBlank()) {
                binding.etLoginPrivateKey.setText(clipboardContent.trim())
            }
        }

        binding.eula.movementMethod = ClickableMovementMethod.getInstance()
        val weakActivity = WeakReference<Activity>(this)
        binding.eula.text = getStr(R.string.tos_instruction).replaceSpan("EULA") {
            SpannableString(getStr(R.string.tos_link)).setSpan(HighlightSpan(getColor(io.mosavi.android.resource.R.color.brand_8)) {
                weakActivity.get()?.let { a ->
                    startActivity(WebActivity.intent(a, Language.getTermsOfServiceUrl()))
                }
            })
        }
        var dialogFragment: AlertDialogFragment? = null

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
                                loadingDialogFragment = LoginLoadingDialogFragment.newInstance()
                                loadingDialogFragment?.show(
                                    supportFragmentManager, LoginLoadingDialogFragment.TAG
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
                            Router.with(this@LoginActivity).host(RouterMap.App.HOST)
                                .path(RouterMap.App.PATH).forward { _ ->
                                    if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
                                        setAppTheme(it.data.uiMode)
                                    }
                                    loadingDialogFragment?.dismissSafe()
                                    finish()
                                }
                        }

                        is UiState.Error -> {
                            fallbackUser?.let { user -> // Login failed: switch data back to the previous account
                                UserManager.loginFailed(user)
                                fallbackUser = null // Cleared after running once
                            }
                            loadingDialogFragment?.dismissSafe()
                            L.e(it.e.message)
                            when (it.e) {
                                is NostrError.DeletedAccountError -> {
                                    Toaster.show(it.e.message)
                                }

                                is MossError.PrivateKeyError -> {
                                    binding.tvInvalidKeyError.visible()
                                }

                                else -> {
                                    if (dialogFragment == null) {
                                        dialogFragment = AlertDialogFragment.newInstance(
                                            R.string.sign_in_failed_feedback_alert_title,
                                            getString(R.string.sign_in_temporarily_unavailable_try_again_later_popup_content),
                                            io.mosavi.android.base.R.string.universal_cancel_button,
                                            R.string.sign_in_failed_feedback_alert_btn,
                                        )
                                        dialogFragment?.show(
                                            supportFragmentManager,
                                            AlertDialogFragment.TAG
                                        )
                                        supportFragmentManager.setFragmentResultListener(
                                            AlertDialogFragment.REQUEST_KEY, this@LoginActivity
                                        ) { _, bundle ->
                                            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                                                Router.with(this@LoginActivity)
                                                    .host(RouterMap.My.HOST)
                                                    .path(RouterMap.My.Feedback.PATH).forward()
                                            }
                                            dialogFragment = null
                                        }
                                    }
                                }
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    private fun login() {
        val text = binding.etLoginPrivateKey.text
        val txtPrivateKey: String = text?.toString() ?: ""
        // Validate before logging out the current account, so an invalid private key doesn't trigger a pointless logout and rollback
        val hex = EncodingUtils.nsecToHex(txtPrivateKey.trim())
        if (hex == null || !KeyUtils.isValidPrivkeyHex(hex)) {
            binding.tvInvalidKeyError.visibility = VISIBLE
            return
        } else {
            binding.tvInvalidKeyError.visibility = GONE
        }
        val cu = UserManager.getCurrentUserProfile()
        cu?.let {
            if (it.getNsec() == txtPrivateKey) {
                AlertDialogFragment.newInstance(
                    R.string.multi_account_relogin_title,
                    getString(R.string.multi_account_relogin_content) + it.getShowName(),
                    null,
                    io.mosavi.android.base.R.string.universal_done_button,
                ).show(supportFragmentManager, AlertDialogFragment.TAG)
                return
            }
        }
        lifecycleScope.launch {
            showLoadingDialog(false)
            // Same as iOS: the current account stays logged in when its push token can't be unregistered
            if (!UserManager.unregisterPushBeforeLogout()) {
                dismissLoadingDialog()
                Toaster.show(R.string.toast_network_error)
                return@launch
            }
            fallbackUser = cu?.takeIf { it.isLoginSuccess }
            viewModel.login(txtPrivateKey)
        }
    }

    override fun obtainViewBinding(): ActivityLoginBinding {
        return ActivityLoginBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        navBottom = systemBars.bottom
        return super.getEdge(systemBars)
    }

    override fun onDestroy() {
        super.onDestroy()
        LoginSyncRelayManager.onLoadStepCallback = null
    }
}
