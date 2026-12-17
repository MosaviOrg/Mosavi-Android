package io.mosavi.android.sdk.repo.normal.callback.group

import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBGroupMetadataObserver : DBBaseObserver<GroupMetadata, GroupMetadataOperateCallback>(),
    GroupMetadataOperateCallback {
}