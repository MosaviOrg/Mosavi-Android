package io.mosavi.android.call.domain

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.isBusy
import io.mosavi.android.call.media.AudioDeviceId
import io.mosavi.android.call.model.res.InviteOutcome
import io.mosavi.android.call.telecom.TelecomDisconnectCause
import io.mosavi.android.call.telecom.TelecomState
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.util.TimeUtils.TimestampHolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeoutException

/**
 * Covers command routing, the two-step hang-up cleanup and the single-session constraint.
 *
 * `Dispatchers.Unconfined` makes commands run to completion synchronously at dispatch (the fake ports don't really suspend),
 * so `kotlinx-coroutines-test` isn't needed.
 */
@RunWith(AndroidJUnit4::class)
class CallSessionCoordinatorTest {

    @Before
    fun setUp() {
        initMossSdkForTest()
    }

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val api = FakeCallApi()
    private val mediaGateway = FakeMediaGateway()
    private val store = CallSessionStore()
    private val telecom = FakeTelecomGateway()
    private val foreground = FakeForegroundController()
    private val toasts = mutableListOf<String>()
    private val coordinator =
        CallSessionCoordinator(scope, api, store, mediaGateway, telecom, foreground, toast = toasts::add)
    private val results = mutableListOf<CallCommandResult>()
    private val dialogs = mutableListOf<CallDialog>()

    init {
        scope.launch { coordinator.commandResults.collect { results += it } }
        scope.launch { coordinator.dialogs.collect { dialogs += it } }
    }

    /**
     * Declining when the session was already deleted by a downstream event but the notification is still showing: **don't send `/end`** (the server has already ended the call),
     * but the presentation must be cleaned up: the user tapped exactly that still-ringing notification, and this is the last chance to fix it.
     */
    @Test
    fun hangUpOnDismissedCallCleansUpPresentation() {
        telecom.state.value = TelecomState(registeredCallId = "c1")

        coordinator.hangUp("c1")

        assertEquals(listOf("c1" to TelecomDisconnectCause.LOCAL), telecom.disconnected)
        assertEquals(emptyList<String>(), api.calls)
    }

    /** An old notification's action carries the old callId: cleaning up presentation must not hit the call currently ringing. */
    @Test
    fun hangUpOnStaleNotificationDoesNotTouchCurrentCall() {
        telecom.state.value = TelecomState(registeredCallId = "c1")

        coordinator.hangUp("stale")

        assertEquals(emptyList<Pair<String, TelecomDisconnectCause>>(), telecom.disconnected)
        assertEquals(emptyList<String>(), api.calls)
    }

    @Test
    fun acceptRoutesOneToOneToAcceptAndGroupToJoin() {
        store.put(oneToOne())
        coordinator.accept("c1")
        assertEquals(listOf("accept:c1"), api.calls)
        assertEquals(listOf("room-c1"), mediaGateway.joined)
        assertEquals(listOf("c1"), telecom.activated)

        // Hanging up releases the media session (no longer waiting for the server to delete the room), so the next call can start
        coordinator.hangUp("c1")
        api.calls.clear()
        mediaGateway.joined.clear()

        store.put(group())
        api.acceptChatType = ChatType.GROUP
        coordinator.accept("g1")
        // Group join no longer uses a separate /join: it shares the 1v1 endpoint (`POST /calls/{id}/accept`)
        assertEquals(listOf("accept:g1"), api.calls)
        assertEquals(listOf("room-g1"), mediaGateway.joined)
    }

    /** Report immediately after joining so the server verifies the room early instead of waiting for the webhook (`POST /calls/{id}/joined-hint`). */
    @Test
    fun joinReportsJoinedHint() {
        store.put(oneToOne())

        coordinator.accept("c1")

        assertEquals(listOf("c1"), api.joinedHints)
    }

    /** The report is just a verification signal; on failure the join still counts as successful, falling back to the webhook and deadline (`POST /calls/{id}/joined-hint`). */
    @Test
    fun joinSucceedsWhenJoinedHintFails() {
        store.put(oneToOne())
        api.reportJoinedResult = Result.failure(RuntimeException("boom"))

        coordinator.accept("c1")

        assertEquals(listOf("room-c1"), mediaGateway.joined)
        assertTrue(results.last() is CallCommandResult.MediaJoined)
    }

    /** With a media session already present, don't silently replace it; return busy and keep the current session. */
    @Test
    fun acceptWithAnotherLiveMediaSessionReportsBusyAndSendsNoHttp() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()

        store.put(group())
        coordinator.accept("g1")

