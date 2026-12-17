package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.BurnOpenReq
import io.mosavi.android.sdk.model.req.BurnStatusReq
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.BurnRes
import retrofit2.http.Body
import retrofit2.http.POST

interface BurnApiService {

    @POST("api/v1/dismsg/status")
    suspend fun burnStatus(@Body body: BurnStatusReq): ApiResponse<BurnRes>

    @POST("api/v1/dismsg/open")
    suspend fun burnOpen(@Body body: BurnOpenReq): ApiResponse<BurnRes>

}