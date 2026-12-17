package io.mosavi.android.home.data

import io.mosavi.android.home.model.Report
import io.mosavi.android.sdk.model.req.BurnConfigReq
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object ConversationRepository : BaseRepository<ApiService>() {

    suspend fun report(
        report: Report
    ): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().report(report)
        }
    }

    suspend fun burnConfig(
        body: BurnConfigReq
    ): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().burnConfig(body)
        }
    }


}