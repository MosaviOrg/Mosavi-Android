package io.mosavi.android.toolkit.data

import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.AppUpgrade
import retrofit2.http.GET
import retrofit2.http.Path

interface ApiService {

    @GET("/api/v1/version_update/{language}")
    suspend fun upgrade(
        @Path("language") language: String,
    ): ApiResponse<AppUpgrade>

}