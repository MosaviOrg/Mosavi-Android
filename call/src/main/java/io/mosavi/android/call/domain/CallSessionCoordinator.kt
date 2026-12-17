package io.mosavi.android.call.domain

import android.os.SystemClock
import androidx.annotation.StringRes
import io.mosavi.android.call.R
import io.mosavi.android.call.callLog
import io.mosavi.android.call.data.CallApi
import io.mosavi.android.call.media.CallMediaGateway
import io.mosavi.android.call.model.res.CallCredentials
import io.mosavi.android.call.model.res.InviteOutcome
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.sync.groupCallNotJoinedHintId
import io.mosavi.android.call.telecom.TelecomCallInfo
import io.mosavi.android.call.telecom.TelecomDisconnectCause
import io.mosavi.android.call.telecom.TelecomGateway
import io.mosavi.android.call.util.failureDialog
import io.mosavi.android.call.util.toastApiFailure
import io.mosavi.android.call.util.toastCall
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeoutException

/**
 * The single process-wide command entry point. Answer, decline, hang up, group join/leave, notification actions, Telecom callbacks,
 * timeouts and UI taps must all go through it.
 *
 * Commands are all non-suspending fire-and-forget; the returned [CallCommandId] is only for correlating commandResults.
 * Execution runs in its own scope (process-wide, not `lifecycleScope`): the screen closes as soon as the user hangs up,
 * so a `POST /end` tied to the screen's scope would be cancelled while the server stays `CONNECTED`.
 *
 * The foreground service and permission gate are wired in later; the hook points are marked in each command below.
 */
