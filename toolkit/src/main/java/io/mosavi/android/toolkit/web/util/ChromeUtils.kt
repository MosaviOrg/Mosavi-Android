package io.mosavi.android.toolkit.web.util

import android.content.Context
import androidx.appcompat.app.AppCompatActivity

object ChromeUtils {

    @Deprecated("Use io.mosavi.android.base.util.ChromeUtils.startChromeTab instead")
    fun startChromeTab(context: Context, url: String) {
        io.mosavi.android.base.util.ChromeUtils.startChromeTab(context, url)
    }

    @Deprecated("Use io.mosavi.android.base.util.ChromeUtils.tryOpenShareUrl instead")
    fun tryOpenShareUrl(activity: AppCompatActivity, url: String) {
        io.mosavi.android.base.util.ChromeUtils.tryOpenShareUrl(activity, url)
    }

}