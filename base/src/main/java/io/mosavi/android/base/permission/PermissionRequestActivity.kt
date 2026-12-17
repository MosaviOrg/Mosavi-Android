package io.mosavi.android.base.permission

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.getSystemService
import io.mosavi.android.base.activity.BaseRootActivity
import io.mosavi.android.base.dialog.PermissionReasonDialog
import io.mosavi.android.base.util.showPermissionDialog
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Global runtime permission host page: runtime permissions can only be requested from an Activity, and this is that "thin shell".
 *
 * It only requests permissions and reports the result to the caller, without any business logic. Two ways to get the result:
 * - [PermissionRequester.await]: called from a page, suspends until the result;
 * - `EXTRA_RESULT_PENDING_INTENT`: callers without UI (call notification actions, Telecom callbacks)
 *   pass a PendingIntent that's delivered once the user decides; the caller re-checks permissions itself.
 *
 * With `EXTRA_OVER_LOCK_SCREEN` it turns the screen on and shows over the lock screen; **with a secure lock it requests unlock first,
 * and shows the permission dialog only after the unlock callback** -- permission dialogs over a secure keyguard aren't reliably interactive, and some OEMs don't show them at all.
 */
class PermissionRequestActivity : BaseRootActivity() {

    private val requestId by lazy { intent.getStringExtra(EXTRA_REQUEST_ID).orEmpty() }

    private val resultPendingIntent: PendingIntent? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_PENDING_INTENT, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_PENDING_INTENT)
        }
    }

    private val showRationale by lazy { intent.getBooleanExtra(EXTRA_SHOW_RATIONALE, true) }

    private val requestedPermissions: List<String> by lazy {
        intent.getStringArrayExtra(EXTRA_PERMISSIONS)?.filterNotNull().orEmpty()
    }

    /** The result is sent only once; if destroyed before sending, send one then, otherwise `await` callers hang forever. */
    private var resultDelivered = false

    private val launcher = registerForActivityResult(RequestMultiplePermissions()) { result ->
        onPermissionResult(result)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra(EXTRA_OVER_LOCK_SCREEN, false)) showOverLockScreen()
        if (savedInstanceState != null) return // On recreation the permission dialog is still there; just wait for the callback

        val permissions: Array<String> = requestedPermissions.toTypedArray()
        if (permissions.isEmpty()) {
            finishWith(emptyMap())
            return
        }
        val keyguard = getSystemService<KeyguardManager>()
        // Only go through unlock-first when "actually locked + secure lock": requestDismissKeyguard makes the framework create a binder stub holding this
        // Activity (released only after a system-side GC), so without a lock screen we'd pay that cost for nothing and it'd be flagged as a leak
        val needsUnlock = intent.getBooleanExtra(EXTRA_OVER_LOCK_SCREEN, false) &&
            keyguard?.isKeyguardLocked == true &&
            keyguard.isKeyguardSecure
        if (needsUnlock) {
            keyguard.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = launcher.launch(permissions)

                    // Can't show the permission dialog without unlocking, so finish as "user denied" and let the caller decide what's next
                    override fun onDismissCancelled() = finishWith(permissions.associateWith { false })

                    override fun onDismissError() = finishWith(permissions.associateWith { false })
                },
            )
        } else {
            launcher.launch(permissions)
        }
    }

    private fun onPermissionResult(result: Map<String, Boolean>) {
        val denied = result.filterValues { !it }.keys
        if (showRationale && denied.isNotEmpty()) {
            // Keep the old PermissionActivity guidance: explain each denied permission's purpose and allow jumping to settings
            denied.firstNotNullOfOrNull { it.reasonDialogType() }?.let { type ->
                showPermissionDialog(type) { finishWith(result) }
                return
            }
        }
        finishWith(result)
    }

    private fun finishWith(result: Map<String, Boolean>) {
        if (resultDelivered) {
            finish()
            return
        }
        resultDelivered = true
        val granted = result.filterValues { it }.keys.toList()
        val denied = result.filterValues { !it }.keys.toList()
        // Getting any permission counts as OK: an optional permission being denied (e.g. camera for group video) shouldn't fail the whole thing;
        // whether it's enough is re-checked by the caller against its own required set
        setResult(if (granted.isNotEmpty()) Activity.RESULT_OK else Activity.RESULT_CANCELED)
        if (requestId.isNotEmpty()) {
            _results.tryEmit(PermissionResult(requestId, granted, denied))
        }
        runCatching { resultPendingIntent?.send() }
            .onFailure { L.e("PermissionRequestActivity result pending intent failed: ${it.message}") }
        finish()
    }

    /**
     * If destroyed before the permission dialog produces a result (back pressed before the dialog appears, system reclaim), send denied once:
     * `PermissionRequester.await` waits on this flow, and without it the caller silently hangs forever.
     */
    override fun onDestroy() {
        if (!resultDelivered && requestId.isNotEmpty()) {
            resultDelivered = true
            _results.tryEmit(PermissionResult(requestId, emptyList(), requestedPermissions))
        }
        super.onDestroy()
    }

    /** The permission dialog must also work over the lock screen (incoming calls); see the class comment for unlock ordering with a secure lock. */
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
    }

    companion object {
        internal const val EXTRA_PERMISSIONS = "permissions"
        internal const val EXTRA_REQUEST_ID = "request_id"
        internal const val EXTRA_OVER_LOCK_SCREEN = "over_lock_screen"
        internal const val EXTRA_SHOW_RATIONALE = "show_rationale"
        internal const val EXTRA_RESULT_PENDING_INTENT = "result_pending_intent"

        private val _results = MutableSharedFlow<PermissionResult>(extraBufferCapacity = 8)

        internal val results: SharedFlow<PermissionResult> = _results.asSharedFlow()

        internal fun intent(
            context: Context,
            permissions: Array<String>,
            requestId: String? = null,
            overLockScreen: Boolean = false,
            showRationale: Boolean = true,
            resultPendingIntent: PendingIntent? = null,
        ): Intent = Intent(context, PermissionRequestActivity::class.java)
            .putExtra(EXTRA_PERMISSIONS, permissions)
            .putExtra(EXTRA_REQUEST_ID, requestId)
            .putExtra(EXTRA_OVER_LOCK_SCREEN, overLockScreen)
            .putExtra(EXTRA_SHOW_RATIONALE, showRationale)
            .putExtra(EXTRA_RESULT_PENDING_INTENT, resultPendingIntent)
    }
}

/** Result of a permission request; an empty [granted] means none were granted. */
data class PermissionResult(
    val requestId: String,
    val granted: List<String>,
    val denied: List<String>,
)

private fun String.reasonDialogType(): Int? = when (this) {
    Manifest.permission.CAMERA -> PermissionReasonDialog.CAMERA
    Manifest.permission.RECORD_AUDIO -> PermissionReasonDialog.MICROPHONE
    Manifest.permission.WRITE_EXTERNAL_STORAGE -> PermissionReasonDialog.WRITE_EXTERNAL_STORAGE
    Manifest.permission.READ_EXTERNAL_STORAGE -> PermissionReasonDialog.STORAGE
    Manifest.permission.POST_NOTIFICATIONS ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionReasonDialog.NOTIFICATION
        } else {
            null
        }

    else -> null
}
