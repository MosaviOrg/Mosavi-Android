package io.mosavi.android.sdk.repo.normal.callback.channel

import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class ChannelMetadataObserver : DBBaseObserver<ChannelMetadata, ChannelMetadataOperateCallback>(),
    ChannelMetadataOperateCallback {

}