package io.mosavi.android.call.sync

import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.model.res.ActiveSnapshotResponse
import io.mosavi.android.call.model.res.toSessionOrNull
import io.mosavi.android.sdk.net.http.convert.SortKotlinJsonAdapterFactory
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ringing decision for group snapshots (`GET /calls/active`): room `ACTIVE` with the user's own `members` entry being `already_ringing`
 * must raise an incoming call. The JSON follows the server response format, and also guards that "a complete server field set parses into a Group session".
 */
class SnapshotRingingTest {

    /** Response body in the server format, with only the outer envelope trimmed. */
    private val activeGroupJson = """
        {"calls":[{
          "callId":"00000000-0000-4000-8000-000000000002",
          "chatType":2,
          "conversationId":"$GROUP_ID",
          "groupId":"$GROUP_ID",
          "inviteDeadlineAt":1700000000000,
          "inviterPubkey":"$INVITER",
          "isVideo":true,
          "members":[
            {"status":"already_in_room","userPubkey":"$INVITER"},
            {"status":"already_ringing","userPubkey":"$INVITEE"}
          ],
          "roomExpAt":1700014400000,
          "state":"ACTIVE",
          "stateVersion":3
        }]}
    """.trimIndent()

    private fun parseGroup(json: String = activeGroupJson): CallSession.Group {
        val response = Moshi.Builder().add(SortKotlinJsonAdapterFactory()).build()
            .adapter(ActiveSnapshotResponse::class.java).fromJson(json)
        return response?.calls?.single()?.toSessionOrNull() as CallSession.Group
    }

    @Test
    fun `active group snapshot keeps the invite deadline and the ringing member`() {
        val session = parseGroup()

        assertEquals(CallServerState.ACTIVE, session.state)
        assertEquals(GROUP_ID, session.groupId)
        assertEquals(1_700_000_000_000L, session.inviteDeadlineAt)
        // The in-room tier doesn't go into the list: in-room members are taken from Stream
        assertEquals(listOf(INVITEE), session.ringingMembers)
    }

    @Test
    fun `self ringing in an active group rings`() {
        assertTrue(parseGroup().isSnapshotRinging(INVITEE))
    }

    /**
     * Source of the incoming call screen's list. `incomingMembers` in the VM needs Android, so this guards the data it depends on:
     * both tiers land on the session, ordered "in-room first"; the incoming screen draws as many people as the API returns (including self).
     */
    @Test
    fun `both member buckets land on the session`() {
        val session = parseGroup()

        assertEquals(listOf(INVITER), session.roomMembers)
        assertEquals(listOf(INVITEE), session.ringingMembers)
        // In-room first, ringing after, none missing (the callee is included too)
        val shown = session.roomMembers.orEmpty() + session.ringingMembers.orEmpty()
        assertEquals(listOf(INVITER, INVITEE), shown)
    }

    @Test
    fun `others in the room do not ring`() {
        val session = parseGroup()
        // The inviter is already in the room and shouldn't get an incoming call
        assertFalse(session.isSnapshotRinging(INVITER))
        // Rather not ring when our own pubkey can't be read
        assertFalse(session.isSnapshotRinging(null))
        // The server says nobody is ringing
        assertFalse(session.copy(ringingMembers = emptyList()).isSnapshotRinging(INVITEE))
        // Downstream events carry no members; keeping the local list here is mergeOnto's job, and the decision itself shouldn't guess
        assertFalse(session.copy(ringingMembers = null).isSnapshotRinging(INVITEE))
    }

    /**
     * Without `inviteDeadlineAt` there's nothing to stop ringing on: ringing anyway would register a system incoming call that never times out and only
     * the user can dismiss (`onIncoming` can't start a timer). On a malformed snapshot, better to miss a ring.
     */
    @Test
    fun `ringing without an invite deadline does not ring`() {
        assertFalse(parseGroup().copy(inviteDeadlineAt = null).isSnapshotRinging(INVITEE))
    }

    /**
     * After the callee accepts, the server first pushes a full list marking them `joining` (v=4), and Stream reports participant-joined about 1s
     * later. Dropping joining would leave them in neither tier meanwhile, and their avatar on the caller's dialing screen would disappear and reappear.
     */
    @Test
    fun `joining member stays on the session as in room`() {
        val json = """
            {"calls":[{
              "callId":"00000000-0000-4000-8000-000000000003",
              "chatType":2,
              "conversationId":"$GROUP_ID",
              "groupId":"$GROUP_ID",
              "isVideo":false,
              "members":[
                {"status":"already_in_room","userPubkey":"$INVITER"},
                {"status":"joining","userPubkey":"$INVITEE"}
              ],
              "state":"ACTIVE",
              "stateVersion":4
            }]}
        """.trimIndent()
        val session = parseGroup(json)

        assertEquals(listOf(INVITER, INVITEE), session.roomMembers)
        assertEquals(emptyList<String>(), session.ringingMembers)
        // Someone joining the room shouldn't be raised as an incoming call again
        assertFalse(session.isSnapshotRinging(INVITEE))
    }

    private companion object {
        const val GROUP_ID = "4444444444444444444444444444444444444444444444444444444444444444"
        const val INVITER = "3333333333333333333333333333333333333333333333333333333333333333"
        const val INVITEE = "dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd"
    }
}
