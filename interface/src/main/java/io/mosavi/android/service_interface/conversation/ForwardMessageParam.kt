package io.mosavi.android.service_interface.conversation

/**
 * Minimal set of fields needed to forward a message across modules.
 * Filled by the conversation module when state==SUCCESS, consumed by [MessageForwardService.forward].
 */
data class ForwardMessageParam(
    val plaintext: String,
    /** Corresponds to MessageType.value */
    val type: Int,
    /** Raw JSON of ConversationItemDto.extra, parsed inside the Impl */
    val extraJson: String?,
    /** Message burnAt (seconds); null/0 means not self-destructing */
    val burnAt: Long?,
)
