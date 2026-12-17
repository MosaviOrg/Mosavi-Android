package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.TaskStatus
import io.mosavi.android.sdk.model.dto.TaskType
import io.mosavi.android.sdk.model.schema.DBTasks
import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.task.DBTasksObserver
import io.mosavi.android.sdk.repo.normal.callback.task.TasksOperateCallback
import com.tencent.wcdb.winq.Order

class TasksRepo(
    override val tableName: String,
    override val observer: DBTasksObserver,
) : BaseRepo<Tasks, TasksOperateCallback>() {

    companion object {
        val instance = TasksRepo(Tasks.TABLE_NAME, DBTasksObserver())
    }

    fun create(task: Tasks) {
        enqueueTask {
            DB.getDB().insertObject(task, DBTasks.allBindingFields(), tableName)
            observer.onCreate(task)
        }
    }

    fun queryAll(type: TaskType, sort: Order = Order.Asc): List<Tasks>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBTasks.allFields(),
                tableName,
                DBTasks.type.eq(type.type),
                DBTasks.createdAt.order(sort)
            )
        }
    }

    fun delete(id: Int) {
        enqueueTask {
            val t =
                DB.getDB().getFirstObject(DBTasks.allBindingFields(), tableName, DBTasks.id.eq(id))
            DB.getDB().deleteObjects(tableName, DBTasks.id.eq(id))
            t?.let {
                observer.onDelete(t)
            }
        }
    }

    fun deleteByUUID(uuid: String, isObserver: Boolean = true, cb: (() -> Unit)? = null) {
        enqueueTask {
            val t =
                DB.getDB()
                    .getFirstObject(DBTasks.allBindingFields(), tableName, DBTasks.uuid.eq(uuid))
            DB.getDB().deleteObjects(tableName, DBTasks.uuid.eq(uuid))
            if (isObserver) {
                t?.let {
                    observer.onDelete(t)
                }
            }
            cb?.invoke()
        }
    }

    fun updateStatus(uuid: String, status: TaskStatus) {
        enqueueTask {
            val t = DB.getDB()
                .getFirstObject(DBTasks.allBindingFields(), tableName, DBTasks.uuid.eq(uuid))
            t?.status = status.status
            DB.getDB().updateObject(
                t, DBTasks.status, tableName, DBTasks.uuid.eq(uuid)
            )
            t?.let {
                observer.onUpdate(t)
            }
        }
    }

    fun updateAllFailedStatus(type: TaskType) {
        enqueueTask {
            val t = Tasks()
            t.status = TaskStatus.FAILED.status
            DB.getDB().updateObject(
                t, DBTasks.status, tableName, DBTasks.type.eq(type.type)
            )
        }
    }

    fun clear() {
        enqueueTask {
            DB.getDB().deleteObjects(tableName)
        }
    }

    fun queryByUUID(uuid: String): Tasks? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBTasks.allFields(),
                tableName,
                DBTasks.uuid.eq(uuid)
            )
        }
    }

}