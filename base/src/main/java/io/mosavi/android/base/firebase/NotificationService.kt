package io.mosavi.android.base.firebase

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.annotation.RequiresPermission
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import io.mosavi.android.base.R
import io.mosavi.android.base.firebase.NotificationReceiveManager.listeners
import io.mosavi.android.base.firebase.model.NotificationData
import io.mosavi.android.base.manager.OnUserStateListener
import io.mosavi.android.base.manager.RelaySubscribeManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.GmsUtils
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.nostr.data.EventId
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.MessageType
import io.mosavi.android.sdk.nostr.model.PushMessageType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.GroupKeyRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.fromJson
import io.mosavi.android.sdk.util.toJson
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.xiaojinzi.component.impl.Navigator
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class NotificationService : FirebaseMessagingService() {

    private var isLogOuted = false// false: logged in, true: logged out
    private var userStateListener: OnUserStateListener = object : OnUserStateListener {
        override fun onLogin(user: User) {
            isLogOuted = false
        }

        override fun onLogout(user: User) {
            isLogOuted = true
        }
    }

    private var ioScope = CoroutineScope(Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        UserManager.addOnUserStateListener(userStateListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        UserManager.removeOnUserStateListener(userStateListener)
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        L.d { token }
        // Don't report when not logged in: HomeVM reports it after login on the home page
        if (UserManager.getCurrentUserProfile() != null) {
            FirebaseManager.updateFirebaseToken()
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (!isLogOuted) {
            val data = message.data.toJson()
            L.d { "onMessageReceived $data" }
            // Enqueue the notification task first, then reconnect the relay: the latter is synchronous, so doing it first only delays enqueuing the notification
            ioScope.launch {
                data.fromJson<NotificationData>()?.let {
                    L.d { "onMessageReceived ${it.eventId}" }
                    NotificationManager.showNotification(it)
                }
            }
            RelaySubscribeManager.trySubscribeByNotification()
        }
    }

}

object NotificationReceiveManager {

    var listeners = mutableListOf<NotificationReceiveListener>()

    fun addListener(listener: NotificationReceiveListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: NotificationReceiveListener) {
        listeners.remove(listener)
    }
}

interface NotificationReceiveListener {
    fun onReceive(data: NotificationData): Boolean
}

object NotificationManager {

    const val ACTION_CONVERSATION_DETAIL = "conversation_detail"
    const val ACTION_USER_PROFILE_DETAIL = "user_profile_detail"
    private val notifications = ConcurrentHashMap<Int, Pair<EventId, String>>()
    private val currentNotificationId = AtomicInteger(-1)
    private var ioScope = CoroutineScope(Dispatchers.IO)

    private val channelMessageMap = ConcurrentHashMap<String, Long>()

    var listener: NotificationSendListener? = object : NotificationSendListener {
        override fun onSend(data: NotificationData) {
            ioScope.launch {
                if (!GmsUtils.isPlayDistributionAvailable()) {
                    L.i("not has gms push eventId: ${data.eventId}")
                    showNotification(data)
                }
            }
        }
    }

    fun clearChannelMessageNotification(channelId: String) {
        channelMessageMap.remove(channelId)?.let {
            NotificationManagerCompat.from(MossSDK.getContext()).cancel(channelId.hashCode())
        }
    }

    fun cancelAllNotification() {
        runCatching {
            currentNotificationId.set(-1)
            notifications.clear()
            val systemNotificationManager = MossSDK.getContext()
                .getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            // Only clear regular message notifications, skipping ongoing notifications (incoming calls / uploads, etc.), so returning to the foreground after unlock doesn't clear the call notification
            systemNotificationManager.activeNotifications.forEach { sbn ->
                if (sbn.notification.flags and Notification.FLAG_ONGOING_EVENT == 0) {
                    systemNotificationManager.cancel(sbn.tag, sbn.id)
                }
            }
        }.onFailure {
            L.e(it)
        }
    }

    fun cancelNotificationsByEventId(eventId: String) {
        currentNotificationId.set(-1)
        val iterator = notifications.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.first == eventId) {
                NotificationManagerCompat.from(MossSDK.getContext()).cancel(entry.key)
                iterator.remove()
            }
        }
    }

    suspend fun showNotification(nd: NotificationData) {
        try {
            // Dispatch to listeners first, then check notification permission: messages like call pushes must be handled even without notification permission
            // (to register the system incoming call and report fallbacks); the permission only decides whether to show this regular message notification.
            if (listeners.any { it.onReceive(nd) }) return
            if (ActivityCompat.checkSelfPermission(
                    MossSDK.getContext(), Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }

            val notificationId =
                if (nd.chatType == ConversationRoomType.CHANNEL.value) nd.chatId.hashCode() else nd.eventId.hashCode()

            val unReadCount = if (nd.chatType == ConversationRoomType.CHANNEL.value)
                channelMessageMap.merge(nd.chatId, 1L, Long::plus) ?: 1L else 0L

            if (isAppVisible()) {
                return
            }
            if (currentNotificationId.getAndSet(notificationId) == notificationId && nd.chatType != ConversationRoomType.CHANNEL.value) {
                return
            }
            val ctx = MossSDK.getContext()
            if (ConversationRoomRepo.instance.safeQuery(nd.chatId)?.isMute == true) {
                return
            }
            when (nd.chatType) {
                ConversationRoomType.PRIVATE_GROUP.value -> {
                    GroupMetadataRepo.instance.querySync(nd.chatId)?.let { gm ->
                        nd.groupName = gm.name
                        val priKey = GroupKeyRepo.instance.queryKey(nd.genPubkey)?.privkey
                        if (nd.content.isNotEmpty()) {
                            val x = Nip44v2.decrypt(nd.content, priKey ?: "", nd.pubkey ?: "")
                            if (x.isNullOrEmpty()) {
                                nd.content = getStr(R.string.message_tag_new_message)
                            } else {
                                nd.content = x
                            }
                        }
                        val pk = UserManager.getCurrentUserProfile()?.pubkey
                        nd.username =
                            GroupMemberRepo.instance.queryMember(nd.chatId, nd.userPubkey)?.name
                                ?: nd.username
                        if (nd.mentions?.fromJson<List<String>>()?.contains(pk) == true) {
                            nd.content = getStr(R.string.message_tag_mentioned_in_group)
                        } else {
                            nd.content = nd.username + ": " + MessageUtil.toAbridgeMsg(
                                nd.msgType, nd.content, nd.extra
                            )
                        }
                        if (nd.msgType == MessageType.RECALL.value) {
                            cancelNotificationsByEventId(nd.eventId)
                        }
                        show(ctx, notificationId, nd)
                    }
                }

                ConversationRoomType.TEAM.value, NotificationType.GROUP_NOTICE.value, NotificationType.CHANNEL_NOTICE.value -> {
                    show(ctx, notificationId, nd)
                }

                ConversationRoomType.CHANNEL.value -> {
                    val cm = ChannelMetadataRepo.instance.query(nd.chatId)
                    val name = cm?.channelName() ?: nd.channelName
                    val prefix =
                        if (unReadCount > 99) "[99+]" else if (unReadCount > 1) "[$unReadCount]" else ""
                    nd.channelName = prefix + name
                    val pk = UserManager.getCurrentUserProfile()?.pubkey
                    if (nd.mentions?.fromJson<List<String>>()?.contains(pk) == true) {
                        nd.content = getStr(R.string.message_tag_mentioned_in_channel)
                    } else {
                        nd.content = nd.username + ": " + MessageUtil.toAbridgeMsg(
                            nd.msgType, nd.content, nd.extra,
                        )
                    }
                    show(ctx, notificationId, nd)
                }

                else -> {
                    val u = UserManager.getCurrentUserProfile() ?: return
                    ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(
                        u.pubkey, nd.chatId
                    ).catchDBException { L.d(it) }.collect { ship ->
                        if (ship?.blocked == true || ship?.deleted == true) {
                            return@collect
                        } else {
                            ContactRepo.instance.queryAsync(nd.chatId).catchDBException { e ->
                                L.e(e)
                            }.collect { c ->
                                if (c.pubkey != null) {
                                    nd.username = c.getShowName()
                                }
                                nd.pubkey?.let { pk ->
                                    if (nd.content.isNotEmpty()) {
                                        val x = Nip44v2.decrypt(nd.content, u.secretKey, pk)
                                        if (x.isNullOrEmpty()) {
                                            nd.content = getStr(R.string.message_tag_new_message)
                                        } else {
                                            nd.content = x
                                        }
                                    }
                                }
                                nd.content = MessageUtil.toAbridgeMsg(
                                    nd.msgType, nd.content, nd.extra
                                )
                                if (nd.msgType == MessageType.RECALL.value) {
                                    cancelNotificationsByEventId(nd.eventId)
                                }
                                show(ctx, notificationId, nd)
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            L.e(e)
        }
    }

    @RequiresPermission(Manifest.permission.POST_NOTIFICATIONS)
    private fun show(ctx: Context, notificationId: Int, nd: NotificationData) {
        NotificationManagerCompat.from(ctx).notify(
            notificationId, createNotification(
                notificationId, nd, 1
            )
        )
    }

    fun showNotification(notificationId: Int, nd: NotificationData) {
        if (isAppVisible()) {
            return
        }
        if (ActivityCompat.checkSelfPermission(
                MossSDK.getContext(), Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(MossSDK.getContext()).notify(
            notificationId, createNotification(
                notificationId, nd, 1
            )
        )
    }

    private fun createNotification(
        notificationId: Int,
        pushData: NotificationData,
        unreadCount: Int,
    ): Notification {
        L.d { pushData.toJson() }
        val ctx = MossSDK.getContext()
        val intent = Intent()
        intent.setComponent(ComponentName(ctx, "io.mosavi.android.MainActivity"))
        val router: Navigator
        if (pushData.msgType == PushMessageType.APPLY.value) {
            intent.action = ACTION_USER_PROFILE_DETAIL
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            router =
                Router.with(ctx).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Profile.PATH)
            intent.setData("${router.buildURL()}?${RouterMap.Contact.Profile.Params.PUBKEY}=${pushData.chatId}".toUri())
        } else if (pushData.chatType == ConversationRoomType.TEAM.value) { // Team account message
            intent.action = ACTION_CONVERSATION_DETAIL
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            router = Router.with(ctx).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
            intent.setData("${router.buildURL()}?${RouterMap.Conversation.Detail.Params.PUBKEY}=${pushData.chatId}&${RouterMap.Conversation.Detail.Params.TYPE}=${RouterMap.Conversation.Detail.Type.TEAM}".toUri())
        } else if (pushData.chatType == NotificationType.GROUP_NOTICE.value) { // Group notification
            val type = ConversationRoomType.PRIVATE_GROUP.value
            intent.action = ACTION_CONVERSATION_DETAIL
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            router = Router.with(ctx).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
            intent.setData("${router.buildURL()}?${RouterMap.Conversation.Detail.Params.PUBKEY}=${pushData.chatId}&${RouterMap.Conversation.Detail.Params.TYPE}=${type}".toUri())
        } else if (pushData.chatType == NotificationType.CHANNEL_NOTICE.value) { // Channel notification
            val type = ConversationRoomType.CHANNEL.value
            intent.action = ACTION_CONVERSATION_DETAIL
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            router = Router.with(ctx).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
            intent.setData("${router.buildURL()}?${RouterMap.Conversation.Detail.Params.PUBKEY}=${pushData.chatId}&${RouterMap.Conversation.Detail.Params.TYPE}=${type}".toUri())
        } else {
            val type = pushData.chatType
            // Must carry an action: MainActivity only allows the conversation page for notification actions; a bare scheme link goes through the external link whitelist and gets blocked
            intent.action = ACTION_CONVERSATION_DETAIL
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            router = Router.with(ctx).host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
            intent.setData("${router.buildURL()}?${RouterMap.Conversation.Detail.Params.PUBKEY}=${pushData.chatId}&${RouterMap.Conversation.Detail.Params.TYPE}=${type}".toUri())
        }
        intent.putExtra("nid", notificationId)
        val pendingIntent = PendingIntent.getActivity(
            ctx, notificationId, intent, PendingIntent.FLAG_IMMUTABLE
        )
        var title = ""
        var content = ""
        val isPreview = UserManager.getCurrentUserProfile()?.notificationPreview ?: false
        if (isPreview) {
            when (pushData.chatType) {
                ConversationRoomType.PRIVATE.value -> {
                    content = if (pushData.msgType == PushMessageType.APPLY.value) {
                        getStr(R.string.message_tag_friend_invitation)
                    } else {
                        pushData.content
                    }
                    title = pushData.username
                }

                ConversationRoomType.PRIVATE_GROUP.value -> {
                    title = pushData.groupName ?: ""
                    content = pushData.content
                }

                ConversationRoomType.TEAM.value -> {
                    title = pushData.username
                    content = pushData.content
                }

                NotificationType.GROUP_NOTICE.value -> {
                    title = GroupMetadataRepo.instance.querySync(pushData.chatId)?.groupName()
                        ?: pushData.username
                    content = pushData.content
                }

                NotificationType.CHANNEL_NOTICE.value -> {
                    title = ChannelMetadataRepo.instance.query(pushData.chatId)?.channelName()
                        ?: pushData.username
                    content = pushData.content
                }

                ConversationRoomType.CHANNEL.value -> {
                    title = pushData.channelName ?: ""
                    content = pushData.content
                }

                else -> {
                    title = pushData.username
                    content = pushData.content
                }
            }
        } else {
            title = getStr(R.string.app_name_android)
            content = getStr(R.string.message_tag_new_message)
        }
        notifications[notificationId] = Pair(pushData.eventId, pushData.chatId)
        return buildNotification(
            title,
            content,
            unreadCount,
            pendingIntent,
            getStr(R.string.default_notification_channel_id)
        )
    }

    private fun buildNotification(
        title: String,
        content: String,
        unreadCount: Int,
        pendingIntent: PendingIntent,
        channelId: String,
    ): Notification {
        val builder: Notification.Builder = Notification.Builder(MossSDK.getContext(), channelId)
            .setSmallIcon(R.drawable.ic_stat_name).setCategory(Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true).setContentTitle(title).setContentText(content)
            .setContentIntent(pendingIntent).setNumber(unreadCount)
            .setBadgeIconType(Notification.BADGE_ICON_LARGE)
        return builder.build()
    }

    private fun isAppVisible(): Boolean {
        return ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    }
}

enum class NotificationType(val value: Int) {
    GROUP_NOTICE(6), CHANNEL_NOTICE(13);
}

interface NotificationSendListener {
    fun onSend(data: NotificationData)
}