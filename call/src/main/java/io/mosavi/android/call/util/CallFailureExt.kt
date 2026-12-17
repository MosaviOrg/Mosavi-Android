package io.mosavi.android.call.util

import androidx.annotation.StringRes
import io.mosavi.android.call.R
import io.mosavi.android.call.domain.CallCommandResult
import io.mosavi.android.call.domain.CallDialog
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.moduleLog
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import com.hjq.toast.Toaster
import io.mosavi.android.base.R as BaseR

/**
 * Thrown by awaitMediaJoined when a command ends with something other than [CallCommandResult.MediaJoined], carrying the original result:
 * routing (see callFailureSurface) must decide by result type; exception text alone can't identify a cause-less result like "busy locally".
 */
internal class CallCommandFailedException(
    val result: CallCommandResult,
    cause: Throwable?,
) : IllegalStateException("call command failed: $result", cause)

/**
 * The first **server-returned** [ApiHttpException] in the exception chain; null if it's not an API failure or only a transport failure.
 *
 * Walks the whole `cause` chain rather than only itself: when a command failure returns to the screen via [CallCommandResult],
 * the real API exception hangs off the wrapper's `cause`.
 *
 * Transport failures (unreachable, timeout, unparseable response) are also wrapped by the sdk as ApiHttpException with code -1 / 0 /
 * NETWORK_TIMEOUT_ERROR and message being the exception's toString; that's not user-facing text, so filter those out here too.
 */
internal fun Throwable.apiException(): ApiHttpException? =
    generateSequence(this) { it.cause }
        .filterIsInstance<ApiHttpException>()
        .firstOrNull()
        ?.takeIf { it.code > 0 && it.code != ApiError.NETWORK_TIMEOUT_ERROR }

/** Server `msg`; null if it's not an API failure or `msg` is blank. */
internal fun Throwable.apiMessage(): String? = apiException()?.message?.takeIf { it.isNotBlank() }

/**
 * Failure text prefers the API's `msg`, which is the only thing that can tell busy from rate-limited; only when the API gave none (media failure, timeout, etc.)
 * does it fall back to generic text. Used by group start/join.
 */
internal fun Throwable.toCallFailureMessage(): String =
    apiMessage() ?: getStr(R.string.call_start_failed_toast)

/**
 * How the screen should present a failed 1v1 start / accept. Text always comes from the server `msg` (see callFailureText);
 * this only decides **where it's shown**:
 * - [CallFailureSurface.SCREEN]: stay on the failure screen with redial: busy, room creation failure, server error, unknown code, transport failure, media failure;
 * - [CallFailureSurface.TOAST]: show a hint and close: rate limited, already in a call on our side. Both should be blocked earlier; this is only the fallback;
 * - [CallFailureSurface.SILENT]: close silently: lost a simultaneous-call race (the incoming call keeps ringing), answered elsewhere, state disallowed; all normal races.
 *   Server downstream events will converge the UI, and showing an error would only contradict it;
 * - [CallFailureSurface.DIALOG]: show a "Can't call right now" dialog, close on "Got it": the peer's version is outdated (8615);
 *   redialing won't get through either, so no "Call again" failure screen.
 */
internal enum class CallFailureSurface { SCREEN, TOAST, SILENT, DIALOG }

internal fun Throwable.callFailureSurface(): CallFailureSurface {
    if ((this as? CallCommandFailedException)?.result is CallCommandResult.BusyWithAnotherCall) {
        return CallFailureSurface.TOAST
    }
    return when (apiException()?.code) {
        CODE_CALL_GLARE_LOST, CODE_CALL_ALREADY_ANSWERED, CODE_CALL_STATE_INVALID -> CallFailureSurface.SILENT
        CODE_CALL_RATE_LIMITED, CODE_CALLER_BUSY -> CallFailureSurface.TOAST
        CODE_CALLEE_VERSION_INCOMPATIBLE -> CallFailureSurface.DIALOG
        else -> CallFailureSurface.SCREEN
    }
}

/**
 * Failures that need a confirmation dialog rather than a toast (version compatibility): 8615 peer version outdated, 8616 all selected members outdated.
 * The body is the server `msg` (already rendered in the requester's language); other failures return null and the caller shows its usual hint.
 *
 * @param closesPage Whether to close the screen after confirming: a failure at start leaves no call to stay in (8615 / 8616 at start); 8616 from a follow-up invite stays on the screen.
 */
