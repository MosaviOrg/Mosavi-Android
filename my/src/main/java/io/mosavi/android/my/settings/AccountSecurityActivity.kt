package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UploadStateManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityAccountSecurityBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster

class AccountSecurityActivity :
    BaseActivity<ActivityAccountSecurityBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, AccountSecurityActivity::class.java)
                .toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Shows the private key: keep it out of screenshots, screen recordings and the recents thumbnail
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        init()
    }

    private fun init() {
        val user = UserManager.getCurrentUserProfile()
        if (null != user) {
            val privateKey = user.getNsec()
            binding.vPrivateKey.setPrivateKey(privateKey)
            binding.myDeleteAccount.setOnClickListener {
                if (MossSDK.hasCallingRoom()) {
                    Toaster.show(R.string.video_call_toast_feature_block)
                } else if (UploadStateManager.hasActiveUploads()) {
                    Toaster.show(R.string.universal_file_upload_in_progress_unable_to_perform_action)
                } else {
                    val popUpFragment = DeleteAccountPopUpFragment.newInstance()
                    popUpFragment.show(supportFragmentManager, DeleteAccountPopUpFragment.TAG)
                }
            }
        } else {
            L.e("user not logon.")
        }

        binding.myAccountSecurityToolbar.initToolbar(R.string.settings_account_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.myDeleteAccount.setItem(R.string.delete_account)
        binding.myDeleteAccount.setTitleColor(io.mosavi.android.resource.R.color.error_color)
        binding.myDeleteAccount.setTitleFontBold(true)
    }

    override fun obtainViewBinding(): ActivityAccountSecurityBinding {
        return ActivityAccountSecurityBinding.inflate(layoutInflater)
    }
}