package io.mosavi.android.call.domain

import android.app.Application
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.call.data.CallApi
import io.mosavi.android.call.media.CallMediaGateway
import io.mosavi.android.call.media.CallMediaState
import io.mosavi.android.call.media.MediaConfig
import io.mosavi.android.call.media.MediaParticipant
import io.mosavi.android.call.model.res.ActiveSnapshot
import io.mosavi.android.call.model.res.CallCredentials
import io.mosavi.android.call.model.res.InviteOutcome
import io.mosavi.android.call.telecom.TelecomCallInfo
import io.mosavi.android.call.telecom.TelecomDisconnectCause
import io.mosavi.android.call.telecom.TelecomGateway
import io.mosavi.android.call.telecom.TelecomState
import io.mosavi.android.sdk.MossSDK
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

/**
 * Instrumented tests of a library module are self-hosted, so the app's initialization doesn't run,
 * and a null `MossSDK.getContext()` makes the Logger in `L` blow up during static initialization.
 * Tests only need a Context, so provide one.
 */
internal fun initMossSdkForTest() {
    if (runCatching { MossSDK.getContext() }.getOrNull() != null) return
    MossSDK.initContext(
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application,
    )
}

internal fun credentials(
    callId: String,
    chatType: ChatType,
    deadline: CallDeadline? = if (chatType == ChatType.ONE_TO_ONE) {
        CallDeadline(CallDeadline.Kind.FIRST_JOIN, Long.MAX_VALUE)
    } else {
        null
    },
) = CallCredentials(
    callId = callId,
    chatType = chatType,
    conversationId = "conv",
    state = if (chatType == ChatType.ONE_TO_ONE) CallServerState.ANSWERED else CallServerState.ACTIVE,
    stateVersion = 5,
    isVideo = chatType == ChatType.GROUP,
    mediaConfig = MediaConfig("test-api-key", "default", callId),
    token = "token",
    deadline = deadline,
)

internal class FakeCallApi : CallApi {
    val calls = mutableListOf<String>()
    var endResult: Result<Unit> = Result.success(Unit)
    var oneToOneResult: Result<CallCredentials> =
        Result.success(credentials("c1", ChatType.ONE_TO_ONE))
    var groupResult: Result<CallCredentials> =
        Result.success(credentials("g1", ChatType.GROUP))
    var createOneToOneGate: CompletableDeferred<Unit>? = null
    var endGate: CompletableDeferred<Unit>? = null

    override suspend fun createOneToOne(
        conversationId: String,
        isVideo: Boolean,
    ): Flow<CallCredentials> = flow {
        calls += "create:$conversationId"
        createOneToOneGate?.await()
        emit(oneToOneResult.getOrThrow())
    }

    override suspend fun createOrJoinGroup(
        conversationId: String,
        isVideo: Boolean,
        invitees: List<String>,
    ) = record("createGroup:$conversationId:${invitees.joinToString(",")}") { groupResult }

    /**
     * 1v1 answer and group join share this endpoint; the type is expressed by the response's chatType (`POST /calls/{id}/accept`).
     *
     * **Remember to set GROUP for group cases**: credentials overwrite the local session, and with the wrong type the call is treated as 1v1.
     */
    var acceptChatType: ChatType = ChatType.ONE_TO_ONE
    var acceptIsVideo: Boolean? = null

    override suspend fun accept(callId: String, conversationId: String) =
        record("accept:$callId") {
            val result = credentials(callId, acceptChatType)
            Result.success(result.copy(isVideo = acceptIsVideo ?: result.isVideo))
        }

    override suspend fun end(callId: String): Flow<Unit> = flow {
        calls += "end:$callId"
        endGate?.await()
        emit(endResult.getOrThrow())
    }

    /** Re-invite result; the success value is the people not invited in the response (busy / outdated version); on failure the coordinator must not merge into the local ringing list. */
    var inviteResult: Result<InviteOutcome> = Result.success(InviteOutcome())

    override suspend fun invite(callId: String, invitees: List<String>) =
        record("invite:$callId:${invitees.joinToString(",")}") { inviteResult }

    /** Join hint result; failure shouldn't affect the join itself (`POST /calls/{id}/joined-hint`). */
    var reportJoinedResult: Result<Unit> = Result.success(Unit)

    /**
     * callIds reported as joined. **Not recorded in `calls`**: joined-hint isn't a business command and changes no state
     * (`POST /calls/{id}/joined-hint`); mixing it into the command sequence would force every command assertion to include it.
     */
    val joinedHints = mutableListOf<String>()

    override suspend fun reportJoined(callId: String): Flow<Unit> = flow {
        joinedHints += callId
        emit(reportJoinedResult.getOrThrow())
    }

    var snapshotResult: Result<ActiveSnapshot> = Result.success(ActiveSnapshot(calls = emptyList()))

    override suspend fun activeSnapshot() = record("snapshot") { snapshotResult }

    private fun <T> record(tag: String, result: () -> Result<T>): Flow<T> = flow {
        calls += tag
        emit(result().getOrThrow())
    }
}

internal class FakeMediaGateway : CallMediaGateway {
    private val _state = MutableStateFlow(CallMediaState())
    override val state: StateFlow<CallMediaState> = _state

