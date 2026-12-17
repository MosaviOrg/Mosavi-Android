package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Same class of bug as SafeApiCallAbortTest: when the caller is already on IO, flowOn(IO) is fused and emit shares a stack with firstOrNull, so
 * the downstream AbortFlowException must not be wrapped by safeFlowCall into a DBException.
 */
class SafeFlowCallAbortTest {

    private class Repo : BaseRepo<String, OperateCallback<String>>() {
        override val tableName = "t"
        override val observer = object : DBBaseObserver<String, OperateCallback<String>>() {}
        fun query(): Flow<String> = safeFlowCall { "data" }
    }

    @Test
    fun `firstOrNull on IO returns value instead of throwing`() = runBlocking {
        val result = withContext(Dispatchers.IO) { Repo().query().firstOrNull() }
        assertEquals("data", result)
    }
}
