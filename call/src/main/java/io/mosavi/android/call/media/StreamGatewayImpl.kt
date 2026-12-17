package io.mosavi.android.call.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.sdk.MossSDK
import io.getstream.log.Priority
import io.getstream.video.android.core.Call
import io.getstream.video.android.core.CameraDirection
import io.getstream.video.android.core.ParticipantState
import io.getstream.video.android.core.RealtimeConnection
import io.getstream.video.android.core.StreamVideo
import io.getstream.video.android.core.StreamVideoBuilder
import io.getstream.video.android.core.audio.StreamAudioDevice
import io.getstream.video.android.core.logging.LoggingLevel
import io.getstream.video.android.core.model.NetworkQuality
import io.getstream.video.android.core.notifications.NotificationConfig
import io.getstream.video.android.core.notifications.internal.service.CallServiceConfigRegistry
import io.getstream.video.android.core.socket.common.token.TokenProvider
import io.getstream.video.android.model.User
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import io.getstream.result.Result as StreamResult

/**
 * Stream Video implementation of [CallMediaGateway]. The process has only one `StreamVideo` client and at most one in-room
 * `Call`, both owned by this class.
 *
 * SDK calls and `client` / `call` / `callJob` are pinned to the main thread: commands are fire-and-forget launches onto the main thread,
 * consistent with "commands do not suspend", so these fields are not locked.
 * **Exception**: the part of `join` before switching to the main thread, and `prepare`, write `_state` / `preparedCallId` on the caller's thread.
 * `_state` is only modified atomically via `update`; do not assume the main thread when adding read-modify-write logic here.
 *
 * **Stream's own foreground service, Telecom, ringing and push are never used**: incoming calls, Telecom and the foreground service belong to our own
 * `TelecomGateway` / `CallForegroundService`; running both would fight over audio focus and post duplicate notifications.
 *
 * **Media traffic is never proxied**: SFU addresses and
 * ICE/TURN servers are delivered by Stream in the join response, and the SDK exposes no OkHttp injection or proxy hook. The only thing the client
 * can change is the coordinator domain (`videoDomain`), which alone cannot reroute the media path.
 */
class StreamGatewayImpl(private val appContext: Context) : CallMediaGateway {

    private val _state = MutableStateFlow(CallMediaState())
    override val state: StateFlow<CallMediaState> = _state.asStateFlow()