    val joined = mutableListOf<String>()
    var leaveCount = 0
    var captureStopped = false
    var previewStopped = false
    var joinFailure: Throwable? = null
    var joinGate: CompletableDeferred<Unit>? = null

    /** Incoming screen preset, recorded only: blocked incoming calls should never get here. */
    val prepared = mutableListOf<String>()
    val joinPreparations = mutableListOf<String?>()

    override fun prepare(preparationId: String, isVideo: Boolean, isGroup: Boolean) {
        prepared += preparationId
    }

    override suspend fun join(
        callId: String,
        media: MediaConfig,
        token: String?,
        isVideo: Boolean,
        isGroup: Boolean,
        preparationId: String?,
    ): Result<Unit> {
        joinPreparations += preparationId
        // Same as the real implementation: record ownership before joining, keep it on failure/cancel, so cleanup can tell whether it's its own room to leave
        _state.value = CallMediaState(phase = MediaPhase.JOINING, callId = callId)
        joinFailure?.let { throw it }
        joinGate?.await()
        joined += "room-${media.callId}"
        // Also same as the real implementation: only advance phase, don't change ownership; the room may have changed hands meanwhile
        _state.value = _state.value.copy(phase = MediaPhase.JOINED)
        return Result.success(Unit)
    }

    override fun leave(callId: String?) {
        if (!ownsRoom(callId)) return
        leaveCount++
        _state.value = CallMediaState()
    }

    /** Simulates Stream's remote `participant-joined`. */
    fun remoteJoined(id: String = "remote-1") {
        _state.value = _state.value.copy(
            remotes = listOf(MediaParticipant(id = id, userPubkey = id)),
        )
    }

    /** Simulates remote `participant-left` (hang-up, or kicked after a ~20s signaling timeout). */
    fun remoteLeft() {
        _state.value = _state.value.copy(remotes = emptyList())
    }

    /** Simulates Stream reporting the current audio device (incoming screen preset, initial pick on join, or device callback). */
    fun audioDevice(deviceId: String?) {
        _state.value = _state.value.copy(activeAudioDeviceId = deviceId)
    }

    /** Simulates **the local device** being kicked from the room (signaling timeout, SFU rejection): the SDK reports `left` without anyone calling leave(). */
    fun kicked() {
        _state.value = CallMediaState()
    }

    override fun stopCapture(callId: String?) {
        // Same as the real implementation: before joining, close the preview by preset ownership without touching room capture
        if (callId != null && _state.value.phase == MediaPhase.NONE && prepared.lastOrNull() == callId) {
            previewStopped = true
            return
        }
        if (!ownsRoom(callId)) return
        captureStopped = true
    }

    private fun ownsRoom(callId: String?) = callId == null || _state.value.callId == callId

    override fun setMicrophoneEnabled(enabled: Boolean) = Unit
    override fun setCameraEnabled(enabled: Boolean) = Unit
    override fun switchCamera() = Unit
    override fun setAudioDevice(deviceId: String) = Unit
}

internal class FakeForegroundController : CallForegroundController {

    val started = mutableListOf<String>()

    /** Those started during ringing (`ringing = true`), recorded separately from started to assert "an FGS started even without a media session". */
    val ringing = mutableListOf<String>()
    var stopCount = 0
    var available = true

    override fun start(callId: String, isVideo: Boolean, ringing: Boolean): Boolean {
        if (!available) return false
        if (ringing) this.ringing += callId else started += callId
        return true
    }

    override fun stop() {
        stopCount++
    }
}

internal class FakeTelecomGateway : TelecomGateway {
    override val state = MutableStateFlow(TelecomState())

    val registered = mutableListOf<TelecomCallInfo>()
    val activated = mutableListOf<String>()
    val ringbacks = mutableListOf<String>()
    val disconnected = mutableListOf<Pair<String, TelecomDisconnectCause>>()

    /** The call in the registration slot, same semantics as TelecomGatewayImpl's current: taken on register, cleared on cleanup. */
    private var current: TelecomCallInfo? = null

    override fun register(call: TelecomCallInfo) {
        registered += call
        current = call
    }

    override fun startRingback(callId: String) {
        ringbacks += callId
    }

    override fun setActive(callId: String) {
        activated += callId
    }

    /**
     * Same rule as TelecomGatewayImpl: don't clean up when another call holds the registration slot; clear after cleanup (matching the real cleanUp),
     * otherwise "register c1 -> clean c1 -> clean c2" would swallow the second one on the fake, while the real gateway lets it through.
     * A null callId means an unconditional cleanup like sign-out.
     */
    override fun disconnect(callId: String?, cause: TelecomDisconnectCause) {
        val owner = current
        if (callId != null && owner != null && owner.callId != callId) return
        current = null
        disconnected += (callId ?: owner?.callId).orEmpty() to cause
    }

    val audioEndpoints = mutableListOf<String>()

    override fun setAudioEndpoint(deviceId: String) {
        audioEndpoints += deviceId
    }

    override fun setRingerUserDevice(deviceId: String) = Unit

    /** There's no real ringtone playing in the fake, so always return false: same as CallRinger when not playing, handing the key back to the system. */
    override fun silenceRinger(): Boolean = false
}
