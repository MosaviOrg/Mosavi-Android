package io.mosavi.android.call.data

import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.media.MediaConfig
import io.mosavi.android.call.model.req.CreateCallRequest
import io.mosavi.android.call.model.req.InviteRequest
import io.mosavi.android.call.model.res.ActiveSnapshot
import io.mosavi.android.call.model.res.CallCredentialResponse
import io.mosavi.android.call.model.res.CallCredentials
import io.mosavi.android.call.model.res.InviteOutcome
import io.mosavi.android.call.model.res.InviteResponse
import io.mosavi.android.call.model.res.MEMBER_STATUS_IN_ROOM
import io.mosavi.android.call.model.res.MEMBER_STATUS_RINGING
import io.mosavi.android.call.model.res.MediaConfigResponse
import io.mosavi.android.call.model.res.pubkeysWith
import io.mosavi.android.call.model.res.toSnapshot
import io.mosavi.android.call.util.saveVersionIncompatibleHint
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * The server API requires an empty-object requestBody for `/accept`, `/end` and `/joined-hint`: send `{}` explicitly,
 * rather than relying on `Content-Length: 0`.
 *
 * **Not written as a Retrofit method default parameter**: Kotlin would generate a static `endCall$default` in the interface for it.
 * Retrofit does skip static methods, but that boundary only shows up at runtime, and a broken `/end` means calls can't be hung up.
 */
private val EMPTY_BODY = emptyMap<String, String>()

