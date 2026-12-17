package io.mosavi.android.sdk.model.res

/**
 * `POST /v1/channels/{channelId}/blacklist`: Response data for adding to the blocklist.
 *
 * `succeeded`: pubkeys successfully blocked this time (including idempotent success when "already blocked by someone else" under concurrency).
 * `failed`: pubkeys that did not take effect, with reasons; callers may give differentiated feedback as needed.
 */
data class AddBlacklistRes(
    val succeeded: List<String>,
    val failed: List<AddBlacklistFailedItem>,
)

data class AddBlacklistFailedItem(
    val pubkey: String,
    /** See [Reason] for values; if the server adds new enum values, the client treats them as an unknown reason. */
    val reason: String,
) {
    object Reason {
        /** Already blocked. */
        const val ALREADY_BLOCKED = "already_blocked"

        /** Attempted to block self. */
        const val SELF = "self"

        /** No permission to block this target (e.g. an admin blocking the owner / an admin). */
        const val INSUFFICIENT_PERMISSION = "insufficient_permission"
    }
}
