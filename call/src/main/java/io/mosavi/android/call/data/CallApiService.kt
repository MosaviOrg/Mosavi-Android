package io.mosavi.android.call.data

import io.mosavi.android.call.model.req.CreateCallRequest
import io.mosavi.android.call.model.req.InviteRequest
import io.mosavi.android.call.model.res.ActiveSnapshotResponse
import io.mosavi.android.call.model.res.CallCredentialResponse
import io.mosavi.android.call.model.res.InviteResponse
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.net.http.BaseRepository
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

internal interface CallApiService {
    @GET("/chat-callsvc-stream/api/v1/calls/active")
    suspend fun activeSnapshot(): ApiResponse<ActiveSnapshotResponse>

    @POST("/chat-callsvc-stream/api/v1/calls")
    suspend fun createCall(
        @Body request: CreateCallRequest,
    ): ApiResponse<CallCredentialResponse>

    /** Shared by 1v1 accept and group join; the server dispatches by the call's own `chatType`. */
    @POST("/chat-callsvc-stream/api/v1/calls/{callId}/accept")
    suspend fun acceptCall(
        @Path("callId") callId: String,
        @Body body: Map<String, String>,
    ): ApiResponse<CallCredentialResponse>

    /** The response always carries the current state, but the client doesn't consume it: state is driven only by downstream events. */
    @POST("/chat-callsvc-stream/api/v1/calls/{callId}/joined-hint")
    suspend fun reportJoined(
        @Path("callId") callId: String,
        @Body body: Map<String, String>,
    ): ApiResponse<Any>

    /** `data` only carries `busyMembers`: busy members not invited this time; other list info isn't in the response. */
    @POST("/chat-callsvc-stream/api/v1/calls/{callId}/invite")
    suspend fun inviteMembers(
        @Path("callId") callId: String,
        @Body request: InviteRequest,
    ): ApiResponse<InviteResponse>

    /**
     * Success `data` is always an empty object, received as `Any`: when `data` is null, [BaseRepository.safeApiCall]
     * takes the "emit true" branch for `Any`, so a server sending null instead of `{}` isn't mistaken for a failure.
     */
    @POST("/chat-callsvc-stream/api/v1/calls/{callId}/end")
    suspend fun endCall(
        @Path("callId") callId: String,
        @Body body: Map<String, String>,
    ): ApiResponse<Any>
}