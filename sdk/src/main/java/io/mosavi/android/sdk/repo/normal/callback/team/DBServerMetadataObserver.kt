package io.mosavi.android.sdk.repo.normal.callback.team

import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBServerMetadataObserver : DBBaseObserver<ServerMetadata, ServerMetadataOperateCallback>(),
    ServerMetadataOperateCallback {

}