package io.mosavi.android.call.presentation

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.MediaPhase
import io.mosavi.android.call.presentation.vm.OneToOneCallVM
import io.mosavi.android.call.telecom.CallNotifications
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import io.mosavi.android.sdk.nostr.model.CallType as RouteCallType

/**
 * 1:1 call page (incoming / outgoing / in-call all live here, converged by session state).
 *
 * The permission gate is on the route interceptor: voice needs the microphone, video needs microphone + camera, and nothing passes without all of them
 * (see [io.mosavi.android.call.bootstrap.CallRouteInterceptor]). Permissions are complete by the time we get here;
 * the caller's start flow dispatches commands via [io.mosavi.android.call.presentation.vm.OneToOneCallVM],
 * and the page only renders and shows hints.
 */
@RouterAnno(
    path = RouterMap.Call.PATH,
    interceptorNames = [RouterCheckInterceptor.CALL],
)
class OneToOneCallActivity : BaseCallActivity() {

    // Keys are explicit constants: injection matches by name, so renaming the field or the route constant would not fail compilation and would silently drop the param
    @AttrValueAutowiredAnno(RouterMap.Call.Params.PUBKEY)
    var pubkey: String? = null

    @AttrValueAutowiredAnno(RouterMap.Call.Params.TYPE)
    var type: String = RouteCallType.VOICE.value

    @AttrValueAutowiredAnno(RouterMap.Call.Params.IS_CALLER)
    var isCaller: Boolean = false

    /** Carried when the callee comes from a notification/full-screen Intent; absent for the caller (the call is not created yet). */
    @AttrValueAutowiredAnno(RouterMap.Call.Params.CALL_ID)
    var routeCallId: String? = null

    private val viewModel: OneToOneCallVM by viewModels()

    override val activeCallId: String? get() = viewModel.callId.value

    override fun abandonPendingStart() = viewModel.abandonStart()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Injection happens inside super, so params must be read after it
        super.onCreate(savedInstanceState)
        bindCallArgs(isNewIntent = false)
        bindCallDialog(viewModel.dialog, viewModel::dismissDialog)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        // The call is created and joined: from now on the page renders the real session, and hang-up has a callId to dispatch
                        is UiState.Success -> viewModel.onCallStarted(it.data)

                        is UiState.Error -> {
                            Toaster.show(it.e.message)
                            // The call was not created and the page has nothing to render; wait 1s so the failure text is seen before closing
                            delay(1_000)
                            finish()
                        }

