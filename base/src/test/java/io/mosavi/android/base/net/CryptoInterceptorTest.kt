package io.mosavi.android.base.net

import io.mosavi.android.sdk.net.http.MossHttpHeaders
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CryptoInterceptorTest {

    private val plaintext = """{"message":"plaintext-secret"}"""

    /** Stands in for the network: records what would have been sent and answers 200. */
    private class RecordingServer : Interceptor {
        var sent: Request? = null

        override fun intercept(chain: Interceptor.Chain): Response {
            sent = chain.request()
            return Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("{}".toResponseBody("application/json".toMediaType()))
                .build()
        }
    }

    private fun interceptor(
        privateKey: String? = "client-private-key",
        botKey: String = "bot-public-key",
        encryptKey: (ByteArray, String, String) -> String = { _, _, _ -> "encrypted-key" },
        encryptBody: (javax.crypto.SecretKey, String) -> String = { _, _ -> "ciphertext" },
    ) = CryptoInterceptor(
        privateKeyFor = { privateKey },
        botKey = { botKey },
        encryptKey = encryptKey,
        encryptBody = encryptBody,
    )

    private fun call(interceptor: CryptoInterceptor, server: RecordingServer, request: Request): Response {
        val client = OkHttpClient.Builder()
            .addInterceptor(interceptor)
            .addInterceptor(server)
            .build()
        return client.newCall(request).execute()
    }

    private fun postRequest(path: String = "/api/v1/test") = Request.Builder()
        .url("https://api.example.com$path")
        .post(plaintext.toRequestBody("application/json".toMediaType()))
        .build()

    private fun bodyText(request: Request?): String? {
        val body = request?.body ?: return null
        val buffer = Buffer()
        body.writeTo(buffer)
        return buffer.readUtf8()
    }

    private fun assertNotSent(
        reason: RequestEncryptionException.Reason,
        interceptor: CryptoInterceptor,
    ) {
        val server = RecordingServer()
        try {
            call(interceptor, server, postRequest()).close()
            fail("Expected RequestEncryptionException")
        } catch (e: RequestEncryptionException) {
            assertSame(reason, e.reason)
        }
        assertNull("request must not reach the network", server.sent)
    }

    @Test
    fun encryptsBodyAndSetsKeyHeader() {
        val server = RecordingServer()

        call(interceptor(), server, postRequest()).close()

        assertEquals("ciphertext", bodyText(server.sent))
        assertEquals("encrypted-key", server.sent?.header(MossHttpHeaders.HEADER_CRYPTO_KEY))
    }

    @Test
    fun missingPrivateKeyBlocksRequest() {
        assertNotSent(RequestEncryptionException.Reason.MISSING_PRIVATE_KEY, interceptor(privateKey = null))
    }

    @Test
    fun emptyPrivateKeyBlocksRequest() {
        assertNotSent(RequestEncryptionException.Reason.MISSING_PRIVATE_KEY, interceptor(privateKey = ""))
    }

    @Test
    fun missingBotKeyBlocksRequest() {
        assertNotSent(RequestEncryptionException.Reason.MISSING_BOT_KEY, interceptor(botKey = ""))
    }

    @Test
    fun emptyEncryptedKeyBlocksRequest() {
        // Nip44v2.encryptWithByteArray returns "" when it fails.
        assertNotSent(
            RequestEncryptionException.Reason.KEY_ENCRYPTION_FAILED,
            interceptor(encryptKey = { _, _, _ -> "" }),
        )
    }

    @Test
    fun keyEncryptionExceptionBlocksRequest() {
        assertNotSent(
            RequestEncryptionException.Reason.KEY_ENCRYPTION_FAILED,
            interceptor(encryptKey = { _, _, _ -> throw IllegalStateException("bad key") }),
        )
    }

    @Test
    fun bodyEncryptionExceptionBlocksRequest() {
        assertNotSent(
            RequestEncryptionException.Reason.BODY_ENCRYPTION_FAILED,
            interceptor(encryptBody = { _, _ -> throw IllegalStateException("bad cipher") }),
        )
    }

    @Test
    fun requestWithoutBodyIsSentWithPlaceholderHeaderWhenKeysAreMissing() {
        val server = RecordingServer()
        val request = Request.Builder().url("https://api.example.com/api/v1/version_update/en").build()

        call(interceptor(privateKey = null, botKey = ""), server, request).close()

        assertEquals(MossHttpHeaders.HEADER_CRYPTO_KEY, server.sent?.header(MossHttpHeaders.HEADER_CRYPTO_KEY))
        assertNull(server.sent?.body)
    }

    @Test
    fun blockListedPathIsSentUnchanged() {
        val server = RecordingServer()

        call(interceptor(privateKey = null, botKey = ""), server, postRequest("/v2/ws/query")).close()

        assertEquals(plaintext, bodyText(server.sent))
        assertFalse(server.sent?.headers?.names()?.contains(MossHttpHeaders.HEADER_CRYPTO_KEY) ?: true)
    }

    @Test
    fun exceptionIsAnIOExceptionSoRetrofitReportsAFailedCall() {
        val e = RequestEncryptionException(RequestEncryptionException.Reason.MISSING_BOT_KEY, "/api/v1/test")
        assertTrue(e is java.io.IOException)
        assertTrue(e.message!!.contains("missing-bot-pubkey"))
    }
}