internal class CallRepository(
    private val apiService: CallApiService? = null,
) : BaseRepository<CallApiService>(), CallApi {

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero, `data` is null, or the transport fails.
     * @throws IllegalArgumentException when collected and the success payload misses `callId`
     *   or a complete `mediaConfig`; other missing fields take safe defaults and don't throw (see toCredentials).
     * @throws IllegalArgumentException when collected and `chatType` is null or not a known
     *   [io.mosavi.android.call.domain.ChatType] wire value.
     */
    override suspend fun createOneToOne(
        conversationId: String,
        isVideo: Boolean,
    ) = create(CreateCallRequest(conversationId, ChatType.ONE_TO_ONE.wireValue, isVideo))

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero, `data` is null, or the transport fails.
     * @throws IllegalArgumentException when collected and the success payload misses `callId`
     *   or a complete `mediaConfig`; other missing fields take safe defaults and don't throw (see toCredentials).
     * @throws IllegalArgumentException when collected and `chatType` is null or not a known
     *   [io.mosavi.android.call.domain.ChatType] wire value.
     */
    override suspend fun createOrJoinGroup(
        conversationId: String,
        isVideo: Boolean,
        invitees: List<String>,
    ) = create(
        CreateCallRequest(conversationId, ChatType.GROUP.wireValue, isVideo, invitees),
    )

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero, `data` is null, or the transport fails, including business codes such as "already answered on another device"
     *   (1v1 only), "no longer a group member", "participant limit reached" and "current state does not allow accepting".
     * @throws IllegalArgumentException when collected and the success payload misses `callId`
     *   or a complete `mediaConfig` (see toCredentials).
     * @throws IllegalArgumentException when collected and `chatType` is null or not a known
     *   [io.mosavi.android.call.domain.ChatType] wire value.
     */
    override suspend fun accept(callId: String, conversationId: String) = safeApiCall {
        service().acceptCall(callId, EMPTY_BODY)
    }.map { it.toCredentials(conversationId) }

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero or the transport fails, including business codes such as "current state does not allow ending".
     */
    override suspend fun end(callId: String): Flow<Unit> = safeApiCall {
        service().endCall(callId, EMPTY_BODY)
    }.map { }

    /**
     * `data` isn't part of the failure handling: the server guarantees it's always an object (only the two lists inside may be absent),
     * so the "data is null" branch of [BaseRepository.safeApiCall] is unreachable, unlike the two create endpoints.
     *
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero or the transport fails, including business codes such as "inviter is not an in-room member", "no longer a group member",
     *   "invite rate limit hit", "call state does not allow inviting" and "all selected members are on outdated versions".
     */
    override suspend fun invite(callId: String, invitees: List<String>): Flow<InviteOutcome> =
        safeApiCall<InviteResponse> {
            service().inviteMembers(callId, InviteRequest(invitees))
        }.map { InviteOutcome(it.busyMembers.orEmpty(), it.incompatibleMembers.orEmpty()) }

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero or the transport fails; callers always swallow it, see the coordinator's reportJoinedHint.
     */
    override suspend fun reportJoined(callId: String): Flow<Unit> = safeApiCall {
        service().reportJoined(callId, EMPTY_BODY)
    }.map { }

    /**
     * The snapshot has no required fields: missing `calls` means empty, and unrecognized entries are skipped without throwing (see toSnapshot).
     *
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the envelope
     *   code is non-zero, `data` is null, or the transport fails.
     */
    override suspend fun activeSnapshot(): Flow<ActiveSnapshot> = safeApiCall {
        service().activeSnapshot()
    }.map { it.toSnapshot() }

    /**
     * @throws io.mosavi.android.sdk.net.http.ApiHttpException when collected and the request
     *   fails.
     * @throws IllegalArgumentException when collected and the success payload cannot be mapped
     *   (see toCredentials).
     */
    private fun create(request: CreateCallRequest): Flow<CallCredentials> = safeApiCall {
        service().createCall(request)
    }.catch { failure ->
        failure.saveVersionIncompatibleHint(request)
        throw failure
    }.map { data ->
        data.toCredentials(request.conversationId)
    }

    private fun service() = apiService ?: getService<CallApiService>()

    /**
     * Only validates fields "without which we can't join"; anything else missing takes safe defaults and is left to later events and snapshots to converge.
     *
     * @throws IllegalArgumentException when `callId` is null, `mediaConfig` or any of its fields is
     *   missing/blank, or `chatType` is null or
     *   not a known [io.mosavi.android.call.domain.ChatType] wire value; without these three the call can't be set up.
     */
    private fun CallCredentialResponse.toCredentials(conversationId: String): CallCredentials {
        val chatType =
            requireNotNull(ChatType.ofWire(chatType)) { "create response chatType=$chatType" }
        return CallCredentials(
            callId = requireNotNull(callId) { "create response missing callId" },
            chatType = chatType,
            conversationId = conversationId,
            state = CallServerState.of(state.orEmpty()),
            // Missing means the earliest version: any later event's version overrides it
            stateVersion = stateVersion ?: 0,
            // Missing means voice: camera off is the safer default of the two
            isVideo = isVideo ?: false,
            mediaConfig = requireNotNull(mediaConfig?.toMediaConfig()) { "create response missing mediaConfig" },
            token = token,
            // A missing deadline is no longer rejected: joinBeforeDeadline caps joining
            deadline = joinDeadlineAt?.let { CallDeadline(CallDeadline.Kind.FIRST_JOIN, it) },
            // Same criteria as the snapshot: when the whole field is absent all three tiers are null, meaning "this response didn't say", so keep the local lists
            ringingMembers = members.pubkeysWith(MEMBER_STATUS_RINGING),
            roomMembers = members.pubkeysWith(MEMBER_STATUS_IN_ROOM),
            busyMembers = busyMembers,
            incompatibleMembers = incompatibleMembers.orEmpty(),
        )
    }
}

/** Missing any of the three makes joining impossible, so treat as missing (null). */
private fun MediaConfigResponse.toMediaConfig(): MediaConfig? {
    return MediaConfig(
        apiKey = apiKey?.takeIf { it.isNotBlank() } ?: return null,
        callType = callType?.takeIf { it.isNotBlank() } ?: return null,
        callId = callId?.takeIf { it.isNotBlank() } ?: return null,
    )
}
