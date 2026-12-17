package io.mosavi.android.login.data

import io.mosavi.android.sdk.model.req.UpdateProfileRequest
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.nostr.model.Event
import kotlinx.coroutines.flow.Flow

object LoginRepository: BaseRepository<ApiService>() {

    suspend fun registerUser(): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().registerUser()
        }
    }

    /**
     * `POST /api/v1/me/profile`: Creates a user (initial profile setup).
     *
     * [metadata] is a signed kind=0 metadata event (`content.name` is required),
     * persisted by the server, which also publishes it to the Relay. `code != 0` goes through the unified [safeApiCall] error flow.
     */
    suspend fun createMyProfile(metadata: Event): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().createMyProfile(UpdateProfileRequest(metadata))
        }
    }

}