                        // During Loading the page is already rendering "calling"; nothing else to do
                        else -> Unit
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                // The single convergence point for call end: peer hangs up, declined, ringing timeout, self hangs up all end with the session removed.
                // Calling finish() separately on each path would inevitably miss some
                viewModel.isFinished.collect { if (it) finish() }
            }
        }
    }

    /**
     * The page is `singleTask`: when routed to again while open it comes here, and neither `onCreate` nor KComponent
     * injection reruns, so the intent must be swapped and injected again manually; otherwise the new dial's params are dropped entirely.
     * Starting is idempotent (the same command in the VM is not redispatched), and coming back during a call just brings it to the foreground.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        bindCallArgs(isNewIntent = true)
    }

    /**
     * Entry point once route params are ready: the callee claims the incoming session, the caller starts the call.
     *
     * [isNewIntent] is true only for onNewIntent: the user dialed again, so if the failure page is showing, the previous result is cleared
     * and the call restarted; the onCreate one may just be a configuration-change recreation, where the failure page must stay as is.
     */
    private fun bindCallArgs(isNewIntent: Boolean) {
        viewModel.bind(
            isCaller = isCaller,
            routeCallId = routeCallId,
            conversationId = pubkey,
            isVideo = type == RouteCallType.VIDEO.value,
            isNewIntent = isNewIntent,
        )
        // Coming from the notification's answer button: besides opening the page, actually answer. The flag is cleared after one use, otherwise recreation on configuration change
        // would dispatch again with the same Intent (the VM has another idempotency guard too)
        if (intent.getBooleanExtra(CallNotifications.EXTRA_ANSWER, false)) {
            intent.removeExtra(CallNotifications.EXTRA_ANSWER)
            callLog(routeCallId).i("[ui] notification answer")
            viewModel.accept()
        }
    }

    @Composable
    override fun CallScreen() {
        val peer by viewModel.peer.collectAsState()
        val peerName = peer?.getShowName() ?: EncodingUtils.pubkeyShortKey(pubkey)
        val failure by viewModel.failure.collectAsState()
        // In the failure state the page no longer represents an ongoing call: no auto PiP, and back closes the page directly
        LaunchedEffect(failure != null) {
            val failed = failure != null
            setPipAutoEnterEnabled(!failed)
            closeOnBack = failed
        }
        failure?.let { message ->
            OneToOneCallFailedScreen(
                peerName = peerName,
                peerAvatar = peer?.picture,
                message = message,
                // The coordinator has already ended the session; the hang-up button only closes the page and no longer dispatches hangUp
                onClose = { finish() },
                onRetry = { viewModel.retry() },
            )
            return
        }
        val media by viewModel.media.collectAsState()
        val session by viewModel.session.collectAsState()
        val isAccepting by viewModel.isAccepting.collectAsState()
        val callId by viewModel.callId.collectAsState()
        // 1:1 "in call" is whether the peer has joined the room, the same criterion the coordinator uses for connected;
        // server ANSWERED/CONNECTED arrives later, and driving the UI with it would lag
        val isConnected = media.remotes.isNotEmpty()
        // The callee always stays in the incoming state **until this device joins**: when answering from the notification the answer button should be spinning right away,
        // switching to the call view only after the Stream join succeeds (criterion in rememberHasJoined, same as groups). Server
        // state is not used: it lags Stream, and when the process is woken by a push the local session may not even be restored yet,
        // when an empty call page should certainly not be drawn first.
        val isIncoming = !isCaller && !rememberHasJoined(media.phase)
        ProximityScreenOffEffect(media)
        // While ringing the volume keys adjust ring volume; hand back to the system after connecting
        LaunchedEffect(isIncoming) { setRingingVolumeControl(isIncoming) }
        val coordinator = CallRuntime.coordinator
        OneToOneCallScreen(
            peerName = peerName,
            duration = rememberCallDuration(isConnected),
            isConnected = isConnected,
            peerAvatar = peer?.picture,
            localAvatar = viewModel.localAvatar,
            localName = viewModel.localName,
            // The track can only come from the SDK: the renderer needs this call's EGL context when attaching, and self-made tracks cannot be attached
            remoteVideoTrack = media.remotes.firstOrNull()?.videoTrack,
            localVideoTrack = media.local?.videoTrack,
            isFrontCamera = media.isFrontCamera,
            isMuted = !media.isMicrophoneEnabled,
            isVideoEnabled = media.isCameraEnabled,
            audioDevices = media.audioDeviceIds,
            activeAudioDeviceId = media.activeAudioDeviceId,
            isIncoming = isIncoming,
            isAccepting = isAccepting,
            isInPipMode = isInPipMode,
            // After the credential returns show the SDK local preview, until the first frame after joining.
            showCameraPreview = media.previewCamera != null && media.phase != MediaPhase.JOINED && media.isCameraEnabled,
            previewCamera = media.previewCamera,
            // CameraX preview while the callee is ringing: removed as soon as accept is tapped (isAccepting); phase leaves NONE as soon as joining starts, so it never comes back; otherwise,
            // in the gap where isAccepting falls back to false and rememberHasJoined flips a frame later, CameraX would grab the camera back from Stream.
            // isCameraEnabled is preset by prepare for video + non-group + permission, and it is also removed when the camera is turned off on the incoming screen
            showRingingPreview = isIncoming && !isAccepting && media.phase == MediaPhase.NONE && media.isCameraEnabled,
            callId = callId,
            // Device controls do not change local state: commands go to the coordinator, and the UI only changes when Stream calls back
            onSelectAudioDevice = { coordinator.selectAudioDevice(it) },
            onToggleMute = { coordinator.setMicrophoneEnabled(!media.isMicrophoneEnabled) },
            onToggleVideo = { toggleCamera(isOn = media.isCameraEnabled) },
            onAccept = { viewModel.accept() },
            // In the incoming state this button declines, in a call it hangs up; the server decides based on state and role, the client does not distinguish (`POST /calls/{id}/end`)
            onEndCall = { hangUpAndFinish() },
            onEnterPictureInPicture = { enterPip() },
            onSwitchCamera = { coordinator.switchCamera() },
            modifier = Modifier.trackPipSource(),
        )
    }
}
