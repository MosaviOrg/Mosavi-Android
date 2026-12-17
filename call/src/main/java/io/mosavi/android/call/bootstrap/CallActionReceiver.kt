package io.mosavi.android.call.bootstrap

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.mosavi.android.call.callLog
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.telecom.CallNotifications
import io.mosavi.android.call.telecom.callIntentIdentity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Execution host for notification actions. The entry layer **does no permission checks, sends no HTTP and starts no foreground service**;
 * it only dispatches commands to [CallCommandHost]. Commands run on [CallRuntime.scope] and are not cancelled when this Receiver finishes.
 */
class CallActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PERMISSION_RESULT) {
            val command = CallHostCommand.readFrom(intent) ?: run {
                moduleLog.e("[cmd] permission result without command")
                return
            }
            callLog(command.sessionCallId).i("[cmd] permission result commandId=${command.commandId}")
            // The host re-checks whether required permissions are all granted: a denied camera in a group video call is not a failure
            CallCommandHost.onPermissionResult(context.applicationContext, command)
            return
        }
        val callId = intent.getStringExtra(EXTRA_CALL_ID) ?: run {
            moduleLog.e("[ui] notification action without callId: ${intent.action}")
            return
        }
        val log = callLog(callId)
        val appContext = context.applicationContext
        // Accept is not handled here: it must bring the call screen to the foreground, and Android 12+ forbids notification action trampolines,
        // so only the notification itself can open the Activity (see CallNotifications.callScreenIntent)
        when (intent.action) {
            CallNotifications.ACTION_HANG_UP -> {
                log.i("[ui] notification hang up")
                // Local hang-up cleanup (stop capture, stop ringing, cancel notifications, disconnect Telecom) is instant,
                // but a POST /end still follows. Without a call foreground service keeping us alive, the process may be killed before the request is sent,
                // so goAsync buys the Receiver an execution window. The ≤5s is the system limit for Receivers,
                // not a business timeout of ours: when it expires we let go, and the server converges via deadline / Presence.
                val pendingResult = goAsync()
                CallCommandHost.hangUp(appContext, callId)
                CallRuntime.scope.launch {
                    delay(RECEIVER_BUDGET_MILLIS)
                    runCatching { pendingResult.finish() }
                }
            }

            else -> log.e("[ui] unknown notification action: ${intent.action}")
        }
    }

    companion object {
        const val EXTRA_CALL_ID = "call_id"

        private const val ACTION_PERMISSION_RESULT = "io.mosavi.android.call.PERMISSION_RESULT"

        /**
         * PendingIntent delivered back after the permission screen. The full command is written into the Intent, so it can be rebuilt and resumed even after process death,
         * without relying on in-memory callbacks.
         */
        internal fun permissionResultIntent(
            context: Context,
            command: CallHostCommand,
        ): PendingIntent {
            val intent = command
                .writeTo(Intent(context, CallActionReceiver::class.java))
                .setAction(ACTION_PERMISSION_RESULT)
                // Each command gets a deterministic, unique identity so it never reuses an old command's PendingIntent
                .setData(callIntentIdentity("permission", command.commandId))
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** Android's execution limit for Receivers; that's all we get even with `FLAG_RECEIVER_FOREGROUND`. */
        private const val RECEIVER_BUDGET_MILLIS = 4_500L
    }
}
