package io.mosavi.android.base.permission

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Unified entry point for requesting runtime permissions, hosted by [PermissionRequestActivity].
 *
 * Pages use await (suspends until the user decides); callers without UI use request with a PendingIntent for delivery.
 */
object PermissionRequester {

    fun notGranted(permissions: List<String>, context: Context = MossSDK.getContext()): List<String> =
        permissions.filterNot {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    /**
     * Shows the permission dialog and suspends until the result.
     *
     * @return whether at least one permission was granted; whether the required set is complete is re-checked by the caller per its own semantics. Other failures (failing to start the page,
     *   the page being destroyed before sending a result) are logged and return false without throwing.
     * @throws kotlinx.coroutines.CancellationException when the caller's coroutine is cancelled
     *   while waiting for the result -- rethrown as-is when the caller exits / the route is canceled, not swallowed as false.
     */
    suspend fun await(
        permissions: Array<String>,
        showRationale: Boolean = true,
    ): Boolean {
        if (permissions.isEmpty()) return true
        val requestId = UUID.randomUUID().toString()
        val context = ActivityManager.getCurrentActivity() ?: MossSDK.getContext()
        val intent = PermissionRequestActivity.intent(
            context = context,
            permissions = permissions,
            requestId = requestId,
            showRationale = showRationale,
        )
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Must subscribe before starting the permission page: when a permission is permanently denied the system dialog doesn't appear and the result returns immediately,
        // so subscribing a step late would miss this non-replaying flow and the caller would hang forever
        return runCatching {
            coroutineScope {
                val waiting = async(start = CoroutineStart.UNDISPATCHED) {
                    PermissionRequestActivity.results.first { it.requestId == requestId }
                }
                context.startActivity(intent)
                waiting.await().granted.isNotEmpty()
            }
        }.getOrElse {
            // Must rethrow when the route / page is canceled; swallowing it would let the caller continue
            if (it is CancellationException) throw it
            L.e("PermissionRequester await failed: ${it.message}")
            false
        }
    }

    /**
     * For callers without UI: [resultPendingIntent] is delivered after the user decides; the caller re-checks the actual permissions itself.
     *
     * [overLockScreen] is for lock screen scenarios such as incoming calls: turns the screen on, shows over the lock screen, and with a secure lock unlocks before showing the permission dialog.
     */
    fun request(
        context: Context,
        permissions: Array<String>,
        resultPendingIntent: PendingIntent?,
        overLockScreen: Boolean = false,
        showRationale: Boolean = false,
    ): Boolean = runCatching {
        context.startActivity(
            PermissionRequestActivity.intent(
                context = context,
                permissions = permissions,
                overLockScreen = overLockScreen,
                showRationale = showRationale,
                resultPendingIntent = resultPendingIntent,
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrElse {
        L.e("PermissionRequester request failed: ${it.message}")
        false
    }
}
