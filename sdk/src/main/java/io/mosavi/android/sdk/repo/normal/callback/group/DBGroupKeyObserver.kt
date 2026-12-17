package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBGroupKeyObserver : DBBaseObserver<GroupKey, GroupKeyOperateCallback>(),
    GroupKeyOperateCallback {
    override fun onBatchInsertGenkeys() {
        observers.forEach {
            it.value.onBatchInsertGenkeys()
        }
    }
}