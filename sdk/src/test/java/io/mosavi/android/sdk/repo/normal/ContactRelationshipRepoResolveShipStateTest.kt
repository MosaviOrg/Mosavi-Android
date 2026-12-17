package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.nostr.model.RelationShipState
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactRelationshipRepoResolveShipStateTest {

    private val APPLY = RelationShipState.APPLY.value
    private val ACCEPT = RelationShipState.ACCEPT.value
    private val NONE = RelationShipState.NONE.value

    private fun resolve(
        selfState: String?, selfDeleted: Boolean, selfStateTime: Long, selfDeletedTime: Long,
        otherState: String?, otherDeleted: Boolean, otherStateTime: Long,
    ): Pair<String?, Boolean> = ContactRelationshipRepo.resolveShipState(
        selfState, selfDeleted, selfStateTime, selfDeletedTime,
        otherState, otherDeleted, otherStateTime,
    )

    @Test
    fun `peer deletes me self stays ACCEPT unaffected`() {
        // self: ACCEPT, !deleted, older; other: NONE, deleted=true, newer
        val (state, deleted) = resolve(
            selfState = ACCEPT, selfDeleted = false, selfStateTime = 100L, selfDeletedTime = 0L,
            otherState = NONE, otherDeleted = true, otherStateTime = 200L,
        )
        assertEquals(ACCEPT, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `peer cancels request the request record is filtered out`() {
        // self: null; other: NONE, deleted=true, newer
        val (state, deleted) = resolve(
            selfState = null, selfDeleted = false, selfStateTime = 0L, selfDeletedTime = 0L,
            otherState = NONE, otherDeleted = true, otherStateTime = 200L,
        )
        assertEquals(NONE, state)
        assertEquals(true, deleted)
    }

    @Test
    fun `peer resends APPLY after I rejected it shows again`() {
        // self: NONE, deleted=true, older; other: APPLY, !deleted, newer
        val (state, deleted) = resolve(
            selfState = NONE, selfDeleted = true, selfStateTime = 100L, selfDeletedTime = 100L,
            otherState = APPLY, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(APPLY, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `both sides ACCEPT normal friends`() {
        val (state, deleted) = resolve(
            selfState = ACCEPT, selfDeleted = false, selfStateTime = 100L, selfDeletedTime = 0L,
            otherState = ACCEPT, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(ACCEPT, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `both sides APPLY upgrades to ACCEPT automatically`() {
        val (state, deleted) = resolve(
            selfState = APPLY, selfDeleted = false, selfStateTime = 100L, selfDeletedTime = 0L,
            otherState = APPLY, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(ACCEPT, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `after I delete the peer my own record wins`() {
        // self: NONE, deleted=true, newer; other: ACCEPT, !deleted, older
        val (state, deleted) = resolve(
            selfState = NONE, selfDeleted = true, selfStateTime = 300L, selfDeletedTime = 300L,
            otherState = ACCEPT, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(NONE, state)
        assertEquals(true, deleted)
    }

    @Test
    fun `mutual deletion yields deleted true`() {
        // self: NONE, deleted=true, older; other: NONE, deleted=true, newer
        val (state, deleted) = resolve(
            selfState = NONE, selfDeleted = true, selfStateTime = 100L, selfDeletedTime = 100L,
            otherState = NONE, otherDeleted = true, otherStateTime = 200L,
        )
        assertEquals(NONE, state)
        assertEquals(true, deleted)
    }

    @Test
    fun `peer sends APPLY and I have not responded shows as pending`() {
        // self: null; other: APPLY, !deleted
        val (state, deleted) = resolve(
            selfState = null, selfDeleted = false, selfStateTime = 0L, selfDeletedTime = 0L,
            otherState = APPLY, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(APPLY, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `I send APPLY peer already ACCEPTed final state is ACCEPT`() {
        // self: APPLY, !deleted, older; other: ACCEPT, !deleted, newer
        val (state, deleted) = resolve(
            selfState = APPLY, selfDeleted = false, selfStateTime = 100L, selfDeletedTime = 0L,
            otherState = ACCEPT, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(ACCEPT, state)
        assertEquals(false, deleted)
    }

    @Test
    fun `I delete the peer later than the peer record hits the selfDeletedTime branch`() {
        // self: NONE, selfDeleted=false (only time is newer), selfStateTime=50, selfDeletedTime=300
        // other: APPLY, !deleted, 200
        // takes the else branch, selfDeletedTime 300 > otherStateTime 200 -> (NONE, true)
        val (state, deleted) = resolve(
            selfState = NONE, selfDeleted = false, selfStateTime = 50L, selfDeletedTime = 300L,
            otherState = APPLY, otherDeleted = false, otherStateTime = 200L,
        )
        assertEquals(NONE, state)
        assertEquals(true, deleted)
    }
}