    /**
     * `SupervisorJob` only isolates sibling coroutines and does not swallow exceptions: SDK state flow subscriptions and commands run here,
     * and anything thrown without being caught would crash the whole app (same reasoning as CallRuntime.scope).
     */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main +
            CoroutineExceptionHandler { _, e -> callLog(_state.value.callId).e("[sdk] uncaught in media scope", e) },
    )

    /** Client for this call (`StreamVideo` is a process singleton); torn down after leaving once call recording stops (see retire), created on join (see newClient). */
    private var client: StreamVideo? = null

    /** The pending teardown of the old client after leaving (see retire); awaited before creating a new client (see newClient). */
    private var retireJob: Job? = null

    /** Call recordings (from other apps) already active before this call's client was created; not awaited on leave (see retire). */
    private var preJoinRecordings: Set<Int> = emptySet()

    /** Stream service config is looked up by callType; before each join, this call's callType is registered as "no foreground service". */
    private val serviceConfigs = CallServiceConfigRegistry()

    /**
     * The token from this call's credentials, kept in memory only for the SDK to fetch on reconnect; never persisted or logged.
     * After expiry the SDK asks again and gets only this same token; if that fails the call drops, and the server final state converges it.
     */
    @Volatile
    private var latestToken: String? = null

    /** The call currently in the room (including joining); null before joining and after leaving. */
    private var call: Call? = null

    /** All SDK state subscriptions for this call. Cancelled on leave, so "no decisions after hang-up" is structural rather than checked everywhere. */
    private var callJob: Job? = null

    /**
     * Which call prepare was for; callers without a callId use commandId, matched by preparationId on join.
     *
     * **Declining/missing during ringing does not reset media state**: it never joined, so `callId` stays null. Checking only "callId is null"
     * would treat the devices left by that call as this call's, so "miss a group invite (always video = speaker), then call back with voice" would
     * go on speaker as soon as it connects. Ownership has to be tracked separately.
     */
    @Volatile
    private var preparedCallId: String? = null

    override suspend fun join(
        callId: String,
        media: MediaConfig,
        token: String?,
        isVideo: Boolean,
        isGroup: Boolean,
        preparationId: String?,
    ): Result<Unit> {
        callLog(callId).i("[sdk] join video=$isVideo group=$isGroup")
        if (token.isNullOrEmpty()) return Result.failure(CallJoinException("missing token"))
        // Read before switching to the main thread: on a cache miss it reads MMKV and decrypts via Keystore, which is disk + crypto work
        // that should not sit on the main thread of the join path
        val pubkey = UserManager.getCurrentUserProfile()?.pubkey
            ?: return Result.failure(CallJoinException("no current user"))
        // Not in the room yet, so only the system device list exists; after joining, refreshDevices merges in the SDK list.
        // Read outside update: the update lambda may rerun under contention and should not make binder calls
        val devices = audioDeviceIds(emptyList())
        // **Groups never auto-enable the camera**: they start as voice by default, even when joining an existing video call. Then
        // isVideo being true only means others in the room have cameras on; the local user still joins with it off and turns it on themselves.
        // 1:1 video still defaults to on, intersected with permissions
        val cameraAllowed = isVideo && !isGroup && hasCameraPermission()
        // **Choices made on the incoming screen are kept only if the preparation was for this call**: the prepared value or whatever the user toggled during ringing;
        // otherwise pick again (a preparation left by a declined/missed call does not belong to this call). One preparation serves only one join.
        val prepared = (preparedCallId == callId || (preparationId != null && preparedCallId == preparationId)) &&
            _state.value.isVideoCall == isVideo
        preparedCallId = null
        _state.update {
            val keep = prepared && it.activeAudioDeviceId != null
            it.copy(
                phase = MediaPhase.JOINING,
                callId = callId,
                isVideoCall = isVideo,
                // Always use the freshly enumerated list: the one from ringing may be stale (headphones plugged in or out meanwhile). Only the
                // user's choice is kept; if it is no longer in the new list, resolveActiveDevice in refreshDevices picks again
                audioDeviceIds = devices,
                activeAudioDeviceId =
                    if (keep) it.activeAudioDeviceId else preferredAudioDevice(devices, isVideo),
                // Same for microphone and camera, but only by ownership: carry over toggles made during this call's ringing, otherwise fall back to this call type's default
                isMicrophoneEnabled = if (prepared) it.isMicrophoneEnabled else true,
                isCameraEnabled = if (prepared) it.isCameraEnabled else cameraAllowed,
                isFrontCamera = if (prepared) it.isFrontCamera else true,
            )
        }
        return withContext(Dispatchers.Main) {
            var joining: Call? = null
            try {
                latestToken = token
                serviceConfigs.register(media.callType) {
                    setRunCallServiceInForeground(false)
                    enableTelecom(false)
                }
                val streamCall = newClient(media.apiKey, pubkey, token).call(media.callType, media.callId)
                joining = streamCall
                call = streamCall
                // Follow the value computed above, not isVideo directly: if mute/camera-off was toggled on the incoming screen, join that way.
                // Once set explicitly before joining, Stream will not override it with the call type's server-side defaults
                val snapshot = _state.value
                streamCall.microphone.setEnabled(snapshot.isMicrophoneEnabled)
                // Must come before setEnabled: before capture starts, setDirection only records the direction and setup picks the device by it
                if (!snapshot.isFrontCamera) streamCall.camera.setDirection(CameraDirection.Back)
                streamCall.camera.setEnabled(snapshot.isCameraEnabled)
                // The local track is already capturing; do not wait for join to return before handing the video to the UI.
                _state.update { it.copy(previewCamera = streamCall.camera) }
                snapshot.activeAudioDeviceId?.let { selectAudioDevice(streamCall, it) }
                when (val result = streamCall.join()) {
                    is StreamResult.Failure -> {
                        joinFailed(callId, streamCall, result.value.message)
                        Result.failure(CallJoinException(result.value.message))
                    }

                    is StreamResult.Success -> {
                        // Torn down by leave(callId) while waiting to join: the room no longer belongs to this call
                        if (call !== streamCall) {
                            streamCall.leave()
                            return@withContext Result.failure(CallJoinException("left while joining"))
                        }
                        _state.update { it.copy(phase = MediaPhase.JOINED) }
                        observe(streamCall)
                        refreshDevices(force = true)
                        Result.success(Unit)
                    }
                }
            } catch (e: CancellationException) {
                cancelJoin(callId, joining)
                throw e
            } catch (e: Exception) {
                joinFailed(callId, joining, e.message.orEmpty())
                Result.failure(e)
            }
        }
    }

    /**
     * **Rebuilt per call**: the token's `call_cids` covers only this call and the SDK has no public token swap, so reusing the previous call's client
     * would enter a new room with an old token and be rejected. The cost is one extra coordinator connection per call.
     *
     * Notifications and push are all off: by default `NotificationConfig` requests notification permission and registers a push device when the client is built.
     *
     * @throws IllegalArgumentException when [apiKey] or [token] is blank (validated by `StreamVideoBuilder.build`).
     */
    private suspend fun newClient(apiKey: String, userId: String, token: String): StreamVideo {
        // Redial right after hang-up: the old call's recording has not stopped, meaning its leave coroutine has not reached cleanup yet; tearing down the old client now would hold the microphone forever.
        // Proceed only once recording stops; the new call has to wait for the old one to release the microphone anyway
        retireJob?.join()
        retireJob = null
        // The SDK allows only one instance and throws if the old one is still built; no-op when there is none
        removeClient()
        preJoinRecordings = activeCallRecordings()
        return StreamVideoBuilder(
            context = appContext.applicationContext,
            apiKey = apiKey,
            user = User(id = userId),
            token = token,
            // Debug builds enable SDK logs by default (subscriptions/tracks under `#sfu` `#track`); release keeps the SDK default of errors only
            loggingLevel = if (MossSDK.isDebugMode()) LoggingLevel(priority = Priority.DEBUG) else LoggingLevel(),
            tokenProvider = object : TokenProvider {
                override suspend fun loadToken(): String = latestToken.orEmpty()
            },
            notificationConfig = NotificationConfig(
                requestPermissionOnAppLaunch = { false },
                autoRegisterPushDevice = false,
                requestPermissionOnDeviceRegistration = { false },
                enableCallNotificationUpdates = false,
            ),
            callServiceConfigRegistry = serviceConfigs,
            ringStatePolling = null,
        ).build().also { client = it }
    }

    private fun joinFailed(callId: String, streamCall: Call?, message: String) {
        callLog(callId).e("[sdk] join failed: $message")
        cancelJoin(callId, streamCall)
    }

    /**
     * Only cleans up a room that still belongs to [callId]: while waiting to join, the user may have hung up and dialed the next call,
     * and without the callId check that call's state would be cleared too.
     */
    private fun cancelJoin(callId: String, streamCall: Call?) {
        if (_state.value.callId != callId) return
        streamCall?.let { runCatching { it.leave() } }
        if (call === streamCall) onLeft()
    }

    /** The single exit for leave cleanup: explicit leave, join failure and passive disconnects (kicked / call ended / reconnect failed) all go through here. */
    private fun onLeft() {
        callJob?.cancel()
        callJob = null
        call = null
        // The client and token belong only to this call: kept around, it would keep reconnecting with the expired token while idle
        if (client != null) retire()
        client = null
        latestToken = null
        _state.value = CallMediaState()
    }

    /**
     * Tears down the client only after call recording stops. Stream's leave synchronously only disables tracks; `Call.cleanup`, which stops recording, runs in a coroutine posted to the client
     * scope (IO). `removeClient` cancels that scope first, so if the coroutine has not been scheduled yet it never runs,
     * and the microphone stays held (observed on Honor PGT-N19: recording never stops after leave). Cancelling after the coroutine starts is fine:
     * the SDK wraps cancellation in safeCall and still reaches cleanup.
     *
     * We do not call `Call.cleanup` ourselves synchronously: it is not idempotent, and in video calls a second `SurfaceTextureHelper.dispose()`
     * blocks the calling thread forever.
     */
    private fun retire() {
        // Only once every call recording active at leave time has stopped has the leave coroutine run cleanup; stopping recording is exactly its PeerConnection close step.
        // No upper bound: the coroutine runs eventually, and tearing down the client before that leaks the microphone. If nothing is recording now (no mic permission, left while joining), tear down immediately.
        // Recordings active before joining belong to other apps and are not awaited, otherwise the old client would hang around with them
        // shortcut: untested whether hanging up mid-join (PeerConnection built, recording not started) could start recording after teardown; revisit if a mic leak reproduces on a device
        val recording = activeCallRecordings() - preJoinRecordings
        retireJob = scope.launch {
            if (recording.isNotEmpty()) {
                callRecordingChanges().firstOrNull { active -> recording.none { it in active } }
            }
            removeClient()
        }
    }

    private fun removeClient() {
        runCatching { StreamVideo.removeClient() }
    }

    /**
     * Currently active call recordings (audio session ids). Only `VOICE_COMMUNICATION` counts, WebRTC's default source; we do not enable
     * the music profile that changes the source. The system gives non-privileged callers a global anonymized copy, so without filtering by source other apps' recordings (e.g. voice assistants) would mix in.
     */
    private fun activeCallRecordings(): Set<Int> =
        appContext.getSystemService(AudioManager::class.java)
            ?.activeRecordingConfigurations
            .toCallRecordings()

    /**
     * Changes in call recording. After registering, the current value is emitted once so a stop before registration is not missed; additionally every RECORDING_RECHECK_MS
     * it rechecks proactively to cover ROMs that drop callbacks. This is only a recheck; reaching the interval never counts as stopped.
     */
    private fun callRecordingChanges(): Flow<Set<Int>> = callbackFlow {
        val audioManager = appContext.getSystemService(AudioManager::class.java)
        if (audioManager == null) {
            close()
            return@callbackFlow
        }
        val callback = object : AudioManager.AudioRecordingCallback() {
            override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                trySend(configs.toCallRecordings())
            }
        }
        // A null handler uses the main Looper, the same thread as scope
        audioManager.registerAudioRecordingCallback(callback, null)
        trySend(activeCallRecordings())
        launch {
            while (true) {
                delay(RECORDING_RECHECK_MS)
                trySend(activeCallRecordings())
            }
        }
        awaitClose { audioManager.unregisterAudioRecordingCallback(callback) }
    }

    /** Maps this call's SDK state into [CallMediaState]. Everything hangs off callJob and is cancelled together on leave. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observe(streamCall: Call) {
        callJob?.cancel()
        callJob = scope.launch {
            // supervisorScope: a failing subscription only kills itself (logged by the scope handler) without stopping the others,
            // especially not the passive-leave one; otherwise after an SDK error the state would never reset and the call screen could not exit
            supervisorScope {
                launch {
                    streamCall.state.participants
                        .flatMapLatest { list ->
                            if (list.isEmpty()) flowOf(emptyList())
                            else combine(list.map { it.toMediaFlow() }) { it.toList() }
                        }
                        .collect { all ->
                            _state.update { current ->
                                current.copy(
                                    local = all.firstOrNull { it.isLocal },
                                    remotes = all.filterNot { it.isLocal },
                                )
                            }
                        }
                }
                launch {
                    combine(
                        streamCall.microphone.isEnabled,
                        streamCall.camera.isEnabled,
                        streamCall.camera.direction,
                    ) { microphone, camera, direction ->
                        Triple(microphone, camera, direction == CameraDirection.Front)
                    }.collect { (microphone, camera, front) ->
                        _state.update {
                            it.copy(isMicrophoneEnabled = microphone, isCameraEnabled = camera, isFrontCamera = front)
                        }
                    }
                }
                // listDevices also triggers the SDK's audio device enumeration (reading devices alone does not). Also watch the selected device:
                // when the SDK starts audio processing it picks its own default, not necessarily alongside a list change
                launch {
                    combine(
                        streamCall.microphone.listDevices(),
                        streamCall.microphone.selectedDevice,
                        systemAudioDeviceChanges(),
                    ) { _, _, _ -> }.collect { refreshDevices() }
                }
                launch {
                    // Local network poor = SFU rates the local connection Poor, or reconnecting (packet loss cannot show "completely down",
                    // which the reconnecting state covers). Only drives hints: the business layer does not leave or rejoin on it
                    combine(
                        streamCall.state.connection,
                        streamCall.state.me.flatMapLatest { it?.networkQuality ?: flowOf(null) },
                    ) { connection, quality ->
                        connection is RealtimeConnection.Reconnecting || quality is NetworkQuality.Poor
                    }.distinctUntilChanged().collect { poor ->
                        callLog(_state.value.callId).i("[sdk] network poor=$poor")
                        _state.update { it.copy(isNetworkPoor = poor) }
                    }
                }
                launch {
                    // Passive leave: server ended the call (the SDK leaves on its own after call.ended), kicked, or reconnect attempts exhausted
                    streamCall.state.connection.collect { connection ->
                        when (connection) {
                            is RealtimeConnection.Disconnected,
                            is RealtimeConnection.ReconnectingFailed,
                            is RealtimeConnection.Failed,
                            -> {
                                callLog(_state.value.callId).i("[sdk] connection=$connection, left")
                                if (connection !is RealtimeConnection.Disconnected) runCatching { streamCall.leave() }
                                if (call === streamCall) onLeft()
                            }

                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    override fun leave(callId: String?) = onCall { streamCall ->
        if (!ownsRoom(callId)) {
            callLog(callId).i("[sdk] skip leave, room now belongs to ${_state.value.callId}")
            return@onCall
        }
        callLog(_state.value.callId).i("[sdk] leave")
        runCatching { streamCall.leave() }
        onLeft()
    }

    /**
     * Turns off microphone and camera.
     *
     * ponytail: Stream muting only stops sending, not capture (`disable` / `pause` both only disable the track; the audio recording module is
     * private to the SDK), so recording is released only by the following leave; the hang-up path always leaves right after. When muted mid-call the system privacy indicator
     * stays on; the SDK offers no way to stop recording, so this behavior is accepted.
     */
    override fun stopCapture(callId: String?) {
        scope.launch {
            if (callId == null || preparedCallId == callId) {
                _state.update { it.copy(isCameraEnabled = false) }
            }
            val streamCall = call ?: return@launch
            if (!ownsRoom(callId)) return@launch
            streamCall.camera.setEnabled(false)
            streamCall.microphone.setEnabled(false)
        }
    }

    /**
     * The check runs on the main thread, the later the more accurate: at the moment the caller decides to leave, room ownership may not have changed yet.
     * A null [callId] means the caller explicitly wants it to run unconditionally (global cleanup).
     */
    private fun ownsRoom(callId: String?): Boolean =
        callId == null || _state.value.callId == callId

    override fun setMicrophoneEnabled(enabled: Boolean) {
        scope.launch {
            val streamCall = call
            if (streamCall == null) {
                // Not in the room yet: just record it, join will apply it (mute toggled on the incoming screen must carry into the call)
                callLog(_state.value.callId).i("[sdk] remember microphone=$enabled, not joined")
                _state.update { it.copy(isMicrophoneEnabled = enabled) }
                return@launch
            }
            streamCall.microphone.setEnabled(enabled)
            // observe is not subscribed until join completes, so toggles during JOINING must be written back here
            _state.update { it.copy(isMicrophoneEnabled = streamCall.microphone.isEnabled.value) }
        }
    }

    override fun setCameraEnabled(enabled: Boolean) {
        scope.launch {
            // Do not enable without camera permission: the UI requests it when the user taps this button (see BaseCallActivity.toggleCamera);
            // if not granted, do not let the SDK open a camera it cannot open. Same check before and after joining; turning the camera off is always allowed
            if (enabled && !hasCameraPermission()) {
                callLog(_state.value.callId).i("[sdk] skip camera on, permission missing")
                return@launch
            }
            val streamCall = call
            if (streamCall == null) {
                callLog(_state.value.callId).i("[sdk] remember camera=$enabled, not joined")
                _state.update { it.copy(isCameraEnabled = enabled) }
                return@launch
            }
            streamCall.camera.setEnabled(enabled)
            _state.update { it.copy(isCameraEnabled = streamCall.camera.isEnabled.value) }
        }
    }

    override fun switchCamera() {
        scope.launch {
            val streamCall = call
            if (streamCall == null) {
                // The CameraX preview during ringing follows this flag; on join, join applies the direction to Stream
                _state.update { it.copy(isFrontCamera = !it.isFrontCamera) }
                callLog(_state.value.callId).i("[sdk] remember front=${_state.value.isFrontCamera}, not joined")
                return@launch
            }
            streamCall.camera.flip()
        }
    }

    override fun setAudioDevice(deviceId: String) {
        scope.launch {
            val streamCall = call
            if (streamCall == null) {
                // Not in the room yet: only record the choice; refreshDevices(force = true) applies it on join
                callLog(_state.value.callId).i("[sdk] remember audio device=$deviceId, not joined")
                _state.update { it.copy(activeAudioDeviceId = deviceId) }
                return@launch
            }
            callLog(_state.value.callId).i("[sdk] set audio device=$deviceId")
            if (selectAudioDevice(streamCall, deviceId)) {
                _state.update { it.copy(activeAudioDeviceId = deviceId) }
            }
        }
    }

    /**
     * Makes the SDK actually switch to [deviceId]. Returns false if the SDK has not enumerated this kind of device yet (common for Bluetooth during ringing),
     * **without scheduling its own retry**: the next device list update goes through refreshDevices again, which is also what legacy did.
     */
    private fun selectAudioDevice(streamCall: Call, deviceId: String): Boolean {
        val device = streamCall.microphone.devices.value.firstOrNull { it.toAudioDeviceId() == deviceId }
        if (device == null) {
            callLog(_state.value.callId).i("[sdk] audio device $deviceId not available yet")
            return false
        }
        streamCall.microphone.select(device)
        return true
    }

    override fun prepare(preparationId: String, isVideo: Boolean, isGroup: Boolean) {
        // Another call comes in mid-call: media state belongs to the current call; do not let the incoming call change it
        if (_state.value.phase != MediaPhase.NONE) return
        // Read devices and record ownership outside update: its lambda reruns under CAS contention and should only do a pure copy
        val devices = audioDeviceIds(emptyList())
        // Same criterion as join: the camera on the group incoming screen is always prepared as off
        val cameraAllowed = isVideo && !isGroup && hasCameraPermission()
        preparedCallId = preparationId
        _state.update {
            it.copy(
                isVideoCall = isVideo,
                // The camera also gets this call type's default (intersected with permissions, off without them): the incoming screen icon
                // renders from it, so the UI needs no special case for ringing
                isCameraEnabled = cameraAllowed,
                // Do not carry over a switch to the back camera made while ringing for a previous, unanswered call
                isFrontCamera = true,
                isMicrophoneEnabled = true,
                audioDeviceIds = devices,
                activeAudioDeviceId = preferredAudioDevice(devices, isVideo),
            )
        }
    }

    /**
     * Camera permission. **The gateway only checks this flag** and does not touch the permission gate policy (that lives in bootstrap's CallPermissions;
     * importing it back would create a media <-> bootstrap cycle); requesting is presentation's job
     * (see BaseCallActivity.toggleCamera).
     */
    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    /** Issues commands only to the call currently in the room; drops them entirely otherwise (commands that must be recorded before joining handle that themselves). */
    private fun onCall(action: (Call) -> Unit) {
        scope.launch { call?.let(action) }
    }

    /**
     * The single convergence point after device list changes: computes which device to use, writes it to state, **and makes the SDK actually switch**.
     *
     * The write-back step is required. We only "pick one by priority" ([preferredAudioDevice]); the SDK has its own default
     * (speaker for video calls). Without selecting it, the icon would show earpiece while audio comes out of the speaker.
     *
     * Skips re-issuing when already consistent. [force] is only for the join: on join Stream sets the speaker again from the call type's server settings,
     * which may undo the selection made before joining, so after joining it writes once without checking the record.
     */
    private fun refreshDevices(force: Boolean = false) {
        val streamCall = call ?: return
        val devices = audioDeviceIds(streamCall.microphone.devices.value)
        val target = _state.value.resolveActiveDevice(devices)
        val actual = streamCall.microphone.selectedDevice.value?.toAudioDeviceId()
        callLog(_state.value.callId).i("[sdk] audio devices ids=$devices target=$target actual=$actual")
        _state.update { it.copy(audioDeviceIds = devices, activeAudioDeviceId = target) }
        if (force || actual != target) selectAudioDevice(streamCall, target)
    }

    /**
     * The device list is the **union of SDK enumeration and the system `AudioManager`**, sorted by a fixed priority.
     *
     * **The SDK alone cannot be trusted**: it enumerates incompletely before the call audio session is set up, and when the callee answers even earpiece/speaker may be missing,
     * so the UI would show a device sheet with no options. The system knows best whether earpiece and speaker exist.
     */
    private fun audioDeviceIds(devices: List<StreamAudioDevice>): List<String> {
        val ids = devices.mapTo(linkedSetOf()) { it.toAudioDeviceId() }
        ids += systemAudioOutputIds()
        return ids.sortedBy { id ->
            AUDIO_DEVICE_ORDER.indexOf(id).takeIf { it >= 0 } ?: AUDIO_DEVICE_ORDER.size
        }
    }

    /**
     * System audio device changes. **Only this path knows about Bluetooth**: during a call Telecom takes over Bluetooth routing and the SDK cannot enumerate it,
     * so the SDK list does not change on disconnect; without watching the system nobody recomputes and the icon stays on Bluetooth.
     * On registration the system first calls back with existing devices, which is just one extra refresh and harmless.
     */
    private fun systemAudioDeviceChanges(): Flow<Unit> = callbackFlow {
        val audioManager = appContext.getSystemService(AudioManager::class.java)
        if (audioManager == null) {
            close()
            return@callbackFlow
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                trySend(Unit)
            }
        }
        // A null handler uses the main Looper, the same thread as scope
        audioManager.registerAudioDeviceCallback(callback, null)
        awaitClose { audioManager.unregisterAudioDeviceCallback(callback) }
    }

    /** Output endpoints currently available on the system; unrecognized types are skipped (HDMI, USB audio, etc. are not used for call routing). */
    private fun systemAudioOutputIds(): Set<String> =
        appContext.getSystemService(AudioManager::class.java)
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.mapNotNullTo(linkedSetOf()) { it.type.toAudioDeviceId() }
            .orEmpty()
}

