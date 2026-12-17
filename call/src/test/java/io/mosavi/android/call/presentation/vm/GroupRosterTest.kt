package io.mosavi.android.call.presentation.vm

import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.call.media.CallMediaState
import io.mosavi.android.call.media.MediaParticipant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Assembly and convergence of the in-room roster: the server list is a snapshot from issue time and can only shrink via who Stream has seen;
 * the in-room and pending lists must come from the same computation, or duplicate list keys occur.
 */
class GroupRosterTest {

    @Test
    fun `pending drops the members daily can see and self`() {
        val shown = pendingToShow(
            pending = listOf(SELF, PEER, OTHER),
            inRoom = setOf(PEER),
            seen = setOf(PEER),
            busy = emptySet(),
            self = SELF,
        )

        assertEquals(listOf(OTHER), shown)
    }

    /**
     * Busy people (the payload's `busyMembers`) do not enter the pending tier: they are in another call and not ringing at all; drawing them as a spinning
     * "calling" makes the user wait for someone who will not come. When the two tiers collide, busy wins.
     */
    @Test
    fun `pending drops the members who are busy elsewhere`() {
        val shown = pendingToShow(
            pending = listOf(PEER, OTHER),
            inRoom = emptySet(),
            seen = emptySet(),
            busy = setOf(OTHER),
            self = SELF,
        )

        assertEquals(listOf(PEER), shown)
    }

    /** When all three sources are empty (payload has no members, entry gave no list) nobody is drawn, rather than everyone. */
    @Test
    fun `pending is empty when no source provided a list`() {
        assertEquals(
            emptyList<String>(),
            pendingToShow(
                pending = emptyList(),
                inRoom = emptySet(),
                seen = emptySet(),
                busy = emptySet(),
                self = SELF,
            ),
        )
    }

    /**
     * Regression users actually saw: the callee answered and then hung up, so Stream no longer has them, while the server ringing list does not shrink;
     * without the seen latch they would jump from a room tile back to a spinning ringing avatar.
     */
    @Test
    fun `a member who joined and left does not fall back to ringing`() {
        val witness = RoomWitness().seeing(CALL_ID, setOf(PEER))
        // The peer left: Stream's in-room set is empty, but the latch still remembers them
        val afterLeave = witness.seeing(CALL_ID, emptySet())

        assertEquals(setOf(PEER), afterLeave.members)
        assertEquals(
            emptyList<String>(),
            pendingToShow(
                pending = listOf(PEER),
                inRoom = emptySet(),
                seen = afterLeave.members,
                busy = emptySet(),
                self = SELF,
            ),
        )
    }

    /**
     * Joining from the banner: both the entry list and the server's `roomMembers` say "they are already in the room", while in the first few hundred ms after joining
     * Stream has no remotes; without this tier the user taps join and sees only themselves.
     */
    @Test
    fun `joining from the banner shows the members daily has not reported yet`() {
        val shown = pendingToShow(
            // roomMembers (server) + ringingMembers + the banner list carried in by the entry: merging the three tiers produces duplicates
            pending = listOf(PEER, OTHER, PEER),
            inRoom = emptySet(),
            seen = emptySet(),
            busy = emptySet(),
            self = SELF,
        )

        assertEquals(listOf(PEER, OTHER), shown)
    }

    /**
     * Crash regression users actually saw: on the tick the peer joins they appear once in both the in-room and pending lists, the page keys its list
     * by pubkey, and duplicate keys crash in measure. Lists from the same computation never get out of step
     * (splitting into two derived flows collected separately by the page would).
     */
    @Test
    fun `a member daily just reported is not also pending`() {
        val roster = buildRoster(
            snapshot = CallMediaState(remotes = listOf(mediaParticipant(PEER))),
            // The server and banner lists still say they are "in the room", and Stream has only just seen them on this tick
            group = groupSession(MediaPhase.JOINED).copy(roomMembers = listOf(PEER)),
            seen = emptySet(),
            entry = listOf(PEER),
            self = SELF,
        )

        assertEquals(listOf(PEER), roster.inRoom.mapNotNull { it.userPubkey })
        assertEquals(emptyList<String>(), roster.pending)
    }

    /** Same account joining from several devices: two participants in Stream with the same pubkey; the page draws one tile. */
    @Test
    fun `the same account joined twice takes one tile`() {
        val roster = buildRoster(
            snapshot = CallMediaState(
                local = mediaParticipant(SELF, isLocal = true),
                remotes = listOf(mediaParticipant(SELF), mediaParticipant(PEER)),
            ),
            group = null,
            seen = emptySet(),
            entry = emptyList(),
            self = SELF,
        )

        assertEquals(listOf(SELF, PEER), roster.inRoom.mapNotNull { it.userPubkey })
        assertTrue(roster.inRoom.first().isLocal)
    }

