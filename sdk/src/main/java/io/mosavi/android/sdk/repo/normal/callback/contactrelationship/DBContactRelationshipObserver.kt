package io.mosavi.android.sdk.repo.normal.callback.contactrelationship

import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBContactRelationshipObserver :
    DBBaseObserver<ContactRelationship, ContactRelationshipOperateCallback>(),
    ContactRelationshipOperateCallback {

}