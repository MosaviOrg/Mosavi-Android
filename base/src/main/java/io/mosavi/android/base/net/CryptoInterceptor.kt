package io.mosavi.android.base.net

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.HttpCacheManager
import io.mosavi.android.sdk.model.HttpCacheType
import io.mosavi.android.sdk.model.res.ApiResponse
import io.mosavi.android.sdk.net.http.MossHttpHeaders
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.util.EncryptUtils
import io.mosavi.android.sdk.util.fromJson
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import javax.crypto.SecretKey

/**
 * Request / response body encryption interceptor, injected into the :sdk encrypted OkHttp chain through
 * MossPlatformDelegate.encryptInterceptor(). Header and cache marker constants live in :sdk's MossHttpHeaders.
 *
 * The body is AES-encrypted with a random key; the key is NIP-44 encrypted between the account key and the bot key
 * and sent in the x-content-ek header. Responses carrying the header are decrypted the same way.
 *
 * Fail-closed: a non-empty body on a path outside [blockList] is never sent in plaintext. If the account key or bot key
 * is missing, or encryption fails, the request is not sent and the call fails with [RequestEncryptionException].
 */
class CryptoInterceptor internal constructor(
    private val privateKeyFor: (HttpUrl) -> String?,
    private val botKey: () -> String,
    private val encryptKey: (key: ByteArray, privateKey: String, botKey: String) -> String,
    private val encryptBody: (key: SecretKey, body: String) -> String,
) : Interceptor {

    constructor() : this(
        privateKeyFor = { resolveRequestKeys(it)?.privkey },
        botKey = { MossSDK.getBotKey() },
        encryptKey = { key, privateKey, botKey -> Nip44v2.encryptWithByteArray(key, privateKey, botKey) },
        encryptBody = { key, body -> EncryptUtils.aesEncrypt(key, key.encoded.copyOfRange(0, 16), body) },
    )

    private val blockList = listOf(
        "/api/v1/upload",
        "/v1/timestamp",
        "/v2/ws/query",
        "/v2/ws",
        "/ws",
        "/chat-call/ws",
        "/api/v1/group/bot",
        "/api/v2/upload/check",
        "/api/v2/upload/init",
        "/api/v2/upload/complete",
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val path = request.url.encodedPath
        val priKey = privateKeyFor(request.url)
        var reqBody: String? = null
        // Without a bot key (not configured and not yet provided by the server) the session key can't be exchanged
        if (path == "/ws" && priKey != null && botKey().isNotEmpty()) {
            val secKey = encryptKey(MossSDK.wsSessionKey.encoded, priKey, botKey())
            request = addCryptHeader(request, secKey, null)
            return chain.proceed(request)
        }
        request.body?.let { body ->
            val buffer = okio.Buffer()
            body.writeTo(buffer)
            reqBody = buffer.readUtf8()
        }
        if (blockList.any { path == it }) {
            return chain.proceed(request)
        }
        val plainBody = reqBody
        request = if (plainBody.isNullOrEmpty()) {
            // Legacy placeholder: with no body there is nothing to protect, so the header name itself is sent as the value,
            // which the server ignores. Dropping it or sending an empty value would affect every GET request, so it needs server confirmation first.
            addCryptHeader(request, MossHttpHeaders.HEADER_CRYPTO_KEY, null)
        } else {
            // Throws instead of falling back to plaintext; the request is not sent.
            encryptedRequest(request, path, plainBody, priKey)
        }

        val originalResponse = chain.proceed(request)
        val responseBody = originalResponse.body
        val contentType = responseBody.contentType()
        val cryptoKey = originalResponse.header(MossHttpHeaders.HEADER_CRYPTO_KEY.lowercase(), "")

        val cache = request.header(MossHttpHeaders.LOCAL_CACHE_TYPE)
        val url = request.url.toString()
        val isTextType = contentType?.type == "text" || contentType?.subtype == "json"
        return if (isTextType) {
            if (cryptoKey?.isNotEmpty() == true && botKey().isNotEmpty() && priKey != null) {
                val originalBodyString = responseBody.string()
                val secKey = Nip44v2.decryptByteArray(cryptoKey, priKey, botKey())
                if (secKey != null) {
                    writeCache(url, "$cryptoKey\n$originalBodyString", cache)
                    val modifiedBodyString = EncryptUtils.aesDecrypt(secKey, originalBodyString)
                    if (modifiedBodyString != null) {
                        val newBody = modifiedBodyString.toResponseBody(contentType)
                        originalResponse.newBuilder().body(newBody).build()
                    } else {
                        originalResponse.newBuilder()
                            .body(originalBodyString.toResponseBody(contentType)).build()
                    }
                } else {
                    writeCache(url, originalBodyString, cache)
                    originalResponse.newBuilder()
                        .body(originalBodyString.toResponseBody(contentType)).build()
                }
            } else if (!cache.isNullOrEmpty()) {
                val originalBodyString = responseBody.string()
                writeCacheWhenSuccess(url, originalBodyString, cache)
                originalResponse.newBuilder().body(originalBodyString.toResponseBody(contentType))
                    .build()
            } else {
                originalResponse
            }
        } else {
            originalResponse
        }
    }

    /** Encrypts [body] and sets the key header, or throws [RequestEncryptionException]; never returns a plaintext body. */
    private fun encryptedRequest(request: Request, path: String, body: String, priKey: String?): Request {
        if (priKey.isNullOrEmpty()) {
            throw RequestEncryptionException(RequestEncryptionException.Reason.MISSING_PRIVATE_KEY, path)
        }
        val bot = botKey()
        if (bot.isEmpty()) {
            throw RequestEncryptionException(RequestEncryptionException.Reason.MISSING_BOT_KEY, path)
        }
        val secretKey = EncryptUtils.genAESKey()
        // Nip44v2.encryptWithByteArray returns "" on failure.
        val secKey = try {
            encryptKey(secretKey.encoded, priKey, bot)
        } catch (e: Exception) {
            throw RequestEncryptionException(RequestEncryptionException.Reason.KEY_ENCRYPTION_FAILED, path, e)
        }
        if (secKey.isEmpty()) {
            throw RequestEncryptionException(RequestEncryptionException.Reason.KEY_ENCRYPTION_FAILED, path)
        }
        val encryptedBody = try {
            encryptBody(secretKey, body)
        } catch (e: Exception) {
            throw RequestEncryptionException(RequestEncryptionException.Reason.BODY_ENCRYPTION_FAILED, path, e)
        }
        return addCryptHeader(request, secKey, encryptedBody.toRequestBody("text/plain".toMediaType()))
    }

    private fun addCryptHeader(
        request: Request, secKey: String, requestNewBody: RequestBody?
    ): Request {
        val requestBuilder = request.newBuilder()
        requestBuilder.header(MossHttpHeaders.HEADER_CRYPTO_KEY, secKey)
        if (requestNewBody != null) {
            requestBuilder.method(request.method, requestNewBody)
        }
        return requestBuilder.build()
    }

    /** Writes the local cache only when the response succeeded. */
    private fun writeCacheWhenSuccess(
        url: String, originalBodyString: String, cacheType: String?
    ) {
        if (!cacheType.isNullOrEmpty() && originalBodyString.isNotEmpty()) {
            val res = originalBodyString.fromJson<ApiResponse<*>>()
            if (res?.code == 0) {
                HttpCacheManager.put(
                    url, originalBodyString, HttpCacheType.typeOf(cacheType).type
                )
            }
        }
    }

    private fun writeCache(
        url: String, originalBodyString: String, cacheType: String?
    ) {
        if (!cacheType.isNullOrEmpty() && originalBodyString.isNotEmpty()) {
            HttpCacheManager.put(
                url, originalBodyString, HttpCacheType.typeOf(cacheType).type
            )
        }
    }
}

/**
 * A request body that must be encrypted could not be, so the request was not sent.
 * It is an [IOException] so OkHttp and Retrofit report it as a failed call (BaseRepository maps it to ApiHttpException)
 * instead of crashing the dispatcher thread.
 */
class RequestEncryptionException(
    val reason: Reason,
    path: String,
    cause: Throwable? = null,
) : IOException("Request not sent: body encryption unavailable (${reason.code}), path: $path", cause) {

    /** Codes match the iOS EncryptBodyPluginError raw values. */
    enum class Reason(val code: String) {
        MISSING_PRIVATE_KEY("missing-private-key"),
        MISSING_BOT_KEY("missing-bot-pubkey"),
        KEY_ENCRYPTION_FAILED("key-encryption-failed"),
        BODY_ENCRYPTION_FAILED("body-encryption-failed"),
    }
}
