package io.mosavi.android.base.crash

import android.app.Application
import android.content.Context
import android.content.Intent
import android.util.Log
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.MossSDK
import com.hjq.toast.Toaster

/**
 * Manages crash handling and crash activity launching.
 *
 * This manager provides functionality to handle app crashes and display
 * crash information to users through CrashActivity.
 */
object CrashManager {

    /**
     * Initializes the CrashManager with the provided application.
     * This includes initializing MossSDK and Toaster for crash handling.
     * It runs on crash Process
     *
     * @param application The application instance
     */
    fun init(application: Application) {
        MossSDK.initContext(application)
        Toaster.init(application)
    }

    /**
     * Handles a crash event based on the provided configuration.
     *
     * @param context The context used to launch the crash activity
     * @param config Configuration that determines whether to show the crash activity
     */
    fun onCrash(
        context: Context,
        config: CrashConfig = CrashConfig.default()
    ) {
        val canShowCrashActivity = config.canShowCrashActivity()
        Log.i("CrashManager", "canShowCrashActivity: $canShowCrashActivity")
        if (canShowCrashActivity) {
            launchCrashActivity(context)
        }
    }

    /**
     * Launches the crash activity only in debug mode.
     *
     * @param context The context used to launch the crash activity
     */
    fun launchCrashActivityForDebug(context: Context) {
        if (MossSDK.isDebug) {
            launchCrashActivity(context)
        }
    }

    /**
     * Launches the crash activity with the list of users sorted by login time.
     *
     * @param context The context used to launch the crash activity
     */
    private fun launchCrashActivity(context: Context) {
        UserManager.loadUsers()
            .sortedByDescending { it.loginTime }
            .map { it.toSimpleUser() }
            .let {
                val list = ArrayList<SimpleUser>(it)
                context.startActivity(
                    Intent(context, CrashActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        putParcelableArrayListExtra(CrashActivity.KEY_USER_LIST, list)
                    }
                )
            }
    }
}