class CallSessionCoordinator(
    private val scope: CoroutineScope,
    private val api: CallApi,
    private val store: CallSessionStore,
    private val mediaGateway: CallMediaGateway,
    private val telecom: TelecomGateway,
    private val foreground: CallForegroundController,
    /**
     * The pubkey of the signed-in user. Only used to remove ourselves from the member list in banner state (see toBanner);
     * the domain layer doesn't know UserManager, so it is injected at assembly.
     */
    private val selfPubkey: () -> String? = { null },
    /** Toast sink. Defaults to the module's shared toastCall; injectable only so tests can see what was shown. */
    private val toast: (String) -> Unit = ::toastCall,
    /** Local threshold for "nobody joined after creation" in group voice calls; injectable only so tests don't have to actually wait. */
    private val groupNoJoinTimeoutMillis: Long = GROUP_NO_JOIN_TIMEOUT_MILLIS,
) {

    val sessions: StateFlow<Map<String, CallSession>> = store.sessions

    private val _commandResults = MutableSharedFlow<CallCommandResult>(extraBufferCapacity = 16)
    val commandResults: SharedFlow<CallCommandResult> = _commandResults.asSharedFlow()

    private val _endedCalls = MutableStateFlow<Map<String, CallEndReason>>(emptyMap())

    /**
     * Recently ended sessions and their reasons, used by the failure screens; only the latest [ENDED_CALLS_KEPT] are kept.
     *
     * A terminal state deletes the session, leaving the screen nothing to read once it's gone; so the reason is recorded **before the session is deleted**,
     * and the screen reads its **current value** when it sees "the session is gone", by which time the reason is guaranteed to be there. Don't take the copy from combine:
     * combine collects each source separately, so that copy may lag one tick behind sessions.
     * StateFlow rather than SharedFlow: a screen that subscribes after the session ended (cold start from a notification) can still read it.
     */
    val endedCalls: StateFlow<Map<String, CallEndReason>> = _endedCalls.asStateFlow()

    private val _dialogs = MutableSharedFlow<CallDialog>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * Prompts the user must dismiss with "Got it" (version compatibility), collected and shown by the group call screen.
     * No replay: only meaningful while the screen is open; if it isn't, nothing is shown, since the user couldn't tell which invite it was about anyway.
     */
    val dialogs: SharedFlow<CallDialog> = _dialogs.asSharedFlow()

    /** Timers for "nobody joined after creation" in group voice calls, one per session. */
    private val groupAloneTimers = mutableMapOf<String, Job>()

    private val lock = Any()

    /** The callId currently holding the media session. There is always at most 1 media session. */
    private var mediaCallId: String? = null

    /** In-flight commands; commands of the same kind on the same callId are merged, without relying on UI debouncing. */
    private val inFlight = mutableSetOf<String>()

    /** Sessions that already sent `/end`: repeated hang-ups send it only once. */
    private val endRequested = mutableMapOf<String, CallCommandId>()

    /**
     * In-flight command -> the callId it targets (null for outgoing commands until the server creates the session). Key presence means
     * "the command is still in flight": abort uses it to tell whether anything is left to abandon; hangUp uses it to find commands still joining this call.
     */
    private val commandCalls = mutableMapOf<CallCommandId, String?>()

    /** Commands abandoned by their initiator (see abort). Cleared from commandCalls together with the command, so they don't pile up. */
    private val abortedCommands = mutableSetOf<CallCommandId>()

    /** Local fallback timers that stop ringing, one per session. */
    private val ringTimers = mutableMapOf<String, Job>()

    /**
     * The callId currently holding the ringing FGS. **Its lifetime is tracked here, not derived from the session shape in the store**:
     * deriving it depends on the ring deadline, which can't be evaluated before the clock is synced; if a server event is lost once more,
     * nobody would ever stop this FGS, and the user would see a call notification that can't be dismissed.
     */
    private var ringingForegroundCallId: String? = null

    /** Local hard timeout for the ringing FGS, read and written under lock together with ringingForegroundCallId; see startRingingForeground. */
    private var ringingForegroundTimer: Job? = null

    /** Sessions already passed to setActive, to avoid calling it again when remote tracks change. */
    private var activatedCallId: String? = null

    /**
     * Whether a remote participant has **ever been seen** in this session. At the moment of joining, `participants()` may still be empty
     * (`participant-joined` arrives later), so "not seen yet" must not be confused with "seen and then left".
     *
     * Groups track it too (they also stop ringback on the first remote), but only 1v1 uses it to decide leaving; an empty group room stays open.
     */
    private var remoteSeenCallId: String? = null

    init {
        // Stream is the source of truth for the local media phase: sync it into session state for hangUp routing and debugging
        scope.launch {
            /**
             * The call that actually appeared in Stream. **Leaving can only be judged from this**: the media state **before** joining
             * (the one after the incoming screen's prepare) looks exactly like the state **after** leaving
             * (`phase = NONE`, `callId = null`), so the state alone can't tell them apart. The join command puts the session first
             * and records mediaCallId afterwards, so if that stale NONE is consumed one tick late it would be taken as leaving: the session would drop back to
             * NONE, the screen would conclude "already left", and it would close itself right as the call connects.
             */
            var seenInRoom: String? = null
            // Show the prompt only once per join, not again on screen recreation, participant or video track changes.
            var connectedToastCallId: String? = null
            mediaGateway.state.collect { media ->
                if (media.phase != MediaPhase.JOINED) connectedToastCallId = null
                val callId = synchronized(lock) { mediaCallId } ?: return@collect
                if (media.phase == MediaPhase.NONE) {
                    // This call never appeared in Stream: this is stale pre-join state, not leaving
                    if (seenInRoom != callId) return@collect
                    seenInRoom = null
                    // The SDK has left the room; local cleanup no longer waits for the business network to recover.
                    val (endedByUser, droppedBeforeConnect) = synchronized(lock) {
                        mediaCallId = null
                        val ended = callId in endRequested
                        // For a 1v1 caller, "connected" means a remote has been seen (onRemotesChanged sets activatedCallId)
                        ended to (store[callId] is CallSession.OneToOne && activatedCallId != callId)
                    }
                    // Kicked from the room before a 1v1 connected (signaling timeout, SFU rejection): the server still has this call RINGING, but locally
                    // there is no media, and waiting for the 45s ring timeout just leaves the user staring at "Calling". End it as a media failure: send /end best-effort,
                    // then finish with ERROR so the screen shows the failure page.
                    // When the end reason is already known, don't send another /end; leaving after connecting doesn't infer the server's terminal state either.
                    val reason = endedCalls.value[callId]
                    if (!endedByUser && reason == null && droppedBeforeConnect) {
                        callLog(callId).e("[sdk] media dropped before connect, ending call")
                        hangUp(callId, reason = CallEndReason.ERROR)
                    } else if (!endedByUser && reason == null) {
                        telecom.disconnect(callId, TelecomDisconnectCause.REMOTE)
                    }
                    callLog(callId).i("[sdk] left room, cleaning up local call")
                    // Re-read: the hangUp(ERROR) above just wrote the reason, and finish needs to carry it
                    finish(callId, endedCalls.value[callId], keepAsBanner = store[callId].keepsBanner())
                } else {
                    seenInRoom = media.callId
                    store.update(callId) { it.withMediaPhase(media.phase) }
                    val ending = synchronized(lock) { callId in endRequested }
                    if (media.callId == callId && media.phase == MediaPhase.JOINED &&
                        media.remotes.isNotEmpty() && connectedToastCallId != callId && !ending
                    ) {
                        connectedToastCallId = callId
                        toast(getStr(R.string.call_connected_toast))
                    }
                    onRemotesChanged(callId, media.remotes.isNotEmpty())
                }
            }
        }
        // Stream is also the source of truth for routing, and the Telecom endpoint follows it. **The device auto-selected on join must be synced
        // too**, not just when the user taps the button: activating a call in Telecom (setActive/answer) changes the route to its own default
        // (group calls are always registered as video, so that default is the speaker), leaving the icon on earpiece while sound comes from the speaker.
        //
        // **Resend for every registered call**: telecom.register clears its selected device, and incoming calls
        // prepare before register, with the device often the same as the previous call (EARPIECE -> EARPIECE), so relying on device changes
        // alone would never send it again. Then nothing would take it back when Telecom switches to the speaker on answer (observed on MIUI).
        // Don't send when the registration is cleared (hang-up cleanup): that would write back the selection cleanUp just cleared, carrying it into idle.
        //
        // Two separate subscriptions, each reading the other's `.value`, instead of combine: we want "the device value at the moment of registration",
        // and `.value` gives the latest value directly, independent of the order combine collects the two sources.
        scope.launch {
            mediaGateway.state
                .map { it.activeAudioDeviceId }
                .distinctUntilChanged()
                .collect { deviceId ->
                    if (telecom.state.value.registeredCallId != null) deviceId?.let(telecom::setAudioEndpoint)
                }
        }
        scope.launch {
            telecom.state
                .map { it.registeredCallId }
                .distinctUntilChanged()
                .collect { registered ->
                    if (registered != null) mediaGateway.state.value.activeAudioDeviceId?.let(telecom::setAudioEndpoint)
                }
        }
    }

    /**
     * "In call" is driven by **Stream `participant.joined`**, not by the server's `ANSWERED / CONNECTED`
     *: Stream events arrive in-process in real time, while the server view is derived from the same events and is always later.
     *
     * Until then the caller stays on "Calling": ringback must keep playing until someone actually joins, so `setActive` (which stops ringing)
     * can't be called when we join locally. Same for a group caller, except that an empty room doesn't end the call for it (see below).
     */
    private fun onRemotesChanged(callId: String, hasRemote: Boolean) {
        val session = store[callId] ?: return
        if (!hasRemote) {
            // Groups follow a meeting-room model: the room stays when someone leaves; leaving only applies to 1v1
            if (session.chatType == ChatType.ONE_TO_ONE) onOneToOneRoomEmptied(callId)
            return
        }
        // Once any member has joined, "nobody joined after creation" no longer holds; cancel the timer permanently and never restart it
        cancelGroupAloneTimer(callId)
        val alreadyActive = synchronized(lock) {
            remoteSeenCallId = callId
            if (activatedCallId == callId) true else { activatedCallId = callId; false }
        }
        if (alreadyActive) return
        callLog(callId).i("[sdk] remote joined, call is connected")
        telecom.setActive(callId)
    }

    /**
     * Only we remain in a 1v1 room: the peer either hung up or was removed by the SFU after a disconnect timeout (Stream removes after 30s by default);
     * either way there's nothing to continue, so stop capture and leave.
     *
     * **This is only a media action, not a terminal verdict.** The client can't tell "hung up" from "dropped": `participant-left` looks
     * the same in both cases. The server can: it knows whether it received `/end` before, and rules `hangup` or `network` accordingly.
     * So no HTTP here; after leaving, clean up the local session and screen, and the call outcome still awaits the server's verdict.
     */
    private fun onOneToOneRoomEmptied(callId: String) {
        // A peer that never joined doesn't mean "the room is empty": for the caller that's still calling, and for the callee it just joined
        // with participant-joined still on its way; leaving in either case would be a false kill
        if (synchronized(lock) { remoteSeenCallId } != callId) return
        callLog(callId).i("[sdk] remote left, leaving empty 1v1 room")
        synchronized(lock) { remoteSeenCallId = null }
        mediaGateway.stopCapture(callId)
        mediaGateway.leave(callId)
    }

    /** [videoRequested] is only the user's intent; the actual is_video follows the server response. */
    fun startOneToOne(
        conversationId: String,
        videoRequested: Boolean,
        /** The peer name shown in the system incoming call UI and notification; for display only. */
        displayName: String = "",
        commandId: CallCommandId = newCommandId(),
    ): CallCommandId {
        moduleLog.i("[cmd] startOneToOne commandId=$commandId video=$videoRequested")
        val key = "$KEY_START$conversationId"
        if (!claimStart(commandId, key)) return commandId
        launchCommand(commandId, null, key) {
            mediaGateway.prepare(commandId, videoRequested, isGroup = false)
            try {
                joinMedia(
                    commandId,
                    api.createOneToOne(conversationId, videoRequested).first(),
                    isOutgoing = true,
                    displayName = displayName,
                )
            } finally {
                // Failures/abandonment before joining must also stop the preview; after joining, ownership has moved to the callId, so this command doesn't affect capture.
                mediaGateway.stopCapture(commandId)
            }
        }
        return commandId
    }

    /**
     * [invitees] is only sent with the create request; when an existing call is hit the server invites them anyway, and `/invite` isn't resent after joining.
     * If there is already a local, not-yet-joined session for this group (joining from the banner), use `/accept` instead of `POST /calls`: join only this call,
     * without creating a room or inviting anyone; if the call has already ended the server rejects it and the screen shows the API `msg` as usual.
     */
    fun startOrJoinGroup(
        conversationId: String,
        videoRequested: Boolean,
        invitees: List<String>,
        displayName: String = "",
        commandId: CallCommandId = newCommandId(),
    ): CallCommandId {
        moduleLog.i(
            "[cmd] startOrJoinGroup commandId=$commandId video=$videoRequested" +
                " invitees=${invitees.size}",
        )
        val key = "$KEY_START$conversationId"
        if (!claimStart(commandId, key)) return commandId
        launchCommand(commandId, null, key) {
            // A local session for this group that we haven't joined = joining from the banner/panel dialog. If call.end was missed, it's a leftover:
            // a direct POST /calls would make the server create a new call and ring everyone in invitees again.
            // So use /accept by callId: join only this call; if it already ended it gets rejected, without creating a room or inviting anyone
            val stale = store.sessions.value.values.groupCallsOf(conversationId)
                .firstOrNull { it.mediaPhase == MediaPhase.NONE }
            val credentials = if (stale != null) {
                api.accept(stale.callId, stale.conversationId).first()
            } else {
                api.createOrJoinGroup(conversationId, videoRequested, invitees).first().also {
                    // Report "who couldn't be invited" before join: joining takes a second or two, and waiting for it would be too late.
                    // For the group entry point, conversationId is the groupId
                    if (invitees.isNotEmpty()) {
                        promptUninvited(
                            conversationId,
                            invitees,
                            InviteOutcome(it.busyMembers.orEmpty(), it.incompatibleMembers),
                        )
                    }
                }
            }
            joinMedia(commandId, credentials, isOutgoing = true, displayName = displayName)
        }
        return commandId
    }

    /** Answer / join. 1v1 uses `/accept`, groups use `/join`; the caller doesn't choose the route. */
    fun accept(callId: String, commandId: CallCommandId = newCommandId()): CallCommandId {
        val log = callLog(callId)
        val session = store[callId] ?: run {
            // When dispatched from a notification action after the process was killed, CallCommandHost rebuilds the session state first
            log.e("[cmd] accept on unknown call commandId=$commandId")
            emit(
                CallCommandResult.TransportFailure(
                    commandId,
                    callId,
                    IllegalStateException("accept on unknown call"),
                ),
            )
            return commandId
        }
        log.i(
            "[cmd] accept commandId=$commandId type=${session.chatType}" +
                " state=${session.state} v=${session.stateVersion} media=${session.mediaPhase}",
        )
        // The user has made a choice, so the local ring-stop fallback is pointless; the actual ring stop is in telecom.setActive / disconnect
        cancelRingTimer(callId)
        val key = "$KEY_ACCEPT$callId"
        synchronized(lock) {
            val current = mediaCallId
            if (current != null && current != callId) {
                // Don't silently replace the current session. This system call must be wrapped up too: a dangling Telecom session would hold
                // the only registration slot, and no later incoming call would reach the system call UI
                telecom.disconnect(callId, TelecomDisconnectCause.BUSY)
                emit(CallCommandResult.BusyWithAnotherCall(commandId, callId))
                return commandId
            }
            if (!inFlight.add(key)) {
                emit(CallCommandResult.BusyWithAnotherCall(commandId, callId))
                return commandId
            }
        }
        // CallCommandHost has already passed the permission gate; this only ensures "the FGS is up before the HTTP is dispatched"
        if (!foreground.start(callId, session.isVideo)) {
            log.e("[cmd] accept aborted: foreground service unavailable")
            telecom.disconnect(callId, TelecomDisconnectCause.ERROR)
            release(key)
            emit(CallCommandResult.ForegroundServiceUnavailable(commandId, callId))
            return commandId
        }
        // The FGS is now the in-call one (same service instance, type changed), so hand over the ringing bookkeeping here;
        // otherwise stopForegroundIfIdle would forever think "still ringing" and never stop.
        // Don't call stopRingingForeground: the FGS has to keep running for the media session
        releaseRingingForeground(callId)
        launchCommand(commandId, callId, key) {
            // 1v1 answer and group join are the same endpoint; the server dispatches by chatType (`POST /calls/{id}/accept`)
            joinMedia(commandId, api.accept(callId, session.conversationId).first())
        }
        return commandId
    }

    /**
     * Hang up / decline / leave. Two steps: first stop capture and finish local cleanup (instant, no network), then send HTTP per route.
     *
     * Every path sends `/end` and **ignores the result**: either way we leave immediately and close the local session.
     * For groups, `/end` means "I'm leaving": the server doesn't delete the room for it, the room remains for other members.
     *
     * [reason] only affects presentation (see endedCalls): a user tap is LOCAL; the two paths where the coordinator ends the call for the user
     * (kicked from the room before connecting, group voice timing out with nobody joining) carry their own reasons, which the screen uses to close or show the failure page.
     */
    fun hangUp(
        callId: String,
        commandId: CallCommandId = newCommandId(),
        reason: CallEndReason = CallEndReason.LOCAL,
    ): CallCommandId {
        val log = callLog(callId)
        val session = store[callId] ?: run {
            // The session was already deleted by a downstream event, but the presentation may not be fully cleaned up: the user tapped exactly that lingering notification,
            // and this is the last chance to fix it. Don't send `/end`: the server has already ended this call.
            //
            // Two cleanup paths split the work, and either may be "the half that's left":
            // - If `onDismissed` already ran, cleanUp() inside its telecom.disconnect removed the regular notification and
            //   cleared registeredCallId, so only the FGS notification can still be showing (not governed by notify/cancel),
            //   handled by stopRingingForeground; the guard below being false is exactly this case, not a broken fix.
            // - If the session was deleted by another path while the system call is still up, registeredCallId is still this call, and disconnect fills the gap.
            //
            // All three claim by callId, so another ongoing call won't be hit: an old notification's action carries the old callId,
            // and telecom.disconnect itself doesn't check callId, so registeredCallId must be confirmed first;
            // the ring timer and ringing FGS bookkeeping are keyed by callId anyway.
            cancelRingTimer(callId)
            val ownsTelecom = telecom.state.value.registeredCallId == callId
            if (ownsTelecom) telecom.disconnect(callId, TelecomDisconnectCause.LOCAL)
            stopRingingForeground(callId)
            log.i("[cmd] hangUp on dismissed call commandId=$commandId telecom=$ownsTelecom")
            return commandId
        }
        val joined = synchronized(lock) { mediaCallId == callId }
        log.i(
            "[cmd] hangUp commandId=$commandId type=${session.chatType}" +
                " state=${session.state} v=${session.stateVersion} joined=$joined",
        )
        // At the moment of the tap, stop mic/camera capture, stop ringtone and notifications, and end the system call, all without waiting for the network
        if (joined) mediaGateway.stopCapture(callId)
        telecom.disconnect(callId, TelecomDisconnectCause.LOCAL)
        // The ringing FGS is also "presentation" and is wrapped up here too: deferring it until /end returns would leave the FGS notification
        // showing after declining (FGS notifications aren't governed by notify/cancel; the system forces them visible), and on a weak network the user could tap it to answer.
        // **Must come before the endRequested dedup**: a repeated hang-up returns early there, so doing it afterwards would miss it
        stopRingingForeground(callId)

        synchronized(lock) {
            if (callId in endRequested) return commandId
            endRequested[callId] = commandId
            // This call still has a join command on its way (answer's /accept hasn't returned, or join hasn't returned): mark it abandoned too.
            // The leave() below only covers the already-joined case; unmarked, an /accept returning after the hang-up would still join,
            // leaving a call with no UI; once marked, joinMediaOrThrow cleans it up the same way as abort
            commandCalls.forEach { (id, target) -> if (target == callId) abortedCommands.add(id) }
        }
        // Record the reason here rather than in finish after the /end round trip: the leave() below changes the media state first,
        // and the group screen's close check looks exactly at the media state, so the reason must be readable on that tick (finish writing it again is idempotent)
        recordEnded(callId, reason)
        scope.launch {
            try {
                api.end(callId).first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Don't retry on failure: capture has stopped and the user has left, so retrying gains nothing. But tell the user:
                // the server didn't record this hang-up, the peer is still ringing and the group banner is still up, so the user needs to know they didn't really hang up
                log.e("[api] end failed", e)
                e.toastApiFailure()
            }
            // Converge here on success or failure, without waiting for the server to delete the room and kick us: once /end has returned the server has recorded the hang-up,
            // a later participant.left is still judged as hangup, and "deleting the room always kicks the local device" is a dependency the client can't guarantee.
            //
            // Leave only this call: during the /end round trip we may have been kicked and picked up the next call,
            // and ownership is checked by callId in CallMediaGateway (only one call is in a room per process at a time).
            // If the SDK already cleaned up after leaving, the old request must not leave the same group room that was rejoined afterwards.
            if (synchronized(lock) { endRequested[callId] != commandId }) return@launch
            if (joined) mediaGateway.leave(callId)
            // Whether to keep the banner must be judged from the session **at this moment**: the server may have pushed a terminal state during the /end round trip
            if (synchronized(lock) { endRequested[callId] == commandId }) {
                finish(callId, reason, keepAsBanner = store[callId].keepsBanner())
            }
        }
        return commandId
    }

    /**
     * The initiator abandoned this command (route cancelled, screen exited before connecting).
     *
     * **This is not "cancel the command"**: the command may already have created the session on the server, and dropping it midway would leave a call with no UI
     * (mic capturing, FGS running, peer ringing). So this only marks it abandoned: if the session already exists, hang up immediately;
     * if not, joinMediaOrThrow cleans it up the same way the moment it is created.
     *
     * Only for start and answer commands: commandCalls records the call the command targets, so calling it for commands attached to an existing call
     * such as re-inviting would hang up the whole call.
     */
    fun abort(commandId: CallCommandId) {
        val callId = synchronized(lock) {
            // The command has already finished: nothing to abandon, and don't leave the commandId in the set forever
            if (commandId !in commandCalls) return
            abortedCommands.add(commandId)
            commandCalls[commandId]
        }
        mediaGateway.stopCapture(commandId)
        if (callId == null) return
        callLog(callId).i("[cmd] abort commandId=$commandId")
        hangUp(callId)
    }

    /**
     * Incoming call landing: write the local session and present the system call UI + notification + ringtone.
     *
     * Called by the sync layer when `IncomingCall` / `IncomingGroupCall` arrives. **Expiry is decided there using the corrected
     * clock** (when the offset is unknown, treat it as not expired and ring first); no time checks are done here.
     *
     * **Blocked entirely when we're already in a call** (see isEngagedInCall): there is at most 1 media session,
     * so this call can't be answered anyway; presenting it would only interrupt the ongoing call with a ringtone and the system call UI,
     * and the user might tap answer by mistake. Don't send `/end`: we don't rule on behalf of the server; it converges the peer via the ring deadline.
     */
    fun onIncomingSession(session: CallSession, displayName: String, address: String) {
        // Land it as usual and only block presentation: the group banner relies on this session, and later END events need a local copy to converge
        store.put(session)
        // The ring-stop timer goes **before** the gate: it only converges and produces no presentation, and blocked sessions need cleanup too.
        // Relying only on the server's END, if that event were lost it would stay in the store forever: dirty data for 1v1, and for groups
        // a permanent "group call in progress" banner in the conversation list (see the projection in ConversationCallServiceImpl)
        session.ringDeadlineAt()?.let { startRingTimer(session.callId, it) }
        if (isEngagedInCall()) {
            callLog(session.callId).i("[cmd] incoming intercepted: already engaged in another call")
            return
        }
        // The incoming screen needs to draw the device icon and show the device sheet while ringing, before Stream joins, so preset one for this call type
        mediaGateway.prepare(
            session.callId,
            session.isVideo,
            isGroup = session.chatType == ChatType.GROUP,
        )
        telecom.register(
            TelecomCallInfo(
                callId = session.callId,
                displayName = displayName,
                address = address,
                isVideo = session.isVideo,
                isIncoming = true,
                isGroup = session.chatType == ChatType.GROUP,
            ),
        )
        startRingingForeground(session)
    }

    /**
     * The ringing FGS. **Only for notification visibility**: on Android 13+ FGS notifications aren't subject to `POST_NOTIFICATIONS`,
     * so without notification permission this is the only way the incoming call notification can show. It captures nothing and doesn't imply a media session.
     *
     * **Only started after Telecom registration succeeds**: on Android 14+ the `phoneCall` type requires holding `MANAGE_OWN_CALLS`
     * and having a self-managed call; if registration failed (downgrade on some OEM ROMs) the precondition doesn't hold and starting would just throw.
     * A registered self-managed call is also what exempts the FGS from background-start restrictions.
     *
     * Failure **doesn't block the incoming call**: it keeps ringing until `ring_deadline_at`, just without the FGS notification.
     */
    private fun startRingingForeground(session: CallSession) {
        // **Don't re-enter when already in the room**: `foreground.start(ringing = true)` would recompute the type as phoneCall,
        // dropping microphone; on Android 14+ that kills mic capture on the spot and the peer immediately stops hearing us.
        // Group INCOMING events aren't filtered by the snapshot-level isSnapshotRinging, so another may arrive after answering
        if (session.mediaPhase != MediaPhase.NONE ||
            synchronized(lock) { mediaCallId } == session.callId
        ) {
            callLog(session.callId).i("[cmd] ringing foreground skipped: already joined")
            return
        }
        val telecomState = telecom.state.value
        if (telecomState.registeredCallId != session.callId || telecomState.degradedReason != null) {
            callLog(session.callId).i("[cmd] ringing foreground skipped: telecom not registered")
            return
        }
        if (!foreground.start(session.callId, session.isVideo, ringing = true)) {
            callLog(session.callId).e("[cmd] ringing foreground unavailable, notification may be hidden")
            return
        }
        // Local hard timeout: normal cleanup goes through the four call sites of releaseRingingForeground; this only covers "none of them came",
        // i.e. startRingTimer gave up because the clock wasn't synced and the server's CallDismissed was lost too.
        // The duration is a loose upper bound of the ring window: better to linger a bit than to beat the server's convergence
        val timer = scope.launch {
            delay(RINGING_FOREGROUND_MAX_MILLIS)
            callLog(session.callId).e("[cmd] ringing foreground timed out, stopping")
            stopRingingForeground(session.callId)
        }
        synchronized(lock) {
            ringingForegroundCallId = session.callId
            ringingForegroundTimer?.cancel()
            ringingForegroundTimer = timer
        }
    }

    /**
     * Hand over the ringing bookkeeping **without touching the FGS itself**: on answer the service has already switched to the in-call type and must keep running.
     *
     * **Idempotent and claimed by callId**: call sites may arrive repeatedly, and claiming the wrong call would erase the new call's bookkeeping.
     * The callId and the timer are read and written under lock, consistent with fields like mediaCallId; with the timer outside the lock,
     * reading a stale reference across threads would miss the cancel.
     *
     * Hand-over points are placed at **the moment presentation ends**, not when the session is deleted; the two can be an HTTP round trip apart:
     *
     * | Path | Hand-over point |
     * |---|---|
     * | Answer | after accept has started the in-call FGS (release only; the FGS keeps running) |
     * | Decline / hang up | in hangUp's synchronous part, without waiting for `/end` |
     * | Server stops ringing (incl. keepSession) | after telecom.disconnect in onDismissed |
     * | Local timeout / terminal state | finish |
     * | None of the above came | the hard timeout in startRingingForeground |
     *
     * The only **intentional non-hand-over** is onPermissionDenied: after permission is denied the call keeps ringing until the deadline.
     *
     * @return whether this call actually performed the hand-over.
     */
    private fun releaseRingingForeground(callId: String): Boolean = synchronized(lock) {
        if (ringingForegroundCallId != callId) return false
        ringingForegroundCallId = null
        ringingForegroundTimer?.cancel()
        ringingForegroundTimer = null
        true
    }

    /** Hand over the bookkeeping and also stop the FGS (if no media session is using it). Answering uses releaseRingingForeground, not this. */
    private fun stopRingingForeground(callId: String) {
        if (releaseRingingForeground(callId)) stopForegroundIfIdle()
    }

    /**
     * Landing point for downstream stop-ringing/termination events: stop ringing, end the system call, and delete the local session if needed.
     *
     * [keepSession] has only one case, the group banner: group `declined` / `accepted_elsewhere` (stop ringing only, keep the banner).
     * 1v1 `answered_elsewhere`, though non-terminal, still ends it: keeping the session would leave us unable to leave the room
     * or close the call screen while in it (see onEnd in CallEventSynchronizer).
     *
     * [reason] is derived by the caller from the downstream `state` (see toEndReason in CallEventSynchronizer), for presentation only.
     */
    fun onDismissed(
        callId: String,
        cause: TelecomDisconnectCause,
        keepSession: Boolean,
        reason: CallEndReason,
    ) {
        cancelRingTimer(callId)
        telecom.disconnect(callId, cause)
        // Once ringing stops, the FGS carrying the incoming notification has no reason to exist; this also applies to both keepSession cases
        stopRingingForeground(callId)
        if (keepSession) {
            // We're no longer invited (answered / declined on another device, left the group): downgrade to a banner. Clear inviteDeadlineAt,
            // so the incoming screen closes (see isFinished in GroupCallVM) and isBusy no longer treats it as ringing
            if (synchronized(lock) { mediaCallId != callId }) {
                store.update(callId) { it.toBanner(selfPubkey()) }
            }
            return
        }
        recordEnded(callId, reason)
        // The server doesn't delete the room when a group call ends, so we have to leave ourselves
        if (synchronized(lock) { mediaCallId == callId }) {
            mediaGateway.stopCapture(callId)
            mediaGateway.leave(callId)
        }
        finish(callId, reason)
    }

    /**
     * We're no longer in the group (removed / left / group dissolved): end that group's calls as terminated and leave if in the room.
     *
     * The ACTIVE / EMPTY_GRACE cases of a group `call.end` only downgrade to a banner (see keepSession in onDismissed),
     * and after leaving the group the server no longer delivers this call's events to us, so unless the banner and call screen are cleared here they linger forever.
     * Don't send `/end`: we're no longer a member, so the server wouldn't accept it.
     */
    fun onLeftGroup(groupId: String) {
        store.sessions.value.values
            .filterIsInstance<CallSession.Group>()
            .filter { (it.groupId ?: it.conversationId) == groupId }
            .forEach {
                callLog(it.callId).i("[group] left group, dismiss groupId=$groupId")
                onDismissed(
                    it.callId,
                    TelecomDisconnectCause.REMOTE,
                    keepSession = false,
                    reason = CallEndReason.REMOTE_ENDED,
                )
            }
    }

    /**
     * Reporting point for a denied permission gate. The coordinator **doesn't send `/end` on the user's behalf**: the call keeps ringing until
     * `ring_deadline_at`, and the server times it out to `MISSED`.
     */
    fun onPermissionDenied(callId: String?, commandId: CallCommandId, permissions: List<String>) {
        callLog(callId).e("[cmd] permission denied commandId=$commandId permissions=$permissions")
        stopForegroundIfIdle()
        emit(CallCommandResult.PermissionDenied(commandId, callId, permissions))
    }

    /** Group in-room members only. */
    fun invite(callId: String, invitees: List<String>): CallCommandId {
        val commandId = newCommandId()
        // The server requires at least one invitee; an empty list would just be rejected by the server
        if (invitees.isEmpty()) return commandId
        synchronized(lock) {
            if (!inFlight.add("invite:$callId")) {
                emit(CallCommandResult.BusyWithAnotherCall(commandId, callId))
                return commandId
            }
        }
        // Re-inviting is a pure user action and the screen doesn't await the result, so failures must be reported here: the server returns msgs like "no longer a group member", "invite rate limited",
        // "call state doesn't allow invites" (`POST /calls/{id}/invite`); without showing them the user taps and sees nothing happen
        launchCommand(commandId, callId, "invite:$callId", toastFailure = true) {
            // The response only carries who couldn't be invited, no stateVersion: version advancement is driven only by downstream events (`POST /calls/{id}/invite`)
            val outcome = api.invite(callId, invitees).first()
            markRinging(callId, invitees, outcome)
            val group = store[callId] as? CallSession.Group
            promptUninvited(group?.let { it.groupId ?: it.conversationId }, invitees, outcome)
        }
        return commandId
    }

    /**
     * After a successful re-invite, merge these people into the local ringing list.
     *
     * **This is the only list growth we can be sure of locally**: we decided who to invite ourselves. The `/invite` response only lists failures,
     * and the server doesn't push downstream events for member changes; without merging, after the user taps "Invite"
     * nothing would change on screen until the next snapshot, which is only fetched on WS reconnect.
     *
     * The server may skip some of them (already in the room / no longer a group member / rate limited) without telling the client who; those will be drawn
     * for a while until corrected by the next snapshot or (once the server implements it) a downstream event carrying `members`; the same class of
     * accepted deviation as "timed-out people can't be removed".
     *
     * Append only, no dedup: those already in the room are filtered on the UI side by Stream participants (see pendingToShow in GroupCallVM);
     * checking again here would copy the "in-room follows the SDK" rule into a second place.
     */
    private fun markRinging(callId: String, invitees: List<String>, outcome: InviteOutcome) {
        val busy = outcome.busyMembers
        store.update(callId) { session ->
            if (session !is CallSession.Group) session
            else {
                // Re-inviting someone who was busy: the server accepted this invite, so remove them from the busy bucket,
                // otherwise "busy takes priority" in pendingToShow would swallow them and the user's invite tap would show nothing.
                // Those this response says are still busy get put right back
                val cleared = session.busyMembers?.filterNot { it in invitees }
                session.copy(
                    // Failed invitees don't go into the ringing bucket: the server never rang them, so drawing a spinner makes the user wait for someone who won't come.
                    // Those on outdated versions don't go into the busy bucket either; they're not in another call
                    ringingMembers = (
                        session.ringingMembers.orEmpty() +
                            invitees.filterNot { it in busy || it in outcome.incompatibleMembers }
                        ).distinct(),
                    busyMembers =
                        if (busy.isEmpty()) cleared else (cleared.orEmpty() + busy).distinct(),
                )
            }
        }
    }

    /**
     * People not invited this time get **only one prompt**: if any are on outdated versions (`incompatibleMembers`), only the incompatibility dialog is shown,
     * with no separate busy toast; two stacked prompts mean the user only reads the second, and an outdated version needs the other side to upgrade,
     * which matters more than "invite later". Only without outdated versions is the busy prompt shown. All-incompatible uses failure code 8616 and never gets here.
     *
     * [groupId] is only needed for the single-person busy text (to look up the group nickname); it is null when the session is no longer in the store during a re-invite,
     * in which case the busy prompt isn't shown.
     */
    private fun promptUninvited(groupId: String?, invitees: List<String>, outcome: InviteOutcome) {
        when {
            outcome.incompatibleMembers.isNotEmpty() -> _dialogs.tryEmit(
                CallDialog(
                    R.string.call_group_partial_incompatible_dialog_title,
                    getStr(R.string.call_group_partial_incompatible_dialog_desc),
                ),
            )

            groupId != null -> toastBusyInvitees(groupId, invitees, outcome.busyMembers)
        }
    }

    /**
     * Those busy in this invite (`busyMembers`): they weren't invited and won't appear on screen; without a word
     * the user taps and sees nothing happen. Shared by re-invite (`POST /calls/{id}/invite`) and start-with-invite hitting an existing call (`POST /calls`).
     *
     * **[reported] is filtered by [invitees] first**: `/calls`'s `busyMembers` sits alongside `members` and is a session-level slice at
     * issue time, possibly including people not invited this time (already in another call); unfiltered, "some" would be reported as "all".
     * The `/invite` response is naturally a subset, so filtering changes nothing.
     *
     * Three text variants: a name only for one person (reading out several names is long and useless; the user just needs to know "not invited");
     * "other members" when everyone in this batch is busy, "some members" when only part is, since others are still ringing and it mustn't sound like nobody was invited.
     * Fall back to a short pubkey when the name can't be found, the same fallback as the incoming screen.
     */
    private fun toastBusyInvitees(groupId: String, invitees: List<String>, reported: List<String>) {
        val busy = reported.filter { it in invitees }
        if (busy.isEmpty()) return
        toast(
            when {
                busy.size == 1 ->
                    getStr(
                        R.string.call_group_member_busy_single,
                        displayNameOf(groupId, busy.first()),
                    )

                busy.size >= invitees.size -> getStr(R.string.call_group_member_busy_other)
                else -> getStr(R.string.call_group_member_busy_partial)
            },
        )
    }

    /**
     * Group nickname (group alias > group card > profile name, as given by the name column of GroupMemberRepo.queryMember);
     * falls back to a short pubkey when not found or when the repo throws.
     *
     * **Takes groupId, not callId**: on the start path the session isn't in the store yet, so a reverse lookup fails; and the group entry point's
     * conversationId is the groupId.
     */
    private fun displayNameOf(groupId: String, pubkey: String): String = runCatching {
        GroupMemberRepo.instance.queryMember(groupId, pubkey)?.name
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: EncodingUtils.pubkeyShortKey(pubkey)

    // Device control: specific to call screens, not part of the cross-module CallService
    fun setMicrophoneEnabled(enabled: Boolean) = mediaGateway.setMicrophoneEnabled(enabled)

    fun setCameraEnabled(enabled: Boolean) = mediaGateway.setCameraEnabled(enabled)

    fun switchCamera() = mediaGateway.switchCamera()

    /**
     * **Chosen by the user on the device sheet of the call/incoming screen**. Stream owns the actual route, Telecom the system endpoint:
     * the route is only sent to Stream; on success the `activeAudioDeviceId` change is synced to Telecom by the subscription above,
     * and on failure neither side changes.
     *
     * The ringtone output is the exception and is told once more here: this entry point is the only reliable "the user chose it" signal, while the ringing-phase
     * Telecom endpoint is always the earpiece, so the subscription alone can't tell what the user actually picked
     * (see [io.mosavi.android.call.telecom.TelecomGateway.setRingerUserDevice]).
     *
     * System-side endpoint changes go through onSystemAudioEndpointChanged; don't merge them in here.
     */
    fun selectAudioDevice(deviceId: String) {
        telecom.setRingerUserDevice(deviceId)
        mediaGateway.setAudioDevice(deviceId)
    }

    /**
     * The system (notification shade / system call UI) changed the endpoint: **only make Stream follow**; it doesn't count as "the output the user chose on the incoming screen".
     *
     * Keeping this separate from selectAudioDevice is required: that one records the device as the user's choice, overriding all ringtone auto-inference.
     * And when we switched to speaker during ringing but Telecom refused, the system endpoint falls back to earpiece and comes in here; merging into that one
     * would mean "the system's earpiece overrides the speaker the user just tapped", and this call would no longer switch back to speaker on foreground/background changes.
     */
    fun onSystemAudioEndpointChanged(deviceId: String) = mediaGateway.setAudioDevice(deviceId)

    /**
     * The user swiped the app away: the in-room call is treated as our own hang-up; start / answer commands still joining are handled via abort
     * (hung up by joinMediaOrThrow the moment the session is created). Incoming calls that are only ringing are left alone: the notification remains and can still be answered.
     *
     * The foreground service only stops in finish after `/end` returns, so the process won't be reclaimed for losing foreground status meanwhile.
     */
    fun onTaskRemoved() {
        val (callId, pending) = synchronized(lock) { mediaCallId to commandCalls.keys.toList() }
        pending.forEach(::abort)
        callId?.let { hangUp(it) }
    }

    /** Sign-out: stop local media and clear local sessions, without faking a terminal state to the server. */
    fun onLoggedOut() {
        synchronized(lock) {
            mediaCallId = null
            activatedCallId = null
            remoteSeenCallId = null
            inFlight.clear()
            endRequested.clear()
            ringTimers.values.forEach { it.cancel() }
            ringTimers.clear()
        }
        mediaGateway.stopCapture()
        mediaGateway.leave()
        foreground.stop()
        // Clean up unconditionally, consistent with the two mediaGateway lines above: the registered call may no longer be in the session table
        // (replaceWithSnapshot deletes ringing sessions), so cleaning up by callId might catch nothing
        telecom.disconnect(null, TelecomDisconnectCause.LOCAL)
        store.replaceWithSnapshot(emptyList())
    }

    private suspend fun joinMedia(
        commandId: CallCommandId,
        credentials: CallCredentials,
        isOutgoing: Boolean = false,
        displayName: String = "",
    ) {
        try {
            joinMediaOrThrow(commandId, credentials, isOutgoing, displayName)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failMediaJoin(commandId, credentials.callId, e)
        }
    }

    private suspend fun joinMediaOrThrow(
        commandId: CallCommandId,
        credentials: CallCredentials,
        isOutgoing: Boolean,
        displayName: String,
    ) {
        _endedCalls.update { it - credentials.callId }
        store.put(credentials.toSession(store[credentials.callId]).withMediaPhase(MediaPhase.JOINING))
        val abandoned = synchronized(lock) {
            mediaCallId = credentials.callId
            commandCalls[commandId] = credentials.callId
            commandId in abortedCommands
        }
        // The initiator left before the server created the session: don't join, just clean up as a hang-up so no call is left without UI
        if (abandoned) {
            callLog(credentials.callId).i("[cmd] command abandoned before join, hanging up")
            hangUp(credentials.callId)
            return
        }
        if (isOutgoing) {
            telecom.register(
                TelecomCallInfo(
                    callId = credentials.callId,
                    displayName = displayName.ifEmpty { outgoingDisplayName(credentials) },
                    address = credentials.conversationId,
                    isVideo = credentials.isVideo,
                    isIncoming = false,
                    isGroup = credentials.chatType == ChatType.GROUP,
                ),
            )
        }
        callLog(credentials.callId).i(
            "[api] credentials ok type=${credentials.chatType} state=${credentials.state}" +
                " v=${credentials.stateVersion} video=${credentials.isVideo}",
        )
        if (!foreground.start(credentials.callId, credentials.isVideo)) {
            // The session has already been created on the server: hangUp immediately so a 1v1 sends /end first
            callLog(credentials.callId).e("[cmd] foreground service unavailable after credentials")
            emit(CallCommandResult.ForegroundServiceUnavailable(commandId, credentials.callId))
            hangUp(credentials.callId)
            return
        }
        // The caller's ringback starts once the server has created the session, without waiting for us to join: credentials to joined-meeting can take
        // a second or two on a weak network, and silence would make the user think the call didn't go out. Same for 1v1 and groups, voice and video; it stops at the first remote
        // joining (see onRemotesChanged). It must come after the FGS: ringback doesn't take audio focus (see
        // CallRinger.start); focus is held by the non-ringing FGS, so if moved before it, currently playing music wouldn't stop.
        if (isOutgoing) telecom.startRingback(credentials.callId)
        // When a group hits an existing call the server returns no join deadline; join as usual, with the limit falling back to joinBeforeDeadline's
        // local fallback.
        val joined = joinBeforeDeadline(credentials.deadline?.atMillis) {
            mediaGateway.join(
                credentials.callId,
                credentials.mediaConfig,
                credentials.token,
                credentials.isVideo,
                isGroup = credentials.chatType == ChatType.GROUP,
                preparationId = commandId,
            )
        }
        // Abandonment takes precedence over success/failure: /end and session cleanup were done by abort's hangUp; only the media side is left here,
        // and the failure shouldn't be reported again. abort's leave() runs after /end and may well execute before join returns;
        // whether it takes effect on a client still joining is up to the SDK and can't be assumed to cancel it, so if the join really
        // succeeded we leave again here; CallMediaGateway decides by callId whom to leave.
        if (synchronized(lock) { commandId in abortedCommands }) {
            callLog(credentials.callId).i("[cmd] command abandoned during join, releasing media")
            mediaGateway.stopCapture(credentials.callId)
            mediaGateway.leave(credentials.callId)
            return
        }
        joined.onFailure { cause ->
            failMediaJoin(commandId, credentials.callId, cause)
            return
        }
        reportJoinedHint(credentials.callId)
        // Callee answering, and joining an existing group call: set active as soon as we start media.
        // The caller is the exception: joining locally only means "Calling", and ringback plays until the first remote participant-joined
        // before it counts as in call (see onRemotesChanged); calling setActive early would stop the ringback.
        if (!isOutgoing) {
            synchronized(lock) { activatedCallId = credentials.callId }
            telecom.setActive(credentials.callId)
        }
        // The earlier local gray-text notice "Didn't join this group call" left due to busy no longer applies once we've joined
        if (credentials.chatType == ChatType.GROUP) {
            ConversationRepo.instance.delete(groupCallNotJoinedHintId(credentials.callId))
        }
        emit(CallCommandResult.MediaJoined(commandId, credentials.callId))
        if (isOutgoing && credentials.chatType == ChatType.GROUP) startGroupAloneTimer(credentials.callId)
    }

    /**
     * A group voice call where nobody joins after creation ends automatically at the threshold: it starts when the initiator joins,
     * and is permanently cancelled when any member joins (see onRemotesChanged); re-inviting, foreground/background switches and camera toggles don't reset it.
     *
     * Only the start/join path starts it; when joining an existing call from the banner the room usually has people already, and it would
     * be cancelled on the first participant sync. On expiry it goes through hangUp: `/end` means "I'm leaving", and the server converges the room via its empty-room grace.
     */
    private fun startGroupAloneTimer(callId: String) {
        // The participant snapshot may arrive before MediaJoined
        if (synchronized(lock) { remoteSeenCallId == callId }) return
        // Register before starting: the expiring hangUp unregisters this entry via finish, so starting before registering would miss the unregister
        val job = scope.launch(start = CoroutineStart.LAZY) {
            delay(groupNoJoinTimeoutMillis)
            if (synchronized(lock) { mediaCallId != callId || remoteSeenCallId == callId }) return@launch
            callLog(callId).i("[deadline] nobody joined the group call, hanging up")
            hangUp(callId, reason = CallEndReason.GROUP_NO_JOIN_TIMEOUT)
        }
        synchronized(lock) {
            groupAloneTimers.remove(callId)?.cancel()
            groupAloneTimers[callId] = job
        }
        job.start()
    }

    private fun cancelGroupAloneTimer(callId: String) {
        synchronized(lock) { groupAloneTimers.remove(callId) }?.cancel()
    }

    /** Write to endedCalls, idempotent; repeated writes for the same call only update the reason, not the order. */
    private fun recordEnded(callId: String, reason: CallEndReason) {
        _endedCalls.update { ended ->
            val next = ended + (callId to reason)
            if (next.size <= ENDED_CALLS_KEPT) {
                next
            } else {
                next.entries.drop(next.size - ENDED_CALLS_KEPT).associate { it.toPair() }
            }
        }
    }

    /**
     * Caller's system call and notification title: the peer contact name for 1v1, the group name for groups.
     *
     * Use the UI-provided value if present (the group call screen has the loaded group name, the most accurate); otherwise or if not loaded yet, fall back to the DB:
     * the 1v1 start screen has no such information, and without it the system call UI shows "unknown". The callee side queries the same
     * two repos (see displayNameOf in CallEventSynchronizer), so both sides are consistent.
     *
     * **Groups look up by conversationId**: the caller session's `groupId` is still null at this point (toSession only inherits it from an existing
     * session), and the group entry point's conversationId is the groupId.
     *
     * Not finding a name isn't a failure; return an empty string to the "unknown" fallback in the layer above. Failing a whole call over a title
     * would be the real bug.
     */
    private fun outgoingDisplayName(credentials: CallCredentials): String = runCatching {
        when (credentials.chatType) {
            ChatType.ONE_TO_ONE ->
                ContactRepo.instance.querySync(credentials.conversationId)?.getShowName()

            ChatType.GROUP ->
                GroupMetadataRepo.instance.querySync(credentials.conversationId)?.groupName()
        }
    }.getOrNull().orEmpty()

    /**
     * Report joined (`POST /calls/{id}/joined-hint`). **Ignores the result, no retry on failure**: it changes no state, it just lets the server verify the room early
     * so the callee's ringing isn't held hostage by Stream webhook delivery latency; on failure it falls back to the webhook and deadline paths.
     *
     * A separate coroutine rather than an inline await: the server expects it right after joining, and setActive / ringback after joining shouldn't wait for its round trip.
     */
    private fun reportJoinedHint(callId: String) {
        scope.launch {
            try {
                api.reportJoined(callId).first()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                callLog(callId).i("[api] joined hint failed: ${e.message}")
            }
        }
    }

    private fun failMediaJoin(commandId: CallCommandId, callId: String, cause: Throwable) {
        recordEnded(callId, CallEndReason.ERROR)
        mediaGateway.stopCapture(callId)
        mediaGateway.leave(callId)
        telecom.disconnect(callId, TelecomDisconnectCause.ERROR)
        finish(callId, CallEndReason.ERROR)
        emit(CallCommandResult.MediaJoinFailed(commandId, callId, cause))
    }

    /**
     * Clean up the local session; it only contains active sessions, not call history. When the end reason is unknown, the server's terminal state isn't inferred.
     *
     * When [keepAsBanner] is true, don't delete, only downgrade to banner state: leaving a group call locally doesn't end the whole call (see keepsBanner).
     * Bookkeeping (media ownership, endRequested, ring-stop timer, ringing FGS) is fully cleared in both cases: leaving the callId in endRequested
     * would make hanging up after rejoining this call hit hangUp's dedup and return immediately, so it could never be hung up.
     */
    private fun finish(callId: String, reason: CallEndReason?, keepAsBanner: Boolean = false) {
        cancelRingTimer(callId)
        cancelGroupAloneTimer(callId)
        // Only hand over the bookkeeping: actually stopping the FGS is done by the last line of this function, when mediaCallId has been cleared
        releaseRingingForeground(callId)
        synchronized(lock) {
            if (mediaCallId == callId) mediaCallId = null
            if (activatedCallId == callId) activatedCallId = null
            if (remoteSeenCallId == callId) remoteSeenCallId = null
            endRequested.remove(callId)
        }
        // Record the reason before touching the session table: the screen reads the reason's current value when the session is deleted; deleting first would make it
        // treat "an end with a reason" as an ordinary close on the tick in between
        if (reason != null) recordEnded(callId, reason)
        if (keepAsBanner) {
            store.update(callId) { it.toBanner(selfPubkey()) }
        } else {
            store.remove(callId)
        }
        stopForegroundIfIdle()
    }

    /**
     * Local ring-stop fallback. **The main path is the server's `CallDismissed`**; this is only a fallback for missed pushes:
     * on expiry it writes no business terminal state and sends no `/end`; it only stops ringing, ends the system call and closes the local session, leaving the rest to the server.
     *
     * `delay` uses `uptimeMillis`, which doesn't advance during deep sleep, so the loop re-checks expiry with `elapsedRealtime`;
     * recheckRingDeadlines is also called on screen on, returning to foreground, and any downstream event.
     * When the clock offset is unknown, no expiry is judged at all: better to ring a bit longer than to silently drop the call.
     */
    private fun startRingTimer(callId: String, deadlineAt: Long) {
        cancelRingTimer(callId)
        // Without a synced clock, don't start the local ring-stop timer: the remaining time can't be computed, and it would only stop ringing early by the raw device clock
        val remaining = CallClock.remaining(deadlineAt) ?: return
        val firesAtElapsed = SystemClock.elapsedRealtime() + remaining
        val job = scope.launch {
            while (true) {
                val left = firesAtElapsed - SystemClock.elapsedRealtime()
                if (left <= 0) break
                delay(left)
            }
            onRingDeadlineReached(callId)
        }
        synchronized(lock) { ringTimers[callId] = job }
    }

    private fun cancelRingTimer(callId: String) {
        synchronized(lock) { ringTimers.remove(callId) }?.cancel()
    }

    private fun onRingDeadlineReached(callId: String) {
        val session = store[callId] ?: return
        val deadline = session.ringDeadlineAt() ?: return
        // The server may have extended the deadline meanwhile (new events carry new values), so re-check on expiry
        if (CallClock.now()?.let { it < deadline } == true) {
            startRingTimer(callId, deadline)
            return
        }
        if (session.mediaPhase != MediaPhase.NONE) return // Already answered; don't stop ringing
        callLog(callId).i("[deadline] ring deadline reached, stop ringing")
        // Blocked incoming calls (see onIncomingSession) also converge through here, and they never held the registration slot;
        // the guard against ending the wrong call is the callId claim in TelecomGatewayImpl.disconnect, so call it as usual
        telecom.disconnect(callId, TelecomDisconnectCause.MISSED)
        finish(callId, CallEndReason.TIMEOUT)
    }

    /**
     * Re-check on screen on, returning to foreground, and downstream events: after deep sleep stretches `delay`,
     * the user picking up the phone shouldn't still see an incoming call that expired long ago.
     */
    fun recheckRingDeadlines() {
        store.sessions.value.values.forEach { session ->
            val deadline = session.ringDeadlineAt() ?: return@forEach
            if (CallClock.isExpired(deadline)) onRingDeadlineReached(session.callId)
        }
    }

    /**
     * Only when there's neither a media session nor a ringing FGS owner does the FGS have no reason to exist
     * (the "keep the foreground service alive while a session exists" rule only covers the "has a session" side).
     *
     * **The ringing owner check can't be dropped**: mediaCallId is null during ringing anyway, so checking only that,
     * paths like `onPermissionDenied` ("call keeps ringing, command failed") would tear down the FGS carrying the incoming notification.
     * The owner is tracked by startRingingForeground / stopRingingForeground themselves; see there.
     */
    private fun stopForegroundIfIdle() {
        synchronized(lock) {
            if (mediaCallId != null || ringingForegroundCallId != null) return
        }
        foreground.stop()
    }

    /**
     * Whether we've already entered a call: holding a media session, or a start / answer command still in flight.
     *
     * **The in-flight case can't be dropped**: both `start` and `accept` make an HTTP request for credentials first, during which
     * mediaCallId is still null (it's only set in joinMediaOrThrow); checking only that, "a call arriving right after
     * tapping dial" would ring as usual. `invite` needn't be checked: being able to re-invite means we already hold the media session, so its key
     * has no corresponding constant either.
     */
    private fun isEngagedInCall(): Boolean = synchronized(lock) {
        mediaCallId != null ||
            inFlight.any { it.startsWith(KEY_START) || it.startsWith(KEY_ACCEPT) }
    }

    /**
     * Whether we've answered or are answering **this call**: joined, or the answer / join HTTP is still in flight (mediaCallId is still null
     * before credentials arrive). A downstream stop-ringing END uses this to avoid disconnecting Telecom on the device that answered
     * (see onEnd in CallEventSynchronizer). Joining a group call from the banner goes through start, keyed by conversationId.
     */
    fun isTakingPart(session: CallSession): Boolean {
        val phase = store[session.callId]?.mediaPhase
        if (phase != null && phase != MediaPhase.NONE) return true
        return synchronized(lock) {
            mediaCallId == session.callId ||
                "$KEY_ACCEPT${session.callId}" in inFlight ||
                "$KEY_START${session.conversationId}" in inFlight
        }
    }

    private fun claimStart(commandId: CallCommandId, key: String): Boolean = synchronized(lock) {
        if (mediaCallId != null) {
            emit(CallCommandResult.BusyWithAnotherCall(commandId, null))
            return false
        }
        if (!inFlight.add(key)) {
            emit(CallCommandResult.BusyWithAnotherCall(commandId, null))
            return false
        }
        true
    }

    private fun launchCommand(
        commandId: CallCommandId,
        callId: String?,
        key: String,
        /**
         * Show the server `msg` to the user on failure. **Only for commands whose screen doesn't await the result** (re-invite): start and answer
         * show the same text in the screen's `UiState.Error` branch, so showing it here too would duplicate it (see toastApiFailure).
         */
        toastFailure: Boolean = false,
        block: suspend () -> Unit,
    ) {
        synchronized(lock) { commandCalls[commandId] = callId }
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The 8616 dialog for re-invites stays in the screen; other failures toast as usual
                if (toastFailure) {
                    e.failureDialog(closesPage = false)?.let { _dialogs.tryEmit(it) }
                        ?: e.toastApiFailure()
                }
                stopForegroundIfIdle()
                emit(CallCommandResult.TransportFailure(commandId, callId, e))
            } finally {
                release(key)
                synchronized(lock) {
                    abortedCommands.remove(commandId)
                    commandCalls.remove(commandId)
                }
            }
        }
    }

    private fun release(key: String) {
        synchronized(lock) { inFlight.remove(key) }
    }

    /**
     * When the buffer is filled by a slow consumer, it degrades to a suspending emit, **and result order is not guaranteed then**: this result is queued after
     * later successful tryEmit results. Existing consumers all filter by commandId and take only one, so they're unaffected; any future collector that
     * consumes in order must fix this first.
     */
    private fun emit(result: CallCommandResult) {
        callLog(result.callId).i("[cmd] result $result")
        if (!_commandResults.tryEmit(result)) {
            scope.launch { _commandResults.emit(result) }
        }
    }
}

