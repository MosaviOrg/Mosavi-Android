package io.mosavi.android.toolkit.web

import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.widget.LoadingView

class WebClient(val loading: LoadingView?) : WebViewClient() {

    override fun onPageFinished(view: WebView?, url: String?) {
        super.onPageFinished(view, url)
        loading?.gone()
    }

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
        return super.shouldOverrideUrlLoading(view, request)
    }
}