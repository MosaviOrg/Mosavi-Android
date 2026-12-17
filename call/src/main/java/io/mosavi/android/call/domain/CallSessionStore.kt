package io.mosavi.android.call.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The single home of local session state. Contains only active sessions; terminal ones are deleted. It is not call history.
 */
class CallSessionStore {

    private val _sessions = MutableStateFlow<Map<String, CallSession>>(emptyMap())
    val sessions: StateFlow<Map<String, CallSession>> = _sessions.asStateFlow()

    operator fun get(callId: String): CallSession? = _sessions.value[callId]

    fun put(session: CallSession) {
        _sessions.update { it + (session.callId to session) }
    }

    fun remove(callId: String) {
        _sessions.update { it - callId }
    }

    /** [transform] isn't run if the session doesn't exist; returns whether anything changed. */
    fun update(callId: String, transform: (CallSession) -> CallSession): Boolean {
        var changed = false
        _sessions.update { current ->
            val old = current[callId] ?: return@update current
            changed = true
            current + (callId to transform(old))
        }
        return changed
    }

    /**
     * Replace local state with the full `GET /calls/active` snapshot: anything local but not in the snapshot is deleted.
     *
     * The media phase isn't in the snapshot and must be carried over from the original session: the snapshot is the server view,
     * and overwriting the local [MediaPhase] would drop "joined" back to NONE, sending a later hangUp down the wrong route.
     *
     * **The call we're still in is not deleted**: `GET /calls/active` only returns 1v1 calls in `RINGING`, so a connected call
     * is by definition not in the snapshot. "Delete if not in the snapshot" would delete the ongoing call while the media session is still held;
     * after that hangUp can't find the session and returns, and the user can never hang up. The source of truth for this call is this process's media SDK,
     * not the snapshot.
     */
    fun replaceWithSnapshot(snapshot: List<CallSession>) {
        _sessions.update { current ->
            val fromSnapshot = snapshot.associate { fresh ->
                val phase = current[fresh.callId]?.mediaPhase ?: MediaPhase.NONE
                fresh.callId to fresh.withMediaPhase(phase)
            }
            val joinedLocally = current.filterValues {
                it.mediaPhase != MediaPhase.NONE && it.callId !in fromSnapshot
            }
            fromSnapshot + joinedLocally
        }
    }
}