private fun ParticipantState.toMediaFlow(): Flow<MediaParticipant> =
    combine(video, audioEnabled, networkQuality) { video, audioEnabled, quality ->
        MediaParticipant(
            id = sessionId,
            // userId is signed by the server in the user JWT and by convention equals the pubkey; strip a possible app prefix in case the server adds one later
            userPubkey = userId.value.removePrefix("mosavi_"),
            // Only check whether the camera is on, not the track: tracks only arrive after the UI subscribes (see StreamVideoView)
            videoTrack = video?.takeIf { it.enabled },
            isMicrophoneMuted = !audioEnabled,
            isStreamInterrupted = video?.paused == true,
            // Remotes only: local poor network goes through CallMediaState.isNetworkPoor
            isNetworkPoor = !isLocal && quality is NetworkQuality.Poor,
            isLocal = isLocal,
        )
    }

private fun StreamAudioDevice.toAudioDeviceId(): String = when (this) {
    is StreamAudioDevice.BluetoothHeadset -> AudioDeviceId.BLUETOOTH
    is StreamAudioDevice.WiredHeadset -> AudioDeviceId.WIRED
    is StreamAudioDevice.Earpiece -> AudioDeviceId.EARPIECE
    is StreamAudioDevice.Speakerphone -> AudioDeviceId.SPEAKERPHONE
}

