package io.mosavi.android.sdk.repo.normal.callback.usermetadata

import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

interface UserMetadataOperateCallback : OperateCallback<UserMetadata> {
    fun onContactShowNameChanged(data: ContactItemDto)

}