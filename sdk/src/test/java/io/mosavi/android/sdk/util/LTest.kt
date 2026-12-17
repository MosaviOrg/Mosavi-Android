package io.mosavi.android.sdk.util

import org.junit.Assert.assertEquals
import org.junit.Test

class LTest {

    @Test
    fun `findCallSite skips logger implementation frames`() {
        val expected = StackTraceElement(
            "io.mosavi.android.sdk.repo.DB",
            "initDbTrace",
            "DB.kt",
            156,
        )
        val stackTrace = arrayOf(
            StackTraceElement("dalvik.system.VMStack", "getThreadStackTrace", "VMStack.java", 1),
            StackTraceElement("java.lang.Thread", "getStackTrace", "Thread.java", 1),
            StackTraceElement(L::class.java.name, "log", "L.kt", 168),
            StackTraceElement(L::class.java.name, "d", "L.kt", 43),
            expected,
        )

        assertEquals(expected, L.findCallSite(stackTrace))
    }

    @Test
    fun `findCallSite returns immediate external caller`() {
        val callSite = currentCallSite()

        assertEquals(LTest::class.java.name, callSite?.className)
        assertEquals("currentCallSite", callSite?.methodName)
    }

    private fun currentCallSite() = L.findCallSite(Thread.currentThread().stackTrace)
}
