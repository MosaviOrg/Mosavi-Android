package io.mosavi.android.login

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.SpannableString
import android.text.TextWatcher
import android.view.View
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.spannable.movement.ClickableMovementMethod
import com.drake.spannable.replaceSpan
import com.drake.spannable.setSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.BurnCountdownManager
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.login.databinding.ActivityRegisterBinding
import io.mosavi.android.login.util.ActivityUtils
import io.mosavi.android.login.vm.RegisterVM
import io.mosavi.android.media_preview.SelectPhotoBottomSheetFragment
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Gender
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.service_interface.my.GenderService
import io.mosavi.android.toolkit.web.WebActivity
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

@RouterAnno(path = RouterMap.Login.Signup.PATH)
class RegisterActivity : BaseVMActivity<RegisterVM, ActivityRegisterBinding>() {

    @AttrValueAutowiredAnno
    var isSwitchAccount: Boolean = false // Whether this comes from a switch account (not logout)

    private var sexType: String = ""
    private var navBottom = 0
    private var isNext = true
    private var fallbackUser: User? = null // Previous user, restored when registration fails

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, RegisterActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel(): RegisterVM {
        return createViewModel<RegisterVM>().value
    }


    override fun loadData() {
        binding.llTopHeader.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.etUserName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.btnNext.isEnabled = binding.etUserName.text.trim().isNotEmpty()
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })
        binding.etUserBio.setOnClickListener {
            Router.with(this).host(RouterMap.My.HOST).path(RouterMap.My.ProfileInputEdit.PATH)
                .putInt(
                    RouterMap.My.ProfileInputEdit.Params.TITLE, R.string.description_tips
                ).putString(
                    RouterMap.My.ProfileInputEdit.Params.CONTENT, binding.etUserBio.text.toString()
                ).requestCodeRandom().forwardForResult {
                    if (it.resultCode == RESULT_OK) {
                        val c =
                            it.data?.getStringExtra(RouterMap.My.ProfileInputEdit.Params.CONTENT)
                        binding.etUserBio.text = c
                    }
                }
        }
        binding.tvSex.setOnClickListener {
            val genderService = GenderService::class.service()
            genderService?.showFragment(this, supportFragmentManager, sexType) { g ->
                if (g.isNullOrEmpty()) {
                    binding.tvSex.setText(R.string.sign_up_gender_option_none)
                    sexType = ""
                } else {
                    binding.tvSex.setText(
                        if (g == Gender.female.name) R.string.gender_option_she else if (g == Gender.male.name) R.string.gender_option_he else 0
                    )
                    sexType = g
                }
            }
        }
        var user: User
        var filePath: String? = null
        binding.btnNext.setOnClickListener(View.OnClickListener {
            val userName = binding.etUserName.text.toString()
            if (userName.isEmpty()) {
                return@OnClickListener
            }
            if (RegexUtil.containsForbiddenNameVariant(userName)) {
                Toaster.show(io.mosavi.android.resource.R.string.universal_name_cannot_contain_mosavi)
                return@OnClickListener
            }
            lifecycleScope.launch {
                showLoadingDialog()
                // Same as iOS: the current account stays logged in when its push token can't be unregistered
                if (!UserManager.unregisterPushBeforeLogout()) {
                    dismissLoadingDialog()
                    Toaster.show(R.string.toast_network_error)
                    return@launch
                }
                fallbackUser = UserManager.getCurrentUserProfile()?.takeIf { it.isLoginSuccess }
                UserManager.logout {
                    lifecycleScope.launch {
                        val keys = KeyUtils.generateKeys()
                        user = User(keys.pubkey, keys.privkey)
                        user.name = userName
                        user.gender = sexType
                        user.about = binding.etUserBio.text.toString()
                        user.location = binding.etRegion.text.toString()
                        viewModel.register(user, filePath)
                    }
                }
            }
        })
        binding.eula.movementMethod = ClickableMovementMethod.getInstance()
        val weakActivity = WeakReference<Activity>(this)
        binding.eula.text = getStr(R.string.tos_instruction).replaceSpan("EULA") {
            SpannableString(getStr(R.string.tos_link)).setSpan(HighlightSpan(getColor(io.mosavi.android.resource.R.color.brand_8)) {
                weakActivity.get()?.let { a ->
                    startActivity(WebActivity.intent(a, Language.getTermsOfServiceUrl()))
                }
            })
        }
        binding.ivAvatar.avatar(null, "")
        binding.ivAvatar.setOnClickListener {
            val selectPhotoBottomSheetFragment = SelectPhotoBottomSheetFragment.newInstance(
                saveImgUrl = "", fileCompressMaxSize = 1000, isCropImage = true
            )
            selectPhotoBottomSheetFragment.show(
                supportFragmentManager, SelectPhotoBottomSheetFragment.TAG
            )
            supportFragmentManager.setFragmentResultListener(
                SelectPhotoBottomSheetFragment.REQUEST_KEY, this
            ) { requestKey, result ->
                if (requestKey == SelectPhotoBottomSheetFragment.REQUEST_KEY) {
                    result.getStringArrayList(SelectPhotoBottomSheetFragment.ARGS_FILE_PATHS)
                        ?.let {
                            filePath = it[0]
                            binding.ivAvatar.avatar(null, filePath)
                        }
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            BurnCountdownManager.start()
                            ActivityManager.removeAllButLastActivity()
                            nextPage(it.data)
                        }

                        is UiState.Error -> {
                            fallbackUser?.let { user -> // Login failed: switch data back to the previous account
                                UserManager.loginFailed(user)
                                fallbackUser = null
                            }
                            Toaster.show(getString(R.string.toast_network_error))
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    private fun nextPage(user: User) {
        if (isNext) {
            user.language = Language.getCurrentLanguage().value
            user.isLoginSuccess = true
            UserManager.saveCurrentUser(user)
            MossSDK.loginCallback?.invoke(user.pubkey)
            RelaySubscribeManager.addSelf(user)
            dismissLoadingDialog()
            NostrClient.close()
            RelaySubscribeManager.subscribeInQueue(user)
            startActivity(ShowKeysActivity.intent(this@RegisterActivity))
            finish()
            ActivityUtils.removeIntroductionActivity()
            isNext = false
        }
    }

    override fun obtainViewBinding(): ActivityRegisterBinding {
        return ActivityRegisterBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        navBottom = systemBars.bottom
        return super.getEdge(systemBars)
    }

}