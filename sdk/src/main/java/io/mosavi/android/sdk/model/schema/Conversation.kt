package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.MultiIndexes
import com.tencent.wcdb.WCDBDefault
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding

@WCDBTableCoding(
    multiIndexes = [
        // Speeds up "latest message per room" and home unread count: WHERE chat_id=? ORDER BY created_at DESC, inserted_at DESC
        // inserted_at is the tiebreaker when created_at is equal, fully covering the home lasted_message window ordering and avoiding a full-table sort
        MultiIndexes(columns = ["chat_id", "created_at", "inserted_at"]),
        // Speeds up the 3s burn-after-reading poll (updateBurnMessagesState): equality column is_disappearing first, range column burn_at second.
        // Measured: the query dropped from 6~9ms to 0~1ms
        MultiIndexes(columns = ["is_disappearing", "burn_at"])
    ]
)
class Conversation {

    /**
     * event Id
     */
    @WCDBField
    var id: String? = null

    /**
     * Sender's pubkey
     */
    @WCDBField
    var pubkey: String? = null

    /**
     * Event time
     */
    @WCDBField(columnName = "created_at")
    var createdAt: Long? = null

    /**
     * event kind
     */
    @WCDBField
    var kind: Int? = null

    /**
     * Original event content
     */
    @WCDBField
    var content: String? = null

    /**
     * event tags json string
     */
    @WCDBField
    var tags: String? = null

    /**
     * Decrypted event content
     */
    @WCDBField
    var plaintext: String? = null

    /**
     * event sig
     */
    @WCDBField(columnName = "chat_id")
    var chatId: String? = null

    /**
     * Event ID of the quoted message
     */
    @WCDBField(columnName = "parent_id")
    var parentId: String? = null

    /**
     * Message type 1:text 2:image 3:video 4:contact_card 5:group_card 6:voice 7:call 8:emoji 9:recall 10:notification
     */
    @WCDBField
    var type: Int? = null

    /**
     * Whether deleted
     */
    @WCDBField(columnName = "deleted_at")
    var deletedAt: Long? = null

    /**
     * Message send status 1:pending 2:failed 3:success
     *
     */
    @WCDBField
    var state: Int? = null

    /**
     * Temporary event ID
     */
    @WCDBField(columnName = "temp_id")
    var tempId: String? = null

    @WCDBField
    var extra: String? = null

    @WCDBField(columnName = "inserted_at")
    var insertedAt: Long? = null

    @WCDBField(columnName = "is_disappearing")
    var isDisappearing: Boolean = false

    @WCDBField(columnName = "burn_at")
    var burnAt: Long? = null

    /**
     * Whether the message is unsupported (e.g. a message type only supported by newer versions)
     * When true, the client shows localized text from the fallback field in tags; data should be cleaned up via this field after an app upgrade
     */
    @WCDBField(columnName = "incompatible")
    @WCDBDefault(intValue = 0)
    var incompatible: Boolean = false

    companion object {
        const val TABLE_NAME = "message"
    }

}

@WCDBTableCoding
class ConversationRoom {

    /**
     * The peer's pubkey for direct chats
     * The group ID for group chats
     */
    @WCDBField
    var id: String? = null

    /**
     * Room type: direct chat 1, private group chat 2
     */
    @WCDBField
    var type: Int? = null

    /**
     * Whether muted
     */
    @WCDBField(columnName = "is_mute")
    var isMute: Boolean? = null

    /**
     * Whether hidden
     */
    @WCDBField(columnName = "is_hide")
    var isHide: Boolean? = null

    /*
     * Whether pinned
     */
    @WCDBField(columnName = "is_sticky")
    var isSticky: Boolean? = null

    /**
     * Time chat history was cleared; messages at or before this time are not shown
     */
    @WCDBField(columnName = "deleted_msg_at")
    var deletedMsgAt: Long? = null

    /**
     * Time of entering and leaving the room
     */
    @WCDBField(columnName = "last_readed_at")
    var lastReadedAt: Long? = null

    /**
     * event create time
     */
    @WCDBField(columnName = "created_at")
    var createdAt: Long? = null

    /**
     * Whether read; only checked when lastReadedAt is invalid, e.g. when the chat history contains messages sent by self
     */
    @WCDBField(columnName = "is_read")
    var isRead: Boolean? = true

    /**
     * Local field, not synced to the relay
     * Whether voice is currently in use
     */
    @WCDBField(columnName = "use_voice")
    var useVoice: Boolean = false

    @WCDBField
    var chatting: Boolean = false

    /**
     * Hidden time
     */
    @WCDBField(columnName = "hide_at")
    var hideAt: Long? = null

    @WCDBField(columnName = "unread_count")
    @WCDBDefault(intValue = 0)
    var unreadCount: Long = 0

    companion object {
        const val TABLE_NAME = "chat"
    }

}

@WCDBTableCoding
class ConversationRoomMetadata {

    @WCDBField
    var id: String? = null

    @WCDBField(columnName = "bar_type")
    var barType: Int = 0

    @WCDBField(columnName = "bar_ttl")
    var barTTL: Long = 0

    @WCDBField(columnName = "bar_created_at")
    var barCreatedAt: Long = 0

    @WCDBField(columnName = "bar_event_id")
    var barEventId: String? = null

    companion object {
        const val TABLE_NAME = "chat_metadata"
    }

}