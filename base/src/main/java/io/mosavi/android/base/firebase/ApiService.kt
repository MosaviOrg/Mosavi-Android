package io.mosavi.android.base.firebase

import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.firebase.model.PushMute
import io.mosavi.android.base.firebase.model.PushToken
import io.mosavi.android.sdk.model.res.ApiResponse
import retrofit2.http.Body
import retrofit2.http.POST

interface ApiService {

    @POST("pushMessage")
    suspend fun pushMessage(@Body message: PushMessage): ApiResponse<Any>

    @POST("upsertUserProfile")
    suspend fun updateToken(@Body token: PushToken): ApiResponse<Any>

    @POST("deleteToken")
    suspend fun deleteToken(@Body token: PushToken): ApiResponse<Any>

    @POST("upsertMute")
    suspend fun mute(@Body mute: PushMute): ApiResponse<Any>

}