/** A prompt that needs user confirmation to dismiss; see [CallSessionCoordinator.dialogs]. The body is final copy. */
data class CallDialog(
    @StringRes val titleRes: Int,
    val message: String,
    /** Close the call screen after confirmation: the call was never set up (8615 / 8616 on start), so the screen has nothing to keep. */
    val closesPage: Boolean = false,
)

/**
 * The join limit is always derived from the server-issued deadline; the client doesn't set a second budget for it.
 *
 * When the deadline is missing or the clock isn't synced with the server yet, **no failure is judged**: join as usual, falling back to an anti-hang local limit;
 * it takes no part in business expiry decisions, only ensuring the command still converges if Stream callbacks never return, while the server
 * converges on its own via first_join_deadline. (Not judging expiry before sync is CallClock's rule; see isExpired.)
 */
internal suspend fun joinBeforeDeadline(
    deadlineAtMillis: Long?,
    remaining: (Long) -> Long? = CallClock::remaining,
    join: suspend () -> Result<Unit>,
): Result<Unit> {
    val budgetMillis = deadlineAtMillis?.let { remaining(it) } ?: JOIN_STALL_GUARD_MILLIS
    return withTimeoutOrNull(budgetMillis) { join() }
        ?: Result.failure(TimeoutException("media join deadline exceeded"))
}

