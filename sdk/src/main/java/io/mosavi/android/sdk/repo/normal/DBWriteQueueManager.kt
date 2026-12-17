package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.repo.DbConcurrencyGate
import io.mosavi.android.sdk.repo.SingleQueueTask

object DBWriteQueueManager {

    private val manager: SingleQueueTask = SingleQueueTask()

    fun init() {
        manager.init()
    }

    fun enqueueTask(task: () -> Unit): Boolean {
        // Write queue threads bypass the DB concurrency gate so reads inside tasks aren't blocked by business-side rate limiting
        return manager.enqueueTask { DbConcurrencyGate.exempt(task) }
    }

    fun close() {
        manager.close()
    }
}