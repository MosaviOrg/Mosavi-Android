package io.mosavi.android.call.bootstrap

import android.content.Intent
import io.mosavi.android.call.domain.CallCommandId

/**
 * Commands entering the host. **Must fit entirely in an Intent**: the permission screen may be destroyed and recreated by the system,
 * and resuming must rebuild the command from Intent extras, not from in-memory callbacks.
 */
internal sealed class CallHostCommand {

    abstract val commandId: CallCommandId

    data class Accept(
        val callId: String,
        override val commandId: CallCommandId,
    ) : CallHostCommand()

    data class HangUp(
        val callId: String,
        override val commandId: CallCommandId,
    ) : CallHostCommand()

    data class StartOneToOne(
        val conversationId: String,
        val videoRequested: Boolean,
        val displayName: String,
        override val commandId: CallCommandId,
    ) : CallHostCommand()

    data class StartGroup(
        val conversationId: String,
        val videoRequested: Boolean,
        val invitees: List<String>,
        val displayName: String,
        override val commandId: CallCommandId,
    ) : CallHostCommand()

    /**
     * Type tag used for serialization. **Must be a hard-coded string**: `class.simpleName` gets renamed by R8,
     * which is consistent within one build, but old PendingIntents still held by the system after an upgrade (permission gate callbacks, notification actions)
     * would no longer parse, and the command would be silently dropped.
     */
    private val kind: String
        get() = when (this) {
            is Accept -> KIND_ACCEPT
            is HangUp -> KIND_HANG_UP
            is StartOneToOne -> KIND_START_ONE_TO_ONE
            is StartGroup -> KIND_START_GROUP
        }

    /** Session associated with the command; absent when starting a call. */
    val sessionCallId: String?
        get() = when (this) {
            is Accept -> callId
            is HangUp -> callId
            is StartOneToOne, is StartGroup -> null
        }

    fun writeTo(intent: Intent): Intent = intent.apply {
        putExtra(KEY_KIND, this@CallHostCommand.kind)
        putExtra(KEY_COMMAND_ID, commandId)
        when (val command = this@CallHostCommand) {
            is Accept -> putExtra(KEY_CALL_ID, command.callId)
            is HangUp -> putExtra(KEY_CALL_ID, command.callId)
            is StartOneToOne -> {
                putExtra(KEY_CONVERSATION_ID, command.conversationId)
                putExtra(KEY_VIDEO, command.videoRequested)
                putExtra(KEY_DISPLAY_NAME, command.displayName)
            }

            is StartGroup -> {
                putExtra(KEY_CONVERSATION_ID, command.conversationId)
                putExtra(KEY_VIDEO, command.videoRequested)
                putExtra(KEY_DISPLAY_NAME, command.displayName)
                putExtra(KEY_INVITEES, command.invitees.toTypedArray())
            }
        }
    }

    companion object {
        private const val KEY_KIND = "call_command_kind"
        private const val KIND_ACCEPT = "accept"
        private const val KIND_HANG_UP = "hang_up"
        private const val KIND_START_ONE_TO_ONE = "start_one_to_one"
        private const val KIND_START_GROUP = "start_group"
        private const val KEY_COMMAND_ID = "call_command_id"
        private const val KEY_CALL_ID = "call_id"
        private const val KEY_CONVERSATION_ID = "conversation_id"
        private const val KEY_VIDEO = "video"
        private const val KEY_DISPLAY_NAME = "display_name"
        private const val KEY_INVITEES = "invitees"

        fun readFrom(intent: Intent): CallHostCommand? {
            val commandId = intent.getStringExtra(KEY_COMMAND_ID) ?: return null
            val callId = intent.getStringExtra(KEY_CALL_ID)
            val conversationId = intent.getStringExtra(KEY_CONVERSATION_ID)
            val video = intent.getBooleanExtra(KEY_VIDEO, false)
            val displayName = intent.getStringExtra(KEY_DISPLAY_NAME).orEmpty()
            return when (intent.getStringExtra(KEY_KIND)) {
                KIND_ACCEPT -> callId?.let { Accept(it, commandId) }
                KIND_HANG_UP -> callId?.let { HangUp(it, commandId) }
                KIND_START_ONE_TO_ONE ->
                    conversationId?.let { StartOneToOne(it, video, displayName, commandId) }

                KIND_START_GROUP -> conversationId?.let {
                    StartGroup(
                        conversationId = it,
                        videoRequested = video,
                        invitees = intent.getStringArrayExtra(KEY_INVITEES)?.toList().orEmpty(),
                        displayName = displayName,
                        commandId = commandId,
                    )
                }

                else -> null
            }
        }
    }
}
