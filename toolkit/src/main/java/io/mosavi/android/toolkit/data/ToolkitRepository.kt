package io.mosavi.android.toolkit.data

import io.mosavi.android.sdk.model.res.AppUpgrade
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.util.Language
import kotlinx.coroutines.flow.Flow

object ToolkitRepository : BaseRepository<ApiService>() {

    suspend fun upgrade(): Flow<AppUpgrade> {
        return safeApiCall {
            getService<ApiService>().upgrade(Language.getExportLanguage())
        }
    }

}