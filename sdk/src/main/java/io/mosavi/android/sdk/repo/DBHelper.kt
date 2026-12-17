package io.mosavi.android.sdk.repo

import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager
import io.mosavi.android.sdk.util.L
import com.tencent.wcdb.core.Database
import com.tencent.wcdb.core.Handle
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object DBHelper {

    /**
     * Runs the task on the database queue
     * synchronously and returns the result
     *
     * Returns null if the query fails or the queue is closed (logout/account switch);
     * if the task was enqueued and then cleared by close(), it never returns and the caller must cancel on its own
     */
    suspend fun <T> inQueueQuery(queryFun: () -> T): T? =
        suspendCancellableCoroutine { cont ->
            val enqueued = DBWriteQueueManager.enqueueTask {
                try {
                    val result = queryFun()
                    cont.resume(result)
                } catch (e: Exception) {
                    L.e(e)
                    cont.resume(null)
                }
            }
            if (!enqueued) {
                cont.resume(null)
            }
        }

    /**
     * Runs the task on the database queue
     * asynchronously
     */
    fun runInQueue(run: () -> Unit) {
        DBWriteQueueManager.enqueueTask {
            run.invoke()
        }
    }

    /**
     * Runs a database transaction
     * synchronously and returns the result
     * @param execute the transaction to run
     * @param onSuccess called only if the transaction succeeds; send database change notifications here
     */
    fun executeTransition(execute: (handle: Handle) -> Boolean, onSuccess: () -> Unit) {
        DBWriteQueueManager.enqueueTask {
            var res = false
            DB.getDB().runTransaction { h ->
                res = execute.invoke(h)
                h.invalidate()
                return@runTransaction res
            }
            if (res) {
                onSuccess.invoke()
            }
        }
    }

    /**
     * Runs a database delete transaction
     * synchronously and returns the result
     * @param db the database to run on
     * @param execute the transaction to run
     * @param onSuccess called only if the transaction succeeds; send database change notifications here
     */
    fun executeRemoveDbTransition(
        db: Database,
        execute: (handle: Handle) -> Boolean,
        onSuccess: () -> Unit
    ) {
        var res = false
        db.runTransaction { h ->
            res = execute.invoke(h)
            h.invalidate()
            return@runTransaction res
        }
        if (res) {
            onSuccess.invoke()
        }
    }
}