internal fun Throwable.failureDialog(closesPage: Boolean): CallDialog? {
    val titleRes = when (apiException()?.code) {
        CODE_CALLEE_VERSION_INCOMPATIBLE -> R.string.call_version_incompatible_dialog_title
        CODE_INVITEES_VERSION_INCOMPATIBLE -> R.string.call_group_all_incompatible_dialog_title
        else -> return null
    }
    return CallDialog(titleRes, toCallFailureMessage(), closesPage)
}

/** Only for writing the local gray-text notice when creating a call fails; a failed follow-up invite shouldn't leave a "couldn't start" record. */
internal fun Throwable.versionIncompatibleNotification(
    chatType: ChatType?,
    isVideo: Boolean,
): GroupNotificationType? = when {
    chatType == ChatType.GROUP && apiException()?.code == CODE_INVITEES_VERSION_INCOMPATIBLE ->
        GroupNotificationType.GROUP_CALL_VERSION_INCOMPATIBLE
    chatType == ChatType.ONE_TO_ONE && apiException()?.code == CODE_CALLEE_VERSION_INCOMPATIBLE ->
        if (isVideo) GroupNotificationType.VIDEO_CALL_VERSION_INCOMPATIBLE
        else GroupNotificationType.VOICE_CALL_VERSION_INCOMPATIBLE
    else -> null
}

/**
 * 1v1 failure text: server `msg` first (localized by the server); local busy detection uses the existing "You're in a call";
 * everything else (transport, media failure) falls back to [fallbackRes].
 */
internal fun Throwable.callFailureText(
    @StringRes fallbackRes: Int = R.string.call_failed_generic_title,
): String = apiMessage() ?: when ((this as? CallCommandFailedException)?.result) {
    is CallCommandResult.BusyWithAnotherCall -> getStr(R.string.video_call_toast_feature_block)
    else -> getStr(fallbackRes)
}

/**
 * Shows an API failure directly to the user, server `msg` first (only it can explain things like "no longer a group member" or "invite rate limit hit");
 * transport failures fall back to the generic network text.
 *
 * **Only for commands "the user tapped but the screen doesn't wait on"** (follow-up invite, hang up):
 * - start and accept failures are shown by the screen in the `UiState.Error` branch (same server msg), so showing here would duplicate it;
 * - `joined-hint` and the active snapshot are background reconciliation the user never triggered; showing them would just be a confusing error.
 *
 * Callable from any thread: `ToastStrategy.showToast` posts the display to a main-thread Handler.
 *
 * **Swallows all exceptions itself**: every call site is inside a catch block (the coordinator's `/end` and `launchCommand`),
 * so throwing here would escape the coroutine body into the uncaught handler; crashing the process to show a hint isn't worth it.
 * `Toaster.show` throws when not initialized (the library's `checkInitStatus`), which is exactly the environment of the library module's instrumented tests.
 */
internal fun Throwable.toastApiFailure() =
    toastCall(apiMessage() ?: getStr(BaseR.string.toast_network_error))

/**
 * The sole outlet for hints in the call module; see [toastApiFailure] for why exceptions are swallowed: call sites are all in coroutines,
 * and crashing the process to show a hint isn't worth it.
 *
 * Callable from any thread: `ToastStrategy.showToast` posts the display to a main-thread Handler.
 */
internal fun toastCall(text: String) {
    runCatching { Toaster.show(text) }
        .onFailure { moduleLog.e("[ui] toast dropped: ${it.message}") }
}

// Server response codes: only those the client uses to change where things are shown; everything else is a generic failure
private const val CODE_CALLER_BUSY = 8601
private const val CODE_CALL_RATE_LIMITED = 8604
private const val CODE_CALL_ALREADY_ANSWERED = 8606
private const val CODE_CALL_STATE_INVALID = 8610
private const val CODE_CALL_GLARE_LOST = 8613
private const val CODE_CALLEE_VERSION_INCOMPATIBLE = 8615
private const val CODE_INVITEES_VERSION_INCOMPATIBLE = 8616
