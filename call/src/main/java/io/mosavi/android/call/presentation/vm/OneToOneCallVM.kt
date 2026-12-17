package io.mosavi.android.call.presentation.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.CallCommandHost
import io.mosavi.android.call.bootstrap.CallHostCommand
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.domain.CallCommandResult
import io.mosavi.android.call.domain.CallDialog
import io.mosavi.android.call.domain.CallEndReason
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.newCommandId
import io.mosavi.android.call.media.CallMediaState
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.util.CallCommandFailedException
import io.mosavi.android.call.util.CallFailureSurface
import io.mosavi.android.call.util.callFailureSurface
import io.mosavi.android.call.util.callFailureText
import io.mosavi.android.call.util.failureDialog
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Start side of the 1:1 call screen. **The permission gate has already been passed by the route interceptor**; this only dispatches commands and awaits results,
 * and never checks or requests permissions itself.
 *
 * The callee dispatches no command: the incoming session was already created by the sync layer; the page claims it by `callId` and renders it,
 * and `accept` is dispatched only when the user taps answer.
 *
 * Failure state: **caller only**. When starting fails, or the peer declines or ringing times out before connecting, the page stays on the failure page instead of
 * closing, with the text carried by failure; "Call again" goes through retry(), which starts the same call again. Callee-side failures always show a hint and close, or just close.
 */
class OneToOneCallVM : BaseVM<String>() {

    private var starting: Job? = null

    /** The command dispatched by this start and the call it created (only after joining), so abandonStart can tear it down on the spot; reset on each start. */
    private var startCommandId: String? = null
    private var startedCallId: String? = null
    private var startAbandoned = false

    private val _callId = MutableStateFlow<String?>(null)

    /** The call this page is presenting; null until the start succeeds. The page uses it to dispatch hang-up and render the session. */
    val callId: StateFlow<String?> = _callId.asStateFlow()

    /**
     * Local media snapshot. **Connection state, mute, camera and audio device all come from Stream**:
     * it arrives in-process in real time, while the server view is derived from the same events and is always later.
     */
    val media: StateFlow<CallMediaState> = CallRuntime.mediaGateway.state

    /** Arguments passed to bind; redialing resends them unchanged. */
    private var conversationId: String? = null
    private var isVideo = false

    /** Whether this page is currently the caller. Only the caller gets the failure page. */
    private var isCaller = false

    /**
     * The call this device has connected in (a remote participant was seen in the room). Endings after connecting (peer hangs up, self hangs up) are normal wrap-ups,
     * not "call failed"; only calls that ended without ever connecting go to the failure page.
     *
     * Maintained by a separate media collector rather than inside combine: a remote join and session removal are separated by the whole call,
     * so they can never race on the same tick.
     */
    @Volatile
    private var connectedCallId: String? = null

    /** Text for the failure page to stay on after a local command (start / accept) fails. */
    private val _commandFailure = MutableStateFlow<String?>(null)

    /** Command failed but routing says to close silently (lost a simultaneous call, answered on another device, state not allowed). */
    private val _dismissed = MutableStateFlow(false)

    private val _dialog = MutableStateFlow<CallDialog?>(null)

    /** Failure that needs a confirmation dialog before closing (peer's version is outdated, see CallFailureSurface.DIALOG); null means none. */
    val dialog: StateFlow<CallDialog?> = _dialog.asStateFlow()

    fun dismissDialog() {
        _dialog.value = null
    }

