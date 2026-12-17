package io.mosavi.android.call.data

import io.mosavi.android.call.domain.CallDeadline
import io.mosavi.android.call.domain.CallServerState
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.media.MediaConfig
import io.mosavi.android.call.model.req.CreateCallRequest
import io.mosavi.android.call.model.req.InviteRequest
import io.mosavi.android.call.model.res.ActiveSnapshotResponse
import io.mosavi.android.call.model.res.CallCredentialResponse
import io.mosavi.android.call.model.res.CallMemberResponse
import io.mosavi.android.call.model.res.CallSnapshotResponse
import io.mosavi.android.call.model.res.InviteOutcome
import io.mosavi.android.call.model.res.InviteResponse
import io.mosavi.android.call.model.res.MediaConfigResponse
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.net.http.convert.SortKotlinJsonAdapterFactory
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRepositoryTest {

    @Test
    fun `one-to-one request maps credentials`() = runBlocking {
        val service = FakeCallApiService(
            ApiResponse(
                code = 0,
                msg = "ok",
                data = CallCredentialResponse(
                    callId = "9f0d5b2e-6a41-4d7c-b3a8-1e2f3c4d5e6f",
                    chatType = 1,
                    state = "CALLER_JOINING",
                    stateVersion = 2,
                    isVideo = true,
                    mediaConfig = MediaConfigResponse("test-api-key", "default", "9f0d5b2e-6a41-4d7c-b3a8-1e2f3c4d5e6f"),
                    token = "meeting-token",
                    joinDeadlineAt = 1_700_000_000_000,
                ),
            ),
        )

        val result = CallRepository(service).createOneToOne(
            conversationId = PEER_PUBKEY,
            isVideo = true,
        ).first()

        assertEquals(CreateCallRequest(PEER_PUBKEY, 1, true), service.request)
        assertEquals("9f0d5b2e-6a41-4d7c-b3a8-1e2f3c4d5e6f", result.callId)
        assertEquals(ChatType.ONE_TO_ONE, result.chatType)
        assertEquals(PEER_PUBKEY, result.conversationId)
        assertEquals(CallServerState.CALLER_JOINING, result.state)
        assertEquals(CallDeadline(CallDeadline.Kind.FIRST_JOIN, 1_700_000_000_000), result.deadline)
        assertEquals(
            MediaConfig("test-api-key", "default", "9f0d5b2e-6a41-4d7c-b3a8-1e2f3c4d5e6f"),
            result.mediaConfig,
        )
    }

    /** Creating doesn't warm up the server clock: only one `POST /calls` is sent; clock sync is the job of `GET /calls/active`. */
    @Test
    fun `create posts without pre-fetching the server clock`() = runBlocking {
        val service = FakeCallApiService(successResponse())

        val result = CallRepository(apiService = service).createOneToOne(PEER_PUBKEY, false).first()

        assertEquals("call-1", result.callId)
        assertEquals(listOf("create"), service.calls)
    }

    /** A missing joinDeadlineAt no longer rejects the call: the deadline stays empty and joinBeforeDeadline caps joining. */
    @Test
    fun `create without join deadline still maps credentials`() = runBlocking {
        val response = successResponse().copy(
            data = successResponse().data?.copy(joinDeadlineAt = null),
        )

        val result = CallRepository(apiService = FakeCallApiService(response))
            .createOneToOne(PEER_PUBKEY, false).first()

        assertEquals("call-1", result.callId)
        assertEquals(null, result.deadline)
    }

    /** Only "can't tell which call it is" rejects; without callId the call can't be set up. */
    @Test
    fun `create without call id is rejected`() = runBlocking {
        val response = successResponse().copy(
            data = successResponse().data?.copy(callId = null),
        )

        val failure = runCatching {
            CallRepository(apiService = FakeCallApiService(response))
                .createOneToOne(PEER_PUBKEY, false).first()
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    /** An unrecognized chatType means we can't know whether to build a 1v1 or group call screen, so reject. */
    @Test
    fun `create with unknown chat type is rejected`() = runBlocking {
        val response = successResponse().copy(
            data = successResponse().data?.copy(chatType = 3),
        )

        val failure = runCatching {
            CallRepository(apiService = FakeCallApiService(response))
                .createOneToOne(PEER_PUBKEY, false).first()
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `group request includes invitees and maps an existing call`() = runBlocking {
        val service = FakeCallApiService(
            ApiResponse(
                code = 0,
                msg = "ok",
                data = CallCredentialResponse(
                    callId = "3c7a41d0-9b25-4e18-8f6a-2d0b7c9e5a13",
                    chatType = 2,
                    state = "ACTIVE",
                    stateVersion = 14,
                    isVideo = false,
                    mediaConfig = MediaConfigResponse("test-api-key", "default", "3c7a41d0-9b25-4e18-8f6a-2d0b7c9e5a13"),
                    token = "meeting-token",
                ),
            ),
        )

        val result = CallRepository(service).createOrJoinGroup(
            conversationId = GROUP_ID,
            isVideo = true,
            invitees = listOf(PEER_PUBKEY),
        ).first()

        assertEquals(CreateCallRequest(GROUP_ID, 2, true, listOf(PEER_PUBKEY)), service.request)
        assertEquals(ChatType.GROUP, result.chatType)
        assertEquals(CallServerState.ACTIVE, result.state)
        assertEquals(false, result.isVideo)
        assertEquals(null, result.deadline)
        // Response without members: all three tiers are null ("didn't say this time"), so the coordinator keeps the local lists
        assertEquals(null, result.ringingMembers)
        assertEquals(null, result.roomMembers)
        assertEquals(null, result.busyMembers)
    }

    /**
     * This response is the caller's only list source during dialing: each tier goes to its place,
     * `joining` (the caller themselves, shown as Stream's local participant) and unrecognized values are dropped.
     */
    @Test
    fun `group create maps ringing members and drops the joining self`() = runBlocking {
        val service = FakeCallApiService(
            ApiResponse(
                code = 0,
                msg = "ok",
                data = CallCredentialResponse(
                    callId = "00000000-0000-4000-8000-000000000001",
                    chatType = 2,
                    state = "CREATING",
                    stateVersion = 2,
                    isVideo = true,
                    mediaConfig = MediaConfigResponse("test-api-key", "default", "00000000-0000-4000-8000-000000000001"),
                    token = "meeting-token",
                    members = listOf(
                        CallMemberResponse(SELF_PUBKEY, "joining"),
                        CallMemberResponse(PEER_PUBKEY, "already_ringing"),
                        CallMemberResponse(OTHER_PUBKEY, "already_in_room"),
                        CallMemberResponse(UNKNOWN_STATUS_PUBKEY, "who_knows"),
                    ),
                    busyMembers = listOf(BUSY_PUBKEY),
                ),
            ),
        )

        val result = CallRepository(service).createOrJoinGroup(
            conversationId = GROUP_ID,
            isVideo = true,
            invitees = listOf(PEER_PUBKEY),
        ).first()

        assertEquals(listOf(PEER_PUBKEY), result.ringingMembers)
        assertEquals(listOf(OTHER_PUBKEY), result.roomMembers)
        assertEquals(listOf(BUSY_PUBKEY), result.busyMembers)
    }

    @Test
    fun `active endpoint maps a complete snapshot`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            ApiResponse(
                code = 0,
                msg = "ok",
                data = ActiveSnapshotResponse(
                    calls = listOf(
                        CallSnapshotResponse(
                            callId = "call-1",
                            chatType = 1,
                            conversationId = PEER_PUBKEY,
                            state = "RINGING",
                            stateVersion = 8,
                            isVideo = true,
                            callerPubkey = "caller",
                            calleePubkey = "callee",
                            ringDeadlineAt = 1_700_000_020_000,
                        ),
                        CallSnapshotResponse(
                            callId = "group-1",
                            chatType = 2,
                            conversationId = GROUP_ID,
                            state = "EMPTY_GRACE",
                            stateVersion = 12,
                            isVideo = false,
                            groupId = GROUP_ID,
                            graceDeadlineAt = 1_700_000_035_000,
                        ),
                    ),
                ),
            ),
        )

        val result = CallRepository(apiService = service).activeSnapshot().first()

        val oneToOne = result.calls[0] as CallSession.OneToOne
        assertEquals("caller", oneToOne.callerPubkey)
        assertEquals("callee", oneToOne.calleePubkey)
        assertEquals(
            CallDeadline(CallDeadline.Kind.RING, 1_700_000_020_000),
            oneToOne.deadline,
        )
        val group = result.calls[1] as CallSession.Group
        assertEquals(GROUP_ID, group.groupId)
        assertEquals(1_700_000_035_000, group.graceDeadlineAt)
    }

    /** A single bad entry shouldn't invalidate the whole snapshot: unrecognized entries are skipped, the rest recover normally. */
    @Test
    fun `snapshot drops unreadable entries and keeps the rest`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            ApiResponse(
                code = 0,
                msg = "ok",
                data = ActiveSnapshotResponse(
                    calls = listOf(
                        // A call type newly added on the server: can't tell which call it is, so skip
                        CallSnapshotResponse(
                            callId = "unknown-type",
                            chatType = 3,
                            conversationId = PEER_PUBKEY,
                        ),
                        // Some optional fields missing, but the call is recognizable: recover normally, filling in safe defaults
                        CallSnapshotResponse(
                            callId = "sparse",
                            chatType = 1,
                            conversationId = PEER_PUBKEY,
                        ),
                    ),
                ),
            ),
        )

        val result = CallRepository(apiService = service).activeSnapshot().first()

        assertEquals(listOf("sparse"), result.calls.map { it.callId })
        val session = result.calls.single() as CallSession.OneToOne
        assertEquals(CallServerState.UNKNOWN, session.state)
        assertEquals(false, session.isVideo)
        assertEquals(0L, session.stateVersion)
    }

    /**
     * Accept goes through `/accept` and shares credential mapping with create; `conversationId` isn't in the response and is filled in by the caller
     * (`POST /calls/{id}/accept`).
     */
    @Test
    fun `accept maps credentials and carries the caller-supplied conversation id`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            acceptResponse = ApiResponse(
                code = 0,
                msg = "ok",
                data = CallCredentialResponse(
                    callId = "call-1",
                    chatType = 1,
                    state = "ANSWERED",
                    stateVersion = 5,
                    isVideo = true,
                    mediaConfig = MediaConfigResponse("test-api-key", "default", "call-1"),
                    token = "token",
                    joinDeadlineAt = 1_700_000_040_000,
                ),
            ),
        )

        val result = CallRepository(apiService = service).accept("call-1", PEER_PUBKEY).first()

        assertEquals(listOf("accept:call-1"), service.calls)
        assertEquals(emptyMap<String, String>(), service.acceptBody)
        assertEquals(PEER_PUBKEY, result.conversationId)
        assertEquals(CallServerState.ANSWERED, result.state)
        assertEquals(5L, result.stateVersion)
        assertEquals(
            CallDeadline(CallDeadline.Kind.FIRST_JOIN, 1_700_000_040_000),
            result.deadline,
        )
    }

    /** Group join uses the same endpoint: no joinDeadlineAt, and the client sets no local deadline for it (`POST /calls/{id}/accept`). */
    @Test
    fun `group join shares the accept endpoint and has no join deadline`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            acceptResponse = ApiResponse(
                code = 0,
                msg = "ok",
                data = CallCredentialResponse(
                    callId = "group-1",
                    chatType = 2,
                    state = "ACTIVE",
                    stateVersion = 16,
                    isVideo = false,
                    mediaConfig = MediaConfigResponse("test-api-key", "default", "group-call"),
                    token = "token",
                ),
            ),
        )

        val result = CallRepository(apiService = service).accept("group-1", GROUP_ID).first()

        assertEquals(listOf("accept:group-1"), service.calls)
        assertEquals(ChatType.GROUP, result.chatType)
        assertEquals(GROUP_ID, result.conversationId)
        assertEquals(null, result.deadline)
    }

    /**
     * Ending uploads no action/reason: the body is the empty object the server API requires, and the server decides the terminal state from state + role (`POST /calls/{id}/end`).
     */
    @Test
    fun `end posts an empty body to the call path`() = runBlocking {
        val service = FakeCallApiService(successResponse())

        CallRepository(apiService = service).end("call-1").first()

        assertEquals(listOf("end:call-1"), service.calls)
        assertEquals(emptyMap<String, String>(), service.endBody)
    }

    /** The server API says `data` is always `{}`, but a server sending null shouldn't turn a successful hang-up into a failure. */
    @Test
    fun `end succeeds when the server omits data`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            endResponse = ApiResponse(code = 0, msg = "ok", data = null),
        )

        val failure = runCatching {
            CallRepository(apiService = service).end("call-1").first()
        }.exceptionOrNull()

        assertEquals(null, failure)
    }

    /** Who was invited or skipped isn't in the response: the client only sends the list and only checks acceptance (`POST /calls/{id}/invite`). */
    @Test
    fun `invite posts the invitee list to the call path`() = runBlocking {
        val service = FakeCallApiService(successResponse())

        CallRepository(apiService = service).invite("group-1", listOf(PEER_PUBKEY)).first()

        assertEquals(listOf("invite:group-1"), service.calls)
        assertEquals(InviteRequest(listOf(PEER_PUBKEY)), service.inviteRequest)
    }

    /** No `busyMembers` in `data` means nobody is busy, not "didn't say": no hint, and nobody is removed. */
    @Test
    fun `invite emits no busy members when the field is absent`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            inviteResponse = ApiResponse(code = 0, msg = "ok", data = InviteResponse()),
        )

        val outcome = CallRepository(apiService = service)
            .invite("group-1", listOf(PEER_PUBKEY)).first()

        assertEquals(InviteOutcome(), outcome)
    }

    /** Busy members are passed to the coordinator as-is for hints and tier removal (`POST /calls/{id}/invite`). */
    @Test
    fun `invite emits the busy members`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            inviteResponse = ApiResponse(
                code = 0,
                msg = "ok",
                data = InviteResponse(busyMembers = listOf(BUSY_PUBKEY)),
            ),
        )

        val outcome = CallRepository(apiService = service)
            .invite("group-1", listOf(PEER_PUBKEY, BUSY_PUBKEY)).first()

        assertEquals(InviteOutcome(busyMembers = listOf(BUSY_PUBKEY)), outcome)
    }

    /** People not invited due to outdated versions get their own list, separate from busy. */
    @Test
    fun `invite emits the incompatible members`() = runBlocking {
        val service = FakeCallApiService(
            successResponse(),
            inviteResponse = ApiResponse(
                code = 0,
                msg = "ok",
                data = InviteResponse(incompatibleMembers = listOf(OTHER_PUBKEY)),
            ),
        )

        val outcome = CallRepository(apiService = service)
            .invite("group-1", listOf(PEER_PUBKEY, OTHER_PUBKEY)).first()

        assertEquals(InviteOutcome(incompatibleMembers = listOf(OTHER_PUBKEY)), outcome)
    }

    /** The joined hint sends no body and doesn't consume the returned state (`POST /calls/{id}/joined-hint`). */
    @Test
    fun `joined hint posts to the call path`() = runBlocking {
        val service = FakeCallApiService(successResponse())

        CallRepository(apiService = service).reportJoined("call-1").first()

        assertEquals(listOf("joined-hint:call-1"), service.calls)
        assertEquals(emptyMap<String, String>(), service.joinedHintBody)
    }

    @Test
    fun `request and response use camel case fields`() {
        val moshi = Moshi.Builder().add(SortKotlinJsonAdapterFactory()).build()
        val requestJson = moshi.adapter(CreateCallRequest::class.java)
            .toJson(CreateCallRequest(PEER_PUBKEY, 1, true))

        assertTrue(requestJson.contains("\"conversationId\""))
        assertTrue(requestJson.contains("\"chatType\""))
        assertTrue(requestJson.contains("\"isVideo\""))

        val response = moshi.adapter(CallCredentialResponse::class.java).fromJson(
            """{"callId":"call-1","chatType":1,"state":"CALLER_JOINING","stateVersion":1,"isVideo":true,"mediaConfig":{"apiKey":"test-api-key","callId":"call-1","callType":"default"},"mediaProvider":"stream","roomUrl":"stream://default/call-1","token":"token","joinDeadlineAt":1000}""",
        )

        // Real backend shape: room coordinates are in mediaConfig, and roomUrl carries no apiKey and isn't read
        assertEquals(MediaConfigResponse("test-api-key", "default", "call-1"), response?.mediaConfig)

        assertEquals("call-1", response?.callId)
        assertEquals(1, response?.chatType)
        assertEquals(1_000L, response?.joinDeadlineAt)

        // roomExpAt is a required server field with no client consumer: feed it in too to confirm extra fields don't break parsing
        val active = moshi.adapter(ActiveSnapshotResponse::class.java).fromJson(
            """{"calls":[{"callId":"call-1","chatType":1,"conversationId":"peer","state":"RINGING","stateVersion":2,"isVideo":false,"roomExpAt":9000,"callerPubkey":"caller","calleePubkey":"callee","ringDeadlineAt":3500}]}""",
        )

        assertEquals("call-1", active?.calls?.single()?.callId)
        assertEquals(3_500L, active?.calls?.single()?.ringDeadlineAt)
    }

    private class FakeCallApiService(
        private val response: ApiResponse<CallCredentialResponse>,
        private val activeResponse: ApiResponse<ActiveSnapshotResponse> = ApiResponse(
            code = 0,
            msg = "ok",
            data = ActiveSnapshotResponse(calls = emptyList()),
        ),
        private val endResponse: ApiResponse<Any> = ApiResponse(code = 0, msg = "ok", data = emptyMap<String, String>()),
        private val acceptResponse: ApiResponse<CallCredentialResponse>? = null,
        private val inviteResponse: ApiResponse<InviteResponse> =
            ApiResponse(code = 0, msg = "ok", data = InviteResponse()),
        private val joinedHintResponse: ApiResponse<Any> = ApiResponse(code = 0, msg = "ok", data = emptyMap<String, String>()),
    ) : CallApiService {
        var inviteRequest: InviteRequest? = null
        var endBody: Map<String, String>? = null
        var acceptBody: Map<String, String>? = null
        var joinedHintBody: Map<String, String>? = null
        var request: CreateCallRequest? = null
        val calls = mutableListOf<String>()

        override suspend fun activeSnapshot(): ApiResponse<ActiveSnapshotResponse> {
            calls += "active"
            return activeResponse
        }

        override suspend fun createCall(request: CreateCallRequest): ApiResponse<CallCredentialResponse> {
            calls += "create"
            this.request = request
            return response
        }

        override suspend fun acceptCall(
            callId: String,
            body: Map<String, String>,
        ): ApiResponse<CallCredentialResponse> {
            calls += "accept:$callId"
            acceptBody = body
            return acceptResponse ?: response
        }

        override suspend fun reportJoined(
            callId: String,
            body: Map<String, String>,
        ): ApiResponse<Any> {
            calls += "joined-hint:$callId"
            joinedHintBody = body
            return joinedHintResponse
        }

        override suspend fun inviteMembers(
            callId: String,
            request: InviteRequest,
        ): ApiResponse<InviteResponse> {
            calls += "invite:$callId"
            inviteRequest = request
            return inviteResponse
        }

        override suspend fun endCall(callId: String, body: Map<String, String>): ApiResponse<Any> {
            calls += "end:$callId"
            endBody = body
            return endResponse
        }
    }

    private fun successResponse() = ApiResponse(
        code = 0,
        msg = "ok",
        data = CallCredentialResponse(
            callId = "call-1",
            chatType = 1,
            state = "CALLER_JOINING",
            stateVersion = 1,
            isVideo = false,
            mediaConfig = MediaConfigResponse("test-api-key", "default", "call-1"),
            token = "token",
            joinDeadlineAt = 1_700_000_000_000,
        ),
    )

    private companion object {
        const val PEER_PUBKEY = "2222222222222222222222222222222222222222222222222222222222222222"
        const val GROUP_ID = "d48186cc0fbc34b8730cef7fa1ad757f701f65acce8da0ce91ec6b978386a4b0"
        const val SELF_PUBKEY = "3333333333333333333333333333333333333333333333333333333333333333"
        const val OTHER_PUBKEY = "eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee"
        const val BUSY_PUBKEY = "c9a6854130c321ee6eaf99be53c1dcb011839822543cc89212f8cce289794643"
        const val UNKNOWN_STATUS_PUBKEY =
            "3e7e6aa82d5670f855eb93e519eef411c8a481cd16b2d4a2dbd85b78189b4382"
    }
}
