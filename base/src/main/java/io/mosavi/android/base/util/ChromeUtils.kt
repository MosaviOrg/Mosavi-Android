package io.mosavi.android.base.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.res.PreviewLinkType
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

object ChromeUtils {

    fun startChromeTab(context: Context, url: String) {
        try {
            if (isDownloadUrl(url)) {
                val intent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(intent)
            } else {
                val builder = CustomTabsIntent.Builder()
                builder.setShowTitle(true)
                val customTabsIntent = builder.build()
                if (context !is Activity) {
                    customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                customTabsIntent.launchUrl(context, url.toUri())
            }
        } catch (e: Exception) {
            L.e(e)
            try {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    data = url.toUri()
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                L.e(e)
            }
        }
    }

    private fun isDownloadUrl(url: String): Boolean {
        return try {
            val path = url.toUri().path?.lowercase() ?: return false
            listOf(
                ".pdf",
                ".zip",
                ".apk",
                ".doc",
                ".docx",
                ".xls",
                ".xlsx",
                ".ppt",
                ".pptx",
                ".rar",
                ".mp3",
                ".mp4",
                ".7z"
            ).any { path.endsWith(it) }
        } catch (e: Exception) {
            false
        }
    }

    fun tryOpenShareUrl(activity: FragmentActivity, url: String) {
        if (RegexUtil.matchShareUrl(url)) {
            val code = url.toUri().lastPathSegment
            if (code?.startsWith("ch_") == true || code?.startsWith("gr_") == true) {
                activity.lifecycleScope.launch {
                    activity.showLoadingDialog()
                    ChannelRepository.previewLink(code).catchApiHttpException { e ->
                        activity.dismissLoadingDialog()
                        startChromeTab(activity, url)
                        Toaster.show(ApiError.convert(e).message)
                    }.collect { pre ->
                        activity.dismissLoadingDialog()
                        if (pre.metadata != null && pre.type == PreviewLinkType.CHANNEL) {
                            Router.with(activity)
                                .host(RouterMap.Contact.Channel.HOST).putParcelable(
                                    RouterMap.Contact.Channel.Params.CHANNEL_METADATA,
                                    pre.metadata
                                ).forward()
                        } else {
                            startChromeTab(activity, url)
                        }
                    }
                }
            } else {
                startChromeTab(activity, url)
            }
        } else {
            startChromeTab(activity, url)
        }
    }

}