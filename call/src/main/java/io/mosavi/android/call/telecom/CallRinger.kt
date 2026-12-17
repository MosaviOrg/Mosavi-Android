package io.mosavi.android.call.telecom

import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.mosavi.android.call.R
import io.mosavi.android.call.media.AudioDeviceId
import io.mosavi.android.call.moduleLog

/**
 * Ringtone and vibration.
 *
 * The two sounds use **different streams**, because their volume and routing are inherently different:
 * - Incoming ringtone -> `USAGE_NOTIFICATION_RINGTONE` (`STREAM_RING`), following the system ringer volume and ringer mode;
 *   only when it should use the earpiece (a foreground non-video incoming call, or the user's pick) does it play with the call usage; see usesVoiceStream;
 * - Caller ringback -> `USAGE_VOICE_COMMUNICATION` (`STREAM_VOICE_CALL`), following call volume and call routing.
 *
 * The streams differ, but **whether to make sound always follows ringer mode**: silent/vibrate mode, or this stream's volume at 0, both mean
 * "the user does not want to hear it", so nothing plays. Incoming calls then fall back to vibration only, rather than being missed entirely;
 * the caller has no vibration fallback: vibration is a way to notice an incoming call, and the caller is already looking at the screen.
 *
 * Legacy used media3 ExoPlayer; this only loops a local mp3, so `MediaPlayer` is enough without adding a dependency.
 */
class CallRinger(private val context: Context) {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    /** To be heard over playing music, the ringtone has to take focus first (Stream does not handle focus during ringing; see [CallAudioFocus]). */
    private val audioFocus = CallAudioFocus(context, CallAudioFocus.Kind.RINGTONE)

    /**
     * Whether the current player's incoming ringtone plays with the **call usage** (the earpiece tier); null when not playing.
     * The usage is fixed before prepare, so switching tiers requires a new player; this decides whether to swap.
     */
    private var playerOnVoiceStream: Boolean? = null

    /** Where the player still preparing asynchronously after a tier switch should resume from; null when already playing or not playing. */
    private var pendingStartMs: Int? = null

    /** Current audio output device, values in [AudioDeviceId]; follows Telecom endpoint changes. */
    @Volatile
    private var preferredDeviceId: String? = null

    /**
     * The output the user picked on **this call's incoming screen**, values in [AudioDeviceId]; null if never picked.
     *
     * Tracked separately from preferredDeviceId because the two differ in trustworthiness: that one mixes in automatic Telecom endpoint changes
     * (always earpiece while the call is unanswered; see ringerOutputDevice), and following it would drag the user's speaker choice back to the earpiece.
     * Serves only this call; cleared on stop.
     */
    @Volatile
    private var userPickedDeviceId: String? = null

    /** Whether the incoming ringtone or the ringback is playing; null when not playing. Rechecked against it when ringer mode changes. */
    @Volatile
    private var playingIncoming: Boolean? = null

    /**
     * Whether this incoming ringtone switches between earpiece/speaker as the app moves between foreground and background. **True only for non-video incoming calls**:
     * video is held up to watch the screen, so that tier always uses the speaker. Ringback never enters this tier.
     */
    @Volatile
    private var followsForeground = false

    /** Whether the app is in the foreground. Like ringer mode, an external condition that "can change during playback"; see foregroundObserver. */
    @Volatile
    private var appInForeground = false

    /**
     * Foreground/background can change **during** playback: when a call comes in with the app in the background, only the speaker gets attention; once the user opens the incoming screen
     * it should move back to the earpiece, since they are now looking at the screen. Same kind of signal as ringer mode changes, handled symmetrically.
     *
     * Only applies to the followsForeground tier; with headphones or Bluetooth connected it always follows the peripheral, regardless of foreground state.
     */
    private val foregroundObserver = object : DefaultLifecycleObserver {
        override fun onStart(owner: LifecycleOwner) = onForegroundChanged(true)
        override fun onStop(owner: LifecycleOwner) = onForegroundChanged(false)
    }

