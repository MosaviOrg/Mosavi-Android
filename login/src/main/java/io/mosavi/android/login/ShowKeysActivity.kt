package io.mosavi.android.login

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.login.databinding.ActivityShowKeysBinding
import com.xiaojinzi.component.impl.Router

class ShowKeysActivity : BaseActivity<ActivityShowKeysBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, ShowKeysActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Shows the private key: keep it out of screenshots, screen recordings and the recents thumbnail
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        ActivityManager.removeAllButLastActivity()
        binding.btnNext.setOnClickListener {
            Router.with(this)
                .host(RouterMap.App.HOST)
                .path(RouterMap.App.PATH)
                .forward {
                    finish()
                }
        }
        UserManager.getCurrentUserProfile()?.let { u ->
            binding.etPublicKey.text = u.getNpub()
            binding.ivCopyPublicKey.setContent(u.getNpub())
            binding.tvTitle.text =
                getString(io.mosavi.android.resource.R.string.tpl_generate_key_header, u.name)

            binding.vPrivateKey.setPrivateKey(u.getNsec())

        }
    }

    override fun obtainViewBinding(): ActivityShowKeysBinding {
        return ActivityShowKeysBinding.inflate(layoutInflater)
    }

}