private fun Int.toAudioDeviceId(): String? = when (this) {
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioDeviceId.EARPIECE
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioDeviceId.SPEAKERPHONE
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    -> AudioDeviceId.BLUETOOTH

    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    -> AudioDeviceId.WIRED

    else -> null
}

/** Interval for proactively rechecking while waiting for call recording to stop; only covers dropped callbacks. */
private const val RECORDING_RECHECK_MS = 3_000L

private fun List<AudioRecordingConfiguration>?.toCallRecordings(): Set<Int> =
    orEmpty()
        .filter { it.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION }
        .mapTo(hashSetOf()) { it.clientAudioSessionId }

/**
 * **Display** order of the device sheet and "next device". Peripherals come first, consistent with the peripheral priority of [preferredAudioDevice];
 * earpiece/speaker do not swap places by call type: if the sheet order changed every call, users would have to search for it each time.
 */
private val AUDIO_DEVICE_ORDER = listOf(
    AudioDeviceId.BLUETOOTH,
    AudioDeviceId.WIRED,
    AudioDeviceId.EARPIECE,
    AudioDeviceId.SPEAKERPHONE,
)

class CallJoinException(message: String) : Exception(message)

/**
 * Which device to use after the device list refreshes (both join and device callbacks go through refreshDevices, so there is a single rule):
 * the current endpoint may no longer be in the list (headphones unplugged, Bluetooth disconnected); highlighting a missing device is worse than none,
 * so pick again. The pick is written back to the SDK, so the sheet, button icon and the device actually playing audio always agree.
 */
