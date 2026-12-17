package io.mosavi.android.sdk.repo.normal.moments

import io.mosavi.android.sdk.model.schema.MomentsInteraction
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver

class DBInteractionObserver : DBBaseObserver<MomentsInteraction, InteractionCallback>(),
    InteractionCallback {
}