/**
 * inFlight key prefixes for the two kinds of commands that occupy the media session.
 *
 * **Construction sites and checks must share these**: the incoming gate scans inFlight by prefix to tell whether we're already in a call
 * (see isEngagedInCall in CallSessionCoordinator); if the key names were hardcoded elsewhere, renaming would cause no
 * compile error. The gate would silently fail, showing up as "occasionally rings during a call", which is very hard to trace back here.
 *
 * `invite:` isn't included: being able to re-invite means the media session is already held, so it takes no part in the check.
 */
private const val KEY_START = "start:"
private const val KEY_ACCEPT = "accept:"

/**
 * Anti-hang join limit when the server clock is unknown. Same order of magnitude as the server's first_join budget: beyond it, even if our join
 * succeeded the server has already ruled FAILED, so waiting longer is pointless.
 */
private const val JOIN_STALL_GUARD_MILLIS = 20_000L

/**
 * Local threshold for nobody joining a group voice call after creation. The server has no such fallback: rooms only converge via empty-room grace,
 * and the initiator alone in the room doesn't count as empty. Uses the invite ring window (45s) plus some margin: if no invitee answers, the last one's
 * invite has expired too, and waiting longer is pointless. The value awaits product review; change it here.
 */
private const val GROUP_NO_JOIN_TIMEOUT_MILLIS = 60_000L

