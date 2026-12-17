package io.mosavi.android.call.presentation

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.util.Rational
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeActivity
import io.mosavi.android.base.permission.PermissionRequester
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.CallCommandHost
import io.mosavi.android.call.bootstrap.CallPermissions
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.call.callLog
import io.mosavi.android.call.domain.CallDialog
import io.mosavi.android.call.media.AudioDeviceId
import io.mosavi.android.call.media.CallMediaState
import io.mosavi.android.call.moduleLog
import com.hjq.toast.Toaster
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Shared part of the call page hosts:
 * lock-screen wake-up, picture-in-picture, status bar appearance and PiP hang-up all live in this layer; subclasses only render their own screen.
 *
 * It only renders state and dispatches user intents; it does not end sessions, release media, or send HTTP.
 *
 * 1:1 and group calls use two entry points, [OneToOneCallActivity] and [GroupCallActivity] (unlike the
 * "single Activity"): they never coexist (only one call at a time), and **group incoming -> in-room is still a state transition
 * within the same Activity**, without startActivity, so it is not subject to background start restrictions.
 */
abstract class BaseCallActivity : BaseComposeActivity() {

    /** In PiP the screen keeps only video and hides all controls. */
    var isInPipMode by mutableStateOf(false)
        private set

    private val pipParams = PictureInPictureParams.Builder()

    private var autoEnterPip = false

