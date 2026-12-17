package io.mosavi.android.my.net

import io.mosavi.android.my.model.TerminateUserReq
import io.mosavi.android.sdk.model.req.Feedback
import io.mosavi.android.sdk.model.req.UpdateProfileRequest
import io.mosavi.android.sdk.model.res.ApiResponse
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.PUT

interface ApiService {

    @POST("api/v1/feedback")
    suspend fun postFeedback(@Body feedback: Feedback): ApiResponse<Any>

    @POST("api/v1/user/terminate")
    suspend fun terminateUser(@Body req: TerminateUserReq): ApiResponse<Any>

    /**
     * Update user info.
     *
     * After the server verifies that `metadata.pubkey` equals the authenticated pubkey (self only) and that `content.name` is present,
     * it upserts the supported fields actually present in content and publishes the original event to the Relay on the user's behalf.
     * On success `data` is an empty object; error codes: `7400` parameter validation failed (including missing content.name) /
     * `7604` not the owner / `7502` save failed / `7503` Relay publish failed.
     */
    @PUT("api/v1/me/profile")
    suspend fun updateMyProfile(@Body req: UpdateProfileRequest): ApiResponse<Any>
}
