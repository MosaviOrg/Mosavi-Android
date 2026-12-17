package io.mosavi.android.call.presentation

import android.graphics.SurfaceTexture
import android.os.Build
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.R
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.MediaPhase
import io.getstream.video.android.core.CameraDirection
import io.getstream.video.android.core.CameraManager
import io.getstream.video.android.core.ParticipantState
import io.getstream.video.android.core.StreamVideo
import io.getstream.webrtc.android.ui.VideoTextureViewRenderer
import kotlinx.coroutines.delay
import org.webrtc.RendererCommon
import org.webrtc.VideoTrack
import stream.video.sfu.models.TrackType
import java.util.Locale
import io.mosavi.android.resource.R as ResourceR

/**
 * Call page background: the local user's avatar filling the screen + Gaussian blur + black top/bottom fade masks.
 *
 * [backgroundUrl] is the avatar URL returned by the backend, loaded with the app's configured coil3 singleton ImageLoader
 * (decryption / signing interceptors live in that layer, see Coil3Utils).
 *
 * [Modifier.blur] only works on API 31+ and is a no-op below, so an extra dark mask is added there
 * to avoid laying a sharp face over the call page.
 */
@Composable
internal fun CallBackground(
    backgroundUrl: String? = null,
    content: @Composable () -> Unit,
) {
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        backgroundUrl?.let {
            val context = LocalContext.current
            AsyncImage(
                // Hard-cutting from black to a face after loading is too abrupt, so fade in (same as ChannelMemberAvatar).
                // remember it: the call page timer recomposes every second, and there is no need to rebuild the request when it has not changed
                model = remember(it, context) {
                    ImageRequest.Builder(context)
                        .data(it)
                        .crossfade(true)
                        .build()
                },
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (canBlur) {
                            Modifier.blur(BACKGROUND_BLUR_RADIUS, BlurredEdgeTreatment.Rectangle)
                        } else {
                            Modifier
                        },
                    ),
                contentScale = ContentScale.Crop,
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0.066f to Color.Black.copy(alpha = 0.6f),
                            0.522f to Color.Transparent,
                            0.942f to Color.Black.copy(alpha = 0.6f),
                        ),
                    ),
            )
            if (!canBlur) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Color.Black.copy(alpha = 0.35f)),
                )
            }
        }
        content()
    }
}

private val BACKGROUND_BLUR_RADIUS = 30.dp

/** The avatar URL comes from the backend; empty, loading and failed states all fall back to the default avatar. */
@Composable
internal fun ParticipantAvatar(
    name: String,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
) {
    val default = painterResource(ResourceR.drawable.ic_avatar_default)
    AsyncImage(
        model = avatarUrl,
        contentDescription = name,
        modifier = modifier.clip(shape),
        placeholder = default,
        error = default,
        fallback = default,
        contentScale = ContentScale.Crop,
    )
}

@Composable
internal fun CallControl(
    @DrawableRes imageRes: Int,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    /** Tint the icon when it has no color of its own (matching `app:tint` in the legacy layout). */
    tint: Color? = null,
) {
    Image(
        painter = painterResource(imageRes),
        contentDescription = null,
        modifier = modifier
            .size(size)
            // The icon has its own circular background; the default square ripple on top looks like "a patch of the background changed", so disable it
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentScale = contentScale,
        colorFilter = tint?.let { ColorFilter.tint(it) },
    )
}

/**
 * Answer button: brand-green circle + phone glyph;
 * while [isAccepting] it becomes a white fading arc spinning at one turn per second and no longer responds to taps;
 * dispatching accept again is pointless, and the coordinator deduplicates the same callId anyway.
 *
 * **Shared by the 1:1 and group incoming screens**: the same action on two paths must look and give feedback the same way;
 * drawing each separately would drift into two rhythms sooner or later. The size is given by the caller (72dp for 1:1, 70dp for groups, each aligned with the hang-up button beside it).
 */