    /**
     * Ringer mode may also change **during** playback: if the user flips the phone to silent mid-dial, the ringtone must not keep ringing.
     * Checking only once at start is not enough.
     *
     * The system broadcast must be registered with `RECEIVER_EXPORTED`; `NOT_EXPORTED` does not receive it. It is a protected broadcast
     * that only the system can send, so there is no risk of external spoofing.
     */
    private val ringerModeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onRingerModeChanged()
    }

    /**
     * @param followsForeground True only for non-video **incoming** calls: without peripherals the ringtone switches between
     *   earpiece/speaker with app foreground state (see foregroundObserver). Video incoming calls are still routed by the system via `STREAM_RING`.
     */
    @Synchronized
    fun start(incoming: Boolean, followsForeground: Boolean = false) {
        if (playingIncoming != null) return
        playingIncoming = incoming
        this.followsForeground = incoming && followsForeground
        // The subscription posts back to the main thread asynchronously, so read once synchronously here: otherwise a call arriving with the app already in the foreground would briefly play on speaker
        // before switching to the earpiece, which the user hears as "one ring, then it moved"
        appInForeground = currentForeground()
        registerRingerModeReceiver()
        if (this.followsForeground) registerForegroundObserver()
        val audible = audible(incoming)
        if (audible) {
            // Ringback does not take focus: the call focus is already held by the media FGS, and requesting again would only interrupt each other
            if (incoming) audioFocus.request()
            play(incoming)
        } else {
            moduleLog.i("[telecom] ringer muted (incoming=$incoming), falling back to vibration only")
        }
        // Incoming calls vibrate even when silent: it is the only way for the user to notice a call when volume is 0
        if (incoming) vibrate()
    }

    @Synchronized
    fun stop() {
        playingIncoming = null
        followsForeground = false
        userPickedDeviceId = null
        unregisterRingerModeReceiver()
        unregisterForegroundObserver()
        stopPlayer()
        cancelVibration()
    }

    /**
     * App foreground state changed: only switch outputs while a non-video incoming call is ringing; otherwise do nothing.
     *
     * Unlike the ringer mode one, this is **bidirectional**: foreground switches to earpiece, back to background switches to speaker again. Switching tiers needs a new player
     * (see applyPreferredDevice), but playback resumes from the same position, so it just sounds like a change of output.
     *
     * Once the user has picked an output on the incoming screen, no more automatic switching: that is an explicit action and overrides the inference here
     * (see [ringerOutputDevice]). Return early here to skip a write that would not change anything.
     */
    @Synchronized
    private fun onForegroundChanged(inForeground: Boolean) {
        if (appInForeground == inForeground) return
        appInForeground = inForeground
        if (playingIncoming != true || !followsForeground) return
        if (userPickedDeviceId != null) return
        moduleLog.i("[telecom] ringer follows app foreground=$inForeground")
        applyPreferredDevice()
    }

    /**
     * User presses a volume key while an incoming call is ringing: silence this incoming call, matching the system Phone app.
     *
     * The ringtone of a self-managed call is played by us; the system's `silenceRinger()` cannot stop it and offers no callback
     * (for transactional calls Telecom only logs
     * "silence() request on a call without a connection service"), so we have to handle the keys ourselves.
     *
     * **Callers must only call this on ACTION_UP**: ACTION_DOWN is swallowed in PhoneWindowManager's ringing branch
     * (`result &= ~ACTION_PASS_TO_USER`) and never reaches the app; UP is not in that branch and is dispatched normally.
     *
     * Consistent with ringer mode changes, **one-way only**: once silenced, this call does not ring again. An incoming call that only vibrates without sound also counts:
     * playingIncoming is set in that case too, and the key press must stop the vibration as well.
     *
     * @return true if this key press was consumed as silencing; false if no incoming call is ringing, handing it back to the system for volume.
     */
    @Synchronized
    fun silenceIncoming(): Boolean {
        if (playingIncoming != true) return false
        moduleLog.i("[telecom] ringer silenced by volume key")
        stop()
        return true
    }

    /**
     * Ringer mode changed during playback: if sound is no longer allowed, silence it.
     *
     * **One-way only** (can ring -> cannot ring). The reverse does not restart ringing: by the time the user switches silent back off, the call has most likely connected or
     * ended, and maintaining "interrupted mid-ring" state for that short window is not worth the complexity.
     */
    @Synchronized
    private fun onRingerModeChanged() {
        val incoming = playingIncoming ?: return
        if (audible(incoming)) return
        moduleLog.i("[telecom] ringer mode changed (incoming=$incoming), silencing")
        stopPlayer()
        // Silent mode should not even vibrate; in vibrate mode keep the incoming vibration, the only way the user can still notice the call
        val audio = context.getSystemService<AudioManager>()
        if (audio?.ringerMode == AudioManager.RINGER_MODE_SILENT) cancelVibration()
    }

    private fun audible(incoming: Boolean) = if (incoming) canPlayRingtone() else canPlayRingback()

    private fun stopPlayer() {
        releasePlayer()
        audioFocus.abandon()
    }

    /** Releases the player only, without touching focus: when switching tiers the ringtone resumes immediately, so focus must stay held. */
    private fun releasePlayer() {
        runCatching {
            player?.stop()
            player?.release()
        }.onFailure { moduleLog.e("[telecom] ringer stop failed: ${it.message}") }
        player = null
        playerOnVoiceStream = null
        pendingStartMs = null
    }

    private fun cancelVibration() {
        vibrator?.cancel()
        vibrator = null
    }

    private fun registerRingerModeReceiver() {
        runCatching {
            ContextCompat.registerReceiver(
                context,
                ringerModeReceiver,
                IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
                ContextCompat.RECEIVER_EXPORTED,
            )
        }.onFailure { moduleLog.e("[telecom] register ringer mode receiver failed: ${it.message}") }
    }

    private fun unregisterRingerModeReceiver() {
        // Unregistering without having registered throws, and repeated stop is normal (the hang-up path has several cleanup points)
        runCatching { context.unregisterReceiver(ringerModeReceiver) }
    }

    private fun registerForegroundObserver() = onMainThread {
        runCatching { ProcessLifecycleOwner.get().lifecycle.addObserver(foregroundObserver) }
            .onFailure { moduleLog.e("[telecom] observe app foreground failed: ${it.message}") }
    }

    private fun unregisterForegroundObserver() = onMainThread {
        // Safe to remove even if never registered; repeated stop is normal
        runCatching { ProcessLifecycleOwner.get().lifecycle.removeObserver(foregroundObserver) }
    }

    /** Lifecycle observers must be added/removed on the main thread, while start / stop run on the coordinator's `Dispatchers.Default`. */
    private fun onMainThread(block: () -> Unit) =
        ContextCompat.getMainExecutor(context).execute(block)

    /** Whether currently in the foreground. A read-only state not bound to the main thread; the first event replayed by the subscription matches it. */
    private fun currentForeground(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    /**
     * Follows the current audio output device (earpiece / speaker / Bluetooth / wired); which tier it follows is decided by ringerDevice.
     *
     * Endpoint switches during playback must also be followed: when switching from earpiece to Bluetooth mid-call, the ringback must not stay on the earpiece.
     * `setPreferredDevice` is API 28+; on lower versions routing is left to the system by stream type.
     */
    @Synchronized
    fun setPreferredDevice(deviceId: String?) {
        preferredDeviceId = deviceId
        applyPreferredDevice()
    }

    /**
     * The output the user picked on the incoming screen/system call UI, **overriding automatic inference from peripherals and foreground state** (see ringerOutputDevice).
     *
     * Must be a separate entry from setPreferredDevice: that one carries both the user's choice and automatic Telecom endpoint
     * emissions, and mixed together "the user wants speaker" cannot be told from "the endpoint defaulted to earpiece"; while unanswered the latter is always earpiece,
     * which is exactly why switching to speaker on the incoming screen seemed to do nothing.
     *
     * Only meaningful for the **incoming ringtone**; ringback follows the endpoint entirely and never enters this tier.
     */
    @Synchronized
    fun setUserPreferredDevice(deviceId: String) {
        if (playingIncoming != true) return
        moduleLog.i("[telecom] ringer output picked by user: $deviceId")
        userPickedDeviceId = deviceId
        applyPreferredDevice()
    }

    /**
     * Applies the output to use to the currently playing player. Shared by endpoint changes, foreground changes and user picks; the only rule is
     * ringerOutputDevice. No-op when not playing (silent, vibrate only).
     *
     * The earpiece tier for incoming calls uses a different usage from other tiers (see usesVoiceStream), so crossing tiers swaps the player and resumes from the same position;
     * within a tier it only changes `preferredDevice` (speaker / peripheral), which does not exist below API 28, where routing is left to the system.
     */
    private fun applyPreferredDevice() {
        val incoming = playingIncoming ?: return
        val current = player ?: return
        val onVoiceStream = usesVoiceStream(incoming)
        if (onVoiceStream != playerOnVoiceStream) {
            // A player still preparing asynchronously cannot report progress, so keep the position it was going to resume from
            val position = pendingStartMs ?: runCatching { current.currentPosition }.getOrDefault(0)
            moduleLog.i("[telecom] ringer switch voiceStream=$onVoiceStream at ${position}ms")
            releasePlayer()
            switchTo(incoming, onVoiceStream, position)
            return
        }
        // Still preparing: the output is written by the rules in effect when playback starts, so writing it here would be lost
        if (pendingStartMs != null) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching { current.preferredDevice = preferredOutput(incoming) }
            .onFailure { moduleLog.e("[telecom] ringer setPreferredDevice failed: ${it.message}") }
    }

    /**
     * When the incoming ringtone should use the earpiece, play with the **call usage** (`USAGE_VOICE_COMMUNICATION`) instead of pointing a ringtone-usage
     * player at the earpiece.
     *
     * The latter is explicit routing, which older audio policies only re-evaluate at a few moments: on Sony Android 10 it is only adopted when Telecom switches to
     * MODE_RINGTONE or another sound on the same output stops. Set later than the mode switch (inevitable on cold start when the screen is slow to appear)
     * and the whole call stays on speaker; each assignment also makes MediaPlayer rebuild the AudioTrack, possibly replaying from the start. The call usage is
     * routed to the earpiece by policy itself (or to a connected peripheral), independent of timing. The cost is volume follows call volume, which suits holding it to the ear.
     */
    private fun usesVoiceStream(incoming: Boolean) =
        incoming && currentTarget(incoming) == AudioDeviceId.EARPIECE

    /** The explicit output written to the player. The call usage tier is left to policy routing and is not set. */
    private fun preferredOutput(incoming: Boolean): AudioDeviceInfo? =
        if (usesVoiceStream(incoming)) null else outputDevice(currentTarget(incoming))

    /** The output to use; the only rule is [ringerOutputDevice], shared by initial playback and changes during playback. */
    private fun currentTarget(incoming: Boolean): String? = ringerOutputDevice(
        incoming = incoming,
        userPickedDeviceId = userPickedDeviceId,
        deviceId = preferredDeviceId,
        followsForeground = followsForeground,
        appInForeground = appInForeground,
    )

    /**
     * Initial playback. Synchronous prepare is fine: start runs on the coordinator's `Dispatchers.Default`, off the main thread;
     * on cold start the main thread is busy, so an async prepare callback queued on it would make the ringtone start later.
     */
    private fun play(incoming: Boolean) {
        runCatching {
            val onVoiceStream = usesVoiceStream(incoming)
            val mediaPlayer = newPlayer(incoming, onVoiceStream)
            player = mediaPlayer
            playerOnVoiceStream = onVoiceStream
            mediaPlayer.prepare()
            startPrepared(mediaPlayer, incoming)
        }.onFailure {
            moduleLog.e("[telecom] ringer start failed: ${it.message}")
            stop()
        }
    }

    /**
     * Playback after a tier switch, with **async prepare**: switches are triggered by foreground/endpoint changes, mostly on the main thread right as the incoming screen pops up;
     * a synchronous prepare would freeze the screen while holding the lock, making start / stop wait too. The cost is a few tens of milliseconds of silence when switching.
     *
     * On failure only this player is released, without going through stop: vibration and the ringer mode listener stay, so the user can at least notice the call by vibration.
     */
    private fun switchTo(incoming: Boolean, onVoiceStream: Boolean, startAtMs: Int) {
        runCatching {
            val mediaPlayer = newPlayer(incoming, onVoiceStream)
            player = mediaPlayer
            playerOnVoiceStream = onVoiceStream
            pendingStartMs = startAtMs
            mediaPlayer.setOnPreparedListener { onSwitchPrepared(it, incoming, startAtMs) }
            mediaPlayer.setOnErrorListener { failed, what, extra ->
                onSwitchFailed(failed, "what=$what extra=$extra")
                true
            }
            mediaPlayer.prepareAsync()
        }.onFailure {
            moduleLog.e("[telecom] ringer switch failed: ${it.message}")
            releasePlayer()
        }
    }

    /** A player released by stop or the next tier switch will not call back again; the comparison is only a safeguard. */
    @Synchronized
    private fun onSwitchPrepared(mediaPlayer: MediaPlayer, incoming: Boolean, startAtMs: Int) {
        if (mediaPlayer !== player) return
        pendingStartMs = null
        runCatching {
            if (startAtMs > 0) mediaPlayer.seekTo(startAtMs)
            startPrepared(mediaPlayer, incoming)
        }.onFailure {
            moduleLog.e("[telecom] ringer switch start failed: ${it.message}")
            releasePlayer()
        }
    }

    @Synchronized
    private fun onSwitchFailed(mediaPlayer: MediaPlayer, reason: String) {
        if (mediaPlayer !== player) return
        moduleLog.e("[telecom] ringer switch prepare failed: $reason")
        releasePlayer()
    }

    private fun newPlayer(incoming: Boolean, onVoiceStream: Boolean) = MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(
                    if (incoming && !onVoiceStream) {
                        AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                    } else {
                        AudioAttributes.USAGE_VOICE_COMMUNICATION
                    },
                )
                .build(),
        )
        val uri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(context.packageName)
            .path(R.raw.ringtone_incoming.toString())
            .build()
        setDataSource(context, uri)
        isLooping = true
    }

    private fun startPrepared(mediaPlayer: MediaPlayer, incoming: Boolean) {
        // **Must come after prepare**: before that MediaPlayer has no AudioTrack internally, so this setting
        // is lost and playback starts on the system default route (speaker), only actually switching on the setPreferredDevice
        // triggered by the first Telecom endpoint emission, which sounds exactly like "briefly on speaker, then into the earpiece".
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            mediaPlayer.preferredDevice = preferredOutput(incoming)
        }
        mediaPlayer.start()
    }

    /** Silent / vibrate mode, or ringer volume at 0: vibrate only, no sound. */
    private fun canPlayRingtone(): Boolean {
        val audio = context.getSystemService<AudioManager>() ?: return true
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        // Some ROMs set ringer volume to 0 while ringerMode is still NORMAL
        return audio.getStreamVolume(AudioManager.STREAM_RING) > 0
    }

    /**
     * Silent / vibrate mode, or call volume at 0: no sound, and the user's volume is never changed.
     *
     * Consistent with the incoming ringtone. In the system Phone app ringback is carrier call audio that silent mode does not affect,
     * but ours is a locally played stream: setting silent means the user does not want it to sound, so we follow that rather than the platform convention.
     */
    private fun canPlayRingback(): Boolean {
        val audio = context.getSystemService<AudioManager>() ?: return true
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        return audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL) > 0
    }

    private fun outputDevice(deviceId: String?): AudioDeviceInfo? {
        val types = when (deviceId) {
            AudioDeviceId.SPEAKERPHONE -> intArrayOf(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
            AudioDeviceId.EARPIECE -> intArrayOf(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
            AudioDeviceId.BLUETOOTH -> intArrayOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
            )

            AudioDeviceId.WIRED -> intArrayOf(
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
            )

            else -> return null
        }
        return context.getSystemService<AudioManager>()
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.type in types }
    }

    private fun vibrate() {
        runCatching {
            val audio = context.getSystemService<AudioManager>()
            // Silent mode should not even vibrate
            if (audio?.ringerMode == AudioManager.RINGER_MODE_SILENT) return
            vibrator = context.getSystemService<Vibrator>()
            val effect = VibrationEffect.createWaveform(VIBRATION_PATTERN, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator?.vibrate(
                    effect,
                    VibrationAttributes.Builder().setUsage(VibrationAttributes.USAGE_RINGTONE).build(),
                )
            } else {
                // Must set the ringtone usage: without it Android 10 and others drop the vibration with "process is background, usage = USAGE_UNKNOWN",
                // and the app is usually in the background exactly when the incoming vibration starts
                @Suppress("DEPRECATION")
                vibrator?.vibrate(
                    effect,
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build(),
                )
            }
        }.onFailure { moduleLog.e("[telecom] vibrate failed: ${it.message}") }
    }
}

