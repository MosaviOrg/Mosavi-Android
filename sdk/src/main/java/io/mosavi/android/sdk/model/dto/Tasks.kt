package io.mosavi.android.sdk.model.dto

import io.mosavi.android.sdk.nostr.model.Event

enum class TaskType(val type: Int) {
    /**
     * Returned by the burn-after-reading open API
     */
    BURN_OPEN(1),

    /**
     * Group owner passively upgrades genkey
     */
    GROUP_GENKEY_UPGRADE(2),

    /**
     * Own Moments posts
     */
    MOMENTS_POST(3);

    companion object {
        fun valueOfType(type: Int): TaskType? = TaskType.entries.find { it.type == type }
    }

}

enum class TaskStatus(val status: Int) {
    /**
     * Not completed
     */
    PENDING(1),

    /**
     * Failed
     */
    FAILED(2);

    companion object {
        fun valueOfStatus(status: Int): TaskStatus? =
            TaskStatus.entries.find { it.status == status }
    }
}

data class GroupGenkeyUpgrade(val groupId: String, val events: List<Event>)