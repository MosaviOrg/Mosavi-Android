package io.mosavi.android.sdk.repo

import io.mosavi.android.sdk.util.L
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import kotlin.concurrent.Volatile

class SingleQueueTask {

    @Volatile
    private var executor = Executors.newSingleThreadExecutor()

    fun init() {
        close()
        executor = Executors.newSingleThreadExecutor()
    }

    /**
     * Enqueues a task; if the queue is closed (logout/account switch), logs and drops it.
     *
     * @return true if the task was enqueued, false if the queue is closed and the task was dropped.
     * true does not guarantee execution: close() uses shutdownNow(), which also clears enqueued tasks that haven't started.
     */
    fun enqueueTask(task: () -> Unit): Boolean {
        try {
            executor.submit {
                try {
                    task.invoke()
                } catch (e: Exception) {
                    L.e(e)
                }
            }
        } catch (e: RejectedExecutionException) {
            L.e(e)
            return false
        }
        return true
    }

    fun close() {
        executor.shutdownNow()
    }
}