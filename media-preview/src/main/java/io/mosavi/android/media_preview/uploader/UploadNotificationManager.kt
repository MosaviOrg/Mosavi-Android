package io.mosavi.android.media_preview.uploader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import io.mosavi.android.media_preview.R

/**
 * Upload notification manager
 * The foreground notification only serves as a keep-alive marker for background uploads; its content is fixed to "Uploading" and shows no progress count.
 */
internal class UploadNotificationManager(
    private val context: Context,
    private val notificationManager: NotificationManager
) {

    companion object {
        private const val CHANNEL_ID = "file_upload_channel"
    }

    init {
        createNotificationChannel()
    }

    /**
     * Creates the notification channel.
     * The channel name is visible to users in system notification settings, so it uses localized resources;
     * calling create again updates the channel name for the current language, which also applies after existing users switch languages.
     */
    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.message_file_upload_title_android),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            vibrationPattern = longArrayOf()
            setBypassDnd(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    fun createUploadingNotification(): Notification {
        val title = context.getString(R.string.message_file_upload_title_android)
        val content = context.getString(R.string.message_file_upload_uploading_android)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(0, 0, true)
            .setSound(null)
            .setVibrate(longArrayOf())
            .setSilent(true)
            .setDefaults(0)
            .build()
    }

    fun cancelNotification(notificationId: Int) {
        notificationManager.cancel(notificationId)
    }
}