        assertTrue(api.calls.isEmpty())
        assertTrue(results.last() is CallCommandResult.BusyWithAnotherCall)
        // A dangling system call would permanently hold the only registration slot
        assertEquals(listOf("g1" to TelecomDisconnectCause.BUSY), telecom.disconnected)
    }

    /**
     * The initiator abandons before the session is created (route cancelled): the command still runs to completion, since it already created a session on the server,
     * but the moment it's created it is cleaned up as a hang-up: no join, and no call left without UI.
     */
    @Test
    fun abortBeforeCredentialsHangsUpAsSoonAsTheCallExists() {
        api.createOneToOneGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-abort")

        coordinator.abort("cmd-abort")
        assertTrue("Abandoning before credentials arrive must still close the preset preview", mediaGateway.previewStopped)
        api.createOneToOneGate?.complete(Unit)

        assertTrue("Should not join after abandoning", mediaGateway.joined.isEmpty())
        assertTrue("The session was created, so /end must be sent", api.calls.contains("end:c1"))
        assertNull(store["c1"])
    }

    @Test
    fun outgoingPreparesPreviewBeforeCredentialsAndPassesItsOwnerToJoin() {
        api.createOneToOneGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = true, commandId = "cmd-preview")

        assertEquals(listOf("cmd-preview"), mediaGateway.prepared)
        assertTrue(mediaGateway.joined.isEmpty())

        api.createOneToOneGate?.complete(Unit)

        assertEquals(listOf("cmd-preview"), mediaGateway.joinPreparations)
        assertEquals(listOf("room-c1"), mediaGateway.joined)
    }

    /** Abandoning after the session is created while joining: hang up immediately, and don't report success after the join completes. */
    @Test
    fun abortWhileJoiningHangsUpAndReportsNoSuccess() {
        mediaGateway.joinGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-abort-joining")
        api.calls.clear()

        coordinator.abort("cmd-abort-joining")
        assertEquals(listOf("end:c1"), api.calls)

        mediaGateway.joinGate?.complete(Unit)

        assertNull(store["c1"])
        assertTrue(
            "An abandoned command should not report MediaJoined",
            results.none { it is CallCommandResult.MediaJoined },
        )
        // It left once after /end, but that happened before join returned; if the join really succeeded it must leave again,
        // otherwise we'd stay in the Stream room as a ghost participant
        assertEquals("Must leave again after the join completes", 2, mediaGateway.leaveCount)
        assertEquals("Must not stay in the room", MediaPhase.NONE, mediaGateway.state.value.phase)
    }

    @Test
    fun hangUpBeforeRemoteJoinsDoesNotShowConnectedToastWhileEndIsPending() {
        coordinator.startOneToOne("conv", videoRequested = false)
        api.endGate = CompletableDeferred()

        coordinator.hangUp("c1")
        assertTrue(api.calls.contains("end:c1"))
        assertEquals(MediaPhase.JOINED, mediaGateway.state.value.phase)

        mediaGateway.remoteJoined()

        assertTrue("After cancelling, before /end returns, a late remote join should not show connected", toasts.isEmpty())
        api.endGate?.complete(Unit)
        assertEquals(MediaPhase.NONE, mediaGateway.state.value.phase)
    }

    /**
     * While the abandoned call is still stuck in join, the user has dialed and joined another call; only one call is in a room per process,
     * so cleanup of the old call **must not** leave the new call's room or turn off its mic.
     */
    @Test
    fun abortedJoinDoesNotDisturbTheNextCall() {
        mediaGateway.joinGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-abandoned")
        coordinator.abort("cmd-abandoned")

        // Release the next call's join, but keep the abandoned call's gate held
        val abandonedJoin = requireNotNull(mediaGateway.joinGate)
        mediaGateway.joinGate = null
        api.oneToOneResult = Result.success(credentials("c2", ChatType.ONE_TO_ONE))
        coordinator.startOneToOne("conv2", videoRequested = false, commandId = "cmd-second")
        assertEquals("The next call should have joined", "room-c2", mediaGateway.joined.last())
        val leaveCountBeforeAbandonedJoinReturns = mediaGateway.leaveCount
        mediaGateway.captureStopped = false

        abandonedJoin.complete(Unit)

        assertEquals(
            "Cleanup of the abandoned call must not leave the new call's room",
            leaveCountBeforeAbandonedJoinReturns,
            mediaGateway.leaveCount,
        )
        assertFalse("Nor stop the new call's capture", mediaGateway.captureStopped)
        assertEquals("c2", mediaGateway.state.value.callId)
        assertEquals(MediaPhase.JOINED, mediaGateway.state.value.phase)
        assertNotNull(store["c2"])
    }

    /** Group already joined: also send `/end` first (meaning "I'm leaving"), leave only after it returns, and the room remains for other members. */
    @Test
    fun groupHangUpWhileJoinedEndsThenLeaves() {
        store.put(group())
        coordinator.accept("g1")
        api.calls.clear()

        coordinator.hangUp("g1")

        assertEquals(listOf("end:g1"), api.calls)
        assertEquals(1, mediaGateway.leaveCount)
        assertTrue(mediaGateway.captureStopped)
        assertNull(store["g1"])
    }

    /** 1v1 already joined: after `/end` succeeds, don't wait for the server to delete the room; leave and close the session locally. */
    @Test
    fun oneToOneHangUpLeavesWhenEndSucceeds() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()

        coordinator.hangUp("c1")

        assertEquals(listOf("end:c1"), api.calls)
        assertEquals(1, mediaGateway.leaveCount)
        assertTrue(mediaGateway.captureStopped)
        assertEquals(listOf("c1" to TelecomDisconnectCause.LOCAL), telecom.disconnected)
        assertNull(store["c1"])
    }

    /**
     * When a downstream `call.end` carries the non-terminal `ANSWERED` (answered on another device), it **must still really end**:
     * if we're in the room and only disconnect Telecom without leaving or deleting the session, capture and the call screen stay up, and what the user sees
     * is "can't hang up".
     *
     * The difference from hangUp is **not sending `/end`**: the server originated this event in the first place.
     */
    @Test
    fun answeredDismissLeavesRoomWhenJoined() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()

        coordinator.onDismissed(
            callId = "c1",
            cause = TelecomDisconnectCause.ANSWERED_ELSEWHERE,
            keepSession = false,
            reason = CallEndReason.ANSWERED_ELSEWHERE,
        )

        assertEquals(1, mediaGateway.leaveCount)
        assertTrue(mediaGateway.captureStopped)
        assertEquals(emptyList<String>(), api.calls)
        assertNull(store["c1"])
    }

    /**
     * `leave()` must wait for `/end` to complete and never run concurrently with it, but stopping capture doesn't wait for the network.
     */
    @Test
    fun hangUpLeavesOnlyAfterEndCompletes() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()
        api.endGate = CompletableDeferred()

        coordinator.hangUp("c1")

        assertEquals(listOf("end:c1"), api.calls)
        assertTrue("Stopping capture does not wait for /end", mediaGateway.captureStopped)
        assertEquals("Must not leave before /end returns", 0, mediaGateway.leaveCount)

        api.endGate?.complete(Unit)

        assertEquals(1, mediaGateway.leaveCount)
        assertNull(store["c1"])
    }

    /**
     * During the `/end` round trip we were kicked and picked up the next call: cleanup of the old call **must not** leave the new call's room;
     * only one call is in a room per process, and `leave()` acts on the current one.
     */
    @Test
    fun hangUpDoesNotLeaveWhenAnotherCallTookOverTheClient() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.endGate = CompletableDeferred()

        coordinator.hangUp("c1")

        // /end still in flight, c1 is kicked by the server first (peer hang-up triggered room deletion)
        mediaGateway.leave()
        val leaveCountAfterKick = mediaGateway.leaveCount

        // We then pick up the next call, taking the same media session
        store.put(oneToOne(callId = "c2"))
        coordinator.accept("c2")
        assertEquals(listOf("room-c2"), mediaGateway.joined.takeLast(1))

        api.endGate?.complete(Unit)

        assertEquals("Cleanup of c1 must not leave c2's room", leaveCountAfterKick, mediaGateway.leaveCount)
        assertNotNull("c2 is still in the call", store["c2"])
    }

    /** A failed `/end` converges too, and isn't resent. */
    @Test
    fun oneToOneHangUpLeavesWhenEndFails() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()
        api.endResult = Result.failure(RuntimeException("boom"))

        coordinator.hangUp("c1")

        assertEquals(listOf("end:c1"), api.calls)
        assertEquals(1, mediaGateway.leaveCount)
        assertNull(store["c1"])
    }

    /** Repeated hang-ups send `/end` only once. */
    @Test
    fun repeatedHangUpSendsEndOnce() {
        store.put(oneToOne())
        coordinator.accept("c1")
        api.calls.clear()

        repeat(3) { coordinator.hangUp("c1") }

        assertEquals(listOf("end:c1"), api.calls)
    }

    /** Starting a group only passes invitees to `POST /calls`; `/invite` isn't resent after joining. */
    @Test
    fun groupCallDoesNotResendInvitees() {
        api.groupResult = Result.success(credentials("g1", ChatType.GROUP))

        coordinator.startOrJoinGroup("conv", videoRequested = true, invitees = listOf("pk1"))

        assertEquals(listOf("createGroup:conv:pk1"), api.calls)
    }

    /**
     * After a successful in-call re-invite (`POST /calls/{id}/invite`), invitees go into the local ringing list immediately: the response only says who wasn't invited, not who was,
     * and the server doesn't push events for member changes, so without merging, nothing would change on screen after the user taps "Invite".
     */
    @Test
    fun inviteAddsTheInviteesToTheRingingList() {
        store.put(group().copy(ringingMembers = listOf("pk1")))

        coordinator.invite("g1", listOf("pk1", "pk2"))

        assertEquals(listOf("invite:g1:pk1,pk2"), api.calls)
        assertEquals(listOf("pk1", "pk2"), (store["g1"] as CallSession.Group).ringingMembers)
    }

    /**
     * The response says they're busy (`busyMembers` of `POST /calls/{id}/invite`): put them in the busy bucket instead of ringing; the server never rang them,
     * and drawing a spinner makes the user wait for someone who won't come. Those in the same batch who aren't busy go into ringing as usual.
     */
    @Test
    fun inviteKeepsBusyMembersOutOfTheRingingList() {
        store.put(group().copy(ringingMembers = listOf("pk1")))
        api.inviteResult = Result.success(InviteOutcome(busyMembers = listOf("pk2")))

        coordinator.invite("g1", listOf("pk2", "pk3"))

        val session = store["g1"] as CallSession.Group
        assertEquals(listOf("pk1", "pk3"), session.ringingMembers)
        assertEquals(listOf("pk2"), session.busyMembers)
    }

    /** Re-inviting someone busy and the server accepted this time: remove them from the busy bucket, otherwise they stay missing on screen. */
    @Test
    fun inviteClearsTheBusyFlagWhenTheServerAcceptsHim() {
        store.put(group().copy(busyMembers = listOf("pk2")))

        coordinator.invite("g1", listOf("pk2"))

        val session = store["g1"] as CallSession.Group
        assertEquals(listOf("pk2"), session.ringingMembers)
        assertEquals(emptyList<String>(), session.busyMembers)
    }

    /**
     * Starting with invites hits an existing call: `/calls`'s `busyMembers` is a session-level slice that may include people not invited this time.
     * Bucketing can only consider this invite: of the 3 busy reported by the server only 2 were invited this time; unfiltered it becomes 3 >= 3,
     * reporting "some" as "all".
     */
    @Test
    fun groupStartCountsOnlyTheBusyMembersItInvited() {
        api.groupResult = Result.success(
            credentials("g1", ChatType.GROUP).copy(busyMembers = listOf("pk1", "pk2", "pk9")),
        )

        coordinator.startOrJoinGroup("conv", videoRequested = false, invitees = listOf("pk1", "pk2", "pk3"))

        assertEquals(listOf(getStr(R.string.call_group_member_busy_partial)), toasts)
    }

    /**
     * The same invite has both busy and outdated-version members: prompt only once with the incompatibility dialog, no separate busy toast.
     * Neither kind goes into the ringing bucket.
     */
    @Test
    fun inviteWithBusyAndIncompatiblePromptsOnlyTheIncompatibleDialog() {
        store.put(group())
        api.inviteResult = Result.success(
            InviteOutcome(busyMembers = listOf("pk2"), incompatibleMembers = listOf("pk3")),
        )

        coordinator.invite("g1", listOf("pk1", "pk2", "pk3"))

        assertEquals(emptyList<String>(), toasts)
        assertEquals(
            listOf(R.string.call_group_partial_incompatible_dialog_title),
            dialogs.map { it.titleRes },
        )
        assertEquals(listOf("pk1"), (store["g1"] as CallSession.Group).ringingMembers)
    }

    /** Same when starting: with both busy and outdated versions, only the incompatibility dialog is shown. */
    @Test
    fun groupStartWithBusyAndIncompatiblePromptsOnlyTheIncompatibleDialog() {
        api.groupResult = Result.success(
            credentials("g1", ChatType.GROUP).copy(
                busyMembers = listOf("pk1"),
                incompatibleMembers = listOf("pk2"),
            ),
        )

        coordinator.startOrJoinGroup("conv", videoRequested = false, invitees = listOf("pk1", "pk2", "pk3"))

        assertEquals(emptyList<String>(), toasts)
        assertEquals(1, dialogs.size)
    }

    /** Joining an existing call (no invites): the user invited nobody, so telling them "other members are in a call" is just noise. */
    @Test
    fun groupJoinWithoutInviteesStaysSilent() {
        api.groupResult = Result.success(
            credentials("g1", ChatType.GROUP).copy(busyMembers = listOf("pk9")),
        )

        coordinator.startOrJoinGroup("conv", videoRequested = false, invitees = emptyList())

        // First prove the command actually ran: without this assertion, toasts would be empty as well if the command were blocked
        assertEquals(listOf("createGroup:conv:"), api.calls)
        assertEquals(emptyList<String>(), toasts)
    }

    /** Don't merge the list when the request fails: drawing someone the server never invited is worse than not drawing them. */
    @Test
    fun failedInviteLeavesTheRingingListAlone() {
        store.put(group().copy(ringingMembers = listOf("pk1")))
        api.inviteResult = Result.failure(IllegalStateException("rate limited"))

        coordinator.invite("g1", listOf("pk2"))

        assertEquals(listOf("pk1"), (store["g1"] as CallSession.Group).ringingMembers)
    }

    /** When a group hits an existing call the response has no join deadline: join as usual, with the limit falling back to joinBeforeDeadline's local fallback. */
    @Test
    fun groupWithoutJoinDeadlineStillJoins() {
        api.groupResult = Result.success(
            credentials("g1", ChatType.GROUP, deadline = null),
        )

        coordinator.startOrJoinGroup(
            "conv",
            videoRequested = true,
            invitees = emptyList(),
            commandId = "cmd-group",
        )

        assertEquals(listOf("room-g1"), mediaGateway.joined)
        assertEquals(CallCommandResult.MediaJoined("cmd-group", "g1"), results.last())
    }

    /** Incoming call landing: write the session + present the system call/notification/ringtone. */
    @Test
    fun incomingSessionRegistersTelecomCall() {
        coordinator.onIncomingSession(oneToOne(), displayName = "Alice", address = "pk-alice")

        assertEquals("c1", store["c1"]?.callId)
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
        assertTrue(telecom.registered.single().isIncoming)
    }

    /**
     * When we're already in a call, another incoming call is **blocked entirely**: no system call registration, no ringing, no notification.
     * The session still lands: the group banner relies on it, and later END events need a local copy to converge.
     */
    @Test
    fun incomingWhileInAnotherCallIsIntercepted() {
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })

        coordinator.onIncomingSession(oneToOne("c2"), displayName = "Alice", address = "pk-alice")

        assertEquals("Must not register another system call during a call", listOf("c1"), telecom.registered.map { it.callId })
        assertEquals("Only the caller's own preset; a blocked incoming call must not preset", listOf("cmd-1"), mediaGateway.prepared)
        assertTrue("Must not start the ringing FGS", foreground.ringing.isEmpty())
        assertNotNull("The session must still land", store["c2"])
    }

    /**
     * When a blocked incoming call converges at its deadline it **must not remove the call in the registration slot**: it was never registered, and the slot holds
     * our ongoing call. The guard is the callId claim in TelecomGatewayImpl.disconnect (same rule in the fake).
     */
    @Test
    fun interceptedIncomingDeadlineDoesNotDisconnectTheOngoingCall() = withSyncedClock {
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")
        // Deadline already passed: under `Dispatchers.Unconfined`, startRingTimer synchronously triggers onRingDeadlineReached before onIncomingSession
        // returns; the recheck below just exercises the other entry point too
        coordinator.onIncomingSession(
            oneToOne("c2").copy(deadline = CallDeadline(CallDeadline.Kind.RING, 1L)),
            displayName = "Alice",
            address = "pk-alice",
        )

        coordinator.recheckRingDeadlines()

        assertTrue("Must not remove the ongoing call", telecom.disconnected.isEmpty())
        assertNull("The blocked session must still clean itself up", store["c2"])
        assertNotNull("The ongoing call is unaffected", store["c1"])
    }

    /**
     * A call arriving while a start command is in flight (credential HTTP not back yet, mediaCallId still null) is blocked too:
     * on a weak network this window lasts a second or two, and checking only mediaCallId would miss it.
     */
    @Test
    fun incomingWhileStartCommandInFlightIsIntercepted() {
        // Credentials not back yet: mediaCallId is still null, and only the start lock in inFlight shows we're dialing
        api.createOneToOneGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")

        coordinator.onIncomingSession(oneToOne("c2"), displayName = "Alice", address = "pk-alice")

        assertTrue("Must not register an incoming call while dialing", telecom.registered.isEmpty())

        api.createOneToOneGate?.complete(Unit)
    }

    /**
     * During a call, an END for **another** group call that ended: clean up only its own session, never touch our ongoing call;
     * there's only one system call registration slot, and `telecom.disconnect` hitting the wrong one would drop the call the user is on.
     */
    @Test
    fun dismissOfAnotherCallDoesNotTouchTheOngoingCall() {
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")
        // Another group call: banner state, or the blocked kind (see onIncomingSession)
        store.put(group())

        coordinator.onDismissed(
            "g1",
            TelecomDisconnectCause.LOCAL,
            keepSession = false,
            reason = CallEndReason.REMOTE_ENDED,
        )

        assertTrue("Must not remove the ongoing call", telecom.disconnected.isEmpty())
        assertEquals("Must not leave the room we're in", 0, mediaGateway.leaveCount)
        assertEquals("Must not stop the in-call foreground service", 0, foreground.stopCount)
        assertNull("The ended call must still clean itself up", store["g1"])
        assertNotNull("The ongoing call is unaffected", store["c1"])
    }

    /**
     * Sign-out **cleans up unconditionally**: the call in the registration slot may no longer be in the session table (`replaceWithSnapshot` deletes ringing
     * sessions), so cleaning up by callId might catch nothing; the registration slot would outlive sign-out, and no later incoming call could reach
     * the system call UI.
     */
    @Test
    fun loggedOutDisconnectsTelecomEvenWhenTheSessionIsAlreadyGone() {
        coordinator.onIncomingSession(oneToOne(), displayName = "Alice", address = "pk-alice")
        store.remove("c1")

        coordinator.onLoggedOut()

        assertEquals(listOf("c1" to TelecomDisconnectCause.LOCAL), telecom.disconnected)
    }

    /**
     * 1v1 caller: joining locally doesn't mean connected. `setActive` stops ringback, so it must wait for Stream's remote
     * `participant-joined`, otherwise ringback stops before the other side answers.
     */
    @Test
    fun outgoingOneToOneActivatesOnlyAfterRemoteJoins() {
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")

        assertEquals(listOf("room-c1"), mediaGateway.joined)
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
        assertEquals(CallCommandResult.MediaJoined("cmd-1", "c1"), results.last())
        assertTrue("Must not setActive on local join, or ringback stops early", telecom.activated.isEmpty())
        assertTrue("Joining alone must not show connected", toasts.isEmpty())

        mediaGateway.remoteJoined()

        assertEquals(listOf("c1"), telecom.activated)
        assertEquals(listOf("Connected"), toasts)
    }

    @Test
    fun connectedToastIsShownOnceForEveryCallTypeWithoutVideoTracks() {
        for (chatType in ChatType.entries) {
            for (isVideo in listOf(false, true)) {
                for (isOutgoing in listOf(false, true)) {
                    val callId = "$chatType-$isVideo-$isOutgoing"
                    toasts.clear()
                    mediaGateway.joinGate = CompletableDeferred()
                    val credential = credentials(callId, chatType).copy(isVideo = isVideo)
                    if (isOutgoing) {
                        if (chatType == ChatType.ONE_TO_ONE) {
                            api.oneToOneResult = Result.success(credential)
                            coordinator.startOneToOne("conv", videoRequested = isVideo)
                        } else {
                            api.groupResult = Result.success(credential)
                            coordinator.startOrJoinGroup("conv", videoRequested = isVideo, invitees = listOf("pk1"))
                        }
                    } else {
                        val session = if (chatType == ChatType.ONE_TO_ONE) {
                            oneToOne(callId).copy(isVideo = isVideo)
                        } else {
                            group().copy(callId = callId, isVideo = isVideo)
                        }
                        store.put(session)
                        assertTrue("An unanswered incoming call must not show connected", toasts.isEmpty())
                        api.acceptChatType = chatType
                        api.acceptIsVideo = isVideo
                        coordinator.accept(callId)
                    }
                    assertTrue("Just starting to join must not show connected: $callId", toasts.isEmpty())
                    mediaGateway.remoteJoined()
                    assertTrue("Must not show connected before joining succeeds: $callId", toasts.isEmpty())

                    mediaGateway.joinGate?.complete(Unit)

                    assertEquals(callId, listOf("Connected"), toasts)
                    mediaGateway.remoteJoined("another-remote")
                    mediaGateway.audioDevice(AudioDeviceId.SPEAKERPHONE)
                    assertEquals("Participant and device changes must not repeat the prompt: $callId", listOf("Connected"), toasts)
                    coordinator.hangUp(callId)
                    if (chatType == ChatType.GROUP) {
                        api.acceptChatType = chatType
                        api.acceptIsVideo = isVideo
                        mediaGateway.joinGate = CompletableDeferred()
                        coordinator.accept(callId)
                        mediaGateway.remoteJoined()
                        assertEquals("Must not prompt before rejoining succeeds: $callId", listOf("Connected"), toasts)

                        mediaGateway.joinGate?.complete(Unit)

                        assertEquals("Rejoining the same group call should prompt again: $callId", listOf("Connected", "Connected"), toasts)
                        mediaGateway.remoteLeft()
                        mediaGateway.remoteJoined()
                        assertEquals("Member changes after rejoining must not repeat the prompt: $callId", listOf("Connected", "Connected"), toasts)
                        coordinator.hangUp(callId)
                    }
                    store.remove(callId)
                }
            }
        }
    }

    /**
     * The caller's ringback starts once the server has created the session and the media FGS is up, **without waiting to join**: credentials to
     * `joined-meeting` can take a second or two on a weak network, and silence would make the user think the call didn't go out. Ringing before the FGS
     * can't get call audio focus, so playing music wouldn't stop; both edges must be locked down.
     */
    @Test
    fun outgoingRingsBackAfterForegroundServiceAndBeforeJoiningTheRoom() {
        mediaGateway.joinGate = CompletableDeferred()

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-ringback")

        assertEquals("Ringback must play before joining", listOf("c1"), telecom.ringbacks)
        assertEquals("Not joined yet at this point", emptyList<String>(), mediaGateway.joined)
        assertTrue("The media FGS must be up before ringing starts", foreground.started.contains("c1"))

        mediaGateway.joinGate?.complete(Unit)
    }

    /**
     * A group caller works like a 1v1 caller: joining locally only means "Calling", and ringback plays until the first member actually joins
     *; `setActive` stops ringing, so a group caller can't set active on local join either.
     * Groups **joining an existing call** are excluded; see groupActivatesOnLocalJoin.
     */
    @Test
    fun outgoingGroupRingsBackAndActivatesOnlyAfterRemoteJoins() {
        api.groupResult = Result.success(credentials("g1", ChatType.GROUP))

        coordinator.startOrJoinGroup("conv", videoRequested = true, invitees = listOf("pk1"))

        assertEquals(listOf("g1"), telecom.ringbacks)
        assertTrue("Must not setActive on local join, or ringback stops early", telecom.activated.isEmpty())

        mediaGateway.remoteJoined()

        assertEquals(listOf("g1"), telecom.activated)
        assertEquals(listOf("Connected"), toasts)
        mediaGateway.remoteLeft()
        mediaGateway.remoteJoined()
        assertEquals("Members rejoining after all left must not repeat the prompt", listOf("Connected"), toasts)
    }

    @Test
    fun repeatedStartWhileFirstRequestIsInFlightCompletesWithBusyResult() {
        api.createOneToOneGate = CompletableDeferred()
        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-1")

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-2")

        assertEquals(CallCommandResult.BusyWithAnotherCall("cmd-2", null), results.last())
        api.createOneToOneGate?.complete(Unit)
    }

    @Test
    fun apiErrorUsesUnifiedFailureWithoutResponseData() {
        val error = ApiHttpException(40902, "callee busy")
        api.oneToOneResult = Result.failure(error)

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-busy")

        assertEquals(CallCommandResult.TransportFailure("cmd-busy", null, error), results.last())
    }

    @Test
    fun outgoingJoinPastDeadlineFailsAndClosesCall() {
        api.oneToOneResult = Result.success(
            credentials(
                "c1",
                ChatType.ONE_TO_ONE,
                deadline = CallDeadline(CallDeadline.Kind.FIRST_JOIN, 0),
            ),
        )

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-timeout")

        assertTrue(mediaGateway.joined.isEmpty())
        assertTrue(mediaGateway.captureStopped)
        assertEquals(1, mediaGateway.leaveCount)
        assertEquals(listOf("c1" to TelecomDisconnectCause.ERROR), telecom.disconnected)
        assertNull(store["c1"])
        val failure = results.last() as CallCommandResult.MediaJoinFailed
        assertEquals("cmd-timeout", failure.commandId)
        assertTrue(failure.cause is TimeoutException)
    }

    /** A response missing the deadline no longer rejects the whole call: join as usual, with the limit falling back to joinBeforeDeadline's local fallback. */
    @Test
    fun missingJoinDeadlineStillJoins() {
        api.oneToOneResult = Result.success(
            credentials("c1", ChatType.ONE_TO_ONE, deadline = null),
        )

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-missing-deadline")

        assertEquals(listOf("room-c1"), mediaGateway.joined)
        assertEquals(CallCommandResult.MediaJoined("cmd-missing-deadline", "c1"), results.last())
    }

    @Test
    fun joinExceptionFailsAndReleasesMediaSession() {
        mediaGateway.joinFailure = IllegalStateException("mediaGateway crashed")

        coordinator.startOneToOne("conv", videoRequested = false, commandId = "cmd-join-exception")

        assertNull(store["c1"])
        assertTrue(mediaGateway.captureStopped)
        assertEquals(1, mediaGateway.leaveCount)
        assertEquals(listOf("c1" to TelecomDisconnectCause.ERROR), telecom.disconnected)
        assertTrue(results.last() is CallCommandResult.MediaJoinFailed)
    }

    /**
     * After the 1v1 peer leaves only we remain: stop capture + leave. But **don't rule the terminal state**: hang-up and drop look the same
     * on the client, so no HTTP; the local session and presentation are cleaned up immediately, and the outcome is still ruled by the server.
     */
    @Test
    fun oneToOneLeavesEmptyRoomAfterRemoteLeft() {
        coordinator.startOneToOne("conv", videoRequested = false)
        mediaGateway.remoteJoined()
        api.calls.clear()

        mediaGateway.remoteLeft()

        assertEquals(1, mediaGateway.leaveCount)
        assertTrue(mediaGateway.captureStopped)
        assertTrue("No HTTP at all: the server rules the terminal state", api.calls.isEmpty())
        assertNull(store["c1"])
    }

    /** In a group the room stays when someone leaves; we must never leave along with them. */
    @Test
    fun groupDoesNotLeaveWhenAParticipantLeaves() {
        store.put(group())
        // Credentials overwrite the local session: with the wrong type this call would be treated as 1v1 and leave when the peer leaves
        api.acceptChatType = ChatType.GROUP
        coordinator.accept("g1")
        mediaGateway.remoteJoined()

        mediaGateway.remoteLeft()

        assertEquals(0, mediaGateway.leaveCount)
    }

    /** The peer never joined while calling; that doesn't mean "the room is empty", so don't leave. */
    @Test
    fun outgoingCallDoesNotLeaveBeforeRemoteEverJoined() {
        coordinator.startOneToOne("conv", videoRequested = false)

        mediaGateway.remoteLeft()

        assertEquals(0, mediaGateway.leaveCount)
    }

    /**
     * At the moment the callee answers and joins, `participants()` may not have the peer yet (`participant-joined` arrives later);
     * the room "looks empty" then, and we must never leave because of it.
     */
    @Test
    fun acceptedCallDoesNotLeaveWhileRemoteJoinIsStillInFlight() {
        store.put(oneToOne())

        coordinator.accept("c1")

        assertEquals(0, mediaGateway.leaveCount)
    }

    /** Groups follow a meeting-room model: joining locally means joined, regardless of whether anyone else is in the room. */
    @Test
    fun groupActivatesOnLocalJoin() {
        store.put(group())
        coordinator.accept("g1")

        assertEquals(listOf("g1"), telecom.activated)
    }

    /** The media FGS must be alive while a media session exists: answering brings it up before dispatching HTTP. */
    @Test
    fun acceptStartsForegroundServiceBeforeHttp() {
        store.put(oneToOne())
        coordinator.accept("c1")

        // After the response it's called again with the actual is_video (start means "start or upgrade type"); here we only care that it precedes HTTP
        assertEquals("c1", foreground.started.first())
        assertEquals(listOf("accept:c1"), api.calls)
    }

    /** Failing to start is a command failure: don't send /accept, end the system call, never "continue without an FGS". */
    @Test
    fun acceptAbortsWhenForegroundServiceUnavailable() {
        store.put(oneToOne())
        foreground.available = false

        coordinator.accept("c1")

        assertTrue(api.calls.isEmpty())
        assertTrue(mediaGateway.joined.isEmpty())
        assertEquals(listOf("c1" to TelecomDisconnectCause.ERROR), telecom.disconnected)
        assertTrue(results.last() is CallCommandResult.ForegroundServiceUnavailable)
    }

    /** With the session gone, the FGS has no reason to exist. */
    @Test
    fun hangUpStopsForegroundService() {
        store.put(group())
        coordinator.accept("g1")

        coordinator.hangUp("g1")

        assertTrue(foreground.stopCount > 0)
    }

    /** A denied permission doesn't send /end on the user's behalf: the call keeps ringing for 45s until the server converges. */
    @Test
    fun permissionDeniedDoesNotEndTheCall() {
        store.put(oneToOne())

        coordinator.onPermissionDenied("c1", "cmd-1", listOf(android.Manifest.permission.RECORD_AUDIO))

        assertTrue(api.calls.isEmpty())
        assertTrue(results.last() is CallCommandResult.PermissionDenied)
    }

    /**
     * Deadline checks only happen **once synced**; tests default to an unsynced clock, so `CallClock` always says "not expired".
     * Restore right after use: the interval is process-wide, and leaving it set would leak into other cases in the same batch.
     */
    private fun withSyncedClock(block: () -> Unit) {
        // Both intervals are always written together, see CallClock's KDoc; writing only one would make it inaccurate in future
        TimestampHolder.interval = 0
        MossSDK.setTimestampInterval(0)
        try {
            block()
        } finally {
            TimestampHolder.interval = null
            MossSDK.setTimestampInterval(0) // MossSDK's copy starts at 0, so there's no "unsynced" state to restore
        }
    }

    /**
     * The screen needs to know why on the very tick the session disappears: the reason must be written to endedCalls **before** deleting the session,
     * otherwise on the tick in between the screen would treat "ring timeout" as an ordinary close.
     */
    @Test
    fun dismissRecordsEndReasonBeforeRemovingSession() {
        coordinator.startOneToOne("conv", videoRequested = false)
        api.calls.clear()
        val seen = mutableListOf<Pair<Boolean, CallEndReason?>>()
        scope.launch {
            combine(store.sessions, coordinator.endedCalls) { sessions, ended ->
                (sessions["c1"] == null) to ended["c1"]
            }.collect { seen += it }
        }

        coordinator.onDismissed(
            "c1",
            TelecomDisconnectCause.MISSED,
            keepSession = false,
            reason = CallEndReason.TIMEOUT,
        )

        assertNull(store["c1"])
        assertEquals(CallEndReason.TIMEOUT, coordinator.endedCalls.value["c1"])
        assertTrue("The correct reason must already exist when the session is deleted", seen.none { (gone, reason) -> gone && reason != CallEndReason.TIMEOUT })
        assertTrue("No extra /end when the server has already ended it", api.calls.isEmpty())
    }

    /**
     * The caller is kicked from the room after joining but before the peer joins (signaling timeout): don't sit on "Calling" for 45s;
     * end it as a media failure: send `/end` best-effort and record ERROR.
     */
    @Test
    fun oneToOneDroppedBeforeConnectEndsWithError() {
        coordinator.startOneToOne("conv", videoRequested = false)
        api.calls.clear()

        mediaGateway.kicked()

        assertEquals(listOf("end:c1"), api.calls)
        assertNull(store["c1"])
        assertEquals(CallEndReason.ERROR, coordinator.endedCalls.value["c1"])
    }

    /** Once the SDK has left, clean up locally without waiting for the server terminal state that can't arrive while offline. */
    @Test
    fun oneToOneDropAfterConnectCleansUpLocally() {
        coordinator.startOneToOne("conv", videoRequested = false)
        mediaGateway.remoteJoined()
        api.calls.clear()

        mediaGateway.kicked()

        assertTrue("The server rules the terminal state", api.calls.isEmpty())
        assertNull(store["c1"])
        assertFalse(store.sessions.value.isBusy(joiningGroupId = null))
        assertNull(coordinator.endedCalls.value["c1"])
        assertEquals(listOf("c1" to TelecomDisconnectCause.REMOTE), telecom.disconnected)
        assertTrue(foreground.stopCount > 0)
    }

    @Test
    fun acceptedCallDropCleansUpAndAllowsAnotherCall() {
        store.put(oneToOne())
        coordinator.accept("c1")
        mediaGateway.remoteJoined()
        api.calls.clear()

        mediaGateway.kicked()

        assertNull(store["c1"])
        assertTrue(api.calls.isEmpty())
        assertEquals(listOf("c1" to TelecomDisconnectCause.REMOTE), telecom.disconnected)
        coordinator.startOneToOne("conv", videoRequested = false)
        mediaGateway.remoteJoined()
        assertEquals(MediaPhase.JOINED, mediaGateway.state.value.phase)
        assertEquals(listOf("c1", "c1"), telecom.activated)
    }

    @Test
    fun groupDropCleansUpAndKeepsRejoinableBanner() {
        store.put(group())
        api.acceptChatType = ChatType.GROUP
        coordinator.accept("g1")
        api.calls.clear()

        mediaGateway.kicked()

        val banner = store["g1"] as CallSession.Group
        assertEquals(MediaPhase.NONE, banner.mediaPhase)
        assertNull(banner.inviteDeadlineAt)
        assertFalse(store.sessions.value.isBusy(joiningGroupId = null))
        assertTrue(api.calls.isEmpty())
        assertEquals(listOf("g1" to TelecomDisconnectCause.REMOTE), telecom.disconnected)
        assertTrue(foreground.stopCount > 0)
        coordinator.accept("g1")
        assertEquals(MediaPhase.JOINED, mediaGateway.state.value.phase)
        assertEquals(listOf("g1", "g1"), telecom.activated)
        coordinator.hangUp("g1")
        assertEquals("end:g1", api.calls.last())
    }

    @Test
    fun pendingEndCannotLeaveRejoinedGroupAfterSdkDrop() {
        store.put(group())
        api.acceptChatType = ChatType.GROUP
        coordinator.accept("g1")
        val pendingEnd = CompletableDeferred<Unit>()
        api.endGate = pendingEnd
        coordinator.hangUp("g1")
        mediaGateway.kicked()

        coordinator.accept("g1")
        pendingEnd.complete(Unit)

        assertEquals(MediaPhase.JOINED, mediaGateway.state.value.phase)
        assertEquals(MediaPhase.JOINED, store["g1"]?.mediaPhase)
        assertNull(coordinator.endedCalls.value["g1"])
        mediaGateway.kicked()
        assertFalse(store.sessions.value.isBusy(joiningGroupId = null))
        assertEquals(2, telecom.disconnected.size)
    }

    @Test
    fun dropBeforeConnectCleansUpWhileEndRequestIsPending() {
        coordinator.startOneToOne("conv", videoRequested = false)
        val pendingEnd = CompletableDeferred<Unit>()
        api.endGate = pendingEnd

        mediaGateway.kicked()

        assertNull(store["c1"])
        assertEquals(CallEndReason.ERROR, coordinator.endedCalls.value["c1"])
        assertTrue(foreground.stopCount > 0)
        pendingEnd.complete(Unit)
    }

    /**
     * A group voice call where nobody joins after creation: at the threshold the coordinator hangs up for the user (`/end` means "I'm leaving"; the server converges the room via
     * empty-room grace), recording GROUP_NO_JOIN_TIMEOUT so the screen prompts once after closing.
     */
    @Test
    fun groupAloneTimeoutHangsUp() {
        val impatient = CallSessionCoordinator(
            scope, api, store, mediaGateway, telecom, foreground,
            toast = toasts::add,
            groupNoJoinTimeoutMillis = 0,
        )

        impatient.startOrJoinGroup("conv", videoRequested = false, invitees = listOf("m1"))

        assertEquals("end:g1", api.calls.last())
        assertEquals(CallEndReason.GROUP_NO_JOIN_TIMEOUT, impatient.endedCalls.value["g1"])
    }

    /** Once someone has joined it's no longer "nobody joined": the timer is cancelled permanently, and the room emptying later won't auto hang up. */
    @Test
    fun groupAloneTimerCancelsOnceSomeoneJoined() {
        val impatient = CallSessionCoordinator(
            scope, api, store, mediaGateway, telecom, foreground,
            toast = toasts::add,
            groupNoJoinTimeoutMillis = 60_000,
        )
        impatient.startOrJoinGroup("conv", videoRequested = false, invitees = listOf("m1"))
        api.calls.clear()

        mediaGateway.remoteJoined()
        mediaGateway.remoteLeft()

        assertTrue(api.calls.isEmpty())
        assertNull(impatient.endedCalls.value["g1"])
    }

    /**
     * Two consecutive incoming calls both preset to earpiece: the device value doesn't change, but it must be resent to Telecom for every registered call; Telecom clears
     * the selected device on register, and without resending we can't take back the speaker the system switched to on answer (observed on MIUI: "earpiece icon, sound on speaker").
     * Don't send when the registration is cleared (hang-up cleanup), so the just-cleared selection isn't carried into idle.
     */
    @Test
    fun audioDeviceResentToTelecomOnEveryRegistration() {
        mediaGateway.audioDevice(AudioDeviceId.EARPIECE)
        telecom.state.value = TelecomState(registeredCallId = "c1")
        telecom.state.value = TelecomState()
        telecom.state.value = TelecomState(registeredCallId = "c2")

        assertEquals(listOf(AudioDeviceId.EARPIECE, AudioDeviceId.EARPIECE), telecom.audioEndpoints)
    }

    private fun oneToOne(callId: String = "c1") = CallSession.OneToOne(
        callId = callId,
        conversationId = "conv",
        isVideo = false,
        state = CallServerState.RINGING,
        stateVersion = 3,
    )

    private fun group() = CallSession.Group(
        callId = "g1",
        conversationId = "conv",
        isVideo = true,
        state = CallServerState.ACTIVE,
        stateVersion = 2,
    )
}