/** endedCalls keeps only the last few calls: screens look up their own callId, and an ever-growing history is pointless. */
private const val ENDED_CALLS_KEPT = 8

/**
 * Local hard timeout for the ringing FGS (see startRingingForeground in CallSessionCoordinator).
 *
 * A loose upper bound of the server ring window (45s): normal cleanup is always driven by stop-ringing/answer/terminal events, and this only covers "none of them came";
 * beating the server's convergence would remove a still-ringing incoming notification early.
 */
private const val RINGING_FOREGROUND_MAX_MILLIS = 90_000L

private fun CallCredentials.toSession(existing: CallSession?): CallSession = when (chatType) {
    ChatType.ONE_TO_ONE -> {
        val old = existing as? CallSession.OneToOne
        CallSession.OneToOne(
            callId = callId,
            conversationId = conversationId,
            isVideo = isVideo,
            state = state,
            stateVersion = stateVersion,
            callerPubkey = old?.callerPubkey,
            calleePubkey = old?.calleePubkey,
            deadline = deadline ?: old?.deadline,
        )
    }

    ChatType.GROUP -> {
        val old = existing as? CallSession.Group
        CallSession.Group(
            callId = callId,
            conversationId = conversationId,
            isVideo = isVideo,
            state = state,
            stateVersion = stateVersion,
            groupId = old?.groupId,
            inviterPubkey = old?.inviterPubkey,
            inviteDeadlineAt = old?.inviteDeadlineAt,
            graceDeadlineAt = old?.graceDeadlineAt,
            // Same rule as mergeOnto for downstream events: if the response carries members, use it (it's the only list the initiator has
            // during the whole dialing phase); otherwise keep the local one. Dropping it would empty the list after one answer, leaving the banner with no members to draw
            ringingMembers = ringingMembers ?: old?.ringingMembers,
            roomMembers = roomMembers ?: old?.roomMembers,
            busyMembers = busyMembers ?: old?.busyMembers,
        )
    }
}

