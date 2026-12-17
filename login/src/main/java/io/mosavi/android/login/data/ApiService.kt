package io.mosavi.android.login.data

import io.mosavi.android.sdk.model.req.UpdateProfileRequest
import io.mosavi.android.sdk.model.res.ApiResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface ApiService {

    /**
     * Reports the user registration event
     */
    @GET("register_user")
    suspend fun registerUser(): ApiResponse<Any>

    /**
     * Creates a user (initial profile setup).
     *
     * The server checks that `metadata.pubkey` equals the authenticated pubkey before persisting, and publishes the original event to the Relay on the user's behalf.
     * On success `data` is an empty object; error codes: `7400` parameter validation failed (including missing content.name) /
     * `7604` not the owner / `7605` user already exists / `7502` save failed / `7503` Relay publish failed.
     */
    @POST("api/v1/me/profile")
    suspend fun createMyProfile(@Body req: UpdateProfileRequest): ApiResponse<Any>
}