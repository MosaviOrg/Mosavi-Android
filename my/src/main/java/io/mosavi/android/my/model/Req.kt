package io.mosavi.android.my.model

import io.mosavi.android.sdk.nostr.model.Event

data class TerminateUserReq(
    var event: Event
)
