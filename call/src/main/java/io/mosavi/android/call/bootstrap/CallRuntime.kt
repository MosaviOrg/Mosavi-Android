package io.mosavi.android.call.bootstrap

import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.call.data.CallRepository
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.CallSessionCoordinator
import io.mosavi.android.call.domain.CallSessionStore
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.call.media.StreamGatewayImpl
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.sync.CallEventSynchronizer
import io.mosavi.android.call.telecom.CallNotifications
import io.mosavi.android.call.telecom.CallRinger
import io.mosavi.android.call.telecom.TelecomGatewayImpl
import io.mosavi.android.sdk.MossSDK
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/**
 * Process-level assembly point that fills in dependencies. Notification actions, Telecom callbacks and screens all get the coordinator here,
 * constructed on demand when the process has just been started.
 *
 * Commands run on this scope (process-level) and are not cancelled when any component is destroyed.
 */
object CallRuntime {

    /**
     * Call events get a dedicated thread, **not shared with Dispatchers.Default/IO**: on cold start those pools are saturated by relay
     * initialization (reconnects, history sync, DB queries over hundreds of rows) and incoming call events queue at the end. In practice they ran
     * 6s after the push arrived, and the banner was 6s late too. Event consumption must be fully serialized anyway (see CallEventSynchronizer's
     * eventLock), so a single thread fits; the cost is that a blocking query on it delays later events, which have to queue anyway.
     */
    private val callDispatcher = Executors.newSingleThreadExecutor { r ->
        // Incoming calls are a real-time path and shouldn't share priority with background batch work when competing for CPU on cold start
        Thread(r, "moss-call").apply { priority = Thread.MAX_PRIORITY }
    }.asCoroutineDispatcher()

    /**
     * Commands run here, process-level, not cancelled when any component is destroyed.
     *
     * `SupervisorJob` only isolates sibling coroutines and doesn't swallow exceptions, so it needs its own handler: the call pipeline relies heavily on
     * third-party callbacks (Telecom, Stream, push parsing), and an uncaught exception anywhere would crash the whole app.
     */
    val scope = CoroutineScope(
        SupervisorJob() + callDispatcher +
            CoroutineExceptionHandler { _, e -> moduleLog.e("[cmd] uncaught in call scope", e) },
    )

    private val context by lazy { MossSDK.getContext() }

    private val store by lazy { CallSessionStore() }

    private val foreground by lazy { CallForegroundServiceController(context) }

    private val api by lazy { CallRepository() }

    val notifications by lazy { CallNotifications(context) }

    val mediaGateway by lazy { StreamGatewayImpl(context) }

    val telecom by lazy {
        TelecomGatewayImpl(
            context = context,
            scope = scope,
            notifications = notifications,
            ringer = CallRinger(context),
            onAnswer = { callId -> coordinator.accept(callId) },
            onHangUp = { callId -> coordinator.hangUp(callId) },
            onEndpointChanged = { deviceId -> coordinator.onSystemAudioEndpointChanged(deviceId) },
        )
    }

    val coordinator: CallSessionCoordinator by lazy {
        CallSessionCoordinator(
            scope, api, store, mediaGateway, telecom, foreground,
            selfPubkey = { UserManager.getCurrentUserProfile()?.pubkey },
        )
    }

    /** Downstream event convergence, shared by WS and FCM. */
    val synchronizer by lazy { CallEventSynchronizer(scope, api, store, coordinator) }

    /**
     * Read-only projection of the session table, for chat list badges and detail banners (see
     * [io.mosavi.android.call.ConversationCallServiceImpl]).
     *
     * Deliberately only the store, not the coordinator: banners subscribe on cold start, while the coordinator would also construct
     * the Stream and Telecom gateways, a cost that should only be paid when a call actually happens.
     */
    internal val sessions get() = store.sessions

    /** Permission scope depends on the session's chatType and is_video; the host reads a local session for it. */
    internal fun session(callId: String) = store[callId]

    /** Used by the dial gate; see Map.isBusy for the criteria. joiningGroupId is the group this route is joining. */
    internal fun isBusy(joiningGroupId: String?): Boolean = sessions.value.isBusy(joiningGroupId)

    init {
        // The session table is the sole source of truth for "in a call"; disable checks throughout the host (MossSDK.hasCallingRoom) are injected from here,
        // since the sdk shouldn't know about the call state machine. Incoming ringing and dialing both count as in a call, same criteria as the dial gate.
        scope.launch {
            store.sessions
                .map { it.isBusy(joiningGroupId = null) }
                .distinctUntilChanged()
                .collect { MossSDK.inCall = it }
        }
    }
}

/**
 * Busy if in a call, dialing, or an incoming call is ringing.
 *
 * A 1v1 session concerns this device as long as it's in the table (deleted on terminal state); the group table also holds banner states, so only local media occupancy or the user's own invite deadline counts.
 * Blocked incoming calls (arriving while already in a call) also stay in the table until the ring deadline and count as busy meanwhile. This is intentional.
 *
 * [joiningGroupId] is the group being joined: tapping its banner while ringing for its invite is answering that call, not calling someone else.
 */
internal fun Map<String, CallSession>.isBusy(joiningGroupId: String?): Boolean = values.any {
    when (it) {
        is CallSession.OneToOne -> true
        is CallSession.Group -> it.mediaPhase != MediaPhase.NONE ||
            (it.inviteDeadlineAt != null && (it.groupId ?: it.conversationId) != joiningGroupId)
    }
}
