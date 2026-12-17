package io.mosavi.android.toolkit.web

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Bundle
import android.webkit.WebSettings
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import io.mosavi.android.base.fragment.BaseVMFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.EmptyBaseVM
import io.mosavi.android.resource.R
import io.mosavi.android.toolkit.databinding.FragmentWebBinding

class WebFragment : BaseVMFragment<EmptyBaseVM, FragmentWebBinding>() {

    companion object {
        const val ARGS_URL = "url"
        const val ARGS_IS_SHOW_CLOSE = "show_close"
        const val REQUEST_KEY = "request_key"
        const val ARGS_IS_SHOW_TOOLBAR = "is_show_toolbar"

        fun newInstance(url: String, isShowClose: Boolean, isShowToolbar: Boolean = true) =
            WebFragment().apply {
                arguments = Bundle().apply {
                    putString(ARGS_URL, url)
                    putBoolean(ARGS_IS_SHOW_CLOSE, isShowClose)
                    putBoolean(ARGS_IS_SHOW_TOOLBAR, isShowToolbar)
                }
            }

    }

    override fun obtainViewModel(): EmptyBaseVM {
        return EmptyBaseVM()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun loadData() {
        val url = arguments?.getString(ARGS_URL)
        val isShowClose = arguments?.getBoolean(ARGS_IS_SHOW_CLOSE) == true
        binding.webView.settings.apply {
            cacheMode = WebSettings.LOAD_DEFAULT
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = true
            useWideViewPort = true
        }
        val nightModeFlag = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (nightModeFlag == Configuration.UI_MODE_NIGHT_YES) {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                WebSettingsCompat.setForceDark(
                    binding.webView.settings,
                    WebSettingsCompat.FORCE_DARK_ON
                )
            }

            if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK_STRATEGY)) {
                WebSettingsCompat.setForceDarkStrategy(
                    binding.webView.settings,
                    WebSettingsCompat.DARK_STRATEGY_PREFER_WEB_THEME_OVER_USER_AGENT_DARKENING
                )
            }

            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(binding.webView.settings, true)
            }
        }
        binding.webView.webViewClient = WebClient(binding.webLoading)
        binding.webView.webChromeClient = ChromeClient(this)
        url?.let {
            binding.webView.loadUrl(it)
        }
        if (arguments?.getBoolean(ARGS_IS_SHOW_TOOLBAR) == true) {
            binding.webToolbar.visible()
            binding.webToolbar.initToolbar("") {
                activity?.onBackPressedDispatcher?.onBackPressed()
            }
            if (isShowClose) {
                binding.webToolbar.setLeftMenuDrawable(R.drawable.ic_back_close) {
                    activity?.onBackPressedDispatcher?.onBackPressed()
                }
            }
        } else {
            binding.webToolbar.gone()
        }
    }

    override fun obtainViewBinding(): FragmentWebBinding {
        return FragmentWebBinding.inflate(layoutInflater)
    }

    fun renderTitle(title: String?) {
        title?.let {
            binding.webToolbar.setTitle(title)
        }
    }

    fun canBack(): Boolean {
        if (binding.webView.canGoBack()) {
            binding.webView.goBack()
            return false
        }
        return true
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
    }

    override fun onPause() {
        super.onPause()
        binding.webView.onPause()
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.webView.destroy()
    }

}