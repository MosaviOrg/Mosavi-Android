package io.mosavi.android.call.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** Used before joining from the banner to check "is there a local, not-yet-joined session for this group". */
class GroupCallsOfTest {

    private fun group(callId: String, conversationId: String, groupId: String? = null) =
        CallSession.Group(callId, conversationId, false, CallServerState.ACTIVE, 1, groupId = groupId)

    @Test
    fun `matches by groupId and falls back to conversationId`() {
        val calls = listOf(
            group("a", conversationId = "x", groupId = "g1"),
            group("b", conversationId = "g1"),
            group("c", conversationId = "g2"),
            CallSession.OneToOne("d", "g1", false, CallServerState.RINGING, 1),
        )

        assertEquals(listOf("a", "b"), calls.groupCallsOf("g1").map { it.callId })
    }

    @Test
    fun `groupId wins over conversationId`() {
        val calls = listOf(group("a", conversationId = "g1", groupId = "g2"))

        assertEquals(emptyList<CallSession.Group>(), calls.groupCallsOf("g1"))
    }
}
