package io.mosavi.android.base.bot

import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.BotProfile
import io.mosavi.android.sdk.model.res.FetchEventsRequest
import io.mosavi.android.sdk.model.res.GroupAdminKeyResult
import io.mosavi.android.sdk.model.res.GroupGenerateKeyResult
import io.mosavi.android.sdk.nostr.model.Event
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface ApiService {

    @GET("api/v1/group/bot")
    suspend fun getBotProfile(): ApiResponse<BotProfile>

    @GET("api/v1/group/keys/all")
    suspend fun getGroupGenerateKeys(): ApiResponse<GroupGenerateKeyResult>

    @GET("api/v1/group/admin-keys/all")
    suspend fun getGroupAdminKeys(): ApiResponse<GroupAdminKeyResult>

    @POST("v2/ws/query")
    suspend fun fetchEvents(@Body body: FetchEventsRequest): ApiResponse<List<Event>>
}