private val VIBRATION_PATTERN = longArrayOf(0, 300, 500)

/**
 * Which output the ringtone should play from, returning [AudioDeviceId]; null hands routing back to the system via `STREAM_RING` (i.e. speaker).
 *
 * Priority from high to low:
 * 1. **The user's pick on the incoming screen** ([userPickedDeviceId]): an explicit action overrides every inference below, including peripherals;
 *    someone with headphones plugged in who switches to speaker really wants the speaker.
 * 2. **Peripherals** (Bluetooth / wired): use them whenever connected, without the user having to care.
 * 3. **Local foreground state** ([followsForeground], true only for non-video incoming calls): the speaker only gets attention while the app is
 *    in the background; once the incoming screen is in front of the user, the speaker is just loud.
 *
 * **Incoming calls do not follow Telecom's earpiece/speaker endpoint**: that endpoint describes "where call audio goes after connecting", and before answering
 * it is always earpiece; following it makes the ringtone start on the speaker and move into the earpiece a few hundred ms later, which sounds like "one ring, then gone". So
 * in the incoming tier [deviceId] is only treated as a peripheral signal, and any earpiece/speaker it carries is ignored; the user's choice comes in via
 * [userPickedDeviceId], and the two must not be conflated.
 *
 * Ringback ([incoming] is false) has no tiers and follows the Telecom endpoint entirely: the call is established by then, so the endpoint is the real output.
 */
internal fun ringerOutputDevice(
    incoming: Boolean,
    userPickedDeviceId: String?,
    deviceId: String?,
    followsForeground: Boolean,
    appInForeground: Boolean,
): String? = when {
    !incoming -> deviceId
    userPickedDeviceId != null -> userPickedDeviceId
    deviceId == AudioDeviceId.BLUETOOTH || deviceId == AudioDeviceId.WIRED -> deviceId
    followsForeground && appInForeground -> AudioDeviceId.EARPIECE
    else -> null
}