    private val supportsPip: Boolean
        get() = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /**
     * Hang-up button in the PiP window. RemoteAction only accepts a PendingIntent, so it goes through a broadcast;
     * the receiver is restricted to this process (`RECEIVER_NOT_EXPORTED` + `setPackage`), so other apps cannot send to it.
     */
    private val hangUpReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            moduleLog.i("[ui] hang up from the pip window")
            hangUpAndFinish()
        }
    }

    /**
     * The call this page is presenting. null when the caller has just entered the page and the session has not been created on the server yet; that phase
     * is wrapped up by [io.mosavi.android.call.presentation.vm.OneToOneCallVM] itself (when its scope is cancelled it
     * aborts or hangs up), and there is no callId to dispatch here. Overridden by subclasses once they hook up session state.
     */
    protected open val activeCallId: String? get() = null

    /**
     * Hang-up tapped before the page has a callId: abandon the in-progress start **on the spot**. Cannot wait for the VM scope to be cancelled with onCleared,
     * which happens only after the exit animation (about 600ms); if the join result arrives first the start coroutine has finished normally and cancelling later has nothing
     * to clean up, so the call would continue without UI. Overridden by subclasses that hook up the start flow.
     */
    protected open fun abandonPendingStart() = Unit

    /**
     * Set to true when the page no longer represents an ongoing call (1:1 failure page): the back button closes the page instead of entering PiP,
     * paired with setPipAutoEnterEnabled(false); shrinking a failure page into PiP makes no sense.
     */
    protected var closeOnBack = false

    /**
     * Hang up and close the page. The command is dispatched **at the moment of the tap**, without waiting for the exit animation: mic/camera capture must stop
     * before `/end`, and deferring to onDestroy would capture a few hundred ms more.
     *
     * Whether the session really ends is decided by the coordinator; the page neither removes sessions nor releases media.
     */
    protected fun hangUpAndFinish() {
        val callId = activeCallId
        if (callId == null) {
            // Only "the caller has not created the call yet" is normal; anything else means the page is not attached to a session,
            // and the user tapped hang-up with nothing cleaned up, so do not leave silently
            moduleLog.i("[ui] hang up without an active call id, abandoning pending start")
            abandonPendingStart()
        } else {
            CallCommandHost.hangUp(this, callId)
        }
        finish()
    }

    /**
     * While ringing, point the volume keys at the ring stream; hand back to the system once connected.
     *
     * Otherwise the volume keys adjust media volume: pressing them during an incoming ring does nothing and the user has to open the system volume panel.
     * After connecting, do not hard-code STREAM_VOICE_CALL; return USE_DEFAULT_STREAM_TYPE so the system infers it from the current audio mode.
     * In call mode that already resolves to the call stream; hard-coding it would hijack media volume too before the call is established.
     */
    /**
     * Camera toggle. **Request permission before turning on**: the voice call permission gate only asks for the mic, and group video still joins
     * when the camera is denied (see CallPermissions), so the camera is requested only when the user actually taps this button.
     *
     * Turning the camera off needs no permission and dispatches the command directly. A press during ringing is remembered by CallMediaGateway and applied on join.
     */
    protected fun toggleCamera(isOn: Boolean) {
        if (isOn) {
            CallRuntime.coordinator.setCameraEnabled(false)
            return
        }
        lifecycleScope.launch {
            if (!CallPermissions.isGranted(this@BaseCallActivity, CallPermissions.CAMERA)) {
                PermissionRequester.await(arrayOf(CallPermissions.CAMERA))
            }
            // Must recompute after the user decides: await only answers "got at least one", which does not mean the camera was granted
            if (CallPermissions.isGranted(this@BaseCallActivity, CallPermissions.CAMERA)) {
                CallRuntime.coordinator.setCameraEnabled(true)
            } else {
                callLog(activeCallId).i("[ui] camera on skipped, permission denied")
            }
        }
    }

    /**
     * Hands the VM's pending dialog (version compatibility) to base's AlertDialogFragment, styled like the rest of the app's
     * "Got it" dialogs. After confirmation [onDismiss] clears the state, and `closesPage` ones then close the page.
     *
     * Collect with `STARTED` rather than the module's usual `CREATED`: calling `show` after onSaveInstanceState throws
     * IllegalStateException. On recreation FragmentManager restores the shown one itself; if found by tag a second one is not shown.
     */
    protected fun bindCallDialog(dialog: StateFlow<CallDialog?>, onDismiss: () -> Unit) {
        supportFragmentManager.setFragmentResultListener(CALL_DIALOG_REQUEST_KEY, this) { _, _ ->
            val closesPage = dialog.value?.closesPage == true
            onDismiss()
            if (closesPage) finish()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                dialog.collect { shown ->
                    if (shown == null) return@collect
                    if (supportFragmentManager.findFragmentByTag(CALL_DIALOG_TAG) != null) return@collect
                    AlertDialogFragment.newInstance(
                        titleRes = shown.titleRes,
                        contentStr = shown.message,
                        negativeRes = null,
                        positiveRes = R.string.universal_i_got_it_button,
                        requestKey = CALL_DIALOG_REQUEST_KEY,
                    ).show(supportFragmentManager, CALL_DIALOG_TAG)
                }
            }
        }
    }

    protected fun setRingingVolumeControl(ringing: Boolean) {
        volumeControlStream = if (ringing) {
            AudioManager.STREAM_RING
        } else {
            AudioManager.USE_DEFAULT_STREAM_TYPE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLightSystemBars()
        showOverLockScreen()
        ContextCompat.registerReceiver(
            this,
            hangUpReceiver,
            IntentFilter(ACTION_HANG_UP),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        updatePipParams { setActions(listOf(hangUpAction())) }
        // Back is not hang-up: the call continues and shrinks into PiP. Swiping the PiP window away is the "hang up/leave" intent.
        // If PiP cannot be entered (unsupported device, system refused), fall back to default behavior; otherwise back becomes a dead key.
        onBackPressedDispatcher.addCallback(this) {
            if (!closeOnBack && enterPip()) return@addCallback
            isEnabled = false
            onBackPressedDispatcher.onBackPressed()
        }
        setPipAutoEnterEnabled(true)
        warnOnPoorNetwork()
    }

    /**
     * Whether to show the "peer's network is poor" hint. The local hint is unaffected and shown in every scenario.
     *
     * Disabled for group calls (see [GroupCallActivity]): users cannot fix a peer's network, and with many people it floods with per-person callouts.
     */
    protected open val warnsPeerNetwork: Boolean get() = true

    /**
     * Show a hint once when network quality drops (SFU rates this device's connection Poor, or the connection is reconnecting; losing local network is detected this way).
     * It **only drives the hint**: no leave, no rejoin, no token re-signing; recovery is left to the SDK.
     *
     * Lives in the base class: both call pages want the same hint, and media state is a process-wide singleton anyway; writing it twice would only diverge.
     *
     * **Local beats peer**: when both degrade only the local hint is shown. The user can act on their own network (switch Wi-Fi, move
     * somewhere else) but can do nothing about the peer's; showing both would only dilute the actionable one.
     *
     * State is first collapsed into [PoorNetwork] and then deduplicated, rather than deduplicating each boolean: while the local network stays poor,
     * however the peer changes the hint is still the local one, and only after collapsing can `distinctUntilChanged` block such repeats.
     *
     * **The peer hint is only for 1:1** (`warnsPeerNetwork`): in groups users cannot fix peers' networks, and per-person callouts only flood.
     * Evaluation still goes per pubkey, without a "N people have poor network" summary: SFU quality ratings arrive per person, and poor peers
     * are added one by one.
     *
     * `distinctUntilChanged` only blocks re-emissions of `state` caused by participant/device changes;
     * there is no time interval, so a new round of poor network from the SDK is hinted immediately.
     */
    private fun warnOnPoorNetwork() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                // People already called out in this round. **Not "who is poor now"** (that is state's job); it only keeps
                // from repeating while the same person stays poor, and becoming poor again after recovering counts as a new round.
                var announced = emptySet<String>()
                CallRuntime.mediaGateway.state
                    .map { state ->
                        if (state.isNetworkPoor) {
                            PoorNetwork.Self
                        } else {
                            // People with a null `userPubkey` are dropped: at worst one hint is missed, never misattributed to someone else
                            PoorNetwork.Remotes(
                                if (warnsPeerNetwork) {
                                    state.poorRemotes.mapNotNullTo(mutableSetOf()) { it.userPubkey }
                                } else {
                                    emptySet()
                                },
                            )
                        }
                    }
                    .distinctUntilChanged()
                    .collect { poor ->
                        when (poor) {
                            PoorNetwork.Self -> {
                                moduleLog.i("[ui] poor network, warning the user side=self")
                                Toaster.show(R.string.call_network_self_poor_tip)
                            }

                            is PoorNetwork.Remotes -> {
                                // Recovered people drop out of "called out"; becoming poor again is a new round
                                val newcomers = poor.pubkeys - announced
                                announced = poor.pubkeys
                                // Only 1:1 reaches here, so the set holds at most one person and needs no queueing against overwrites
                                newcomers.forEach {
                                    moduleLog.i("[ui] poor network, warning the user side=peer")
                                    Toaster.show(R.string.call_network_peer_poor_tip)
                                }
                            }
                        }
                    }
            }
        }
    }

    /**
     * Proximity wake lock for turning off the screen near the ear. null when the device does not support it; callers need no branching.
     *
     * This is the system lock that "turns the screen off near the sensor and on when away": reading the sensor yourself and calling addFlags cannot turn off the backlight
     * or block touches.
     */
    private val proximityLock: PowerManager.WakeLock? by lazy {
        getSystemService<PowerManager>()
            ?.takeIf { it.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) }
            ?.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, PROXIMITY_LOCK_TAG)
    }

    /**
     * Screen off near the ear: in a connected voice call (no video locally or from any remote) with output on the earpiece; the same for 1:1 and groups.
     *
     * On speaker/headphones/Bluetooth nobody puts their face against the phone, and with video on either side a black screen would hide the call, so it stays off.
     * In PiP the user is using another app and a hand over the sensor would turn off the screen, so it stays off too.
     */
    @Composable
    protected fun ProximityScreenOffEffect(media: CallMediaState) {
        val nearEar = !isInPipMode &&
            media.remotes.isNotEmpty() &&
            !media.isCameraEnabled &&
            media.remotes.none { it.videoTrack != null } &&
            media.activeAudioDeviceId == AudioDeviceId.EARPIECE
        DisposableEffect(nearEar) {
            setProximityScreenOff(nearEar)
            onDispose { setProximityScreenOff(false) }
        }
    }

    /** Idempotent toggle: on only for "voice + earpiece"; remember to turn it off when leaving that state or when the page is destroyed. */
    // Calls have no time limit, and a timeout would turn the screen on mid-call; release is covered by state flips and onDestroy
    @SuppressLint("WakelockTimeout")
    private fun setProximityScreenOff(enabled: Boolean) {
        val lock = proximityLock ?: return
        when {
            enabled && !lock.isHeld -> lock.acquire()
            !enabled && lock.isHeld -> lock.release()
        }
    }

    override fun onDestroy() {
        setProximityScreenOff(false)
        // ponytail: do not hang up here. Page destruction does not mean the user wants to end the call (configuration changes and system reclaim both reach here);
        // hang-up is dispatched only on explicit user intent (hangUpAndFinish).
        unregisterReceiver(hangUpReceiver)
        super.onDestroy()
    }

    /**
     * Pressing a volume key mutes the incoming ring, consistent with the system Phone app.
     *
     * **Only ACTION_UP counts**: while ringing, PhoneWindowManager swallows VOLUME ACTION_DOWN and calls
     * `TelecomManager.silenceRinger()` (a no-op for self-managed calls), while UP is still dispatched to the foreground window;
     * that is the only chance the app gets to see this key press. Since DOWN was swallowed the volume would not have changed anyway, so consuming UP
     * does not cost the user a volume step.
     *
     * Not covered: when the incoming call only shows a notification banner and this page is not up, the key goes to another app. Then the user
     * is looking at the screen and the banner has its own decline action, so no MediaSession is added for it.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isVolumeKey = event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        if (event.action == KeyEvent.ACTION_UP && isVolumeKey && CallRuntime.telecom.silenceRinger()) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    /** Video should fill the screen; each screen consumes insets itself. */
    @Composable
    override fun safeAreaInsets(): WindowInsets = WindowInsets(0, 0, 0, 0)

    @Composable
    override fun backgroundColor(): Color = Color.Black

    override fun enableDismissKeyboardOnTap(): Boolean = false

    @Composable
    override fun ColumnScope.RenderContent() = CallScreen()

    /** The subclass's screen. Switching screens is a state transition, not navigation: no back stack, and back must not return to the incoming screen. */
    @Composable
    protected abstract fun CallScreen()

    /**
     * Receives position changes of the video area: PiP enter/exit transitions align with it.
     * Subclasses attach it to the root Modifier of their screen.
     */
    protected fun Modifier.trackPipSource(): Modifier = fillMaxSize().onGloballyPositioned {
        updatePipSourceRectHint(it.boundsInWindow().toAndroidRect())
    }

    /**
     * Visible on the lock screen, turns the screen on and requests unlock. The manifest's `showWhenLocked` / `turnScreenOn` are only a fallback;
     * these runtime calls are authoritative.
     *
     * `requestDismissKeyguard` only works on devices without a secure lock (swipe to open); with PIN / pattern / fingerprint
     * the system shows the unlock UI, and the user can still answer and hang up on the lock screen without unlocking. The call UI itself is
     * kept visible by `setShowWhenLocked` and does not depend on the unlock result, so no KeyguardDismissCallback is needed.
     *
     * **So it is only called when "locked and without a secure lock"**: `requestDismissKeyguard` creates an
     * `IKeyguardDismissCallback` binder stub in the framework that holds this Activity, and the stub is only released after a system-side GC,
     * keeping the Activity alive after destruction (a heap dump showed a 1.7MB leak). Calling it when not locked has no effect
     * but pays the same cost.
     */
    @Suppress("DEPRECATION") // API 26 only supports window flags; remove once minSdk is raised to 27
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        val keyguard = getSystemService<KeyguardManager>() ?: return
        if (keyguard.isKeyguardLocked && !keyguard.isKeyguardSecure) {
            keyguard.requestDismissKeyguard(this, null)
        }
    }

    /**
     * Called when the video area's position in the window changes (Compose `onGloballyPositioned` gives `boundsInWindow()`).
     * PiP enter/exit transitions align with it; without it they scale from the full screen with an obvious jump.
     */
    fun updatePipSourceRectHint(bounds: Rect) = updatePipParams {
        setSourceRectHint(bounds)
        // At onCreate the decorView has not been measured, so the aspect ratio is only a fallback; fill in the real ratio here
        setAspectRatio(pipAspectRatio())
    }

    /**
     * Enabled during a call (not ringing): when the user goes home / switches apps, PiP is entered automatically without tapping the PiP button.
     *
     * API 31+ leaves it to the system (`setAutoEnterEnabled`), with smooth transitions and no missed triggers; below that
     * `onUserLeaveHint` is the fallback, which is not guaranteed under gesture navigation, so it is best effort.
     * Auto-enter uses the **already stored** params, so the aspect ratio must be written in here too.
     */
    fun setPipAutoEnterEnabled(enabled: Boolean) {
        autoEnterPip = enabled
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            updatePipParams {
                setAspectRatio(pipAspectRatio())
                setAutoEnterEnabled(enabled)
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (autoEnterPip && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) enterPip()
    }

    private fun hangUpAction() = RemoteAction(
        Icon.createWithResource(
            this,
            io.mosavi.android.resource.R.drawable.ic_call_pip_action_hang_up,
        ),
        getString(io.mosavi.android.base.R.string.system_popup_reject),
        getString(io.mosavi.android.base.R.string.system_popup_reject),
        PendingIntent.getBroadcast(
            this,
            0,
            Intent(ACTION_HANG_UP).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
    )

    /** Entry for the PiP button and back key; returns whether PiP was actually entered. */
    fun enterPip(): Boolean {
        if (!supportsPip || isInPipMode) return false
        return runCatching {
            pipParams.setAspectRatio(pipAspectRatio())
            enterPictureInPictureMode(pipParams.build())
        }.onFailure { moduleLog.e("[ui] enterPip failed", it) }.getOrDefault(false)
    }

    private fun updatePipParams(block: PictureInPictureParams.Builder.() -> Unit) {
        if (!supportsPip) return
        pipParams.block()
        runCatching { setPictureInPictureParams(pipParams.build()) }
            .onFailure { moduleLog.e("[ui] updatePipParams failed", it) }
    }

    /** The system only accepts aspect ratios within MIN_PIP_RATIO..MAX_PIP_RATIO and throws otherwise; fall back to portrait 9:16. */
    private fun pipAspectRatio(): Rational {
        val content = window.decorView
        if (content.width <= 0 || content.height <= 0) return PORTRAIT_PIP_RATIO
        val ratio = Rational(content.width, content.height)
        return if (ratio.toFloat() in MIN_PIP_RATIO..MAX_PIP_RATIO) ratio else PORTRAIT_PIP_RATIO
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode
        // If the lifecycle is still CREATED when PiP exits, the user tapped the PiP window's close button;
        // this is a "hang up / leave" intent, not a normal destruction. That lifecycle state is the criterion: tapping the PiP window itself
        // to return to full screen is already STARTED/RESUMED and never enters this branch, so "back to full screen" is not mistaken for hang-up.
        if (!isInPictureInPictureMode && lifecycle.currentState == Lifecycle.State.CREATED) {
            moduleLog.i("[ui] user closed the pip window")
            // Same path as the PiP hang-up button: the command goes to the coordinator via CallCommandHost ("I leave" for groups);
            // the page does no cleanup itself
            hangUpAndFinish()
        }
    }

    /**
     * When leaving PiP the system restores the status bar appearance to the theme default, and does so
     * **after** `onPictureInPictureModeChanged`, so changes made there get overwritten;
     * the window regains focus after the restore completes, so applying it here sticks.
     */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyLightSystemBars()
    }

    /**
     * Call pages always have a dark background, so status bar icons/text are forced light regardless of the system theme
     * (`enableEdgeToEdge()` in `BaseRootActivity` follows the theme by default, which gives invisible dark text in light mode).
     */
    private fun applyLightSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = false
    }

    protected fun androidx.compose.ui.geometry.Rect.toAndroidRect() = Rect(
        left.roundToInt(),
        top.roundToInt(),
        right.roundToInt(),
        bottom.roundToInt(),
    )

    protected companion object {
        const val ACTION_HANG_UP = "io.mosavi.android.call.HANG_UP"
        const val MIN_PIP_RATIO = 0.4184f
        const val MAX_PIP_RATIO = 2.39f
        val PORTRAIT_PIP_RATIO: Rational = Rational(9, 16)

        /** Tag for the proximity wake lock, used only for system-side attribution. */
        private const val PROXIMITY_LOCK_TAG = "moss:call-proximity"

        private const val CALL_DIALOG_TAG = "call_dialog"
        private const val CALL_DIALOG_REQUEST_KEY = "call_dialog_request_key"
    }
}

/** What the network hint is about. Local and remote are **mutually exclusive**: when local is poor remote is not considered, see `warnOnPoorNetwork`. */
private sealed interface PoorNetwork {

    /** Local network is poor. */
    data object Self : PoorNetwork

    /** Local is fine; these remotes report being poor (pubkeys). An empty set means all are fine. */
    data class Remotes(val pubkeys: Set<String>) : PoorNetwork
}
