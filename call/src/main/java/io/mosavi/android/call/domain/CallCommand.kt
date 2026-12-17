package io.mosavi.android.call.domain

import java.util.UUID

typealias CallCommandId = String

internal fun newCommandId(): CallCommandId = UUID.randomUUID().toString()

/**
 * One-shot completion result of a command, not in a StateFlow and not replayed. Callers await success or failure of their command
 * by commandId; the persistent facts of a session are still [CallSessionCoordinator.sessions].
 *
 * Each carries a commandId, and consumers filter by the commands they sent; callId only has a value once the server session exists,
 * and busy/rate-limit failures before starting must not fabricate a server session ID.
 */
sealed class CallCommandResult {
    abstract val commandId: CallCommandId
    abstract val callId: String?

    /** Successfully joined the Stream room locally. */
    data class MediaJoined(
        override val commandId: CallCommandId,
        override val callId: String,
    ) : CallCommandResult()

    /** Answering/starting while a media session already exists (defensive: only one call session is allowed); the current session is unchanged. */
    data class BusyWithAnotherCall(
        override val commandId: CallCommandId,
        override val callId: String?,
    ) : CallCommandResult()

    /** API request failed. No retry; stays in a retryable UI state. Business codes are carried by ApiHttpException. */
    data class TransportFailure(
        override val commandId: CallCommandId,
        override val callId: String?,
        val cause: Throwable,
    ) : CallCommandResult()

    /** Permission gate denied or not unlocked. The coordinator **doesn't send `/end` on the user's behalf**; the server times the session out. */
    data class PermissionDenied(
        override val commandId: CallCommandId,
        override val callId: String?,
        val permissions: List<String>,
    ) : CallCommandResult()

    /**
     * The call foreground service couldn't start (no background-start exemption, or the type isn't allowed on Android 14+).
     * No timed retry: retrying in the same background state will fail the same way.
     */
    data class ForegroundServiceUnavailable(
        override val commandId: CallCommandId,
        override val callId: String?,
    ) : CallCommandResult()

    /** HTTP succeeded but joining the room locally failed. No automatic retry; the user starts or answers again. */
    data class MediaJoinFailed(
        override val commandId: CallCommandId,
        override val callId: String,
        val cause: Throwable,
    ) : CallCommandResult()
}
