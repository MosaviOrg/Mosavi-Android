package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UploadStateManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.visible
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivitySettingsBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router

class SettingsActivity : BaseActivity<ActivitySettingsBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, SettingsActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        init()
    }

    private fun init() {
        val user = UserManager.getCurrentUserProfile()
        if (null != user) {
            binding.myBtnLogout.setOnClickListener { _ ->
                if (RelaySubscribeManager.isFetching()) {
                    Toaster.show(R.string.multi_account_receiving_messages_switch_blocked_toast)
                } else if (MossSDK.hasCallingRoom()) {
                    Toaster.show(R.string.video_call_toast_feature_block)
                } else if (UploadStateManager.hasActiveUploads()) {
                    Toaster.show(R.string.universal_file_upload_in_progress_unable_to_perform_action)
                } else {
                    val logOutPopUpFragment = LogOutPopUpFragment.newInstance()
                    logOutPopUpFragment.show(supportFragmentManager, LogOutPopUpFragment.TAG)
                }
            }

            binding.myBtnSwitchAccount.setOnClickListener { _ ->
                if (RelaySubscribeManager.isFetching()) {
                    Toaster.show(R.string.multi_account_receiving_messages_switch_blocked_toast)
                } else if (MossSDK.hasCallingRoom()) {
                    Toaster.show(R.string.video_call_toast_feature_block)
                } else if (UploadStateManager.hasActiveUploads()) {
                    Toaster.show(R.string.universal_file_upload_in_progress_unable_to_perform_action)
                } else {
                    Router.with(this).host(RouterMap.Login.HOST)
                        .path(RouterMap.Login.SwitchAccount.PATH).forward()
                }
            }
        } else {
            L.e("user not logon.")
        }

        binding.myProfileToolbar.initToolbar(R.string.settings_preferences_menu) {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.myAccountSecurity.setItem(R.string.settings_account_title)
        binding.myAccountSecurity.setOnClickListener { _ ->
            startActivity(AccountSecurityActivity.intent(this))
        }

        binding.myGeneral.setItem(R.string.settings_general)
        binding.myGeneral.setOnClickListener {
            startActivity(GeneralActivity.intent(this))
        }
        binding.myPrivacy.setItem(R.string.settings_privacy)
        binding.myPrivacy.setOnClickListener {
            startActivity(PrivacyActivity.intent(this))
        }
        binding.myMessageNotification.setItem(R.string.settings_notification)
        binding.myAbout.setItem(
            R.string.settings_about_menu_title,
            "${MossSDK.appVersionName}(${MossSDK.appVersionCode})"
        )
        binding.myAbout.setOnClickListener {
            startActivity(AboutActivity.intent(this))
        }
        binding.shareApp.setItem(
            getStr(R.string.settings_app_share_entry_menu),
            ""
        )
        binding.shareApp.setOnClickListener {
            startActivity(ShareAppActivity.intent(this))
        }
        binding.myMessageNotification.setOnClickListener {
            startActivity(NotificationActivity.intent(this))
        }
    }

    override fun obtainViewBinding(): ActivitySettingsBinding {
        return ActivitySettingsBinding.inflate(layoutInflater)
    }
}