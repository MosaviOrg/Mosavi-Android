package io.mosavi.android.call.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.CallSessionCoordinator
import io.mosavi.android.call.domain.CallSessionStore
import io.mosavi.android.call.domain.FakeCallApi
import io.mosavi.android.call.domain.FakeForegroundController
import io.mosavi.android.call.domain.FakeMediaGateway
import io.mosavi.android.call.domain.FakeTelecomGateway
import io.mosavi.android.call.domain.initMossSdkForTest
import io.mosavi.android.call.model.res.ActiveSnapshot
import io.mosavi.android.call.telecom.TelecomDisconnectCause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch

/** Covers downstream event normalization and termination semantics. */
@RunWith(AndroidJUnit4::class)
class CallEventSynchronizerTest {

    @Before
    fun setUp() = initMossSdkForTest()

    private val scope = CoroutineScope(Dispatchers.Unconfined)
    private val store = CallSessionStore()
    private val telecom = FakeTelecomGateway()
    private val coordinator =
        CallSessionCoordinator(
            scope,
            FakeCallApi(),
            store,
            FakeMediaGateway(),
            telecom,
            FakeForegroundController(),
        )
    private val api = FakeCallApi()
    private val sync = CallEventSynchronizer(scope, api, store, coordinator)

    /** A call.incoming received on cold start with a version far above 0 must still create the session and ring immediately, without waiting for a snapshot. */
    @Test
    fun incomingCallBuildsSessionAndRings() {
        sync.onDownstreamMessage(
            envelope(
                CMD_INCOMING,
                oneToOne(state = "RINGING", version = 3, isVideo = true),
            ),
        )

        val session = store["c1"] as CallSession.OneToOne
        assertEquals(CallServerState.RINGING, session.state)
        assertEquals(3L, session.stateVersion)
        assertEquals("pk1", session.callerPubkey)
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
    }

    /** Push payloads have no cmd envelope and `extra` is the single-call snapshot itself; it must still create the session and ring. */
    @Test
    fun pushPayloadRingsWithoutEnvelope() {
        sync.onPushPayload(oneToOne(state = "RINGING", version = 3), hasVoipData = true)

        val session = store["c1"] as CallSession.OneToOne
        assertEquals(CallServerState.RINGING, session.state)
        assertEquals(3L, session.stateVersion)
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
    }

