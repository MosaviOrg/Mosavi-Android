package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.DBException
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.DbConcurrencyGate
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.tencent.wcdb.base.WCDBException
import com.tencent.wcdb.core.Handle
import com.tencent.wcdb.orm.Field
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlin.coroutines.coroutineContext

abstract class BaseRepo<T, R : OperateCallback<T>> {

    abstract val tableName: String

    abstract val observer: DBBaseObserver<T, R>

    protected fun enqueueTask(task: () -> Unit) {
        DBWriteQueueManager.enqueueTask(task)
    }

    /** Returns an empty list if the query fails (the exception is already handled and logged in withHandle). */
    protected fun <T> getAllObjects(sql: String, fields: Array<Field<T>>): List<T> {
        return withHandle(null) { h ->
            val st = h.getOrCreatePreparedStatement(sql)
            val ds = st.getAllObjects(fields)
            st.finalizeStatement()
            ds
        } ?: emptyList()
    }

    /** Returns null if the query fails (the exception is already handled and logged in withHandle). */
    protected fun <T> getObject(sql: String, fields: Array<Field<T>>): T? {
        return withHandle(null) { h ->
            val st = h.getOrCreatePreparedStatement(sql)
            st.step()
            val ds = st.getOneObject(fields)
            st.finalizeStatement()
            ds
        }
    }

    protected inline fun <reified T> safeFlowCall(crossinline call: () -> T): Flow<T> {
        return flow {
            try {
                val data = DbConcurrencyGate.withPermit { call() }
                emit(data)
            } catch (e: CancellationException) {
                // Downstream first/take abort signals and coroutine cancellation must propagate; wrapping them in DBException breaks Flow exception transparency and crashes
                throw e
            } catch (e: Throwable) {
                L.e(e)
                if (MossSDK.isDebug) {
                    Toaster.show("DBException: ${e.message}")
                }
                val isWCDB = e is WCDBException
                if (coroutineContext.isActive) {
                    throw DBException(isWCDB, -1, e.toString())
                }
            }
        }.catch {
            L.e(it.toString())
            if (it !is DBException && coroutineContext.isActive) {
                throw DBException(false, -1, it.toString())
            }
        }.flowOn(Dispatchers.IO)
    }

    protected fun <R> safeCall(call: () -> R): R? {
        try {
            return DbConcurrencyGate.withPermit(call)
        } catch (e: Throwable) {
            L.e(e)
            if (MossSDK.isDebug) {
                Toaster.show("DBException: ${e.message}")
            }
        }
        return null
    }

    /**
     * Uses the caller-provided [h] in [block] inside the concurrency gate; if [h] is null, temporarily checks out a handle
     * and guarantees it is returned whether or not [block] throws (a borrowed handle belongs to the caller and is not closed).
     *
     * A non-null [h] usually means a handle borrowed from a transaction context, so exceptions propagate unchanged
     * to let runTransaction detect the failure and roll back; if [h] is null, exceptions are caught, logged, and null is returned.
     *
     * @throws InterruptedException when [h] is non-null and the calling thread is interrupted
     * while waiting for a gate permit.
     */
    protected fun <R> withHandle(h: Handle?, block: (Handle) -> R): R? {
        if (h != null) {
            return DbConcurrencyGate.withPermit { block(h) }
        }
        return try {
            DbConcurrencyGate.withPermit {
                val r = DB.getDB().handle
                try {
                    block(r)
                } finally {
                    r.invalidate()
                }
            }
        } catch (e: Exception) {
            if (e is InterruptedException) Thread.currentThread().interrupt()
            L.e(e)
            null
        }
    }

    companion object {

        fun executeTransition(task: (handle: Handle) -> Boolean) {
            DBWriteQueueManager.enqueueTask {
                DB.getDB().runTransaction { h ->
                    val res = task.invoke(h)
                    h.invalidate()
                    return@runTransaction res
                }
            }
        }
    }

}