package io.mosavi.android.sdk.repo.normal.callback.usermetadata

import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBUserMetadataObserver : DBBaseObserver<UserMetadata, UserMetadataOperateCallback>(),
    UserMetadataOperateCallback {
    override fun onContactShowNameChanged(data: ContactItemDto) {
        observers.forEach { it.value.onContactShowNameChanged(data) }
    }
}