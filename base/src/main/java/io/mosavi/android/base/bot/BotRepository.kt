package io.mosavi.android.base.bot

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.res.BotProfile
import io.mosavi.android.sdk.model.res.FetchEventsRequest
import io.mosavi.android.sdk.model.res.GroupAdminKeyResult
import io.mosavi.android.sdk.model.res.GroupGenerateKeyResult
import io.mosavi.android.sdk.net.http.BaseRepository
import io.mosavi.android.sdk.net.http.HttpModule
import io.mosavi.android.sdk.nostr.model.Event
import kotlinx.coroutines.flow.Flow

object BotRepository : BaseRepository<ApiService>() {


    suspend fun getBotProfile(): Flow<BotProfile> {
        return safeApiCall {
            getService<ApiService>().getBotProfile()
        }
    }

    suspend fun getGenerateKeys(): Flow<GroupGenerateKeyResult> {
        return safeApiCall {
            getService<ApiService>().getGroupGenerateKeys()
        }
    }

    suspend fun getAdminKeys(): Flow<GroupAdminKeyResult> {
        return safeApiCall {
            getService<ApiService>().getGroupAdminKeys()
        }
    }

    internal suspend fun fetchEvents(body: FetchEventsRequest): Flow<List<Event>> {
        return safeApiCall {
            getService<ApiService>().fetchEvents(body)
        }
    }

    private var apiProfileServices = mutableMapOf<String, ApiService>()

    private fun profileService(baseUrl: String = MossSDK.BASE_URL): ApiService {
        if (apiProfileServices.containsKey(baseUrl)) {
            return apiProfileServices[baseUrl] as ApiService
        } else {
            val apiService = HttpModule.getProfileRetrofit(baseUrl).create(ApiService::class.java)
            apiProfileServices[baseUrl] = apiService
            return apiService
        }
    }

    suspend fun fetchProfileEvents(body: FetchEventsRequest): Flow<List<Event>> {
        return safeApiCall {
            profileService().fetchEvents(body)
        }
    }
}