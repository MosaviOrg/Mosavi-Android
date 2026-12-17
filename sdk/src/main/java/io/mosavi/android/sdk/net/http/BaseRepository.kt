package io.mosavi.android.sdk.net.http

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.HttpCacheManager
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.model.res.ApiSourceResponse
import io.mosavi.android.sdk.model.res.ResultSource
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.MoshiUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import retrofit2.Call
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.coroutines.coroutineContext

open class BaseRepository<T> {

    var apiServices: MutableMap<String, Any> = mutableMapOf()

    inline fun <reified T> getService(baseUrl: String = MossSDK.BASE_URL): T {
        if (apiServices.containsKey(baseUrl)) {
            return apiServices[baseUrl] as T
        } else {
            val apiService = HttpModule.getRetrofit(baseUrl).create(T::class.java)
            apiServices[baseUrl] = apiService as Any
            return apiService
        }
    }

    /**
     * Coroutine request that also reads the locally cached data of the previous request. Emits twice: local first, then network
     */
    protected inline fun <reified T> safeApiCacheRetrofitCall(crossinline apiCall: () -> Call<ApiResponse<T>>): Flow<T> {
        return flow {
            try {
                val call = apiCall()
                val request = call.request()
                val url = request.url.toString()
                val cache = request.header(MossHttpHeaders.LOCAL_CACHE_TYPE)
                if (cache != null && cache.isNotEmpty()) {
                    HttpCacheManager.get(url)?.let { bd ->
                        val priKey = MossSDK.keys?.privkey
                        if (bd.isNotEmpty() && priKey != null) {
                            try {
                                val bds = bd.split("\n")
                                if (bds.size > 1) {
                                    val cryptoKey = bds[0]
                                    val body = bds[1]
                                    val secKey =
                                        Nip44v2.decryptByteArray(
                                            cryptoKey,
                                            priKey,
                                            MossSDK.getBotKey()
                                        )
                                    if (secKey != null) {
                                        val modifiedBodyString =
                                            EncryptUtils.aesDecrypt(secKey, body)
                                        if (modifiedBodyString != null) {
                                            MoshiUtil.fromJson<ApiResponse<T>>(modifiedBodyString)?.data?.let { res ->
                                                emit(res)
                                            }
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                // Downstream first/take abort signals and coroutine cancellation must propagate; swallowing them would wrongly clear the cache and keep emitting after abort
                                throw e
                            } catch (e: Exception) {
                                L.e(e)
                                HttpCacheManager.cleanupCache(url)
                            }
                        }
                    }
                }
                val response = call.execute()
                val data = response.body()
                if (data == null) {
                    throw ApiHttpException(-1, response.toString())
                }
                if (data.code == 0) {
                    data.data?.let {
                        emit(it)
                    } ?: run {
                        if (true is T) {
                            emit(true as T)
                        } else {
                            throw ApiHttpException(-1, "data is null")
                        }
                    }
                } else {
                    val e = ApiHttpException(data.code, data.msg)
                    if (coroutineContext.isActive) {
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in ApiHttpException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Exception) {
                L.e(e)
                if (e is ApiHttpException && coroutineContext.isActive) {
                    throw e
                } else {
                    if (coroutineContext.isActive && e is IOException && e.message == "Canceled") {
                        throw ApiHttpException(0, e.toString())
                    } else if (coroutineContext.isActive && e is SocketTimeoutException) {
                        //Timeouts get their own code (request outcome unknown); see the same branch in safeApiCall
                        throw ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, e.toString())
                    } else if (coroutineContext.isActive) {
                        throw ApiHttpException(-1, e.toString())
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    /**
     * Coroutine request that also reads the locally cached data of the previous request. Emits twice: local first, then network
     */
    protected inline fun <reified T> safeApiSourceRetrofitCall(crossinline apiCall: () -> Call<ApiResponse<T>>): Flow<ApiSourceResponse<T>> {
        return flow<ApiSourceResponse<T>> {
            try {
                val call = apiCall()
                val url = call.request().url.toString()
                val cache = call.request().header(MossHttpHeaders.LOCAL_CACHE_TYPE)
                if (cache != null && cache.isNotEmpty()) {
                    HttpCacheManager.get(url)?.let { bd ->
                        val priKey = MossSDK.keys?.privkey
                        if (bd.isNotEmpty() && priKey != null) {
                            try {
                                val bds = bd.split("\n")
                                if (bds.size > 1) {
                                    val cryptoKey = bds[0]
                                    val body = bds[1]
                                    val secKey =
                                        Nip44v2.decryptByteArray(
                                            cryptoKey,
                                            priKey,
                                            MossSDK.getBotKey()
                                        )
                                    if (secKey != null) {
                                        val modifiedBodyString =
                                            EncryptUtils.aesDecrypt(secKey, body)
                                        if (modifiedBodyString != null) {
                                            MoshiUtil.fromJson<ApiResponse<T>>(modifiedBodyString)?.data?.let { res ->
                                                emit(ApiSourceResponse(ResultSource.CACHE, res))
                                            }
                                        }
                                    }
                                }
                            } catch (e: CancellationException) {
                                // Downstream first/take abort signals and coroutine cancellation must propagate; swallowing them would wrongly clear the cache and keep emitting after abort
                                throw e
                            } catch (e: Exception) {
                                L.e(e)
                                HttpCacheManager.cleanupCache(url)
                            }
                        }
                    }
                }
                val response = call.execute()
                val data = response.body()
                if (data == null) {
                    throw ApiHttpException(-1, response.toString())
                }
                if (data.code == 0) {
                    data.data?.let {
                        emit(ApiSourceResponse(ResultSource.NETWORK, it))
                    } ?: run {
                        if (true is T) {
                            emit(ApiSourceResponse(ResultSource.NETWORK, true as T))
                        } else {
                            throw ApiHttpException(-1, "data is null")
                        }
                    }
                } else {
                    val e = ApiHttpException(data.code, data.msg)
                    if (coroutineContext.isActive) {
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in ApiHttpException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Exception) {
                L.e(e)
                if (e is ApiHttpException && coroutineContext.isActive) {
                    throw e
                } else {
                    if (coroutineContext.isActive && e is IOException && e.message == "Canceled") {
                        throw ApiHttpException(0, e.toString())
                    } else if (coroutineContext.isActive && e is SocketTimeoutException) {
                        //Timeouts get their own code (request outcome unknown); see the same branch in safeApiCall
                        throw ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, e.toString())
                    } else if (coroutineContext.isActive) {
                        throw ApiHttpException(-1, e.toString())
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    /**
     * @param silent When true, the thrown [ApiHttpException] gets isNotHandle = false,
     *   bypassing the global fallback in FlowExt.catchApiHttpException (no dialog / no navigation / readers don't toast either).
     *   Meant for cases where failure can be silent, such as home page prefetch.
     *
     *   Note: only this method supports silent; [safeApiCacheRetrofitCall] / [safeApiSourceRetrofitCall] /
     *   [safeApiCallAllowEmpty] / [safeGroupApiCall] keep the default behavior (isNotHandle = true, global fallback).
     *   If silent handling is needed elsewhere, use this method or evaluate extending the others.
     */
    protected inline fun <reified T> safeApiCall(
        silent: Boolean = false,
        crossinline apiCall: suspend () -> ApiResponse<T>
    ): Flow<T> {
        return flow {
            try {
                val response = apiCall()
                if (response.code == 0) {
                    response.data?.let {
                        emit(it)
                    } ?: run {
                        if (true is T) {
                            emit(true as T)
                        } else {
                            val exception = ApiHttpException(-1, "data is null")
                            exception.isNotHandle = !silent
                            throw exception
                        }
                    }
                } else {
                    val e = ApiHttpException(response.code, response.msg)
                    e.isNotHandle = !silent
                    if (currentCoroutineContext().isActive) {
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in ApiHttpException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Exception) {
                L.e(e)
                if (e is ApiHttpException && currentCoroutineContext().isActive) {
                    e.isNotHandle = !silent
                    throw e
                } else {
                    if (currentCoroutineContext().isActive && e is IOException && e.message == "Canceled") {
                        val exception = ApiHttpException(0, e.toString())
                        exception.isNotHandle = !silent
                        throw exception
                    } else if (currentCoroutineContext().isActive && e is SocketTimeoutException) {
                        //Timeouts are separated from generic network errors: the request outcome is unknown (the server may have processed it successfully),
                        //so callers can handle it specially, e.g. discarding the idempotency key requestId after an order creation timeout.
                        //The business OkHttp client only sets connect/read/writeTimeout, all of which throw SocketTimeoutException;
                        //if callTimeout is used in the future (throws InterruptedIOException("timeout")), update this check accordingly.
                        val exception =
                            ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, e.toString())
                        exception.isNotHandle = !silent
                        throw exception
                    } else if (currentCoroutineContext().isActive) {
                        val exception = ApiHttpException(-1, e.toString())
                        exception.isNotHandle = !silent
                        throw exception
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    protected inline fun <reified T> safeApiCallAllowEmpty(
        groupId: String?,
        crossinline apiCall: suspend () -> ApiResponse<T?>
    ): Flow<T?> {
        return flow {
            try {
                val response = apiCall()
                if (response.code == 0) {
                    emit(response.data)
                } else {
                    val e = ApiHttpException(response.code, response.msg)
                    if (coroutineContext.isActive) {
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in ApiHttpException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Exception) {
                L.e(e)
                if (e is ApiHttpException && coroutineContext.isActive) {
                    e.groupId = groupId
                    throw e
                } else {
                    if (coroutineContext.isActive && e is IOException && e.message == "Canceled") {
                        throw ApiHttpException(0, e.toString())
                    } else if (coroutineContext.isActive && e is SocketTimeoutException) {
                        //Timeouts get their own code (request outcome unknown); see the same branch in safeApiCall
                        throw ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, e.toString())
                    } else if (coroutineContext.isActive) {
                        throw ApiHttpException(-1, e.toString())
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

    /**
     * Use this for group APIs that take a groupId
     */
    protected inline fun <reified T> safeGroupApiCall(
        groupId: String,
        crossinline apiCall: suspend () -> ApiResponse<T>
    ): Flow<T> {
        return flow {
            try {
                val response = apiCall()
                if (response.code == 0) {
                    response.data?.let {
                        emit(it)
                    } ?: run {
                        if (true is T) {
                            emit(true as T)
                        } else {
                            throw ApiHttpException(-1, "data is null")
                        }
                    }
                } else {
                    val e = ApiHttpException(response.code, response.msg)
                    // Used by features when catching group API errors
                    e.groupId = groupId
                    if (coroutineContext.isActive) {
                        throw e
                    }
                }
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in ApiHttpException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Exception) {
                L.e(e)
                if (e is ApiHttpException && coroutineContext.isActive) {
                    throw e
                } else {
                    if (coroutineContext.isActive && e is IOException && e.message == "Canceled") {
                        throw ApiHttpException(0, e.toString())
                    } else if (coroutineContext.isActive && e is SocketTimeoutException) {
                        //Timeouts get their own code (request outcome unknown); see the same branch in safeApiCall
                        throw ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, e.toString())
                    } else if (coroutineContext.isActive) {
                        throw ApiHttpException(-1, e.toString())
                    }
                }
            }
        }.flowOn(Dispatchers.IO)
    }

}