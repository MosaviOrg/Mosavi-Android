package io.mosavi.android.contact.data

import io.mosavi.android.sdk.model.req.ContactOrder
import io.mosavi.android.sdk.model.res.ContactOrderRes
import io.mosavi.android.sdk.net.http.BaseRepository
import kotlinx.coroutines.flow.Flow

object ContactRepository : BaseRepository<ApiService>() {

    suspend fun contactOrder(
        languageCode: String,
        body: ContactOrder,
    ): Flow<ContactOrderRes> {
        return safeApiCall {
            getService<ApiService>().contactOrder(languageCode, body)
        }
    }

}