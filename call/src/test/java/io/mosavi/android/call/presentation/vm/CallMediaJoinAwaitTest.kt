package io.mosavi.android.call.presentation.vm

import io.mosavi.android.call.domain.CallCommandResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallMediaJoinAwaitTest {

    @Test
    fun `caller route waits for matching media joined result`() = runBlocking {
        withTimeout(1_000) {
            val results = MutableSharedFlow<CallCommandResult>()
            val waiting = async(start = CoroutineStart.UNDISPATCHED) {
                awaitMediaJoined(results, "command-1") {}
            }

            results.emit(CallCommandResult.MediaJoined("command-2", "call-2"))
            assertFalse(waiting.isCompleted)

            results.emit(CallCommandResult.MediaJoined("command-1", "call-1"))
            assertEquals("call-1", waiting.await())
        }
    }

    @Test
    fun `caller route stops waiting when command fails`() = runBlocking {
        withTimeout(1_000) {
            val results = MutableSharedFlow<CallCommandResult>()
            val cause = Exception("failed")
            val waiting = async(start = CoroutineStart.UNDISPATCHED) {
                runCatching { awaitMediaJoined(results, "command-1") {} }
            }

            results.emit(CallCommandResult.TransportFailure("command-1", null, cause))

            // Coroutine stacktrace recovery inserts a copy in between, so search the cause chain instead of comparing the direct cause
            val thrown = waiting.await().exceptionOrNull()
            assertTrue(generateSequence(thrown) { it.cause }.any { it === cause })
        }
    }

    /** Subscription must precede dispatch, otherwise a fast command result is missed and loading spins until the timeout. */
    @Test
    fun `caller route catches a result emitted during dispatch`() = runBlocking {
        withTimeout(1_000) {
            // Same shape as the coordinator: buffered, so tryEmit on the dispatching thread does not fail when nobody is suspended receiving
            val results = MutableSharedFlow<CallCommandResult>(extraBufferCapacity = 1)

            val callId = awaitMediaJoined(results, "command-1") {
                check(results.tryEmit(CallCommandResult.MediaJoined("command-1", "call-1")))
            }

            assertEquals("call-1", callId)
        }
    }

    /**
     * Destroying the page before connecting (VM scope cancelled) must throw CancellationException so the caller takes the branch that cleans up the call;
     * falling into the ordinary failure branch would mean "show an error hint + the call becomes an orphan".
     */
    @Test
    fun `cancelling the caller scope lands in the cancellation branch`() = runBlocking {
        withTimeout(1_000) {
            val results = MutableSharedFlow<CallCommandResult>()
            var landedIn = "none"

            val scope = CoroutineScope(Dispatchers.Unconfined)
            val started = CompletableDeferred<Unit>()
            val job = scope.launch {
                try {
                    awaitMediaJoined(results, "command-1") { started.complete(Unit) }
                } catch (e: CancellationException) {
                    landedIn = "cancellation"
                    throw e
                } catch (e: Exception) {
                    landedIn = "failure"
                }
            }
            started.await()
            scope.cancel()
            job.join()

            assertEquals("cancellation", landedIn)
        }
    }
}
