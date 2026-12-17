package io.mosavi.android.my.net

import io.mosavi.android.my.model.TerminateUserReq
import io.mosavi.android.sdk.model.req.Feedback
import io.mosavi.android.sdk.model.req.UpdateProfileRequest
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.nostr.model.Event
import kotlinx.coroutines.flow.Flow

object MyRepository : BaseRepository<ApiService>() {

    suspend fun postFeedback(feedback: Feedback): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().postFeedback(feedback)
        }
    }

    suspend fun terminateUser(req: TerminateUserReq): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().terminateUser(req)
        }
    }

    /**
     * `PUT /api/v1/me/profile`: Update user info.
     *
     * [metadata] is a signed kind=0 metadata event (`content.name` required),
     * which the server upserts and publishes to the Relay on the user's behalf. `code != 0` goes through the unified safeApiCall error flow.
     */
    suspend fun updateMyProfile(metadata: Event): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().updateMyProfile(UpdateProfileRequest(metadata))
        }
    }
}