/**
 * Whether this session should remain as a banner after we leave.
 *
 * A group call's `/end` only means "I'm leaving" and the server doesn't delete the room: while the room is open the session is downgraded to banner state instead of deleted,
 * so the conversation list badge and detail banner keep showing "a call is ongoing in the group" (ACTIVE / EMPTY_GRACE keep the banner).
 *
 * **The criterion is "non-terminal", not just ACTIVE / EMPTY_GRACE**: the server only sends the initiator
 * `CREATING` at creation, and the later `ACTIVE` is pushed only to invitees, so the initiator never receives it; its local state stays at
 * `CREATING`, and checking for ACTIVE would mean "the banner always disappears after the caller leaves". At this point the initiator is in the room, so the room is live;
 * calls that were never set up have already had their session deleted by failMediaJoin and never get here.
 *
 * Terminal states and 1v1 are always deleted as before (a 1v1 `/end` ends the whole call).
 */
private fun CallSession?.keepsBanner(): Boolean =
    this is CallSession.Group && !state.isTerminal

/**
 * Downgrade to banner state: we've left the room and are no longer an invitee.
 *
 * - **`inviteDeadlineAt` must be cleared**: it is "my invite deadline", and keeping it would make recheckRingDeadlines treat this as
 *   an unanswered incoming call that timed out, removing the banner as a missed call as soon as the screen turns on (onRingDeadlineReached -> finish).
 * - **Remove ourselves from the member list**: the server's in-room list is reconciled via webhook + 30s Presence, so for a short while after leaving
 *   it still includes us, and the banner would draw someone who just left as still in the call.
 */
private fun CallSession.toBanner(self: String?): CallSession = when (this) {
    is CallSession.Group -> copy(
        mediaPhase = MediaPhase.NONE,
        inviteDeadlineAt = null,
        roomMembers = roomMembers?.filterNot { it == self },
        ringingMembers = ringingMembers?.filterNot { it == self },
        busyMembers = busyMembers?.filterNot { it == self },
    )

    is CallSession.OneToOne -> withMediaPhase(MediaPhase.NONE)
}

/**
 * This session's current ring deadline: `ring_deadline_at` for 1v1, and for groups the `invite_deadline_at` that **belongs only to the current user**
 * (group ringing is per member, not by room state). Null when not ringing.
 */
private fun CallSession.ringDeadlineAt(): Long? = when (this) {
    is CallSession.OneToOne -> deadline?.takeIf { it.kind == CallDeadline.Kind.RING }?.atMillis
    is CallSession.Group -> inviteDeadlineAt
}
