package io.mosavi.android.call

import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.domain.CallSession
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.service_interface.MenuEntry
import io.mosavi.android.service_interface.conversation.ActiveGroupCall
import io.mosavi.android.service_interface.conversation.ConversationCallService
import com.xiaojinzi.component.anno.ServiceAnno
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList


@ServiceAnno(value = [ConversationCallService::class])
class ConversationCallServiceImpl : ConversationCallService {

    companion object {
        // Callbacks may remove themselves (the GroupCallActivity incoming wait path), and the projection coroutine iterates
        // concurrently with main-thread add/remove, so CopyOnWriteArrayList avoids CME
        private val listeners: MutableList<ConversationCallService.OnChangeListener> =
            CopyOnWriteArrayList()

        /** The latest projection; new listeners get it immediately instead of waiting for the next session change. */
        @Volatile
        private var currentGroupCalls: List<ActiveGroupCall> = emptyList()

        /**
         * Projection from the session table to the banner model, started only once per process (when the first listener attaches).
         *
         * Runs on [CallRuntime.scope] rather than a ViewModel scope: listeners come and go,
         * but the projection must stay alive, otherwise the banner state would freeze once the last screen is destroyed.
         */
        private val projection: Job by lazy {
            CallRuntime.scope.launch {
                CallRuntime.sessions.collect { sessions ->
                    val calls = sessions.values
                        .filterIsInstance<CallSession.Group>()
                        .map { it.toActiveGroupCall() }
                    currentGroupCalls = calls
                    moduleLog.i(
                        "[conversation] group calls -> listeners=${listeners.size} " +
                            calls.joinToString { "(callId=${it.callId}, groupId=${it.groupId}, members=${it.members.size}, joined=${it.joined})" }
                    )
                    listeners.forEach { it.onCallChange(calls) }
                }
            }
        }

        /** Only triggers the lazy above. Written as a method rather than a bare expression so the call site does not look like a no-op line. */
        private fun startProjection() {
            projection
        }
    }

    override fun addOnChangeListener(l: ConversationCallService.OnChangeListener) {
        startProjection()
        listeners.add(l)
        // Replay only to this new listener, and not at all without a call: broadcasting to everyone would make other screens query the DB for nothing
        if (currentGroupCalls.isNotEmpty()) l.onCallChange(currentGroupCalls)
    }

    override fun removeOnChangeListener(l: ConversationCallService.OnChangeListener) {
        listeners.remove(l)
    }

    override fun onLeftGroup(groupId: String) {
        // Check the session table first: without a group call, leave the coordinator alone so leaving a group does not construct the Stream / Telecom gateways
        if (CallRuntime.sessions.value.values.none { it is CallSession.Group }) return
        // Switch to the call thread so it is serialized with teardown from a downstream call.end
        CallRuntime.scope.launch { CallRuntime.coordinator.onLeftGroup(groupId) }
    }

    override fun conversationGroupCallMenu() = MenuEntry(
        R.string.chat_panel_group_call,
        io.mosavi.android.resource.R.drawable.ic_conversation_module_group_call
    )

    override fun conversationVoiceCallMenu() = MenuEntry(
        R.string.chat_panel_voice,
        io.mosavi.android.resource.R.drawable.ic_conversation_module_voice_call
    )

    override fun conversationVideoCallMenu() = MenuEntry(
        R.string.chat_panel_video,
        io.mosavi.android.resource.R.drawable.ic_conversation_module_video_call
    )
}

/**
 * The group id prefers [CallSession.Group.groupId]; on sessions built from credentials it may still be null,
 * in which case conversationId is the group id (see CallSnapshotResponse.toSessionOrNull).
 *
 * In-room and ringing tiers are merged for the UI: the banner only shows "who is in this call"; the call screen itself shows the difference.
 * **The busy tier is not merged in**: those members are in another call and are not members of this one; the call screen does not draw them either
 * (see CallSession.Group.busyMembers).
 */
private fun CallSession.Group.toActiveGroupCall() = ActiveGroupCall(
    callId = callId,
    groupId = groupId ?: conversationId,
    members = (roomMembers.orEmpty() + ringingMembers.orEmpty()).distinct(),
    joined = mediaPhase != MediaPhase.NONE,
)