    /** With no local session for this call, a terminal push (a close event arriving after collapse key replacement) must not ring as an incoming call. */
    @Test
    fun terminalPushPayloadDoesNotRing() {
        sync.onPushPayload(oneToOne(state = "MISSED", version = 3), hasVoipData = true)

        assertNull(store["c1"])
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    /**
     * `ANSWERED` isn't terminal, but it means "answered elsewhere, this device should wrap up". Without blocking it when there's no local session,
     * a device that only received this one after collapse key replacement would ring for a call already answered elsewhere.
     */
    @Test
    fun answeredPushPayloadDoesNotRing() {
        sync.onPushPayload(oneToOne(state = "ANSWERED", version = 3), hasVoipData = true)

        assertNull(store["c1"])
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    /**
     * **When the call already exists locally, a terminal push must be consumed**: on a device woken by FCM with WS not yet connected, the caller's hang-up
     * push is the callee's only way to learn the call was cancelled. Dropping it would keep the banner ringing until timeout, and tapping decline on the notification
     * would hit hangUp's "session no longer exists" branch.
     */
    @Test
    fun terminalPushDismissesRingingCall() {
        givenRingingCall()

        sync.onPushPayload(oneToOne(state = "CANCELED", version = 5), hasVoipData = true)

        assertNull(store["c1"])
        assertEquals(listOf("c1" to TelecomDisconnectCause.LOCAL), telecom.disconnected)
    }

    /**
     * `ANSWERED` means "answered elsewhere"; though not terminal, it still wraps up. With the call present locally, the push must take this path,
     * symmetric with the WS path's answeredElsewhereEndsSession.
     */
    @Test
    fun answeredPushEndsSession() {
        givenRingingCall()

        sync.onPushPayload(oneToOne(state = "ANSWERED", version = 5), hasVoipData = true)

        assertNull(store["c1"])
        assertEquals(
            listOf("c1" to TelecomDisconnectCause.ANSWERED_ELSEWHERE),
            telecom.disconnected,
        )
    }

    /** A group invite push carries the user's own `inviteDeadlineAt`, so it must ring even if the room state is already ACTIVE. */
    @Test
    fun groupInvitePushRings() {
        sync.onPushPayload(group(state = "ACTIVE", version = 1), hasVoipData = true)

        assertNotNull(store["g1"])
        assertEquals(listOf("g1"), telecom.registered.map { it.callId })
    }

    /** Banners pushed to in-room members carry no `inviteDeadlineAt`: they only mean "the group has a call to join", so nothing is registered or rung. */
    @Test
    fun groupBannerPushDoesNotRing() {
        sync.onPushPayload(group(state = "ACTIVE", version = 1, inviteDeadline = null), hasVoipData = true)

        assertNull(store["g1"])
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    /**
     * `extra` is a field shared by all pushes, and other shapes may also loosely parse into a payload whose call can't be identified.
     * Build it as "valid snapshot but missing callId": with JSON that fails to parse, both gates assert the same, so we couldn't tell which one was taken.
     */
    @Test
    fun pushPayloadWithoutCallIdIsDropped() {
        sync.onPushPayload("""{"chatType":1,"conversationId":"pk1","state":"RINGING"}""", hasVoipData = true)

        assertEquals(emptyList<CallSession>(), store.sessions.value.values.toList())
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    /**
     * Though ANSWERED isn't terminal, a `call.end` still wraps up: if the session were kept while this device is in the room,
     * it could neither leave Stream nor close the call screen, and the user would see a call that "won't hang up".
     */
    @Test
    fun answeredElsewhereEndsSession() {
        givenRingingCall()

        sync.onDownstreamMessage(
            envelope(CMD_END, oneToOne(state = "ANSWERED", version = 5)),
        )

        assertNull(store["c1"])
        assertEquals(
            listOf("c1" to TelecomDisconnectCause.ANSWERED_ELSEWHERE),
            telecom.disconnected,
        )
    }

    /** When the server adds a new state, keep the current presentation; old clients must not hang up by mistake. */
    @Test
    fun unknownStateKeepsCurrentPresentation() {
        givenRingingCall()

        sync.onDownstreamMessage(
            envelope(CMD_END, oneToOne(state = "NEW_SERVER_STATE", version = 5)),
        )

        val session = store["c1"] as CallSession.OneToOne
        assertEquals(CallServerState.RINGING, session.state)
        assertEquals(emptyList<Pair<String, TelecomDisconnectCause>>(), telecom.disconnected)
    }

    @Test
    fun terminalDismissRemovesSession() {
        givenRingingCall()

        sync.onDownstreamMessage(
            envelope(CMD_END, oneToOne(state = "MISSED", version = 5)),
        )

        assertNull(store["c1"])
        assertEquals(listOf("c1" to TelecomDisconnectCause.MISSED), telecom.disconnected)
    }

    /**
     * A group `call.end` only deletes the session on terminal states: `ACTIVE` means "no longer invited but the call is still going",
     * so the banner must stay.
     */
    @Test
    fun groupDismissKeepsBannerUnlessTerminal() {
        sync.onDownstreamMessage(
            envelope(CMD_GROUP_BANNER, group(state = "ACTIVE", version = 1)),
        )
        assertNotNull(store["g1"])

        sync.onDownstreamMessage(
            envelope(CMD_END, group(state = "ACTIVE", version = 2)),
        )
        assertNotNull(store["g1"])

        sync.onDownstreamMessage(
            envelope(CMD_END, group(state = "ENDED", version = 3)),
        )
        assertNull(store["g1"])
    }

    /**
     * Real-time convergence of invite changes relies on the server pushing a `call.group.banner` with `members`: **the full list**,
     * replaced wholesale when present, local list kept when absent. It's the only channel for the caller to see "the callee declined and left the ringing tier";
     * the client has no other criterion.
     */
    @Test
    fun groupBannerMembersReplaceTheRingingList() {
        sync.onDownstreamMessage(
            envelope(
                CMD_GROUP_BANNER,
                group(
                    state = "ACTIVE",
                    version = 1,
                    members = """[{"userPubkey":"pk2","status":"already_ringing"},
                        {"userPubkey":"pk3","status":"already_ringing"}]""",
                ),
            ),
        )
        assertEquals(listOf("pk2", "pk3"), (store["g1"] as CallSession.Group).ringingMembers)

        // pk2 declines: the server sends the shortened full list
        sync.onDownstreamMessage(
            envelope(
                CMD_GROUP_BANNER,
                group(
                    state = "ACTIVE",
                    version = 2,
                    members = """[{"userPubkey":"pk3","status":"already_ringing"}]""",
                ),
            ),
        )
        assertEquals(listOf("pk3"), (store["g1"] as CallSession.Group).ringingMembers)

        // Events without members don't clear the list ("this payload didn't say", see mergeOnto)
        sync.onDownstreamMessage(envelope(CMD_GROUP_BANNER, group(state = "ACTIVE", version = 3)))
        assertEquals(listOf("pk3"), (store["g1"] as CallSession.Group).ringingMembers)
    }

    /**
     * A group invitee receives the banner first and then the incoming call at the same version (device log: banner v=3 → incoming v=3).
     * The banner only displays; the later incoming call must still ring. Only a second arrival in the same round (same inviteDeadlineAt) is a true duplicate.
     */
    @Test
    fun incomingAfterSameVersionBannerStillRings() {
        val firstRound = Long.MAX_VALUE - 1
        sync.onDownstreamMessage(envelope(CMD_GROUP_BANNER, group(state = "ACTIVE", version = 3)))
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })

        sync.onDownstreamMessage(
            envelope(CMD_INCOMING, group(state = "ACTIVE", version = 3, inviteDeadline = firstRound)),
        )
        assertEquals(listOf("g1"), telecom.registered.map { it.callId })

        // WS + Push double delivery: a second arrival of the same round's incoming call is not presented again
        sync.onPushPayload(
            group(state = "ACTIVE", version = 3, inviteDeadline = firstRound),
            hasVoipData = true,
        )
        assertEquals(listOf("g1"), telecom.registered.map { it.callId })

        // Re-invited in the same call after declining: the deadline is later, so it's a new round and rings again
        sync.onDownstreamMessage(envelope(CMD_END, group(state = "ACTIVE", version = 4)))
        sync.onDownstreamMessage(envelope(CMD_INCOMING, group(state = "ACTIVE", version = 5)))
        assertEquals(listOf("g1", "g1"), telecom.registered.map { it.callId })
    }

    /**
     * The answered-elsewhere stop-ringing END has the same version as the banner, and the banner arrives first (observed on Xiaomi: banner v4 → end v4 ACTIVE):
     * regardless of version, END still stops ringing and downgrades to a banner.
     */
    @Test
    fun stopRingingEndAfterSameVersionBannerStillStops() {
        sync.onDownstreamMessage(envelope(CMD_INCOMING, group(state = "ACTIVE", version = 3)))
        sync.onDownstreamMessage(envelope(CMD_GROUP_BANNER, group(state = "ACTIVE", version = 4)))

        sync.onDownstreamMessage(envelope(CMD_END, group(state = "ACTIVE", version = 4)))

        assertEquals("g1", telecom.disconnected.single().first)
        assertNotNull(store["g1"])
    }

    /**
     * A terminal state for a call not present locally: **not stored, but presentation is still cleaned up**.
     *
     * Not stored: put followed immediately by finish's delete would flash visibly to subscribers. WS and Push double delivery at the same version
     * is normal; the first consumes and deletes the session, and the later one takes exactly this path. Presentation is still cleaned up: that's the only automatic
     * cleanup chance when "the session is gone but it's still ringing". Asserting only the first half would let a "drop everything" regression pass too.
     */
    @Test
    fun terminalEventForUnknownCallCleansUpWithoutLanding() {
        val seen = mutableListOf<Set<String>>()
        val watcher = CoroutineScope(Dispatchers.Unconfined).launch {
            store.sessions.collect { seen += it.keys.toSet() }
        }

        sync.onDownstreamMessage(
            envelope(CMD_END, oneToOne(state = "CANCELED", version = 5)),
        )
        watcher.cancel()

        assertNull(store["c1"])
        assertTrue("Session must not flash on sessions, observed $seen", seen.all { it.isEmpty() })
        assertEquals(listOf("c1" to TelecomDisconnectCause.LOCAL), telecom.disconnected)
    }

    /**
     * A terminal `call.incoming` is a malformed server event. Without a local session for this call it should be neither stored nor presented; letting it through would
     * start ringing for a call with no session: the user hears the ringtone, the UI can draw nothing, and nobody can dismiss it.
     */
    @Test
    fun terminalIncomingForUnknownCallDoesNotRing() {
        sync.onDownstreamMessage(
            envelope(CMD_INCOMING, oneToOne(state = "CANCELED", version = 5)),
        )

        assertNull(store["c1"])
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    /** Terminal states wrap up regardless of version; after a terminal state, a late incoming event for the same call no longer rings. */
    @Test
    fun terminalEndWinsRegardlessOfVersion() {
        givenRingingCall()

        sync.onDownstreamMessage(
            envelope(CMD_END, oneToOne(state = "MISSED", version = 2)),
        )
        assertNull(store["c1"])
        assertEquals(listOf("c1" to TelecomDisconnectCause.MISSED), telecom.disconnected)

        givenRingingCall()
        assertNull(store["c1"])
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
    }

    /** An unrecognized cmd shouldn't create half a session. */
    @Test
    fun unknownCommandIsIgnored() {
        sync.onDownstreamMessage(
            envelope("call.something", oneToOne(state = "RINGING", version = 3)),
        )

        assertEquals(emptyList<CallSession>(), store.sessions.value.values.toList())
    }

    /** Ordinary WS messages outside the call category are passed through. */
    @Test
    fun nonCallMessageIsIgnored() {
        sync.onDownstreamMessage("""["EVENT","sub-1",{"kind":4}]""")

        assertEquals(emptyList<CallSession>(), store.sessions.value.values.toList())
    }

    /**
     * In envelopes with `encrypt_key`, `data` is a ciphertext **string** (same shape as HomeApp / MomentsUtils).
     * The test process has no session key and can't decrypt; it must be dropped quietly without crashing the whole parsing path.
     */
    @Test
    fun encryptedEnvelopeIsDroppedWithoutCrashing() {
        sync.onDownstreamMessage(
            """{"category":"$SWITCHBOARD_CATEGORY","encrypt_key":"ff00","data":"MDEyMzQ1Njc4OQ=="}""",
        )

        assertEquals(emptyList<CallSession>(), store.sessions.value.values.toList())
    }

    /**
     * WS and Push of the same round arrive concurrently: if dedup and presentation weren't under the same lock both would be presented,
     * running `telecom.register` twice; the second `addCall` is rejected and the incoming call gets marked degraded.
     */
    @Test
    fun concurrentDuplicateIncomingRegistersOnce() {
        val message = envelope(CMD_INCOMING, oneToOne(state = "RINGING", version = 3))
        val gate = CountDownLatch(1)
        val threads = List(2) {
            Thread {
                gate.await()
                sync.onDownstreamMessage(message)
            }.apply { start() }
        }
        gate.countDown()
        threads.forEach { it.join() }

        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
    }

    /**
     * A RINGING incoming call restored from a snapshot must keep ringing: `replaceWithSnapshot` only writes the store and touches neither Telecom
     * nor the ringtone, so on cold start / WS reconnect an incoming call only in the snapshot would become a silent session.
     */
    @Test
    fun snapshotRingingCallRegisters() {
        api.snapshotResult = Result.success(
            ActiveSnapshot(
                listOf(
                    CallSession.OneToOne(
                        callId = "c1",
                        conversationId = "pk1",
                        isVideo = false,
                        state = CallServerState.RINGING,
                        stateVersion = 3,
                        callerPubkey = "pk1",
                        deadline = CallDeadline(CallDeadline.Kind.RING, Long.MAX_VALUE),
                    ),
                ),
            ),
        )

        sync.syncActiveSnapshot()

        assertNotNull(store["c1"])
        assertEquals(listOf("c1"), telecom.registered.map { it.callId })
    }

    /** Group entries are "the group has a call to join" banners; snapshot restore shouldn't ring them as incoming calls. */
    @Test
    fun snapshotGroupEntryDoesNotRing() {
        api.snapshotResult = Result.success(
            ActiveSnapshot(
                listOf(
                    CallSession.Group(
                        callId = "g1",
                        conversationId = "gid",
                        isVideo = true,
                        state = CallServerState.ACTIVE,
                        stateVersion = 1,
                        groupId = "gid",
                        inviteDeadlineAt = Long.MAX_VALUE,
                    ),
                ),
            ),
        )

        sync.syncActiveSnapshot()

        assertNotNull(store["g1"])
        assertEquals(emptyList<String>(), telecom.registered.map { it.callId })
    }

    private fun givenRingingCall() = sync.onDownstreamMessage(
        envelope(CMD_INCOMING, oneToOne(state = "RINGING", version = 3)),
    )

    /** Switchboard forwarding envelope: the event envelope is in the outermost `data`. */
    private fun envelope(cmd: String, payload: String) =
        """{"category":"$SWITCHBOARD_CATEGORY",
            "data":{"cmd":"$cmd","occurredAt":1,"data":$payload}}"""

    /** Deadline is [Long.MAX_VALUE]: this case is about normalization, not expiry. */
    private fun oneToOne(state: String, version: Long, isVideo: Boolean = false) =
        """{"callId":"c1","chatType":1,"conversationId":"pk1","state":"$state",
            "stateVersion":$version,"isVideo":$isVideo,"callerPubkey":"pk1",
            "calleePubkey":"me","ringDeadlineAt":${Long.MAX_VALUE}}"""

    /** `inviteDeadline = null` builds a banner pushed to in-room members: the server only includes it for callees still ringing. */
    private fun group(
        state: String,
        version: Long,
        members: String? = null,
        inviteDeadline: Long? = Long.MAX_VALUE,
    ) =
        """{"callId":"g1","chatType":2,"conversationId":"gid","state":"$state",
            "stateVersion":$version,"isVideo":true,"groupId":"gid","inviterPubkey":"pk1"
            ${inviteDeadline?.let { ""","inviteDeadlineAt":$it""" }.orEmpty()}
            ${members?.let { ""","members":$it""" }.orEmpty()}}"""
}

private const val CMD_INCOMING = "call.incoming"
private const val CMD_END = "call.end"
private const val CMD_GROUP_BANNER = "call.group.banner"
