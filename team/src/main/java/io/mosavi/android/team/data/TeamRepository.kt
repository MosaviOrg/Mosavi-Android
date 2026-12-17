package io.mosavi.android.team.data

import io.mosavi.android.sdk.model.res.TeamMessagesInfo
import io.mosavi.android.sdk.model.res.TeamProfileInfo
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object TeamRepository : BaseRepository<ApiService>() {

    suspend fun teamProfile(): Flow<TeamProfileInfo> {
        return safeApiCall {
            getService<ApiService>().teamProfile()
        }
    }

    suspend fun teamMessages(
        sessionId: String,
        since: String? = null,
        limit: Int,
        order: String?,
    ): Flow<TeamMessagesInfo> {
        return safeApiCall {
            getService<ApiService>().teamMessages(sessionId, since, limit, order)
        }
    }

}