    /**
     * The session this page is presenting. **null has two meanings**, told apart by callId: no callId yet = the caller is still starting;
     * callId known but no session = the call has reached a final state (peer hung up / declined / ringing timed out) and the page should close.
     */
    val session: StateFlow<CallSession.OneToOne?> =
        combine(_callId, CallRuntime.coordinator.sessions) { id, sessions ->
            sessions[id] as? CallSession.OneToOne
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Failure page text; null means not in the failure state. Merged from two sources:
     * - local command failures (`POST /calls`, `/accept`, foreground service, joining) go through _commandFailure;
     * - the server ended the call while this device never connected: text is chosen from the reason recorded by the coordinator.
     *
     * For the latter, endFailureText reads the **current value** of endedCalls: the copy inside combine may lag sessions by a tick,
     * while the coordinator guarantees the reason is recorded before the session is removed, so reading the current value guarantees the reason is there once "the session is gone".
     * endedCalls stays in combine only to trigger recomputation when the reason changes on its own.
     */
    val failure: StateFlow<String?> =
        combine(
            _callId,
            CallRuntime.coordinator.sessions,
            CallRuntime.coordinator.endedCalls,
            _commandFailure,
        ) { id, sessions, _, local ->
            local ?: endFailureText(id, sessions)
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * This call is over and there is no failure page to show: callId is known but the coordinator has no session (peer hung up /
     * declined / ringing timed out / self hung up), or a command failed and routing says to close silently.
     *
     * **A cold flow, not a StateFlow**: `stateIn`'s initial value is always false, and there is a dispatch between callId settling and the first recomputation,
     * during which a "just claimed incoming call" would be misjudged as ended. Here each collection computes from the current values of all sources, with no intermediate state.
     *
     * The failure state is computed from the same inputs and the same function as failure, without reading the derived failure flow;
     * reading the derived flow would misjudge "should show the failure page" as "should close" on the tick before it updates.
     *
     * A caller still starting (no callId yet) is not finished.
     */
    val isFinished: Flow<Boolean> =
        combine(
            _callId,
            CallRuntime.coordinator.sessions,
            CallRuntime.coordinator.endedCalls,
            _commandFailure,
            _dismissed,
        ) { id, sessions, _, local, dismissed ->
            dismissed ||
                (id != null && sessions[id] == null && local == null && endFailureText(id, sessions) == null)
        }

    /**
     * An accept has already been dispatched. The notification's answer button and the page's answer button are two entry points, and recreating the page also replays the notification one;
     * a second accept would be judged "busy" by the coordinator and kill the whole answer.
     */
    private var accepted = false

    private val _isAccepting = MutableStateFlow(false)

    /** Accept tapped and the command is in flight: the answer button spins so the user does not tap again thinking it missed. */
    val isAccepting: StateFlow<Boolean> = _isAccepting.asStateFlow()

    private val _peer = MutableStateFlow<UserMetadata?>(null)

    /** Peer profile (name + avatar). null if not found; the page falls back to a short pubkey + default avatar. */
    val peer: StateFlow<UserMetadata?> = _peer.asStateFlow()

    /** Own avatar: used as the call screen background. */
    val localAvatar: String? get() = UserManager.getCurrentUserProfile()?.picture

    /** Own display name: when the local preview has no video it draws avatar + name, falling back to a short pubkey. */
    val localName: String get() = UserManager.getCurrentUserProfile()?.getShowName().orEmpty()

    init {
        viewModelScope.launch {
            media.collect { state ->
                if (state.remotes.isNotEmpty()) state.callId?.let { connectedCallId = it }
            }
        }
    }

    /**
     * Callback for a successful start (this device has joined), called by the page when it receives `UiState.Success`.
     *
     * Not written directly in `startIfCaller`: that coroutine runs in `viewModelScope`, while the page only starts rendering once
     * `repeatOnLifecycle` is attached. Driving it from the page keeps callId and UI state in step.
     */
    fun onCallStarted(callId: String?) {
        _callId.value = callId
        // The page now owns this call; later hang-ups go through callId and no longer count as "abandoning the start"
        startCommandId = null
    }

    /**
     * Hang-up tapped before the page has a callId: abandon this start on the spot (see BaseCallActivity.abandonPendingStart for why).
     * If already joined but the page has not been filled in, hang up directly; if not yet joined, hand it to the coordinator's abort. The gap between the two (command just finished,
     * start coroutine not yet resumed) is covered by the start coroutine, which sees startAbandoned after awaitMediaJoined returns and hangs up.
     */
    fun abandonStart() {
        val commandId = startCommandId ?: return
        if (startAbandoned) return
        startAbandoned = true
        moduleLog.i("[ui] call start abandoned on hang up commandId=$commandId callId=$startedCallId")
        startedCallId?.let { CallCommandHost.hangUp(MossSDK.getContext(), it) }
            ?: CallCommandHost.abort(commandId)
    }

    /**
     * Entry point once route params are ready. The callee arrives with a callId from a notification/full-screen Intent and claims that session directly;
     * the caller has no callId and creates the call via `startIfCaller`, filled in by the page on success.
     *
     * **One VM hosts several calls in turn**: the page is singleTask, and once the failure page keeps the Activity alive, a new incoming call or new dial
     * both arrive here via onNewIntent. A different call must start from scratch: peer profile, failure state and accept idempotency flags all belong to the previous call,
     * and keeping them means "B declines, then C calls in, and the incoming screen still shows B". Criterion: for the callee, whether routeCallId is the current call;
     * for the caller, [isNewIntent] while on the failure page. Recreation from configuration changes (same callId, isNewIntent false) does not reset,
     * so in-call state is unaffected.
     */
    fun bind(
        isCaller: Boolean,
        routeCallId: String?,
        conversationId: String?,
        isVideo: Boolean,
        isNewIntent: Boolean = false,
    ) {
        val newCall = if (isCaller) {
            isNewIntent && failure.value != null
        } else {
            routeCallId != null && routeCallId != _callId.value
        }
        if (newCall) {
            resetForNewCall()
            // Refetch the profile only if the peer changed; a callback / redial to the same person reuses it so the avatar does not flash the default image
            if (conversationId != this.conversationId) _peer.value = null
        }
        this.conversationId = conversationId
        this.isVideo = isVideo
        this.isCaller = isCaller
        loadPeer(conversationId)
        if (!isCaller) {
            _callId.value = routeCallId
            return
        }
        startIfCaller(conversationId = conversationId, isVideo = isVideo)
    }

    /**
     * "Call again": start again with the same contact and call type, rerunning start validation
     * instead of reusing the failed call. Only the caller reaches the failure page, so this always acts as the caller.
     */
    fun retry() {
        val target = conversationId ?: return
        resetForNewCall()
        startIfCaller(conversationId = target, isVideo = isVideo)
    }

    /** Clear all presentation state left by the previous call: failure state, callId, accept and start idempotency flags. The peer profile is refetched by bind as needed. */
    private fun resetForNewCall() {
        _commandFailure.value = null
        _dismissed.value = false
        _dialog.value = null
        starting = null
        accepted = false
        _isAccepting.value = false
        _callId.value = null
    }

    /**
     * Accept. **Dispatched only once per page**: the notification's answer button and the page's answer button are two entry points, and recreating the page replays the notification
     * one; a second accept would be judged "busy" by the coordinator and kill the whole answer. No retry on failure: depending on routing the result
     * goes to the failure page, shows a hint and closes, or closes silently (see onCommandFailed).
     */
    fun accept() {
        val callId = _callId.value ?: return
        if (accepted) return
        accepted = true
        _isAccepting.value = true
        viewModelScope.launch {
            val commandId = newCommandId()
            try {
                awaitMediaJoined(CallRuntime.coordinator.commandResults, commandId) {
                    CallCommandHost.dispatch(
                        MossSDK.getContext(),
                        CallHostCommand.Accept(callId, commandId),
                    )
                }
                _uiSharedState.tryEmit(UiState.Success(callId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onCommandFailed(e)
            } finally {
                _isAccepting.value = false
            }
        }
    }

    /**
     * Fetch the peer profile. **Idempotent**: once found it is not queried again; profile changes during the call do not affect this call's presentation,
     * so there is no need to observe the DB.
     */
    private fun loadPeer(pubkey: String?) {
        if (pubkey.isNullOrBlank() || _peer.value != null) return
        viewModelScope.launch {
            // Fall back to a short pubkey + default avatar if not found: fetching an avatar should not crash the call screen along with the process
            runCatching {
                withContext(Dispatchers.IO) { UserMetadataRepo.instance.safeQuery(pubkey) }
            }.onSuccess { _peer.value = it }
                .onFailure { moduleLog.e("[ui] load peer failed: ${it.message}") }
        }
    }

    /**
     * Caller entry: dispatch `POST /calls` and wait for this device to join. On success emits `UiState.Success(callId)`; failures are routed
     * (see onCommandFailed). `_uiSharedState` has replay = 1, which covers "results that happened before the page started
     * collecting": startIfCaller runs synchronously in onCreate, while the repeatOnLifecycle collection only attaches on the next event
     * loop. **Idempotent**: page recreation (configuration change, re-entering singleTask) does not redial.
     *
     * Destroying the page before connecting (`onCleared` cancels the scope) means abandoning this start: the call may already exist on the server,
     * and leaving it would be a call without UI, so if callId is known hang up directly, otherwise hand it to the coordinator
     * (which tears it down the moment the session is created). The back button does not take this path; it enters PiP and the call continues.
     */
    private fun startIfCaller(conversationId: String?, isVideo: Boolean) {
        if (starting != null) return
        if (conversationId.isNullOrBlank()) {
            // Caller routes always carry pubkey; missing means the entry point passed bad params, so show generic text and let the page close instead of sitting on an empty page
            moduleLog.e("[ui] caller page without conversation id")
            _uiSharedState.tryEmit(UiState.Error(UiError(getStr(R.string.call_start_failed_toast))))
            return
        }
        val commandId = newCommandId()
        startCommandId = commandId
        // Having it means the call has been created; any later failure must be cleaned up here
        startedCallId = null
        startAbandoned = false
        starting = viewModelScope.launch {
            try {
                val callId = awaitMediaJoined(
                    commandResults = CallRuntime.coordinator.commandResults,
                    commandId = commandId,
                ) {
                    CallCommandHost.startOneToOne(
                        context = MossSDK.getContext(),
                        conversationId = conversationId,
                        videoRequested = isVideo,
                        commandId = commandId,
                    )
                }
                startedCallId = callId
                if (startAbandoned) {
                    // abort landed after the command finished but before this coroutine resumed: the coordinator can no longer abandon it, so hang up here
                    CallCommandHost.hangUp(MossSDK.getContext(), callId)
                    return@launch
                }
                _uiSharedState.tryEmit(UiState.Success(callId))
            } catch (e: CancellationException) {
                if (!startAbandoned) {
                    moduleLog.i("[ui] call start abandoned commandId=$commandId callId=$startedCallId")
                    startedCallId?.let { CallCommandHost.hangUp(MossSDK.getContext(), it) }
                        ?: CallCommandHost.abort(commandId)
                }
                throw e
            } catch (e: Exception) {
                // When the command itself failed the coordinator has already converged; this only tells the user why
                onCommandFailed(e)
            }
        }
    }

    /**
     * Three outcomes for start / accept failures: failure page, hint then close, or close silently.
     * Only the caller gets the failure page: the callee has no "Call again" to tap, so accept failures that would go to the failure page show a hint and close instead.
     * Text always prefers the server `msg`; see callFailureText.
     */
    private fun onCommandFailed(e: Exception) {
        when (e.callFailureSurface()) {
            CallFailureSurface.SCREEN ->
                if (isCaller) {
                    _commandFailure.value = e.callFailureText()
                } else {
                    _uiSharedState.tryEmit(UiState.Error(UiError(e.callFailureText())))
                }

            CallFailureSurface.TOAST ->
                _uiSharedState.tryEmit(UiState.Error(UiError(e.callFailureText(R.string.call_start_failed_toast))))

            CallFailureSurface.SILENT -> {
                moduleLog.i("[ui] command failed silently: ${e.message}")
                _dismissed.value = true
            }

            // Show the dialog on the dialing page; the page closes after confirmation. No failure page, since redialing would fail the same way
            CallFailureSurface.DIALOG -> _dialog.value = e.failureDialog(closesPage = true)
        }
    }

    /**
     * Whether the page should stay on the failure page after the server ends the call: only a **caller** hitting timeout / decline / failure /
     * media failure **before connecting** counts as "call failed". The callee side always closes directly, as do all endings after connecting;
     * the chat history is rendered from server messages.
     */
    private fun endFailureText(id: String?, sessions: Map<String, CallSession>): String? {
        if (!isCaller || id == null || sessions[id] != null || connectedCallId == id) return null
        // Read the current value, not the copy in combine: combine collects and merges each source separately, so sessions may deliver
        // "session removed" while the ended source is still queued on the main thread; that tick would be treated as a normal close and skip the failure page.
        // The coordinator records the reason before removing the session, so reading .value here always has the reason
        return when (CallRuntime.coordinator.endedCalls.value[id]) {
            CallEndReason.ERROR -> getStr(R.string.call_failed_generic_title)
            CallEndReason.TIMEOUT -> getStr(R.string.call_timeout_retry_tip)
            CallEndReason.REJECTED -> getStr(R.string.call_failed_declined_title)
            CallEndReason.FAILED, CallEndReason.CANCELED, CallEndReason.REMOTE_ENDED ->
                getStr(R.string.call_failed_generic_title)

            else -> null
        }
    }
}

/**
 * Dispatches [start] and awaits the terminal result of this command ([commandId]): success only when this device joins. Shared by the caller's start and
 * the callee's accept; both are "dispatch a command and wait for it to put this device in the room".
 *
 * Subscription must precede dispatch (`UNDISPATCHED`), or a fast command result would be missed; that is why [start] has no default value:
 * forgetting it should fail to compile rather than hang until a timeout at runtime.
 *
 * @throws io.mosavi.android.call.util.CallCommandFailedException when the command completes
 *   with any result other than [io.mosavi.android.call.domain.CallCommandResult.MediaJoined];
 *   the original result is attached as `result`, and the failed result's own cause as the exception's `cause`.
 * @throws kotlinx.coroutines.CancellationException when the caller's scope is cancelled;
 *   the call may already exist on the server; the caller is responsible for cleaning it up.
 */
internal suspend fun awaitMediaJoined(
    commandResults: Flow<CallCommandResult>,
    commandId: String,
    start: () -> Unit,
): String = coroutineScope {
    val waiting = async(start = CoroutineStart.UNDISPATCHED) {
        commandResults.first { it.commandId == commandId }
    }
    start()
    when (val result = waiting.await()) {
        is CallCommandResult.MediaJoined -> result.callId
        else -> {
            val cause = when (result) {
                is CallCommandResult.MediaJoinFailed -> result.cause
                is CallCommandResult.TransportFailure -> result.cause
                else -> null
            }
            throw CallCommandFailedException(result, cause)
        }
    }
}
