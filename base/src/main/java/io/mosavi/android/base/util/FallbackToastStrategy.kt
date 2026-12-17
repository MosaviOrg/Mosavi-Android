package io.mosavi.android.base.util

import android.app.Activity
import android.app.Application
import io.mosavi.android.base.manager.ActivityManager
import com.hjq.toast.ToastStrategy

/**
 * Works around a bug in the hjq Toaster library: after RouterActivity (CLEAR_TOP) destroy/recreate churn,
 * ActivityStack.mVisibleActivity is cleared by onStop and never recovers, so Toasts fall back to the system style.
 * When super can't get the foreground Activity, fall back to the top of the create/destroy-based ActivityManager stack
 * (that tracking doesn't depend on resume/stop, so it isn't affected by the bug).
 */
class FallbackToastStrategy(application: Application) : ToastStrategy(application) {
    override fun getToastActivity(): Activity? =
        super.getToastActivity()
            ?: ActivityManager.getCurrentActivity()?.takeIf { !it.isFinishing && !it.isDestroyed }
}