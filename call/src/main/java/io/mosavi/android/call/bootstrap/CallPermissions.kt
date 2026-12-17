package io.mosavi.android.call.bootstrap

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import io.mosavi.android.call.domain.ChatType

/**
 * Permission scope differs by call type: voice calls don't request the camera and offer no way to turn it on.
 *
 * | This call | Required | Requested |
 * |---|---|---|
 * | 1v1 / group voice | Microphone | Microphone |
 * | 1v1 video | Microphone + camera | Microphone + camera |
 * | Group video (only from an existing video call reused by the server) | Microphone | Microphone + camera (can join with camera off if denied) |
 *
 * Whether a 1v1 call is voice or video is fixed at start, so calling requires the permissions in the table above; **group calls always start as voice**
 * (`videoRequested = false` in GroupCallVM), and the camera is requested only when the user turns it on during the call.
 * The Android 13+ notification permission is requested alongside in every row above; see requested.
 */
internal object CallPermissions {

    const val MICROPHONE = Manifest.permission.RECORD_AUDIO
    const val CAMERA = Manifest.permission.CAMERA

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    const val NOTIFICATIONS = Manifest.permission.POST_NOTIFICATIONS

    /** Required permissions: missing any one blocks starting / accepting. A 1v1 video call without the camera has no sensible form and is not downgraded to voice. */
    fun required(chatType: ChatType, isVideo: Boolean): List<String> =
        if (isVideo && chatType == ChatType.ONE_TO_ONE) {
            listOf(MICROPHONE, CAMERA)
        } else {
            listOf(MICROPHONE)
        }

    /**
     * Permissions requested in one go: group video requests the camera too, and denial doesn't block joining.
     *
     * The notification permission rides along as well, so it is requested on the first entry to a call: for self-managed calls the incoming call UI
     * is that CallStyle notification, and without it there's no way to answer in the background or on the lock screen. It goes into requested, not required:
     * the call proceeds if it's denied, and CallNotifications.canPost logs the degradation.
     *
     * A missing notification permission alone also enters the permission gate; if denied, PermissionRequestActivity shows the corresponding explanation.
     */
    fun requested(isVideo: Boolean, sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        add(MICROPHONE)
        if (isVideo) add(CAMERA)
        // API < 33 has no runtime notification permission, so it isn't requested
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) add(NOTIFICATIONS)
    }

    fun missing(context: Context, permissions: List<String>): List<String> =
        permissions.filterNot { isGranted(context, it) }

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
