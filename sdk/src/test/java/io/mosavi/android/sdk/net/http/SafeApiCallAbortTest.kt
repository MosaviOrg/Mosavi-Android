package io.mosavi.android.sdk.net.http

import io.mosavi.android.sdk.model.res.ApiResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression test: when the caller is already on IO, flowOn(IO) is fused and emit shares a stack with firstOrNull, so
 * the downstream AbortFlowException used to be wrapped by catch(Exception) into an ApiHttpException and crash.
 */
class SafeApiCallAbortTest {

    private class Repo : BaseRepository<Unit>() {
        fun ok(): kotlinx.coroutines.flow.Flow<String> = safeApiCall { ApiResponse(0, "", "data") }
    }

    @Test
    fun `firstOrNull on IO returns value instead of throwing`() = runBlocking {
        val result = withContext(Dispatchers.IO) {
            Repo().ok().catch { }.firstOrNull()
        }
        assertEquals("data", result)
    }
}
