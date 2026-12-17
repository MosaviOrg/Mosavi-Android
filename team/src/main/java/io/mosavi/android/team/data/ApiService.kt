package io.mosavi.android.team.data

import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.TeamMessagesInfo
import io.mosavi.android.sdk.model.res.TeamProfileInfo
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {

    @GET("sessions-api/v1/sessions/team/profile")
    suspend fun teamProfile(): ApiResponse<TeamProfileInfo>

    @GET("sessions-api/v1/sessions/{session_id}/messages")
    suspend fun teamMessages(
        @Path("session_id") sessionId: String,
        @Query("since") since: String?,
        @Query("limit") limit: Int?,
        @Query("order") order: String?,
    ): ApiResponse<TeamMessagesInfo>

}