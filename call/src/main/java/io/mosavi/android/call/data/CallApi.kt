package io.mosavi.android.call.data

import io.mosavi.android.call.model.res.ActiveSnapshot
import io.mosavi.android.call.model.res.CallCredentials
import io.mosavi.android.call.model.res.InviteOutcome
import kotlinx.coroutines.flow.Flow

/**
 * Port for call HTTP write commands and the active snapshot.
 *
 * Responses are all judged by [io.mosavi.android.sdk.net.http.BaseRepository.safeApiCall]:
 * success emits domain data, failure throws the unified ApiHttpException. The client never reads `data` from failed responses.
 */
interface CallApi {

    /** `POST /calls` (1v1). */
    suspend fun createOneToOne(
        conversationId: String,
        isVideo: Boolean,
    ): Flow<CallCredentials>

    /**
     * `POST /calls` (group). [invitees] is sent only once with this request; when an existing call is hit, the server invites
     * these people as well, and the client doesn't send `/invite` again after joining.
     */
    suspend fun createOrJoinGroup(
        conversationId: String,
        isVideo: Boolean,
        invitees: List<String>,
    ): Flow<CallCredentials>

    /**
     * `POST /calls/{id}/accept`. **The only entry for obtaining credentials to join, shared by 1v1 and group**:
     * for 1v1 it's the callee accepting; for groups it's a member joining (accepting an invite and joining from the banner are identical).
     * The server dispatches by the call's own `chatType`; the client passes no type and doesn't split calls by type.
     *
     * @param conversationId Not in the response; the caller fills it in from the local session. Omitting it would wipe the
     *   existing session's conversationId.
     */
    suspend fun accept(callId: String, conversationId: String): Flow<CallCredentials>

    /**
     * `POST /calls/{id}/end`. The end reason is decided by the server; the client uploads no action/reason:
     * decline, cancel, hang up, group leave and owner disband all share this one, decided by the server from state + role + deviceId.
     *
     * The success `data` is always an empty object, so this only emits "accepted". Terminal state, `endReason` and `endedAt`
     * are not returned: `endedAt` only holds after Stream's `call.ended`, and the business terminal state converges via downstream events.
     */
    suspend fun end(callId: String): Flow<Unit>

    /**
     * `POST /calls/{id}/invite`. Only in-room members of a group call may call it.
     *
     * Emits the people **not invited** from the response (busy `busyMembers` / outdated version `incompatibleMembers`, absent means empty):
     * the server didn't ring them, and the inviter must know right away, otherwise they tap and just see nobody arriving. Beyond that, who was invited and who joined
     * is still not in the response; that comes from SDK participant events and the active snapshot, which are more accurate than a list at issuance (`POST /calls/{id}/invite`).
     * Version advances are likewise driven only by downstream events.
     */
    suspend fun invite(callId: String, invitees: List<String>): Flow<InviteOutcome>

    /**
     * `POST /calls/{id}/joined-hint`. Called **immediately** after the SDK's `joined` callback.
     *
     * **Not a fact report and changes no state**: it's just a signal that "now is a good time to verify facts", so the callee's ring timing isn't
     * held hostage by Stream webhook delivery latency. No retry on failure: the server still falls back to webhooks and deadlines.
     */
    suspend fun reportJoined(callId: String): Flow<Unit>

    /** `GET /calls/active`. */
    suspend fun activeSnapshot(): Flow<ActiveSnapshot>
}
