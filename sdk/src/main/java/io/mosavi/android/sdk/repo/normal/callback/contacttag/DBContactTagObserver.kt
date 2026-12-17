package io.mosavi.android.sdk.repo.normal.callback.contacttag

import io.mosavi.android.sdk.model.schema.ContactTag
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBContactTagObserver : DBBaseObserver<ContactTag, ContactTagOperateCallback>(),
    ContactTagOperateCallback {
    override fun onUpdateAllTags(publicKey: String, rtTagList: List<String>) {
        observers.forEach { it.value.onUpdateAllTags(publicKey, rtTagList) }
    }

}