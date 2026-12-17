package io.mosavi.android.media_preview.util

import androidx.activity.ComponentActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.finishOrBackActivity
import io.mosavi.android.media_preview.R
import io.mosavi.android.media_preview.ScanUrlFragment
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Callback
import com.xiaojinzi.component.impl.Router
import com.xiaojinzi.component.impl.RouterErrorResult
import com.xiaojinzi.component.impl.RouterRequest
import com.xiaojinzi.component.impl.RouterResult
import kotlinx.coroutines.launch

object QrUtils {

    /**
     * @param finishHostOnOpen Whether to also close the host page after opening the link. The scan page passes true (leave after scanning);
     * the entry that recognizes QR codes in images keeps the default, to avoid closing the image preview page as well.
     */
    fun open(activity: ComponentActivity, content: String, finishHostOnOpen: Boolean = false) {
        if (content.startsWith(activity.getString(R.string.APP_SCHEME))) {
            forwardToRouter(activity, content)
        } else if (content.startsWith(activity.getString(R.string.NOSTR_SCHEME))) {
            val pubkey = content.split(":").getOrNull(1)
            if (pubkey.isNullOrEmpty()) {
                showScanFallback(activity, content, finishHostOnOpen)
                return
            }
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(RouterMap.Contact.Profile.Params.PUBKEY, pubkey)
                .forward {
                    activity.finishOrBackActivity()
                }
        } else if (content.startsWith("http")) {
            if (activity is AppCompatActivity) {
                val scanUrlFragment = ScanUrlFragment.newInstance(content, finishHostOnOpen)
                scanUrlFragment.show(activity.supportFragmentManager, ScanUrlFragment.TAG)
            }
        } else {
            val scheme = content.toUri().scheme
            if (scheme.isNullOrEmpty()) {
                showScanFallback(activity, content, finishHostOnOpen)
                return
            }
            activity.lifecycleScope.launch {
                ChannelRepository.previewQRCode(scheme)
                    .catchApiHttpException {
                        showScanFallback(activity, content, finishHostOnOpen)
                    }.collect {
                        // Only replace the leading scheme prefix, keeping the rest (including path/query and nested URLs)
                        val newContent =
                            activity.getString(R.string.APP_SCHEME) + content.substring(scheme.length)
                        forwardToRouter(activity, newContent)
                    }
            }
        }
    }

    private fun forwardToRouter(activity: ComponentActivity, url: String) {
        Router.with(activity).url(url).forward(callback = object : Callback {
            override fun onCancel(originalRequest: RouterRequest?) {
                L.d("onCancel")
                activity.onBackPressedDispatcher.onBackPressed()
            }

            override fun onError(errorResult: RouterErrorResult) {
                L.d("onError")
                activity.onBackPressedDispatcher.onBackPressed()
            }

            override fun onEvent(
                successResult: RouterResult?,
                errorResult: RouterErrorResult?
            ) {
                L.d("onEvent")
            }

            override fun onSuccess(result: RouterResult) {
                L.d("onSuccess")
                activity.onBackPressedDispatcher.onBackPressed()
            }
        })
    }

    private fun showScanFallback(
        activity: ComponentActivity,
        content: String,
        finishHostOnOpen: Boolean,
    ) {
        if (activity is AppCompatActivity) {
            val scanUrlFragment = ScanUrlFragment.newInstance(content, finishHostOnOpen)
            scanUrlFragment.show(activity.supportFragmentManager, ScanUrlFragment.TAG)
        } else {
            Toaster.show(R.string.scan_qr_code_error_recognition)
        }
    }
}