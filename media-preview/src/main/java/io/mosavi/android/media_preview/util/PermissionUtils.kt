package io.mosavi.android.media_preview.util

import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import io.mosavi.android.sdk.MossSDK

object PermissionUtils {

    fun hasPermissions(): Array<String> {
        val context = MossSDK.getContext()
        val permissionList = mutableListOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        )
        val notGrantedPermissions = permissionList.map {
            Pair(it, ContextCompat.checkSelfPermission(context, it))
        }.filter {
            it.second != PackageManager.PERMISSION_GRANTED
        }.map {
            it.first
        }.toTypedArray()
        return notGrantedPermissions
    }
}