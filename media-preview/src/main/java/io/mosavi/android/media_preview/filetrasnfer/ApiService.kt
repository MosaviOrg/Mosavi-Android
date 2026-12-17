package io.mosavi.android.media_preview.filetrasnfer

import io.mosavi.android.media_preview.model.CheckUploadFileRequest
import io.mosavi.android.media_preview.model.CheckUploadFileResponse
import io.mosavi.android.media_preview.model.CompleteUploadResponse
import io.mosavi.android.media_preview.model.InitUploadFileRequest
import io.mosavi.android.media_preview.model.InitUploadFileResponse
import io.mosavi.android.sdk.model.res.ApiResponse
import retrofit2.http.Body
import retrofit2.http.POST

interface ApiService {
    @POST("api/v2/upload/check")
    suspend fun checkUploadFile(
        @Body request: CheckUploadFileRequest,
    ): ApiResponse<CheckUploadFileResponse>

    @POST("api/v2/upload/init")
    suspend fun initUploadFile(
        @Body request: InitUploadFileRequest,
    ): ApiResponse<InitUploadFileResponse>

    @POST("api/v2/upload/complete")
    suspend fun completeUpload(
        @Body request: CheckUploadFileRequest
    ): ApiResponse<CompleteUploadResponse>

}