@Composable
internal fun AcceptButton(size: Dp, isAccepting: Boolean, onAccept: () -> Unit) {
    Box(
        modifier = Modifier
            .size(size)
            // clip before background: otherwise the default ripple is drawn against the square layout bounds and the corners spill outside the green circle
            .clip(CircleShape)
            .background(MossColors.brand7, CircleShape)
            .clickable(enabled = !isAccepting, onClick = onAccept),
        contentAlignment = Alignment.Center,
    ) {
        if (isAccepting) {
            val angle by rememberInfiniteTransition(label = "accepting").animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
                label = "accepting-angle",
            )
            Canvas(Modifier.size(size * ARC_RATIO)) {
                rotate(angle) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(Color.White, Color.Transparent)),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        } else {
            Image(
                painter = painterResource(R.drawable.ic_call_accept_glyph),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Arc diameter as a fraction of the button: 32.4 / 72 from the design. */
private const val ARC_RATIO = 0.45f

/**
 * Whether this device **has ever joined** (not "is currently in the room"); the screen selection criterion shared by both incoming screens: the callee/invitee always stays on
 * the incoming screen until then, and only switches to the call view once the Stream join succeeds (media is really connected).
 *
 * Records "has joined" rather than "is in": `phase` can fall back (kicked, disconnected, leaving after the peer left), and using only the current value
 * would bounce the call page back to the incoming screen, with a tappable answer button.
 *
 * `rememberSaveable`: the manifest only handles rotation-related changes; dark mode, language and font scale still recreate the page,
 * and `remember` would wipe this flag on recreation, landing exactly in the scenario above.
 */
@Composable
internal fun rememberHasJoined(phase: MediaPhase): Boolean {
    var joined by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(phase) { if (phase == MediaPhase.JOINED) joined = true }
    return joined
}

/**
 * Stream video view. Used for local and remote, full screen and small windows: the renderer is a TextureView and can be covered by other Views.
 *
 * **Subscribe before the track**: a remote track is only pushed after `setVisibility` tells the SFU to subscribe, so as long as they have the camera on
 * we must subscribe first rather than wait for the track; otherwise it deadlocks: video turned on mid-call (not in the default subscription at join)
 * would never appear. Unsubscribes when leaving composition.
 *
 * The renderer is keyed by track: recreated when the person changes (or the same person republishes a new track); one renderer on two tracks goes black.
 *
 * Previews have no EGL context and attaching a track would crash, so just draw a gray box.
 */
@Composable
internal fun StreamVideoView(
    video: ParticipantState.Video,
    modifier: Modifier = Modifier,
    mirrorHorizontally: Boolean = false,
    onFirstFrame: () -> Unit = {},
) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.background(Color.Gray))
        return
    }
    // Fetch the instance on every recomposition instead of remembering it: the client is recreated per call (see StreamGatewayImpl.newClient), so a remembered one would be stale or null
    val activeCall = StreamVideo.instanceOrNull()?.state?.activeCall?.collectAsState()?.value ?: return
    DisposableEffect(activeCall, video.sessionId) {
        activeCall.setVisibility(video.sessionId, TrackType.TRACK_TYPE_VIDEO, true)
        onDispose { activeCall.setVisibility(video.sessionId, TrackType.TRACK_TYPE_VIDEO, false) }
    }
    // Subscription just sent and the track is still on its way: leave it empty for now and attach the renderer once it arrives
    val track = video.track ?: return
    VideoTrackView(track.video, modifier, mirrorHorizontally, onFirstFrame) {
        activeCall.initRenderer(it, video.sessionId, TrackType.TRACK_TYPE_VIDEO)
    }
}

/** The SDK camera track can render before join, independent of activeCall or participant state. */
@Composable
internal fun StreamCameraPreviewView(
    camera: CameraManager,
    modifier: Modifier = Modifier,
    onFirstFrame: () -> Unit = {},
) {
    val direction by camera.direction.collectAsState()
    VideoTrackView(camera.mediaManager.videoTrack, modifier, direction == CameraDirection.Front, onFirstFrame) {
        it.init(camera.eglBaseContext, object : RendererCommon.RendererEvents {
            override fun onFirstFrameRendered() = Unit
            override fun onFrameResolutionChanged(width: Int, height: Int, rotation: Int) = Unit
        })
    }
}

@Composable
private fun VideoTrackView(
    track: VideoTrack,
    modifier: Modifier,
    mirrorHorizontally: Boolean,
    onFirstFrame: () -> Unit,
    initRenderer: (VideoTextureViewRenderer) -> Unit,
) {
    val onFirstFrameRendered by rememberUpdatedState(onFirstFrame)
    key(track) {
        var renderer by remember { mutableStateOf<VideoTextureViewRenderer?>(null) }
        DisposableEffect(track) {
            // The track may already have been released by the SDK, and removeSink would throw IllegalStateException
            onDispose { renderer?.let { runCatching { track.removeSink(it) } } }
        }
        AndroidView(
            factory = { context ->
                object : VideoTextureViewRenderer(context) {
                    private var rendered = false

                    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {
                        super.onSurfaceTextureUpdated(surfaceTexture)
                        if (!rendered) {
                            rendered = true
                            onFirstFrameRendered()
                        }
                    }
                }.also {
                    initRenderer(it)
                    it.setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                    runCatching { track.addSink(it) }
                    renderer = it
                }
            },
            modifier = modifier,
            update = { it.setMirror(mirrorHorizontally) },
        )
    }
}

