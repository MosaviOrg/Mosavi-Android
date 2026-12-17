package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

interface GroupKeyOperateCallback : OperateCallback<GroupKey> {

    fun onBatchInsertGenkeys()

}