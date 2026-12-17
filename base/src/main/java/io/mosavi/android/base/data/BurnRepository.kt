package io.mosavi.android.base.data

import io.mosavi.android.sdk.model.req.BurnOpenReq
import io.mosavi.android.sdk.model.req.BurnStatusReq
import io.mosavi.android.sdk.model.res.BurnRes
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object BurnRepository : BaseRepository<BurnApiService>() {

    suspend fun burnStatus(body: BurnStatusReq): Flow<BurnRes> {
        return safeApiCall {
            getService<BurnApiService>().burnStatus(body)
        }
    }

    suspend fun burnOpen(body: BurnOpenReq): Flow<BurnRes> {
        return safeApiCall {
            getService<BurnApiService>().burnOpen(body)
        }
    }
}