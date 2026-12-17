package io.mosavi.android.sdk.repo.normal.callback.task

import io.mosavi.android.sdk.model.schema.Tasks
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBTasksObserver : DBBaseObserver<Tasks, TasksOperateCallback>(),
    TasksOperateCallback {

}