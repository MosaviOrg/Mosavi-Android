package io.mosavi.android.call.domain

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeoutException

class CallJoinDeadlineTest {

    @Test
    fun `expired deadline fails without starting join`() = runBlocking {
        var joinStarted = false

        val result = joinBeforeDeadline(deadlineAtMillis = 100, remaining = { 0 }) {
            joinStarted = true
            Result.success(Unit)
        }

        assertFalse(joinStarted)
        assertTrue(result.exceptionOrNull() is TimeoutException)
    }

    @Test
    fun `join fails when it does not finish before deadline`() = runBlocking {
        val result = joinBeforeDeadline(deadlineAtMillis = 100, remaining = { 1 }) {
            awaitCancellation()
        }

        assertTrue(result.exceptionOrNull() is TimeoutException)
    }

    /** When the snapshot/credentials have no deadline, don't fail: join as usual, bounded only by the local anti-hang limit. */
    @Test
    fun `join proceeds without a deadline`() = runBlocking {
        var joinStarted = false

        val result = joinBeforeDeadline(deadlineAtMillis = null, remaining = { 0 }) {
            joinStarted = true
            Result.success(Unit)
        }

        assertTrue(joinStarted)
        assertTrue(result.isSuccess)
    }

    /**
     * When the clock isn't synced with the server yet (`CallClock.remaining` returns null), **don't fail**: join as usual,
     * bounded only by the local anti-hang limit. A push cold start is in this state; judging expiry here would make the whole call fail to go out.
     */
    @Test
    fun `join proceeds when the clock is not synchronized yet`() = runBlocking {
        var joinStarted = false

        val result = joinBeforeDeadline(deadlineAtMillis = 100, remaining = { null }) {
            joinStarted = true
            Result.success(Unit)
        }

        assertTrue(joinStarted)
        assertTrue(result.isSuccess)
    }
}
