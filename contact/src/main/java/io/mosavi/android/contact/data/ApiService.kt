package io.mosavi.android.contact.data

import io.mosavi.android.sdk.model.req.ContactOrder
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.ContactOrderRes
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path

interface ApiService {

    @POST("/api/v1/translateProcess/{language}")
    suspend fun contactOrder(
        @Path("language") languageCode: String,
        @Body body: ContactOrder,
    ): ApiResponse<ContactOrderRes>

}