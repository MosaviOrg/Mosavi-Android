package io.mosavi.android.call.telecom

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.telecom.DisconnectCause
import android.telecom.VideoProfile
import androidx.core.telecom.CallAttributesCompat
import androidx.core.telecom.CallControlResult
import androidx.core.telecom.CallControlScope
import androidx.core.telecom.CallEndpointCompat
import androidx.core.telecom.CallsManager
import io.mosavi.android.call.callLog
import io.mosavi.android.call.media.AudioDeviceId
import io.mosavi.android.call.moduleLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * core-telecom implementation. Registers as self-managed and **does not set `EXTRA_LOG_SELF_MANAGED_CALLS`**,
 * so calls are never written to the system call log.
 *
 * Every Telecom call may fail on Chinese OEM ROMs; any failure degrades to "notification only",
 * leaving answer, decline, hang-up and resource cleanup unaffected.
 */
class TelecomGatewayImpl(
    private val context: Context,
    private val scope: CoroutineScope,
    private val notifications: CallNotifications,
    private val ringer: CallRinger,
    /** Answer tapped on the system incoming call UI: this command is dispatched whether `answer()` succeeds or not. */
    private val onAnswer: (String) -> Unit,
    /** Hang up/decline tapped on the system incoming call UI. */
    private val onHangUp: (String) -> Unit,
    /**
     * The system side changed the output endpoint (Bluetooth connected mid-call, user switched in the system UI).
     *
     * **Stream owns the actual routing**: if a Telecom change is not forwarded, the system thinks it is on Bluetooth while audio is still on the earpiece.
     * Only emitted once "the forced chance is used up", the incoming call is answered, no request is in flight, and Telecom has reached the selected device (see
     * endpointRequested, endpointRequestsInFlight, desiredEndpointReached); before that, values are Telecom's own defaults or stale values mid-switch,
     * not the user's intent.
     */
    private val onEndpointChanged: (String) -> Unit,
) : TelecomGateway {

    private val _state = MutableStateFlow(TelecomState())
    override val state: StateFlow<TelecomState> = _state.asStateFlow()

    /**
     * Reason for process-level degradation (`registerAppWithTelecom` failure). It happens only once while `callsManager` is lazy,
     * so the reason is stored here and written back into state on every register; otherwise once a new call clears degradedReason,
     * "this device has no Telecom at all" would never be reported again.
     */
    @Volatile
    private var managerFailure: String? = null

    private val callsManager: CallsManager? by lazy {
        runCatching {
            CallsManager(context).apply {
                registerAppWithTelecom(CallsManager.CAPABILITY_SUPPORTS_VIDEO_CALLING)
            }
        }.getOrElse {
            // Registration failed: the whole module enters "no-Telecom mode"; business commands still work
            managerFailure = "registerAppWithTelecom failed: ${it.message}"
            null
        }
    }

    @Volatile
    private var control: CallControlScope? = null

    @Volatile
    private var current: TelecomCallInfo? = null

    @Volatile
    private var endpoints: List<CallEndpointCompat> = emptyList()

    /**
     * The output endpoint selected by the business side. **Stream is the source of truth for routing**; Telecom only follows. When the call is activated
     * Telecom changes routing to its own default (speaker for self-managed video calls); without reconciling,
     * the icon stays on earpiece while audio comes from the speaker. Reconciled against it on every change of the endpoint list and current endpoint.
     */
    @Volatile
    private var desiredDeviceId: String? = null

    /**
     * A `requestEndpointChange` has already been sent once for the current desiredDeviceId.
     *
     * **Only overrides once**: the target is the single change Telecom makes to its own default when activating the call, which happens after we align and
     * only once. Later endpoint changes are the user switching in the system call UI/notification shade; that is the user's intent and must not be reverted,
     * or system-side routing selection would break entirely. Reset along with desiredDeviceId when the business side selects a device again.
     */
    @Volatile
    private var endpointRequested = false

    /**
     * Number of `requestEndpointChange` calls not yet returned. Mismatched endpoints Telecom reports meanwhile **are not the system side's intent**:
     * Pixel (Android 16+) takes ~600ms to switch routes, reporting the target endpoint and then the old one mid-way ("mCurrentRoute
     * differs from actual"); forwarding that to Stream as a system change would revert the device the user just tapped, or flip the default earpiece to speaker.
     * A counter rather than a boolean: with rapid taps an earlier return must not clear a later one. Not reset per call: each request decrements in finally.
     */
    private val endpointRequestsInFlight = AtomicInteger(0)

    /**
     * Telecom has **stably** reached the current desiredDeviceId: reported with no request in flight, or already on it when a request returned successfully.
     * Reports mid-request do not count (see endpointRequestsInFlight). Before reaching it, nothing it reports is the system side's intent:
     * Pixel reports SPEAKER while ringing/dialing, and again after our request is rejected (errorCode=1).
     * Cost: for a call whose request was rejected, system-side endpoint switches are no longer forwarded to Stream; peripheral changes rely on Stream's own system device callbacks.
     * Recomputed along with desiredDeviceId when the business side selects a device again.
     */
    @Volatile
    private var desiredEndpointReached = false

    /**
     * End of the post-activation settle window (elapsedRealtime); 0 means no window. Within the window, once all requests have landed, a speaker report while earpiece is selected
     * is always overridden, while other changes (peripherals, switching back to earpiece) count as the system side's intent: Honor callees, after our endpoint request completes,
     * report speaker 1-2 times within 0-540ms while real routing is still earpiece, just with a wrong reported value; by then the chance reopened after activation
     * has been used by rearm's own request, so counting overrides cannot catch them all.
     */
    @Volatile
    private var activationSettleUntil = 0L

    @Volatile
    private var answered = false

    @Volatile
    private var registration: Job? = null

    override fun register(call: TelecomCallInfo) {
        // Swallow duplicate registration of the same call: a repeated addCall is rejected by Telecom (same callId already registered), marking a
        // normal incoming call as degraded. CallEventSynchronizer upstream already blocks this; this is the last line of defense.
        if (current?.callId == call.callId && registration?.isActive == true) {
            callLog(call.callId).i("[telecom] register skipped: already registered")
            return
        }
        callLog(call.callId).i("[telecom] register incoming=${call.isIncoming} video=${call.isVideo}")
        // A different call: the previous one must really disconnect. Cancelling the addCall coroutine alone does not remove the platform-side call
        // (core-telecom 1.0.1 addCall has no teardown on cancellation); it would stay in Telecom as CONNECTING,
        // and every later outgoing call would be blocked by the system with "connecting another call"
        current?.let { disconnect(it.callId, TelecomDisconnectCause.LOCAL) }
        current = call
        answered = !call.isIncoming
        // Device selection is not inherited across calls, consistent with StreamGatewayImpl.join
        desiredDeviceId = null
        endpointRequested = false
        desiredEndpointReached = false
        activationSettleUntil = 0L
        // Notification and ringtone are presented before Telecom: if registration hangs or never calls back, the user still has an answer entry to tap
        notifications.show(call, ongoing = !call.isIncoming)
        // Incoming calls must ring immediately; outgoing ringback starts via startRingback once the foreground service is up.
        // Only **non-video** incoming ringtones follow foreground state between earpiece/speaker (see CallRinger.ringerDevice): video is held up
        // to watch the screen, so always speaker. Groups have no video by default (videoRequested = false in GroupCallVM), so they are in this tier too.
        if (call.isIncoming) {
            ringer.start(incoming = true, followsForeground = !call.isVideo)
        }
        _state.update {
            it.copy(
                registeredCallId = call.callId,
                isActive = false,
                // Degradation is **per call**: the previous call failing to register due to "carrier call in progress" does not mean this one will fail too.
                // Process-level degradation (no Telecom) is written back per call by managerFailure below, so it is not lost.
                degradedReason = null,
                isNotificationPermissionMissing = !notifications.canPost(),
            )
        }

        val manager = callsManager ?: run {
            degrade(managerFailure ?: "telecom unavailable")
            return
        }
        registration = scope.launch(Dispatchers.Main) {
            // The CallControl from this registration: finally only clears its own, otherwise a late teardown of the previous call would wipe the new call's control
            var mine: CallControlScope? = null
            try {
                manager.addCall(
                    callAttributes = call.toAttributes(),
                    onAnswer = { _ ->
                        answered = true
                        ringer.stop()
                        onAnswer(call.callId)
                    },
                    onDisconnect = { _ ->
                        cleanUp()
                        onHangUp(call.callId)
                    },
                    onSetActive = {},
                    onSetInactive = {},
                ) {
                    // This call was hung up/replaced before the platform returned CallControl (control was still null at disconnect):
                    // the platform-side call already exists, so disconnect it here, otherwise it stays in Telecom forever
                    if (current !== call) {
                        abandon(call.callId)
                        return@addCall
                    }
                    control = this
                    mine = this
                    // disconnect() on another thread may have just missed this assignment (it clears current first, then reads control):
                    // check again after assigning. Both sides write then read volatiles, so at least one sees the other; at worst each side sends
                    // disconnect once, and the second only returns Error
                    if (current !== call) {
                        control = null
                        abandon(call.callId)
                        return@addCall
                    }
                    // The startActivity in register runs before addCall and is always blocked in the background on Android 10+
                    // (a foreground service is not BAL-exempt; the process state only reaches FOREGROUND_SERVICE). Only once binding succeeds
                    // does the "service bound by the system" exemption apply; core-telecom on API<34 takes exactly this
                    // ConnectionService fallback path. A foreground launch already set the dedup flag, so this will not launch twice.
                    if (call.isIncoming) notifications.retryLaunchIfRinging(call.callId)
                    launch {
                        currentCallEndpoint.collect { endpoint ->
                            val deviceId = endpoint.toDeviceId()
                            // The ringtone follows the current output device: when switching to Bluetooth mid-call, ringback must not stay on the earpiece
                            ringer.setPreferredDevice(deviceId)
                            _state.update { it.copy(activeEndpointId = deviceId) }
                            when {
                                // Already the selected device; both sides agree
                                // A target endpoint reported mid-request does not count as reached: Pixel bounces back to the old endpoint right after
                                deviceId == desiredDeviceId -> {
                                    if (endpointRequestsInFlight.get() == 0) desiredEndpointReached = true
                                }
                                // The forced chance remains: override the change Telecom made to its own default when activating the call
                                !endpointRequested -> applyDesiredEndpoint()
                                // "Earpiece changed to speaker" reported within the post-activation settle window after all requests landed: override (see activationSettleUntil)
                                answered && endpointRequestsInFlight.get() == 0 &&
                                    desiredDeviceId == AudioDeviceId.EARPIECE &&
                                    deviceId == AudioDeviceId.SPEAKERPHONE &&
                                    SystemClock.elapsedRealtime() < activationSettleUntil -> {
                                    callLog(call.callId).i("[telecom] settle reclaim endpoint=$deviceId -> $desiredDeviceId")
                                    endpointRequested = false
                                    applyDesiredEndpoint()
                                }
                                // Incoming call unanswered (the ringing endpoint is set by Telecom for the ringtone), a request in flight, or not yet stably on
                                // the selected device (stale value after a rejected request): none of these are the system side's intent
                                !answered || endpointRequestsInFlight.get() > 0 || !desiredEndpointReached ->
                                    callLog(call.callId).i(
                                        "[telecom] ignore endpoint=$deviceId desired=$desiredDeviceId " +
                                            "answered=$answered inFlight=${endpointRequestsInFlight.get()}",
                                    )
                                // Once the chance is used, further changes are the system side's intent; hand them to Stream to change the real routing
                                else -> {
                                    callLog(call.callId).i("[telecom] system endpoint=$deviceId -> stream")
                                    onEndpointChanged(deviceId)
                                }
                            }
                        }
                    }
                    launch {
                        availableEndpoints.collect { available ->
                            endpoints = available
                            _state.update { it.copy(availableEndpointIds = available.map { e -> e.toDeviceId() }) }
                            // Endpoints are not fully enumerated during ringing, so the selected device could not be sent then; this is the moment we were waiting for
                            applyDesiredEndpoint()
                        }
                    }
                }
            } catch (e: CancellationException) {
                // addCall suspends until the call ends, and disconnect() cancels this coroutine on hang-up;
                // that is normal teardown, not degradation. Not swallowing it would record every hang-up as Telecom being unavailable.
                throw e
            } catch (e: Exception) {
                // CallException (carrier call in progress, a call already registered, timeout) or UnsupportedOperationException on old systems:
                // degrade to notification presentation, never decline locally just because registration failed. Failures of an abandoned call do not count; do not mark the new call as degraded
                if (current === call) degrade("addCall failed: ${e.message}")
            } finally {
                if (control === mine) control = null
            }
        }
    }

    override fun startRingback(callId: String) {
        val call = current?.takeIf { it.callId == callId } ?: return
        if (call.isIncoming) return
        callLog(callId).i("[telecom] ringback start")
        ringer.start(incoming = false)
    }

    override fun setActive(callId: String) {
        val call = current?.takeIf { it.callId == callId } ?: return
        ringer.stop()
        notifications.show(call, ongoing = true)
        val callControl = control ?: run {
            _state.update { it.copy(isActive = true) }
            return
        }
        scope.launch(Dispatchers.Main) {
            // While activating, Telecom changes routing to its own default (Honor callees switch to speaker after answering voice); endpoints reported meanwhile
            // are not the system side's intent, so count it in endpointRequestsInFlight like an endpoint request
            endpointRequestsInFlight.incrementAndGet()
            try {
                if (!answered) {
                    // Only reached after the business answer succeeded; if answer() fails, only tear down the system session without rolling back the business side
                    when (val result = callControl.answer(call.toAnswerType())) {
                        is CallControlResult.Success -> answered = true
                        is CallControlResult.Error -> {
                            callLog(callId).e("[telecom] answer failed: ${result.errorCode}")
                            disconnect(callId, TelecomDisconnectCause.ERROR)
                            return@launch
                        }
                    }
                }
                when (val result = callControl.setActive()) {
                    is CallControlResult.Success -> _state.update { it.copy(isActive = true) }
                    is CallControlResult.Error ->
                        callLog(callId).e("[telecom] setActive failed: ${result.errorCode}")
                }
            } finally {
                endpointRequestsInFlight.decrementAndGet()
            }
            rearmEndpointAfterActivation(call)
        }
    }

    /**
     * Gives the forced chance once more after activation. The callee joins the room first (Stream picks the device and setAudioEndpoint uses the forced chance on
     * the stale ringing endpoint) and then calls setActive, so the routing change Telecom makes on activation lands after the chance is used, is treated as the system side's
     * intent and forwarded to Stream, and the call goes to speaker on connect.
     *
     * Endpoints already reported during activation are aligned here to the current value; those reported within ACTIVATION_SETTLE_MS after activation are overridden by the collector's
     * settle window branch (requests sent from here use up the reopened chance, so the forced branch alone cannot catch Honor's late speaker report).
     * A chance that was never used is left as is; the reopened one is revoked after ACTIVATION_SETTLE_MS if already aligned and unused,
     * so "the first system endpoint switch gets reverted" is not carried through the whole call (unchanged from before on ROMs that do not reroute on activation).
     */
    private suspend fun rearmEndpointAfterActivation(call: TelecomCallInfo) {
        if (current !== call) return
        val desired = desiredDeviceId ?: return
        activationSettleUntil = SystemClock.elapsedRealtime() + ACTIVATION_SETTLE_MS
        if (!endpointRequested) return
        endpointRequested = false
        desiredEndpointReached = _state.value.activeEndpointId == desired
        applyDesiredEndpoint()
        // ponytail: fixed wait window; if Telecom reroutes later than this after activation, behavior falls back to what it was before this change
        delay(ACTIVATION_SETTLE_MS)
        if (current === call && desiredDeviceId == desired && _state.value.activeEndpointId == desired) {
            endpointRequested = true
        }
    }

    /**
     * **Claimed by callId**, consistent with startRingback / setActive: there is only one registration slot, and tearing down the wrong one removes the call the user
     * is currently on from the system (ringtone, notification and CallControl all gone).
     *
     * The wrong teardowns are of the kind "another call's teardown hits this one": while the device is in a call, another session expires
     * (onRingDeadlineReached in CallSessionCoordinator), another group call ends and sends END
     * (onDismissed), or a blocked incoming call gets answered (the busy branch of accept); none of them ever held the registration slot.
     *
     * **Still tears down when current is empty**: no call is in the registration slot then, so it only cleans up a ringtone and notification that may still linger
     * (addCall never succeeded on a degraded ROM, or a notification posted after cleanUp), harming nobody.
     * The check uses current rather than `state.registeredCallId`: the latter is also set when degraded, but with a null control,
     * and that call still needs its ringtone stopped and notification removed.
     *
     * A null [callId] is an unconditional teardown for global cleanup such as logout; it tears down whatever holds the slot (see the port doc).
     */
    override fun disconnect(callId: String?, cause: TelecomDisconnectCause) {
        val owner = current
        if (callId != null && owner != null && owner.callId != callId) {
            callLog(callId).i("[telecom] disconnect skipped: registered call is ${owner.callId}")
            return
        }
        callLog(callId).i("[telecom] disconnect cause=$cause registered=${control != null}")
        // Stopping the ringtone and removing the notification do not depend on Telecom: they must be cleaned up even if registration never succeeded
        cleanUp()
        // control is null: either degraded (addCall finished) or still waiting for the platform to return CallControl. The latter **must not be cancelled**:
        // cancelling does not withdraw an addCall already sent to Telecom; leave it to the current check in register to disconnect;
        // addCall has its own 5s timeout, so it will not hang forever
        val callControl = control ?: return
        control = null
        // Take this call's job first: the coroutine waits for the disconnect IPC to return, by which time registration may already be the redialed next call
        val job = registration
        registration = null
        scope.launch(Dispatchers.Main) {
            runCatching { callControl.disconnect(cause.toSystemCause()) }
                .onFailure { callLog(callId).e("[telecom] disconnect failed: ${it.message}") }
            job?.cancel()
        }
    }

    override fun setAudioEndpoint(deviceId: String) {
        // The ringtone must follow in no-Telecom mode too: routing is then handled by Stream via AudioManager,
        // with no endpoint flow to subscribe to, so the device can only be passed to the ringtone here
        ringer.setPreferredDevice(deviceId)
        desiredDeviceId = deviceId
        endpointRequested = false
        // When already on this endpoint the collector will not emit again, so record it here
        desiredEndpointReached = _state.value.activeEndpointId == deviceId
        applyDesiredEndpoint()
    }

    /**
     * Only forwards the user's choice to the ringtone. **Does not touch desiredDeviceId or request an endpoint**: actual routing is handled by Stream,
     * whose result later reaches setAudioEndpoint via the `mediaGateway.state` subscription; duplicate requests would only interrupt each other.
     */
    override fun setRingerUserDevice(deviceId: String) = ringer.setUserPreferredDevice(deviceId)

    override fun silenceRinger(): Boolean = ringer.silenceIncoming()

    /**
     * Writes the selected endpoint back to Telecom.
     *
     * Not sent in four cases: already on this endpoint (pointless), already overridden once this round (see endpointRequested),
     * the call failed to register, or the endpoint is not in the list yet (common during ringing). The latter two **do not schedule their own retry**: the next
     * `availableEndpoints` comes through again, so the flag is set only once actually sent.
     *
     * If Telecom rejects it after sending (`CallControlResult.Error`) **there is no retry either**: such rejections are persistent
     * (endpoint unavailable, call state disallows it), so just log it and treat the chance as used.
     */
    private fun applyDesiredEndpoint() {
        val deviceId = desiredDeviceId ?: return
        if (_state.value.activeEndpointId == deviceId) return
        if (endpointRequested) return
        val callControl = control ?: return
        val endpoint = endpoints.firstOrNull { it.toDeviceId() == deviceId } ?: return
        endpointRequested = true
        // Count it before launching the coroutine: callbacks for the old endpoint mid-switch may run before this coroutine
        endpointRequestsInFlight.incrementAndGet()
        scope.launch(Dispatchers.Main) {
            try {
                // Failures are only logged: Stream is the source of truth for routing, so the system endpoint lagging behind does not affect the device actually playing
                when (val result = callControl.requestEndpointChange(endpoint)) {
                    is CallControlResult.Success -> {
                        callLog(current?.callId).i("[telecom] endpoint change to $deviceId done")
                        // If the target endpoint was reported mid-request, the collector will not emit again, so record it here
                        if (desiredDeviceId == deviceId && _state.value.activeEndpointId == deviceId) {
                            desiredEndpointReached = true
                        }
                    }
                    is CallControlResult.Error -> callLog(current?.callId)
                        .e("[telecom] endpoint change to $deviceId rejected: ${result.errorCode}")
                }
            } finally {
                endpointRequestsInFlight.decrementAndGet()
            }
        }
    }

    /** A call established on the platform side but abandoned by the business side: disconnect it, otherwise it stays in Telecom as CONNECTING forever. */
    private fun CallControlScope.abandon(callId: String) {
        callLog(callId).i("[telecom] call abandoned before ready, disconnecting")
        launch {
            val result = this@abandon.disconnect(DisconnectCause(DisconnectCause.LOCAL))
            if (result is CallControlResult.Error) {
                callLog(callId).e("[telecom] abandoned call disconnect failed: ${result.errorCode}")
            }
        }
    }

    private fun cleanUp() {
        ringer.stop()
        notifications.cancel()
        current = null
        answered = false
        endpoints = emptyList()
        desiredDeviceId = null
        endpointRequested = false
        desiredEndpointReached = false
        activationSettleUntil = 0L
        _state.update {
            it.copy(
                registeredCallId = null,
                isActive = false,
                availableEndpointIds = emptyList(),
                activeEndpointId = null,
            )
        }
    }

    private fun degrade(reason: String) {
        moduleLog.e("[telecom] degraded: $reason")
        _state.update { it.copy(degradedReason = reason) }
    }

    private fun TelecomCallInfo.toAttributes() = CallAttributesCompat(
        displayName = displayName,
        address = Uri.fromParts("tel", address, null),
        direction = if (isIncoming) {
            CallAttributesCompat.DIRECTION_INCOMING
        } else {
            CallAttributesCompat.DIRECTION_OUTGOING
        },
        callType = toCallType(),
    )

    private fun TelecomCallInfo.toCallType() = if (isVideo) {
        CallAttributesCompat.CALL_TYPE_VIDEO_CALL
    } else {
        CallAttributesCompat.CALL_TYPE_AUDIO_CALL
    }

    /**
     * core-telecom 1.0.1 on API<34 (the ConnectionService fallback path) passes answer's argument straight into
     * `Connection.setVideoState`: CALL_TYPE_AUDIO_CALL = 1 happens to be `VideoProfile.STATE_TX_ENABLED`,
     * so Telecom treats it as a video call and switches to speaker on answer (observed on Sony Android 10). The fallback path passes the VideoProfile value directly,
     * using the same check as the library's `hasPlatformV2Apis`
     */
    private fun TelecomCallInfo.toAnswerType() = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> toCallType()
        isVideo -> VideoProfile.STATE_BIDIRECTIONAL
        else -> VideoProfile.STATE_AUDIO_ONLY
    }
}

