package io.mosavi.android.call.domain

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CallSessionStoreTest {

    @Before
    fun setUp() = initMossSdkForTest()

    private val store = CallSessionStore()

    /** The snapshot is the server view without the media phase; overwriting the local phase sends hangUp down the wrong route. */
    @Test
    fun snapshotKeepsLocalMediaPhaseAndDropsMissingSessions() {
        store.put(session(callId = "c1", stateVersion = 5).withMediaPhase(MediaPhase.JOINED))
        store.put(session(callId = "c2", stateVersion = 1))

        store.replaceWithSnapshot(listOf(session(callId = "c1", stateVersion = 7)))

        assertEquals(MediaPhase.JOINED, store["c1"]?.mediaPhase)
        assertEquals(7L, store["c1"]?.stateVersion)
        assertNull(store["c2"])
    }

    /**
     * After a 1v1 connects it's no longer in the `GET /calls/active` snapshot, but we're still in the room; "delete if not in the snapshot" would make
     * the ongoing session disappear, after which hangUp can't find it and can never hang up.
     */
    @Test
    fun snapshotKeepsTheCallThisDeviceIsStillInEvenWhenAbsent() {
        store.put(session(callId = "c1", stateVersion = 5).withMediaPhase(MediaPhase.JOINED))

        store.replaceWithSnapshot(emptyList())

        assertEquals(MediaPhase.JOINED, store["c1"]?.mediaPhase)
    }

    private fun session(callId: String = "c1", stateVersion: Long) = CallSession.OneToOne(
        callId = callId,
        conversationId = "conv",
        isVideo = false,
        state = CallServerState.RINGING,
        stateVersion = stateVersion,
    )
}
