package io.mosavi.android.home.data

import io.mosavi.android.home.model.Report
import io.mosavi.android.sdk.model.req.BurnConfigReq
import io.mosavi.android.sdk.model.res.ApiResponse
import retrofit2.http.Body
import retrofit2.http.POST

interface ApiService {

    @POST("/api/v1/submitSpamReport")
    suspend fun report(
        @Body body: Report,
    ): ApiResponse<Any>


    @POST("/api/v1/ephemeral")
    suspend fun burnConfig(
        @Body body: BurnConfigReq,
    ): ApiResponse<Any>
}