/** Window to wait for Telecom to reroute after activation. A Pixel route switch takes about 600ms (see endpointRequestsInFlight), with ample margin. */
private const val ACTIVATION_SETTLE_MS = 2_000L

private fun TelecomDisconnectCause.toSystemCause() = DisconnectCause(
    when (this) {
        TelecomDisconnectCause.LOCAL -> DisconnectCause.LOCAL
        TelecomDisconnectCause.REMOTE -> DisconnectCause.REMOTE
        TelecomDisconnectCause.MISSED -> DisconnectCause.MISSED
        TelecomDisconnectCause.ANSWERED_ELSEWHERE -> DisconnectCause.ANSWERED_ELSEWHERE
        TelecomDisconnectCause.BUSY -> DisconnectCause.BUSY
        TelecomDisconnectCause.ERROR -> DisconnectCause.ERROR
    },
)

private fun CallEndpointCompat.toDeviceId(): String = when (type) {
    CallEndpointCompat.TYPE_SPEAKER -> AudioDeviceId.SPEAKERPHONE
    CallEndpointCompat.TYPE_BLUETOOTH -> AudioDeviceId.BLUETOOTH
    CallEndpointCompat.TYPE_WIRED_HEADSET -> AudioDeviceId.WIRED
    else -> AudioDeviceId.EARPIECE
}
