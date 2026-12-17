package io.mosavi.android.call

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.mosavi.android.base.firebase.NotificationReceiveListener
import io.mosavi.android.base.firebase.NotificationReceiveManager
import io.mosavi.android.base.firebase.model.NotificationData
import io.mosavi.android.base.manager.OnUserStateListener
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.SubscribeLifecycleListener
import io.mosavi.android.call.bootstrap.CallRuntime
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.net.ws.WsResultListener
import io.mosavi.android.sdk.nostr.data.WsResultManager
import io.mosavi.android.sdk.nostr.model.MessageType
import com.xiaojinzi.component.anno.ModuleAppAnno
import com.xiaojinzi.component.application.IApplicationLifecycle

/**
 * Process-level initialization of the call module: registers notification channels and starts/stops the downstream event subscription based on login state.
 *
 * It **keeps no second copy of session state** and makes no business decisions: incoming messages are handed as-is to
 * [io.mosavi.android.call.sync.CallEventSynchronizer], and all side effects live in the coordinator.
 */
@ModuleAppAnno
class CallApp : IApplicationLifecycle, SubscribeLifecycleListener {

    private var wsListener: WsResultListener? = null

    /** The subscribed account, used for deduplication and detecting account switches. */
    private var subscribedPubkey: String? = null

    /**
     * FCM high-priority data message: same event envelope as WS; duplicates are absorbed by the version fence.
     *
     * Consumes (returns true) call pushes so they skip the regular message notification; the incoming call UI comes from
     * the telecom layer's own CallStyle notification + full-screen intent.
     */
    /**
     * Entry point for call pushes. **Every call push is consumed** (returns true), even if no event can be parsed from it.
     * Returning false hands it back to the regular message notification flow, which uses base's `message` channel
     * with the system default sound and vibration (see `FirebaseManager.register`). That sound is played by the system channel
     * and **bypasses CallRinger's ringer mode check**: with the phone on silent the incoming call would still "ding",
     * while the real ringtone stays silent. That breaks the rule that only CallRinger decides ringing, based on the ringer mode,
     * and it also shows up as a "new message" that does not even open the call screen.
     *
     * The cost is that an unparseable push produces no notification at all, until a WS event or the active snapshot fills in.
     * That beats a stray sound.
     *
     * The only exception is the **missed call notification**: it is meant to be a regular notification, so it goes back to base
     * to render "[Missed call]" via `msgType = CALL`. `username` is first replaced with the peer's display name: the server fills in a fixed
     * `"mosavi"`, and for 1:1 calls with a contact base overrides it again with the contact name.
     */
    private val pushListener = object : NotificationReceiveListener {
        override fun onReceive(data: NotificationData): Boolean {
            // Check the type before reading the payload: extra is shared by all pushes, so without the type check a regular message's extra
            // would be parsed as a call snapshot
            if (!data.isCallPush()) return false
            val payload = data.callPayload() ?: run {
                moduleLog.e("[push] call push without payload msgType=${data.msgType}")
                return true
            }
            val missedFrom = CallRuntime.synchronizer
                .onPushPayload(payload, hasVoipData = !data.voipData.isNullOrBlank())
                ?: return true
            data.username = missedFrom
            return false
        }
    }

    override fun onCreate(app: Application) {
        // Channels must exist before the first incoming call, otherwise users cannot see the call channels in system settings at all
        CallRuntime.notifications.registerChannels()
        observeRingDeadlineTriggers(app)
        RelaySubscribeManager.addLifecycleListener(this)

        UserManager.addOnUserStateListener(object : OnUserStateListener {
            override fun onLogin(user: User) = subscribeDownstream(user.pubkey)

            override fun onLogout(user: User) {
                unsubscribeDownstream()
                // Stop notifications/ringtone, release local media, clear the session; do not fake a final state to the server
                CallRuntime.coordinator.onLoggedOut()
            }
        })
        // onLogin only fires when the current user is saved for the first time (the firstLoadedUser check in UserManager.saveUser):
        // a cold start just reads the user from KV without triggering it, so we must subscribe here as a fallback.
        // It may still fire later (saveCurrentUser after relay syncs the profile), so subscriptions are deduplicated by pubkey.
        UserManager.getCurrentUserProfile()?.let { subscribeDownstream(it.pubkey) }
    }

    override fun onDestroy() {
        RelaySubscribeManager.removeLifecycleListener(this)
        unsubscribeDownstream()
    }

    /**
     * The single trigger for the active snapshot (covers login, cold start and returning to the foreground).
     *
     * **Hooked after group data rather than WS `onOpen`**: group calls in the snapshot need the local group name to render
     * (see displayNameOf in CallEventSynchronizer), and the chat WS connects long before group data is fetched,
     * so a group incoming call fetched then would only have an empty title.
     *
     * Fetched even when [success] is false: a failed group sync at worst leaves the group name empty, which beats failing to restore the whole incoming call.
     */
    override fun onGroupDataSynced(success: Boolean) {
        if (!success) moduleLog.w("[api] snapshot on stale group data: sync failed")
        CallRuntime.synchronizer.syncActiveSnapshot()
    }

    /**
     * When to recheck the ringing deadline: local timer `delay` does not advance while the device is in deep sleep,
     * and a user picking up the phone should not see an incoming call that already timed out, so recheck once on screen on and once on returning to foreground.
     * The recheck on downstream events lives in CallEventSynchronizer.
     */
    private fun observeRingDeadlineTriggers(app: Application) {
        ContextCompat.registerReceiver(
            app,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    CallRuntime.coordinator.recheckRingDeadlines()
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    CallRuntime.coordinator.recheckRingDeadlines()
                    // Order matters: the recheck dismisses timed-out incoming calls (cleanUp clears lastCall),
                    // otherwise this would reopen the screen of a call that already ended
                    CallRuntime.notifications.retryLaunchIfRinging()
                }
            },
        )
    }

    private fun subscribeDownstream(pubkey: String?) {
        if (pubkey.isNullOrEmpty() || pubkey == subscribedPubkey) return
        if (subscribedPubkey != null) {
            // Account switch: the previous account's call session, ringtone and media must not carry over to the new account
            CallRuntime.coordinator.onLoggedOut()
        }
        unsubscribeDownstream()
        val listener = object : WsResultListener {
            override fun onMessage(message: String) {
                CallRuntime.synchronizer.onDownstreamMessage(message)
            }
        }
        WsResultManager.addListener(listener)
        NotificationReceiveManager.addListener(pushListener)
        wsListener = listener
        subscribedPubkey = pubkey
        moduleLog.i("[ws] downstream subscribed (ws + push) pubkey=${pubkey.take(8)}")
    }

    private fun unsubscribeDownstream() {
        wsListener?.let { WsResultManager.removeListener(it) }
        NotificationReceiveManager.removeListener(pushListener)
        wsListener = null
        subscribedPubkey = null
    }
}

private fun NotificationData.isCallPush(): Boolean =
    msgType == MessageType.CALL.value || msgType == MessageType.GROUP_CALL.value

/**
 * Extracts the business payload from a push: `extra` is the JSON of a single call snapshot, **not** the WS
 * event envelope with `cmd`. See [io.mosavi.android.call.sync.CallEventSynchronizer.onPushPayload] for how it is consumed.
 *
 * An empty string counts as "no payload": downstream could only log a parse failure, so it is better to fall through to the log above that includes msgType.
 */
private fun NotificationData.callPayload(): String? = extra?.takeIf { it.isNotBlank() }
