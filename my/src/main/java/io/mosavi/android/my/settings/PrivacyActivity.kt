package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.manager.MyRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.Intents
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityPrivacyBinding
import com.xiaojinzi.component.impl.Router

class PrivacyActivity : BaseActivity<ActivityPrivacyBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, PrivacyActivity::class.java).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityPrivacyBinding {
        return ActivityPrivacyBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.mySettingsPrivacy.initToolbar(R.string.settings_privacy) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.mySettingsBlocks.setItem(R.string.settings_blocked_list)
        binding.mySettingsBlocks.setOnClickListener {
            Router.with(this).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Block.PATH)
                .forward()
        }
        binding.mySettingsChannelPrivate.setItem(R.string.settings_privacy_channel_privacy_settings_title)
        binding.mySettingsChannelPrivate.setOnClickListener {
            Nav3Launcher.launch(this, MyRoute.ChannelPrivacy)
        }
    }
}