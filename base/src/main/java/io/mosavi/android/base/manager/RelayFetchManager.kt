package io.mosavi.android.base.manager

import io.mosavi.android.base.bot.BotRepository
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.res.FetchEventsRequest
import io.mosavi.android.sdk.nostr.data.utils.KeyUtils
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Filter
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Fetches events over HTTP
 */
object RelayFetchManager {

    var scope: CoroutineScope? = CoroutineScope(Dispatchers.IO)

    /**
     * Fetches events
     * @param filters filter conditions
     * @param error error callback
     * @param success success callback
     * @param retryCount number of retries; no retry by default, -1 means no retry
     */
    fun fetch(
        filters: List<Filter>,
        error: (UiError) -> Unit,
        success: (MutableList<Event>) -> Unit,
        retryCount: Int = -1,
    ) {
        if (scope == null) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        scope?.launch {
            BotRepository.fetchEvents(FetchEventsRequest(filters)).catchApiHttpException {
                error.invoke(ApiError.convert(it))
                if (retryCount > 0) {
                    L.e(filters.toJson())
                    delay(1000)
                    fetch(filters, error, success, retryCount - 1)
                }
            }.collect { events ->
                val res = events.toMutableList()
                res.removeIf { !it.hasValidIdAndSignature() }
                if (scope != null) {
                    success.invoke(res.toMutableList())
                }
            }
        }
    }

    /**
     * Fetches user profile events
     * @param filters filter conditions; filters whose authors contain invalid pubkeys are dropped, and if all are dropped no request is sent and the error callback is called
     * @param error error callback
     * @param success success callback
     * @param retryCount number of retries; no retry by default, -1 means no retry
     */
    fun fetchProfile(
        filters: List<Filter>,
        error: (UiError) -> Unit,
        success: (MutableList<Event>) -> Unit,
        retryCount: Int = -1,
    ) {
        if (scope == null) {
            scope = CoroutineScope(Dispatchers.IO)
        }
        val validFilters = filters.filter { f -> f.authors?.all(KeyUtils::isValidPubkey) != false }
        if (validFilters.isEmpty()) {
            L.e("fetchProfile: all filters dropped, invalid authors in ${filters.toJson()}")
            error.invoke(UiError(-1, "all filters dropped, invalid authors"))
            return
        }
        scope?.launch {
            BotRepository.fetchProfileEvents(FetchEventsRequest(validFilters))
                .catchApiHttpException {
                    error.invoke(ApiError.convert(it))
                    if (retryCount > 0) {
                        L.e(validFilters.toJson())
                        delay(1000)
                        fetchProfile(validFilters, error, success, retryCount - 1)
                    }
                }.collect { events ->
                val res = events.toMutableList()
                res.removeIf { !it.hasValidIdAndSignature() }
                if (scope != null) {
                    success.invoke(res.toMutableList())
                }
            }
        }
    }

    /**
     * Must be called on logout to cancel requests
     */
    fun clear() {
        scope?.cancel()
        scope = null
    }

}