/** Preview the SDK local track directly after the credential returns; draws nothing when [camera] is null (credential not yet returned or room left). */
@Composable
internal fun CameraPreview(camera: CameraManager?, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.background(Color.Gray))
        return
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    if (!lifecycleState.isAtLeast(Lifecycle.State.STARTED)) return
    if (camera == null) return
    StreamCameraPreviewView(
        camera = camera,
        modifier = modifier,
    )
}

/**
 * CameraX preview of the local camera, only for the callee while ringing: no credential yet, and the Stream client is only created on join
 * (see StreamGatewayImpl.join), so there is no `call.camera`. Once the credential returns CameraPreview takes over.
 *
 * **Unbinds when leaving composition**, handing the camera to Stream for the upcoming join; both opening the same camera would kick each other off.
 * The provider is obtained asynchronously: if composition has already been left when it arrives, do not bind, or the camera stays occupied until the page is destroyed.
 * The front view is mirrored by PreviewView itself; TextureView mode is used so it can be covered by the control layer like StreamVideoView.
 *
 * @param isFront follows media.isFrontCamera: a direction switched while ringing is carried into Stream by join, so it does not jump back to front after connecting.
 * @param callId only used to correlate bind failure logs with the session.
 */
@Composable
internal fun RingingCameraPreview(isFront: Boolean, callId: String?, modifier: Modifier = Modifier) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier.background(Color.Gray))
        return
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    // Switching front/rear = unbind the old one and bind the new one
    DisposableEffect(lifecycleOwner, isFront) {
        val selector = if (isFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        var disposed = false
        providerFuture.addListener({
            if (disposed) return@addListener
            // No permission, no such camera, or camera in use all throw: the preview is a nice-to-have, so on failure stay on the avatar
            runCatching {
                val p = providerFuture.get()
                p.bindToLifecycle(lifecycleOwner, selector, preview)
                provider = p
            }.onFailure { callLog(callId).e("[ui] camera preview bind failed, front=$isFront", it) }
        }, ContextCompat.getMainExecutor(context))
        onDispose {
            disposed = true
            provider?.unbind(preview)
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

/**
 * Call duration. **Starts counting only when a remote joins**; returns null before that (no duration shown while calling/alone in the room).
 *
 * Same condition for 1:1 and groups: the first remote participant appears in the room. For 1:1 that is the peer answering; a group starter alone in the room is not timed
 * until the first member joins, and members joining later already find someone there, so it counts from their own join; each device counts on its own.
 * Reconnects do not reset it: `hasRemote` only flips back to false when remotes actually leave.
 *
 * **Computed from monotonic clock differences, not accumulated `delay`s**: each `delay(1000)` actually takes more than 1000ms (scheduling latency +
 * recomposition cost), and the accumulated error is one-directional, so long calls would drift slower and slower.
 */
@Composable
fun rememberCallDuration(hasRemote: Boolean): String? {
    var startedAtElapsed by remember { mutableLongStateOf(0L) }
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(hasRemote) {
        if (hasRemote && startedAtElapsed == 0L) startedAtElapsed = SystemClock.elapsedRealtime()
    }
    LaunchedEffect(startedAtElapsed) {
        if (startedAtElapsed == 0L) return@LaunchedEffect
        while (true) {
            seconds = ((SystemClock.elapsedRealtime() - startedAtElapsed) / 1_000).toInt()
            // Tick every half second: seconds come from the difference, so denser sampling only aligns the ticks better without affecting accuracy
            delay(500)
        }
    }
    if (startedAtElapsed == 0L) return null
    return seconds.toDurationText()
}

/**
 * `mm:ss`, adding an hour segment beyond one hour; `%02d:%02d` would show 90 minutes as `90:00`.
 *
 * Fixed [Locale.US]: this is a time scale, not copy; following the system locale would render native digits in Arabic and similar locales.
 */
private fun Int.toDurationText(): String {
    val minutes = this / 60
    val seconds = this % 60
    return if (minutes < 60) {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d:%02d", minutes / 60, minutes % 60, seconds)
    }
}
