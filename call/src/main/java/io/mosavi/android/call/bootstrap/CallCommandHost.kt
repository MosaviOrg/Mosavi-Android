package io.mosavi.android.call.bootstrap

import android.content.Context
import io.mosavi.android.base.permission.PermissionRequester
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.CallCommandId
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.domain.newCommandId
import io.mosavi.android.call.moduleLog

/**
 * UI-less command host. Notification actions, Telecom callbacks, the lock-screen full-screen page, the call screen and FCM
 * **all enter the coordinator through here**; the only difference is "who issued this command".
 *
 * The entry layer does no permission checks, sends no HTTP and starts no foreground service. The host does three things:
 * fills in dependencies (lazy assembly via [CallRuntime]), passes the permission gate, and hands the command to the coordinator.
 * The host itself contains no business logic: it doesn't validate state, decide reasons, or touch CallApi / Stream / ringtones directly.
 */
internal object CallCommandHost {

    fun accept(context: Context, callId: String): CallCommandId =
        dispatch(context, CallHostCommand.Accept(callId, newCommandId()))

    fun hangUp(context: Context, callId: String): CallCommandId =
        dispatch(context, CallHostCommand.HangUp(callId, newCommandId()))

    /**
     * The issuer abandoned a previously dispatched command (route cancelled, screen exited before connecting).
     *
     * Skips the permission gate and needs no context: it starts no new action, it only lets the coordinator tear down the call already set up,
     * see [io.mosavi.android.call.domain.CallSessionCoordinator.abort].
     */
    fun abort(commandId: CallCommandId) = CallRuntime.coordinator.abort(commandId)

    fun startOneToOne(
        context: Context,
        conversationId: String,
        videoRequested: Boolean,
        displayName: String = "",
        commandId: CallCommandId = newCommandId(),
    ): CallCommandId = dispatch(
        context,
        CallHostCommand.StartOneToOne(conversationId, videoRequested, displayName, commandId),
    )

    fun startGroup(
        context: Context,
        conversationId: String,
        videoRequested: Boolean,
        invitees: List<String>,
        displayName: String = "",
    ): CallCommandId = dispatch(
        context,
        CallHostCommand.StartGroup(
            conversationId,
            videoRequested,
            invitees,
            displayName,
            newCommandId(),
        ),
    )

    /**
     * The single dispatch point. If permissions are missing, the permission screen is launched first; once granted, it sends **the same command** (same commandId)
     * back here unchanged to resume. `hangUp` never goes through the permission gate.
     */
    fun dispatch(context: Context, command: CallHostCommand): CallCommandId {
        val coordinator = CallRuntime.coordinator
        if (command is CallHostCommand.HangUp) {
            coordinator.hangUp(command.callId, command.commandId)
            return command.commandId
        }
        val permissions = requiredPermissions(command) ?: run {
            // Session not local: the process was just started and the snapshot hasn't arrived, so permission scope can't be computed; let the coordinator log it
            moduleLog.e("[cmd] dispatch without local session: $command")
            return execute(coordinator, command)
        }
        val missingRequired = CallPermissions.missing(context, permissions.required)
        // Only missing **required** permissions block the command: a denied optional permission such as notifications still allows the call (see CallPermissions.requested).
        // Blocking accept on it would make the user pass a permission screen after tapping accept, and denying would drop the whole command
        if (missingRequired.isEmpty()) return execute(coordinator, command)

        callLog(command.sessionCallId)
            .i("[cmd] permission gate for $missingRequired commandId=${command.commandId}")
        // No HTTP, no ringer stop, no media FGS: the server is still RINGING and the 45s timer keeps running.
        // The permission screen is in base; for incoming calls it must be visible on the lock screen and requires unlocking first. The user's choice is delivered via PendingIntent to
        // CallActionReceiver, which sends the same command (same commandId) back to dispatch unchanged.
        // Since the permission screen is showing anyway, request optional permissions in the same trip
        val started = PermissionRequester.request(
            context = context,
            permissions = CallPermissions.missing(context, permissions.requested).toTypedArray(),
            resultPendingIntent = CallActionReceiver.permissionResultIntent(context, command),
            overLockScreen = true,
            showRationale = true,
        )
        if (!started) {
            CallRuntime.coordinator.onPermissionDenied(
                command.sessionCallId,
                command.commandId,
                missingRequired,
            )
        }
        return command.commandId
    }

    /**
     * Permission screen callback: **only checks the required set**. The screen's "at least one granted" result isn't enough here:
     * it's false when only an optional permission (notifications) was requested and denied, and dropping the command on that would make accept fail for no reason.
     *
     * Only reports [io.mosavi.android.call.domain.CallCommandResult.PermissionDenied] when required permissions are missing.
     */
    fun onPermissionResult(context: Context, command: CallHostCommand) {
        val permissions = requiredPermissions(command)
        val missing = permissions?.let { CallPermissions.missing(context, it.required) }.orEmpty()
        if (missing.isEmpty()) {
            execute(CallRuntime.coordinator, command)
            return
        }
        CallRuntime.coordinator.onPermissionDenied(command.sessionCallId, command.commandId, missing)
    }

    private fun execute(
        coordinator: io.mosavi.android.call.domain.CallSessionCoordinator,
        command: CallHostCommand,
    ): CallCommandId = when (command) {
        is CallHostCommand.Accept -> coordinator.accept(command.callId, command.commandId)
        is CallHostCommand.HangUp -> coordinator.hangUp(command.callId, command.commandId)
        is CallHostCommand.StartOneToOne -> coordinator.startOneToOne(
            conversationId = command.conversationId,
            videoRequested = command.videoRequested,
            displayName = command.displayName,
            commandId = command.commandId,
        )

        is CallHostCommand.StartGroup -> coordinator.startOrJoinGroup(
            conversationId = command.conversationId,
            videoRequested = command.videoRequested,
            invitees = command.invitees,
            displayName = command.displayName,
            commandId = command.commandId,
        )
    }

    /**
     * Permission scope depends on the call type and `is_video`: accept uses the local session (server-provided values),
     * start has no response yet, so it uses the minimum prerequisites for starting a call. Returns null when the session isn't local.
     */
    private fun requiredPermissions(command: CallHostCommand): Permissions? = when (command) {
        is CallHostCommand.Accept -> CallRuntime.session(command.callId)?.toPermissions()
        is CallHostCommand.StartOneToOne ->
            Permissions.of(ChatType.ONE_TO_ONE, command.videoRequested)

        is CallHostCommand.StartGroup -> Permissions.of(ChatType.GROUP, command.videoRequested)
        is CallHostCommand.HangUp -> null
    }

    private fun CallSession.toPermissions() = Permissions.of(chatType, isVideo)

    data class Permissions(val required: List<String>, val requested: List<String>) {
        companion object {
            fun of(chatType: ChatType, isVideo: Boolean) = Permissions(
                required = CallPermissions.required(chatType, isVideo),
                requested = CallPermissions.requested(isVideo),
            )
        }
    }
}
