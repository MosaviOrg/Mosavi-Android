package io.mosavi.android.moments.data

import io.mosavi.android.moments.model.MomentsInteractionsData
import io.mosavi.android.moments.model.MomentsPostData
import io.mosavi.android.moments.model.MomentsRepliesData
import io.mosavi.android.moments.model.MomentsSquareData
import io.mosavi.android.moments.model.SpamReportReq
import io.mosavi.android.sdk.model.HttpCacheType
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import io.mosavi.android.sdk.model.req.MomentsRelationReq
import io.mosavi.android.sdk.model.req.MomentsSettingReq
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.UserMomentsPreview
import io.mosavi.android.sdk.net.http.MossHttpHeaders
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.QueryMap

interface ApiService {

    companion object {
        private const val PATH = "/v1/moments"
    }

    /**
     * @param cache the cache type; empty means the result isn't cached. Must be an HttpCacheType such as HttpCacheType.MOMENTS_SQUARE.type. The square has its own type so only its cache files can be cleared
     */
    @GET("$PATH/square/feed")
    fun fetchMomentsList(
        @QueryMap req: Map<String, String?>,
        @Header(MossHttpHeaders.LOCAL_CACHE_TYPE) cache: String? = null,
        
        ): Call<ApiResponse<MomentsSquareData>>

    @GET("$PATH/square/user")
    fun fetchTargetUserMomentsList(
        @QueryMap req: Map<String, String?>,
        @Header(MossHttpHeaders.LOCAL_CACHE_TYPE) cache: String? = null): Call<ApiResponse<MomentsSquareData>>

    @GET("$PATH/preview")
    fun fetchUserMomentsPreview(
        @QueryMap req: Map<String, String?>,
        @Header(MossHttpHeaders.LOCAL_CACHE_TYPE) cache: String = HttpCacheType.NORMAL.type): Call<ApiResponse<UserMomentsPreview>>

    @POST("$PATH/posts")
    suspend fun postMoments(
        @Body body: CreateMomentsReq): ApiResponse<MomentsPostData>

    @POST("$PATH/privacy/relations")
    suspend fun syncMomentsRelation(
        @Body body: MomentsRelationReq): ApiResponse<Any>

    @GET("$PATH/posts/{postId}")
    suspend fun requestMomentsDetails(
        @Path("postId") postId: String): ApiResponse<MomentsPostData>

    @GET("$PATH/posts/interactions/{postId}")
    suspend fun requestMomentsReplies(
        @Path("postId") postId: String,
        @QueryMap req: Map<String, String?>): ApiResponse<MomentsRepliesData>

    @POST("$PATH/posts/interactions/{postId}")
    suspend fun interactionsMomentsPost(
        @Path("postId") postId: String,
        @Body body: CreateMomentsReq): ApiResponse<MomentsInteractionsData>

    @POST("$PATH/posts/interactions/{postId}/{replyId}")
    suspend fun interactionsMomentsReplyPost(
        @Path("postId") postId: String,
        @Path("replyId") replyId: String,
        @Body body: CreateMomentsReq): ApiResponse<MomentsInteractionsData>

    @DELETE("$PATH/posts/interactions/{interactionId}")
    suspend fun deleteMomentsPostInteractions(
        @Path("interactionId") interactionId: String): ApiResponse<Any>

    @DELETE("$PATH/posts/{postId}")
    suspend fun deleteMomentsPost(
        @Path("postId") postId: String): ApiResponse<Any>

    /** Report; not a moments service API, uses the default base url */
    @POST("/api/v1/submitSpamReport")
    suspend fun submitSpamReport(
        @Body body: SpamReportReq): ApiResponse<Any>

    @POST("$PATH/privacy/settings")
    suspend fun updateMomentsSettings(
        @Body body: MomentsSettingReq): ApiResponse<Any>

}