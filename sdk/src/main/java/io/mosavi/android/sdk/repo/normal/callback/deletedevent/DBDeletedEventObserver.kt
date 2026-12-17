package io.mosavi.android.sdk.repo.normal.callback.deletedevent

import io.mosavi.android.sdk.model.schema.DeletedEvent
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBDeletedEventObserver : DBBaseObserver<DeletedEvent, DeletedEventOperateCallback>(),
    DeletedEventOperateCallback {
}