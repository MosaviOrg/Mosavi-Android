package io.mosavi.android.sdk.repo.normal.callback.contact

import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBContactObserver : DBBaseObserver<Contact, ContactOperateCallback>(),
    ContactOperateCallback {

}