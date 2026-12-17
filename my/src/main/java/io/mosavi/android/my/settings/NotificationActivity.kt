package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.openNotificationSetting
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityNotificationBinding

class NotificationActivity : BaseActivity<ActivityNotificationBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, NotificationActivity::class.java).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityNotificationBinding {
        return ActivityNotificationBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.notificationToolbar.initToolbar(R.string.settings_notification) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.notificationSetting.setItem(R.string.settings_notification_system_text)
        val isShow = UserManager.getCurrentUserProfile()?.notificationPreview ?: false
        binding.notificationShowText.setItemSwitch(
            R.string.settings_notification_preview, isShow
        ) { _,isChecked ->
            UserManager.getCurrentUserProfile()?.let {
                it.notificationPreview = isChecked
                UserManager.saveCurrentUser(it)
            }
        }
        binding.notificationSetting.setOnClickListener {
            openNotificationSetting()
        }
    }

}