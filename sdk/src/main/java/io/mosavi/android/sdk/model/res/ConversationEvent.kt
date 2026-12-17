package io.mosavi.android.sdk.model.res

import io.mosavi.android.sdk.nostr.model.Event

data class ConversationEventsResponse(
    val events: List<Event> = emptyList(),
    val hasMore: Boolean = false,
    val nextSince: Long = 0L,
)