private fun CallMediaState.resolveActiveDevice(available: List<String>): String =
    activeAudioDeviceId?.takeIf { it in available } ?: preferredAudioDevice(available, isVideoCall)

/**
 * Peripherals always win: Bluetooth > wired. Video calls should not go on speaker while headphones are plugged in.
 *
 * Only without peripherals does call type decide: voice is held to the face and uses the earpiece, video is held to watch and uses the speaker.
 *
 * **Group calls follow the same rule**: they have no video by default (see `videoRequested = false` in GroupCallVM),
 * so they default to the earpiece; with the camera on, the user switches to speaker themselves; there is no separate tier for "meetings". When joining an existing video
 * group call `isVideo` is still true, so the endpoint follows the video tier and uses the speaker; others in the room have cameras on, so speaker is right.
 * But the local camera still joins off (see cameraAllowed in join); the two criteria differ, do not merge them.
 *
 * **Only affects the initial pick on join**: afterwards [CallMediaState.activeAudioDeviceId] is kept as long as it is in the available list
 * (see the caller resolveActiveDevice), so a device the user switched to manually is never overridden here.
 */
private fun preferredAudioDevice(available: Collection<String>, isVideo: Boolean): String =
    listOfNotNull(
        AudioDeviceId.BLUETOOTH,
        AudioDeviceId.WIRED,
        AudioDeviceId.SPEAKERPHONE.takeIf { isVideo },
        AudioDeviceId.EARPIECE,
        AudioDeviceId.SPEAKERPHONE,
    ).firstOrNull { it in available } ?: AudioDeviceId.EARPIECE
