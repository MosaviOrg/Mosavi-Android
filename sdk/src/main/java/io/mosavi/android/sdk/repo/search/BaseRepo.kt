package io.mosavi.android.sdk.repo.search

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.DbConcurrencyGate
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import com.tencent.wcdb.core.Database
import com.tencent.wcdb.orm.Field

open class BaseRepo {

    protected fun enqueueTask(task: () -> Unit) {
        SearchWriteQueueManager.enqueueTask(task)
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
     * Escapes user input into an FTS5 prefix query expression that can be embedded directly in a single-quoted SQL literal.
     *
     * Inner double quotes are doubled and the whole input wrapped as a phrase, so FTS5 syntax characters (`"` `(` `)` `:` `-` and
     * AND/OR/NOT/NEAR) become plain search text; a trailing `*` keeps prefix matching; finally single quotes are doubled
     * so the outer SQL string literal isn't broken.
     * Example: input `it's (a` → returns `"it''s (a"*`, and FTS5 actually receives the query `"it's (a"*`.
     */
    protected fun ftsMatchLiteral(content: String): String =
        "\"${content.replace("\"", "\"\"")}\"*".replace("'", "''")

    protected fun <T> getNormalAllObjects(sql: String, fields: Array<Field<T>>): List<T> =
        getAllObjects(DB.getDB(), sql, fields)

    protected fun <T> getSearchAllObjects(sql: String, fields: Array<Field<T>>): List<T> =
        getAllObjects(DB.getDBSearch(), sql, fields)

    /** On query failure, catches and logs the exception and returns an empty list instead of throwing to callers. */
    private fun <T> getAllObjects(db: Database, sql: String, fields: Array<Field<T>>): List<T> {
        try {
            return DbConcurrencyGate.withPermit {
                val h = db.handle
                try {
                    val st = h.getOrCreatePreparedStatement(sql)
                    val ds = st.getAllObjects(fields)
                    st.finalizeStatement()
                    ds
                } finally {
                    h.invalidate()
                }
            }
        } catch (e: Throwable) {
            if (e is InterruptedException) Thread.currentThread().interrupt()
            L.e(e)
            return emptyList()
        }
    }
}