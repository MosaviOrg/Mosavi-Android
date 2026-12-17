package io.mosavi.android.sdk.repo.normal.callback.contacttag

import io.mosavi.android.sdk.model.schema.ContactTag
import io.mosavi.android.sdk.repo.normal.callback.OperateCallback

interface ContactTagOperateCallback : OperateCallback<ContactTag> {
    fun onUpdateAllTags(publicKey: String, rtTagList: List<String>)
}