    /**
     * Regression users actually saw: after a callee declines the server pushes a `call.group.banner` with the full `members`
     * (only those in the room remain), while the entry list only adds people and never shrinks; merging it would leave the decliner
     * spinning in the pending tier forever. Once the server reports a list, it wins.
     */
    @Test
    fun `a full server list replaces the entry list`() {
        val roster = buildRoster(
            snapshot = CallMediaState(local = mediaParticipant(SELF, isLocal = true)),
            // The banner's full list: PEER is in the room, the ringing tier is empty (OTHER declined and was removed by the server)
            group = groupSession(MediaPhase.JOINED)
                .copy(roomMembers = listOf(SELF, PEER), ringingMembers = emptyList()),
            seen = emptySet(),
            // The entry list is still as of the start: both PEER and OTHER are there
            entry = listOf(PEER, OTHER),
            self = SELF,
        )

        assertEquals(listOf(PEER), roster.pending)
    }

    /** While the server has not reported anyone (the payload's `members` is absent entirely) the entry list is drawn as usual, without waiting for HTTP. */
    @Test
    fun `the entry list still shows before the server says anything`() {
        val roster = buildRoster(
            snapshot = CallMediaState(local = mediaParticipant(SELF, isLocal = true)),
            group = groupSession(MediaPhase.JOINING),
            seen = emptySet(),
            entry = listOf(PEER, OTHER),
            self = SELF,
        )

        assertEquals(listOf(PEER, OTHER), roster.pending)
    }

    /**
     * In the `POST /calls` response the caller is in the `joining` tier and in neither list, and when invitees are not yet marked
     * `already_ringing` both tiers are empty lists; this must not clear the entry list, or the caller faces a page with only themselves
     * for the whole dialing phase.
     */
    @Test
    fun `an empty server list does not wipe the entry list`() {
        val roster = buildRoster(
            snapshot = CallMediaState(local = mediaParticipant(SELF, isLocal = true)),
            group = groupSession(MediaPhase.JOINING)
                .copy(roomMembers = emptyList(), ringingMembers = emptyList()),
            seen = emptySet(),
            entry = listOf(PEER, OTHER),
            self = SELF,
        )

        assertEquals(listOf(PEER, OTHER), roster.pending)
    }

    /** When one VM hosts two calls in turn, people seen in the previous call must not hide this call's ringing avatars. */
    @Test
    fun `witness resets when daily reports another call`() {
        val witness = RoomWitness().seeing(CALL_ID, setOf(PEER)).seeing(OTHER_CALL_ID, emptySet())

        assertEquals(OTHER_CALL_ID, witness.callId)
        assertEquals(emptySet<String>(), witness.members)
    }

    /**
     * While dialing the page claims the session by group (no callId yet). **It must not break on the tick the join completes**: the session has moved to
     * `JOINED` by then, while callId only loops back to the VM via UiState; with the criterion `== JOINING` the session would not be found in between,
     * and the callee avatars would disappear and come back (a "flash").
     */
    @Test
    fun `dialing claim survives the joining to joined transition`() {
        val joining = groupSession(MediaPhase.JOINING)
        val joined = groupSession(MediaPhase.JOINED)

        assertEquals(CALL_ID, mapOf(CALL_ID to joining).mediaGroup(GROUP_ID)?.callId)
        assertEquals(CALL_ID, mapOf(CALL_ID to joined).mediaGroup(GROUP_ID)?.callId)
    }

    /** An older banner-state session in the same group (this device not in the room) is not this call and is not claimed. */
    @Test
    fun `dialing claim ignores a banner session and other groups`() {
        assertNull(mapOf(CALL_ID to groupSession(MediaPhase.NONE)).mediaGroup(GROUP_ID))
        assertNull(mapOf(CALL_ID to groupSession(MediaPhase.JOINED)).mediaGroup(OTHER))
        assertNull(mapOf(CALL_ID to groupSession(MediaPhase.JOINED)).mediaGroup(null))
    }

    private fun mediaParticipant(pubkey: String, isLocal: Boolean = false) = MediaParticipant(
        id = "daily-$pubkey${if (isLocal) "-local" else ""}",
        userPubkey = pubkey,
        isLocal = isLocal,
    )

    private fun groupSession(phase: MediaPhase) = CallSession.Group(
        callId = CALL_ID,
        conversationId = GROUP_ID,
        isVideo = true,
        state = CallServerState.CREATING,
        stateVersion = 2,
        mediaPhase = phase,
        groupId = GROUP_ID,
    )

    private companion object {
        const val SELF = "3333333333333333333333333333333333333333333333333333333333333333"
        const val PEER = "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"
        const val OTHER = "2222222222222222222222222222222222222222222222222222222222222222"
        const val GROUP_ID = "d48186cc0fbc34b8730cef7fa1ad757f701f65acce8da0ce91ec6b978386a4b0"
        const val CALL_ID = "00000000-0000-4000-8000-000000000001"
        const val OTHER_CALL_ID = "3c7a41d0-9b25-4e18-8f6a-2d0b7c9e5a13"
    }
}
