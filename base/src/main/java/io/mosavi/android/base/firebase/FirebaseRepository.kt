package io.mosavi.android.base.firebase

import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.firebase.model.PushMute
import io.mosavi.android.base.firebase.model.PushToken
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object FirebaseRepository : BaseRepository<ApiService>() {

    suspend fun updateToken(token: String): Flow<Any> {
        return safeApiCall {
            val pushToken = PushToken(token)
            getService<ApiService>().updateToken(pushToken)
        }
    }

    suspend fun pushMessage(msg: PushMessage): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().pushMessage(msg)
        }
    }

    suspend fun deleteToken(token: String): Flow<Any> {
        return safeApiCall {
            val pushToken = PushToken(token)
            getService<ApiService>().deleteToken(pushToken)
        }
    }


    suspend fun mute(mute: PushMute): Flow<Any> {
        return safeApiCall {
            getService<ApiService>().mute(mute)
        }
    }

}