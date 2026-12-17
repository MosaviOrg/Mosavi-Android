package io.mosavi.android.base.firebase

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import io.mosavi.android.base.R
import io.mosavi.android.base.firebase.model.PushMessage
import io.mosavi.android.base.firebase.model.PushMute
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object FirebaseManager {

    private val scope by lazy { CoroutineScope(Dispatchers.IO) }

    fun register() {
        val channelId = getStr(R.string.default_notification_channel_id)
        val channelName = getStr(R.string.default_notification_channel_name)
        val channel = NotificationChannel(
            channelId, channelName, NotificationManager.IMPORTANCE_HIGH
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val defaultSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        channel.setSound(defaultSoundUri, audioAttributes)
        channel.enableVibration(true)
        channel.enableLights(true)
        channel.setShowBadge(true)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        MossSDK.getContext().getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    fun updateFirebaseToken() {
        getToken {
            it?.let {
                if (it.isNotEmpty()) {
                    scope.launch {
                        FirebaseRepository.updateToken(it).catchApiHttpException { e ->
                            L.e(e)
                        }.collect {
                            L.d("update token")
                        }
                    }
                }
            }
        }
    }

    fun getToken(callback: (String?) -> Unit) {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    L.e(task.exception)
                    callback.invoke(null)
                } else {
                    val token = task.result
                    L.d(token)
                    callback.invoke(token)
                }
            }
        } catch (e: Exception) {
            L.reportLog(e.stackTraceToString())
            callback.invoke(null)
        }
    }

    fun sendMessage(msg: PushMessage) {
        if (msg.chatId == UserManager.getCurrentUserProfile()?.pubkey) {
            return
        }
        if (msg.username.length > 32) {
            msg.username = msg.username.substring(0, 32)
        }
        scope.launch {
            FirebaseRepository.pushMessage(msg).catchApiHttpException { L.e(it) }.collect {
                L.d("send firebase message")
            }
        }
    }

    fun deleteToken() {
        getToken { token ->
            scope.launch {
                try {
                    FirebaseMessaging.getInstance().deleteToken()
                } catch (e: Exception) {
                    L.reportLog(e.stackTraceToString())
                }
                token?.takeIf { it.isNotEmpty() }?.let {
                    FirebaseRepository.deleteToken(it).catchApiHttpException { e -> L.e(e) }
                        .collect {
                            L.i("delete token")
                        }
                }
            }
        }
    }

    /**
     * Removes this device's push token from the server and lets the caller wait for the result (unlike [deleteToken]),
     * so account deletion can stop before removing the account when unregistration fails. Emits once when there is no token.
     */
    suspend fun unregisterToken(): Flow<Any> {
        val token = suspendCancellableCoroutine { cont -> getToken { cont.resume(it) } }
        return if (token.isNullOrEmpty()) flowOf(Unit) else FirebaseRepository.deleteToken(token)
    }

    fun mute(mute: PushMute) {
        if (mute.chatId == UserManager.getCurrentUserProfile()?.pubkey) {
            return
        }
        scope.launch {
            FirebaseRepository.mute(mute).catchApiHttpException { L.e(it) }.collect {
                L.i("chat mute")
            }
        }
    }
}