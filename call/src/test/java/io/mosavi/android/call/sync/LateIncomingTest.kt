package io.mosavi.android.call.sync

import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Incoming calls are deduplicated by "round": WS + Push double delivery of the same round rings only once, while a re-invite is a new round and rings again;
 * when stop-ringing arrives before the incoming call, it rings only if the user is still ringing in the list.
 */
class LateIncomingTest {

    private fun group(deadline: Long? = null, ringing: List<String>? = null, version: Long = 4) =
        CallSession.Group(
            callId = "c",
            conversationId = "g",
            isVideo = false,
            state = CallServerState.ACTIVE,
            stateVersion = version,
            inviterPubkey = deadline?.let { "inviter" },
            inviteDeadlineAt = deadline,
            ringingMembers = ringing,
        )

    @Test
    fun `round is the ring deadline of self`() {
        assertEquals(1_000L, group(deadline = 1_000L).ringRound())
        assertEquals(null, group().ringRound())
        val oneToOne = CallSession.OneToOne(
            callId = "c",
            conversationId = "peer",
            isVideo = false,
            state = CallServerState.RINGING,
            stateVersion = 3,
            deadline = CallDeadline(CallDeadline.Kind.RING, 2_000L),
        )
        assertEquals(2_000L, oneToOne.ringRound())
    }

    @Test
    fun `only a later round counts as new`() {
        // Double delivery of the same round, or a late old invite
        assertFalse(1_000L.isNewerThan(1_000L))
        assertFalse(900L.isNewerThan(1_000L))
        // Re-invite: later deadline
        assertTrue(2_000L.isNewerThan(1_000L))
        assertTrue(1_000L.isNewerThan(null))
        // Unrecognizable round: treated as not new
        assertFalse((null as Long?).isNewerThan(1_000L))
        assertFalse((null as Long?).isNewerThan(null))
    }

    /** Re-invite after declining: the server clamps the deadline to the overall no-one-joined limit, the same as the previous round. */
    @Test
    fun `re-invite with same deadline is new only after the round ended locally`() {
        val presented = PresentedRound(deadline = 1_000L, version = 3)
        // Re-invite after declining: higher version
        assertTrue(group(deadline = 1_000L, version = 8).isNewRound(presented, localRinging = false))
        // Double delivery / late old invite: same or lower version
        assertFalse(group(deadline = 1_000L, version = 3).isNewRound(presented, localRinging = false))
        assertFalse(group(deadline = 1_000L, version = 2).isNewRound(presented, localRinging = false))
        // This round is still ringing: don't restart the ringer
        assertFalse(group(deadline = 1_000L, version = 8).isNewRound(presented, localRinging = true))
        // No deadline: can't start the stop-ringing timer, so it doesn't count
        assertFalse(group(version = 8).isNewRound(presented, localRinging = false))
        // A later deadline is still a new round
        assertTrue(group(deadline = 2_000L, version = 3).isNewRound(presented, localRinging = true))
    }

    @Test
    fun `stop before incoming rings only while self still rings`() {
        assertTrue(group(ringing = listOf("a", "self")).stillRingsFor("self"))
        assertFalse(group(ringing = listOf("a")).stillRingsFor("self"))
        assertFalse(group().stillRingsFor("self"))
        assertFalse(group(ringing = listOf("self")).stillRingsFor(null))
    }
}
