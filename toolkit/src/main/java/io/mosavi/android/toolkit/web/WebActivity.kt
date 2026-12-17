package io.mosavi.android.toolkit.web

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.commit
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.toolkit.databinding.ActivityWebBinding


class WebActivity : BaseActivity<ActivityWebBinding>() {

    private var webFragment: WebFragment? = null
    private var isShowClose = false

    companion object {
        fun intent(context: Context, url: String, isShowClose: Boolean = false): Intent {
            return Intents.Builder().setClass(context, WebActivity::class.java)
                .add(WebFragment.ARGS_URL, url)
                .add(WebFragment.ARGS_IS_SHOW_CLOSE, isShowClose)
                .toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityWebBinding {
        return ActivityWebBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra(WebFragment.ARGS_URL)
        isShowClose = intent.getBooleanExtra(WebFragment.ARGS_IS_SHOW_CLOSE, false)
        url?.let {
            webFragment = WebFragment.newInstance(it, isShowClose)
            webFragment?.let {
                supportFragmentManager.commit(allowStateLoss = true) {
                    replace(binding.webContainer.id, it)
                }
            }
        } ?: run {
            finish()
        }
        // Register the back event callback
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webFragment?.canBack() == true) {
                    finish()
                }
            }
        })
    }
}