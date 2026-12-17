package io.mosavi.android.base.crash

import android.util.Log
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.util.AppStateManager
import io.mosavi.android.sdk.util.RemoteConfigUtils

class CrashConfig private constructor(
    val enabled: Boolean = false,
    val showCrashActivityInBackground: Boolean = false,
) {

    fun canShowCrashActivity(): Boolean {
        val currentActivity = ActivityManager.getCurrentActivity()
        Log.d("CrashManager", "canShowCrashActivity() " +
                "enabled: $enabled, " + "currentActivity: $currentActivity, " +
                "showCrashActivityInBackground: $showCrashActivityInBackground, " +
                "appInForeground: ${AppStateManager.isAppInForeground()}")
        return enabled && (currentActivity == null
                || showCrashActivityInBackground
                || AppStateManager.isAppInForeground())
    }

    class Builder {
        var enabled: Boolean = true
        var showCrashActivityInBackground: Boolean = false

        fun build(): CrashConfig {
            return CrashConfig(
                enabled = enabled,
                showCrashActivityInBackground = showCrashActivityInBackground,
            )
        }
    }

    companion object {
        inline operator fun invoke(block: Builder.() -> Unit): CrashConfig {
            return Builder().apply(block).build()
        }

        fun default() = CrashConfig {
            val config = RemoteConfigUtils.getAndroidCrashConfig()
            Log.d("CrashManager", "Crash remote config: $config")
            this.enabled = config.crashEnabled
            this.showCrashActivityInBackground = config.showCrashActivityInBackground
        }
    }
}