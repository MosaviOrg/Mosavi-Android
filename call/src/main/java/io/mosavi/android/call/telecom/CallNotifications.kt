package io.mosavi.android.call.telecom

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.net.toUri
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.AppStateManager
import io.mosavi.android.call.R
import io.mosavi.android.call.bootstrap.CallActionReceiver
import io.mosavi.android.call.callLog
import io.mosavi.android.call.moduleLog
import io.mosavi.android.call.presentation.GroupCallActivity
import io.mosavi.android.call.presentation.OneToOneCallActivity
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import java.util.concurrent.atomic.AtomicBoolean
import io.mosavi.android.resource.R as ResourceR
import io.mosavi.android.sdk.nostr.model.CallType as RouteCallType

/**
 * CallStyle incoming/ongoing call notification. For self-managed calls the app draws its own incoming call UI;
 * Telecom does not draw it, so this notification is the baseline for incoming call visibility: **it is kept even when Telecom registration succeeds**.
 */
class CallNotifications(private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    /** The most recently presented call, reused by the foreground service for the same notification (only one persistent notification during a call). */
    @Volatile
    private var lastCall: TelecomCallInfo? = null

    /** callId for which the call screen was already launched; see the dedup in launchCallScreen. */
    @Volatile
    private var launchedCallId: String? = null

    /** Whether lastCall is currently shown in the "ongoing" style. Relaunching the call screen only makes sense while ringing; see retryLaunchIfRinging. */
    @Volatile
    private var lastOngoing = false

    /** When this incoming call started ringing (elapsedRealtime); see the ringing window limit in retryLaunchIfRinging. */
    @Volatile
    private var ringingSinceElapsed = 0L

    /**
     * On Android 13+ without `POST_NOTIFICATIONS`, `notify()` is silently dropped,
     * leaving no incoming call UI in the background/on the lock screen, so this must surface as an observable degradation.
     */
    fun canPost(): Boolean = manager.areNotificationsEnabled()

    /** Registers channels on app start: call channels in system settings should not wait for the first incoming call to appear. */
    fun registerChannels() {
        runCatching { createChannels() }.onFailure { moduleLog.e("[telecom] create channels failed: ${it.message}") }
    }

    @SuppressLint("MissingPermission") // canPost() already checks the permission and the system-wide notification toggle
    fun show(call: TelecomCallInfo, ongoing: Boolean) {
        // Must read it before changing lastCall: when the active snapshot presents the same call repeatedly, the ringing start must not be refreshed,
        // otherwise the window keeps sliding with each snapshot and effectively has no upper bound
        if (!ongoing && lastCall?.callId != call.callId) {
            ringingSinceElapsed = SystemClock.elapsedRealtime()
        }
        lastCall = call
        lastOngoing = ongoing
        // A ringing incoming call always launches the call screen directly: both WS events and active snapshot recovery funnel here (see
        // onIncoming / ringSnapshotIncoming in CallEventSynchronizer)
        if (!ongoing) launchCallScreen(call)
        if (!canPost()) {
            callLog(call.callId).e("[telecom] notification skipped: notifications disabled")
            return
        }
        if (!ongoing && !canUseFullScreenIntent()) {
            callLog(call.callId).e("[telecom] full-screen intent disabled: locked screen falls back to heads-up")
        }
        runCatching {
            createChannels()
            manager.notify(NOTIFICATION_ID, build(call, ongoing))
        }.onFailure {
            callLog(call.callId).e("[telecom] notification failed: ${it.message}")
            manager.cancel(NOTIFICATION_ID)
        }
    }

    fun cancel() {
        lastCall = null
        lastOngoing = false
        ringingSinceElapsed = 0L
        launchedCallId = null
        manager.cancel(NOTIFICATION_ID)
    }

    /**
     * Relaunches the ringing incoming call screen. **A fallback for the attempt that lacked the background launch exemption**: when `launchCallScreen` is
     * silently blocked in the background on Android 10+ it does not set the dedup flag, so this can genuinely retry.
     *
     * Two call sites, both moments when "the exemption state just changed"; no timed/backoff retries (consistent with the foreground service start):
     * - The app returns to the foreground (ProcessLifecycleOwner in `CallApp`): foreground launches are unrestricted
     * - Telecom `addCall` binds the self-managed ConnectionService (`TelecomGatewayImpl`):
     *   a service bound by the system is BAL-exempt, which is exactly the fallback path core-telecom takes on API<34
     *
     * When [callId] is non-null it must match the currently presented call; callers that have a callId should pass it, consistent with notification actions
     * and Telecom callbacks: do not rely on the implicit "current call" singleton.
     *
     * **The ringing window is a hard upper bound; lastCall still being set is not enough**: if `CallClock` is not synced (interval has no value yet when a push/cold start
     * launches the process), both ring-stopping paths fail together: `startRingTimer` gives up because `remaining()` is null,
     * and `recheckRingDeadlines` never converges because `isExpired()` is always false. If the server final-state event is also lost,
     * lastCall stays set; without this window, a user opening the app hours later would get a long-finished incoming call screen.
     *
     * No relaunch once the call is torn down (`cancel` clears lastCall) or connected (lastOngoing). If the previous attempt actually succeeded,
     * this dispatches one extra `onNewIntent` with identical arguments; `bindCallArgs` on both call screens is idempotent.
     *
     * **Concurrency**: `show` runs on `Dispatchers.Default` (inside the eventLock of `CallEventSynchronizer`),
     * while both relaunch points are on the main thread. Each field is `@Volatile`, but "read launchedCallId -> check -> write" is not atomic;
     * the worst outcome is the extra `onNewIntent` above, not worth a lock.
     */
    fun retryLaunchIfRinging(callId: String? = null) {
        val call = lastCall?.takeIf { !lastOngoing } ?: return
        if (callId != null && callId != call.callId) return
        if (SystemClock.elapsedRealtime() - ringingSinceElapsed > RINGING_RETRY_MAX_MILLIS) {
            // Two cases reach here and this class cannot tell them apart: either the server extended ring_deadline_at (normal, see
            // the restart branch of CallSessionCoordinator.onRingDeadlineReached), or the session never converged
            // (typically CallClock not synced, so both ring-stopping paths fail). The window is a hard-coded guess and the real deadline is not available
            // here, so only state the facts without concluding; which case it is must be read from the [deadline] logs of the same callId
            callLog(call.callId).i("[telecom] retry launch skipped: ring window elapsed")
            return
        }
        launchCallScreen(call)
    }

    /**
     * Persistent notification for the call foreground service. The service needs a notification to start, so this never returns null:
     * if session info has not arrived yet (process just launched), it degrades to an unnamed call notification.
     *
     * When [ringing] is true it uses the **incoming style** (answer / decline buttons): the ringing FGS exists so that this notification
     * goes through the channel exempt from `POST_NOTIFICATIONS`; in the "ongoing" style there would be no answer button.
     *
     * An empty [callId] means "which call is not known yet" (when service `onCreate` claims the startForeground contract early).
     * In that case it **falls back to the most recently presented call** instead of building an empty shell: this notification shares
     * [NOTIFICATION_ID] with the incoming call notification, so an empty shell would overwrite the visible incoming notification with "unknown"
     * until `onStartCommand` updates it again, and the user would see the name flicker.
     */
    internal fun serviceNotification(callId: String, ringing: Boolean): Notification {
        val call = lastCall?.takeIf { callId.isEmpty() || it.callId == callId }
            ?: TelecomCallInfo(callId, "", callId, isVideo = false, isIncoming = ringing)
        return build(call, ongoing = !ringing)
    }

    /**
     * On Android 14+ users can disable full-screen intents separately under "Special app access". The system then strips fullScreenIntent,
     * so the lock screen no longer launches the call screen directly and only a heads-up remains: a silent degradation that must be logged to be traceable.
     */
    private fun canUseFullScreenIntent(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    private fun build(call: TelecomCallInfo, ongoing: Boolean) = NotificationCompat.Builder(
        context,
        if (ongoing) CHANNEL_ONGOING else CHANNEL_INCOMING,
    )
        .setSmallIcon(ResourceR.drawable.ic_conversation_notification_call)
        .setContentIntent(callScreenIntent(call))
        // CallStyle only adds category in the API<31 compat branch; the 31+ platform implementation does not set it. Without it Do Not Disturb also blocks
        // "allow calls", and the system does not rank it as a call
        .setCategory(NotificationCompat.CATEGORY_CALL)
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_MAX)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setStyle(callStyle(call, ongoing))
        // Without full-screen intent permission the system degrades to a high-priority notification; accept / hangUp still work
        .setFullScreenIntent(callScreenIntent(call), true)
        .build()

    private fun callStyle(call: TelecomCallInfo, ongoing: Boolean): NotificationCompat.CallStyle {
        val caller = Person.Builder()
            .setName(call.title())
            .setImportant(true)
            .build()
        return if (ongoing) {
            NotificationCompat.CallStyle.forOngoingCall(caller, action(call.callId, ACTION_HANG_UP))
        } else {
            NotificationCompat.CallStyle.forIncomingCall(
                caller,
                action(call.callId, ACTION_HANG_UP),
                callScreenIntent(call, answer = true),
            )
        }
    }

    /**
     * Notification title. When the name is empty it falls back to the short key, consistent with how contact/group names degrade (see SchemaDTO's
     * `getRealName` and Group's `groupName`, both of which fall back to the short key without a name); this is only reached when the DB
     * does not even have that record, and the short key at least identifies who it is.
     *
     * "unknown" is used only when the short key cannot be computed either (empty address, or a group id too short for npubShortKey to extract a segment):
     * an empty title is worse, as the system would draw a call notification with no subject.
     */
    private fun TelecomCallInfo.title(): String = displayName
        .ifEmpty {
            runCatching {
                if (isGroup) EncodingUtils.npubShortKey(address)
                else EncodingUtils.pubkeyShortKey(address)
            }.getOrNull().orEmpty()
        }
        .ifEmpty { "unknown" }

    /**
     * Each `callId + action` gets a deterministic unique PendingIntent identity, written into [Intent.setData];
     * otherwise actions of old notifications would share the same PendingIntent with the current session.
     */
    private fun action(callId: String, action: String): PendingIntent {
        val intent = Intent(context, CallActionReceiver::class.java).apply {
            this.action = action
            data = callIntentIdentity(callId, action)
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
            // Get a more deterministic execution window; hang-up must finish within the Receiver's 5s budget
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        }
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Call screen entry. When [answer] is true it also carries the "answer on entry" flag: **answering must be dispatched by the Activity**.
     * Android 12+ forbids notification action trampolines (a Receiver / Service calling startActivity is blocked by the system),
     * and answering should bring the call screen to the foreground anyway. Declining does not open the screen and still goes through [CallActionReceiver].
     */
    private fun callScreenIntent(call: TelecomCallInfo, answer: Boolean = false): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            screenIntent(call, answer),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * Launches the call screen directly for a ringing incoming call. **The notification is not the only entry**: with the app in the foreground the user should see the incoming UI immediately
     * rather than tap a banner; without `POST_NOTIFICATIONS` the system drops the notification entirely, making this the only remaining way to answer.
     *
     * Foreground launches always succeed; background launches are subject to Android 10+ background start limits and **are silently blocked by the system: no exception, no receipt**,
     * `startActivity` returns normally. The notification's fullScreenIntent usually takes over, but that path is gone when notifications are disabled
     *, leaving only the two relaunch moments of retryLaunchIfRinging.
     *
     * **Launched only once per call, but only a foreground launch counts**: the background outcome is unknown, and setting the dedup flag would burn the relaunch chance
     * on an attempt doomed to fail. That is how "ringing, but no screen, not even after opening the app" happened on Android 10 with notifications disabled.
     * The dedup itself must stay: on devices where Telecom registration fails, the idempotency guard in TelecomGatewayImpl.register
     * breaks (it checks whether the registration coroutine is still alive), so every snapshot would present it again; `singleTask`
     * prevents stacking, but repeated `onNewIntent` would interrupt what the user is doing. The flag is cleared along with cancel.
     */
    private fun launchCallScreen(call: TelecomCallInfo) {
        if (launchedCallId == call.callId) return
        val foreground = AppStateManager.isAppInForeground()
        if (foreground) launchedCallId = call.callId
        runCatching { context.startActivity(screenIntent(call)) }
            .onSuccess {
                // In the background this only means "sent", not that the screen actually came up, so the log must not say launched
                if (foreground) {
                    callLog(call.callId).i("[telecom] incoming screen launched")
                } else {
                    callLog(call.callId).i("[telecom] incoming screen requested from background, may be blocked")
                }
            }
            .onFailure {
                callLog(call.callId)
                    .e("[telecom] launch incoming screen failed, foreground=$foreground: ${it.message}")
            }
    }

    private fun screenIntent(call: TelecomCallInfo, answer: Boolean = false): Intent {
        val target = if (call.isGroup) {
            GroupCallActivity::class.java
        } else {
            OneToOneCallActivity::class.java
        }
        val intent = Intent(context, target).apply {
            // The identity must differ from contentIntent / fullScreenIntent, otherwise FLAG_UPDATE_CURRENT
            // makes the two PendingIntents overwrite each other and the answer button degrades to "just open the screen"
            data = callIntentIdentity(call.callId, if (answer) "answer" else "screen")
            if (answer) putExtra(EXTRA_ANSWER, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            // Notifications bypass routing, but the screen's @AttrValueAutowiredAnno reads from extras,
            // so everything it needs to render is filled in here; without callId the screen would be an empty shell
            putExtra(RouterMap.Call.Params.CALL_ID, call.callId)
            putExtra(RouterMap.Call.Params.PUBKEY, call.address)
            putExtra(
                RouterMap.Call.Params.TYPE,
                if (call.isVideo) RouteCallType.VIDEO.value else RouteCallType.VOICE.value,
            )
            // Anything coming from a notification is the callee side: the caller's start command is dispatched by the screen itself and should not be replayed here
            putExtra(RouterMap.Call.Params.IS_CALLER, false)
        }
        return intent
    }

    /**
     * **Neither channel makes sound or vibrates.** Ringtone and vibration are decided by [CallRinger] from ringer mode and stream volume:
     * a channel sound would double the audio, and it bypasses our silent check, ringing even when the user set the phone to silent.
     *
     * Channel attributes **are locked once created**, so code changes have no effect on devices that already registered them. Hence the version suffix, and the old channels are deleted,
     * otherwise users would see two duplicate sets of call channels in system settings. The cost is losing customizations on the old channels (custom ringtone,
     * importance changes); call channels are rarely customized, so this is accepted.
     */
    private fun createChannels() {
        // One-time migration: enumerating all channels on every notify is wasted work, and the incoming call path is the last place to spend it
        if (legacyChannelsDeleted.compareAndSet(false, true)) deleteLegacyChannels()
        val incoming = NotificationChannel(
            CHANNEL_INCOMING,
            getStr(R.string.call_notification_category_incoming_call),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            silence()
        }
        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            getStr(R.string.call_notification_category_ongoing_call),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { silence() }
        manager.createNotificationChannels(listOf(incoming, ongoing))
    }

    /**
     * Removes legacy channels that ring on their own: the legacy call module's `telecom_*_channel4` (the suffix shows it went through
     * versions 1-3, which may still linger in long-time users' system settings), and this module's previous non-silent `moss_call_*`.
     *
     * **Scans by prefix instead of guessing ids one by one**: the historical ids can no longer be fully listed, and missing one leaves a zombie channel in user settings
     * that never receives notifications but can still be changed by mistake.
     *
     * **The legacy call module has been removed from the repo, but this cleanup must stay**: the channels live on user devices
     * upgraded from old versions, and no other code creates or cleans them anymore.
     */
    private fun deleteLegacyChannels() {
        runCatching {
            manager.notificationChannels
                .map { it.id }
                .filter { id -> LEGACY_CHANNEL_PREFIXES.any { id.startsWith(it) } && id !in CURRENT_CHANNELS }
                .forEach { manager.deleteNotificationChannel(it) }
        }.onFailure { moduleLog.e("[telecom] delete legacy channels failed: ${it.message}") }
    }

    /** Flag so this runs only once per process; see createChannels. */
    private val legacyChannelsDeleted = AtomicBoolean(false)

    /** Some ROMs only honor `enableVibration`, others only `vibrationPattern`; turning off all three is the reliable way. */
    private fun NotificationChannel.silence() {
        setSound(null, null)
        enableVibration(false)
        vibrationPattern = null
    }

    companion object {
        /** The call screen uses it to tell "this entry is an answer tapped from the notification"; cleared after being consumed once. */
        const val EXTRA_ANSWER = "call_answer"
        const val ACTION_HANG_UP = "io.mosavi.android.call.HANG_UP"

        /** Shared with the foreground service: there should be only one persistent notification during a call. */
        internal const val NOTIFICATION_ID = 201

        /**
         * Upper bound of the ringing window for relaunching the incoming screen; see retryLaunchIfRinging. Uses the server's ringing window itself (45s),
         * **not a loose upper bound**: past this point the server has already converged to MISSED, and launching the incoming screen would be wrong.
         *
         * **Do not merge this with the ringing FGS hard timeout (90s) in `CallSessionCoordinator`**: the
         * values are similar but the costs of failure are opposite. Removing the FGS too early also removes a still-ringing incoming notification (the server may extend
         * `ring_deadline_at`), so that one needs a loose upper bound; relaunching too late here only shows an ended incoming screen,
         * so this one sticks strictly to the ringing window.
         */
        private const val RINGING_RETRY_MAX_MILLIS = 45_000L
        // Version suffix: channel attributes are locked once created, so changing the silent config needs a new id to take effect on installed devices
        private const val CHANNEL_INCOMING = "moss_call_incoming_v2"
        private const val CHANNEL_ONGOING = "moss_call_ongoing_v2"

        /** Prefixes of legacy channels that play the system default notification sound: legacy `telecom_*` and this module's previous `moss_call_*`. */
        private val LEGACY_CHANNEL_PREFIXES = listOf("telecom_", "moss_call_")

        private val CURRENT_CHANNELS = setOf(CHANNEL_INCOMING, CHANNEL_ONGOING)
    }
}

/**
 * PendingIntent identity (written into [Intent.setData]).
 *
 * **Not a deep link**: it is never parsed and no intent-filter matches it; its sole purpose is to keep PendingIntents of different callIds and
 * actions from sharing one identity. So it **intentionally does not use the app's real scheme**
 * (`mosavi`, see the app's `APP_SCHEME`): that would make it look like a routable external entry.
 *
 * Shared by three call sites (notification actions, call screen Intent, permission redelivery); do not write the prefix separately again.
 */
internal fun callIntentIdentity(vararg segments: String): Uri =
    segments.joinToString(
        separator = "/",
        prefix = "moss://${RouterMap.Call.HOST}/",
    ).toUri()
