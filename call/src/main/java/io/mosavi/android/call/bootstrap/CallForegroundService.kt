package io.mosavi.android.call.bootstrap

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.CallForegroundController
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.telecom.CallAudioFocus
import io.mosavi.android.call.telecom.CallNotifications

/**
 * Call foreground service: keeps the process alive while a media session exists. Types are declared from **permissions actually granted**:
 * declaring a type without its permission throws on Android 14+.
 *
 * It has one more job: **it also runs while ringing** (`phoneCall` type, see serviceType). On Android 13+ the FGS
 * notification isn't subject to `POST_NOTIFICATIONS`, so hanging the incoming call notification on it is the only way it still shows without notification permission.
 * This is a reverse exception to the "no FGS means no media session" invariant: while ringing there is **an FGS but no media session**;
 * it captures nothing and only carries the presentation.
 */
class CallForegroundService : Service() {

    /** Audio focus during the call: nobody manages focus before Stream joins, and nothing covers it at all without Telecom. */
    private val audioFocus by lazy { CallAudioFocus(this, CallAudioFocus.Kind.CALL) }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * **After `startForegroundService()`, `startForeground()` must be called once; `stopService()` does not waive it**,
     * otherwise the system throws `RemoteServiceException` and crashes the process.
     *
     * And the command may well be revoked before `onStartCommand` runs: an `accept` HTTP failure or a Stream join failure
     * goes straight to `stopForegroundIfIdle()` → `stopService()` while the service instance has just been created. So we first satisfy the contract
     * with a fallback notification without a callId, and `onStartCommand` then updates it per the actual session and permissions.
     */
    override fun onCreate() {
        super.onCreate()
        // This placeholder gets no intent, so the type can only be read from the intent left by the caller (see pendingRinging):
        // guessing wrong means "declaring microphone while ringing", which throws on 14+ before the contract is satisfied
        if (!enterForeground(callId = "", ringing = pendingRinging)) stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val callId = intent?.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val ringing = intent?.getBooleanExtra(EXTRA_RINGING, false) ?: false
        if (!enterForeground(callId, ringing)) {
            // Android 14+ throws when declaring a type whose permission isn't granted.
            // A failure while ringing **doesn't block this incoming call**: it keeps ringing until ring_deadline_at, just without an FGS notification.
            // A failure mid-call means the session already exists, so treat it as a "command failure": dispatch hangUp so 1v1 sends /end first
            stopSelf()
            if (!ringing && callId.isNotEmpty()) CallRuntime.coordinator.hangUp(callId)
            return START_NOT_STICKY
        }
        // A stop that arrived before entering the foreground was held by the controller (see CallForegroundServiceController.stop); the contract is satisfied, so stop now
        if (stopRequested) {
            stopRequested = false
            // Pass startId: if another start arrived after the stop was read, don't stop it too, since it still owes startForeground
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // Don't grab audio focus while ringing: CallRinger plays on the ring stream itself, and grabbing focus would cut off other audio
        if (!ringing) audioFocus.request()
        return START_NOT_STICKY
    }

    /**
     * Enter the foreground and declare types from currently granted permissions. **Notification building and type computation must be guarded too**: if they throw,
     * `onStartCommand` crashes as well, before the contract is satisfied.
     */
    private fun enterForeground(callId: String, ringing: Boolean): Boolean {
        val type = serviceType(ringing)
        return runCatching {
            ServiceCompat.startForeground(
                this,
                CallNotifications.NOTIFICATION_ID,
                CallRuntime.notifications.serviceNotification(callId, ringing),
                type,
            )
            awaitingForeground = false
            callLog(callId).i("[cmd] foreground service started type=$type")
            true
        }.getOrElse {
            callLog(callId).e("[cmd] startForeground failed type=$type: ${it.message}")
            false
        }
    }

    /**
     * The user swiped the app away from recents (including closing the call PiP): this call ends as a local hang-up and the peer ends with it.
     * Doesn't cover ROMs that kill the whole process; this isn't called then, and the peer converges via Stream detecting the leave.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        moduleLog.i("[cmd] task removed, hang up current call")
        CallRuntime.coordinator.onTaskRemoved()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        audioFocus.abandon()
        super.onDestroy()
    }

    /**
     * Types are computed from **permissions actually granted**, not from "whether this call uses it": Android 14+ throws when declaring a type
     * whose permission is missing. Unconditionally including `microphone` used to rely on "the FGS only starts after the permission gate",
     * which doesn't hold while ringing: the callee hasn't accepted yet and may have no microphone permission at all.
     *
     * While ringing only `phoneCall` is declared: it captures nothing and only needs the notification exemption.
     */
    private fun serviceType(ringing: Boolean): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        if (ringing) return ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        var type = 0
        if (CallPermissions.isGranted(this, CallPermissions.MICROPHONE)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        if (CallPermissions.isGranted(this, CallPermissions.CAMERA)) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        if (type == 0) {
            // Reaching here means the permission gate was bypassed: the microphone is required for calls (CallPermissions.required).
            // Still keep alive with phoneCall, which beats having no FGS (14+ doesn't accept type 0), but this shouldn't happen silently
            moduleLog.e("[cmd] no capture permission granted for an ongoing call, falling back to phoneCall")
            return ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL
        }
        return type
    }

    companion object {
        private const val EXTRA_CALL_ID = "call_id"
        private const val EXTRA_RINGING = "ringing"

        /**
         * The intent of the most recent `startForegroundService`, used only by the onCreate placeholder.
         *
         * The service is started by the in-process [CallForegroundServiceController] and `onCreate` gets no intent,
         * yet the placeholder must pick the right type: picking wrong throws on 14+, before the startForeground contract is satisfied.
         */
        @Volatile
        private var pendingRinging = false

        /** Called by [CallForegroundServiceController] **before** starting the service; see pendingRinging. */
        internal fun markPendingRinging(ringing: Boolean) {
            pendingRinging = ringing
        }

        /**
         * The most recent `startForegroundService` hasn't been followed by `startForeground` yet.
         *
         * `stopService` is fatal during this window: Android 10 crashes the process if the service still owes startForeground on stop
         * (`RemoteServiceException`). The onCreate placeholder can't prevent it: when a command fails instantly
         * (e.g. malformed credentials make joining fail in ~20ms), the stop comes before the main thread handles service creation.
         */
        @Volatile
        internal var awaitingForeground = false

        /** Stop request; if startForeground is still owed, it's left to onStartCommand to run after entering the foreground. */
        @Volatile
        internal var stopRequested = false

        internal fun intent(context: Context, callId: String, ringing: Boolean): Intent =
            Intent(context, CallForegroundService::class.java)
                .putExtra(EXTRA_CALL_ID, callId)
                .putExtra(EXTRA_RINGING, ringing)
    }
}

/**
 * Android implementation of [CallForegroundController]. A start failure **is a command failure**; no timed/backoff retries:
 * the cause is "no background-start exemption right now", and retrying in the same background state will fail the same way.
 */
internal class CallForegroundServiceController(
    private val context: Context,
) : CallForegroundController {

    @Volatile
    private var running = false

    override fun start(callId: String, isVideo: Boolean, ringing: Boolean): Boolean {
        // Idempotent: calling again while alive just means "recompute types from current permissions", which the service does in onStartCommand
        return runCatching {
            // Must precede startForegroundService: it's exactly what the service's onCreate placeholder reads
            CallForegroundService.markPendingRinging(ringing)
            // A new start cancels the held stop and again owes a startForeground
            CallForegroundService.stopRequested = false
            CallForegroundService.awaitingForeground = true
            context.startForegroundService(CallForegroundService.intent(context, callId, ringing))
            running = true
            true
        }.getOrElse {
            // ForegroundServiceStartNotAllowedException (no exemption) or the type isn't allowed
            callLog(callId).e("[cmd] start foreground service failed: ${it.message}")
            CallForegroundService.awaitingForeground = false
            running = false
            false
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        // Publish the stop first, then read the foreground state, so a write after the service already checked stop can't lose the stop request.
        CallForegroundService.stopRequested = true
        if (CallForegroundService.awaitingForeground) {
            // Still owes startForeground, and stopping now crashes on Android 10: let onStartCommand stop after entering the foreground
            moduleLog.i("[cmd] stop deferred until foreground entered")
            return
        }
        runCatching { context.stopService(Intent(context, CallForegroundService::class.java)) }
            .onFailure { moduleLog.e("[cmd] stop foreground service failed: ${it.message}") }
    }
}
