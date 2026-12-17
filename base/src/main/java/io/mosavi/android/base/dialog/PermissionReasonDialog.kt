package io.mosavi.android.base.dialog

import android.content.Context
import android.widget.TextView
import androidx.annotation.IntDef
import com.afollestad.materialdialogs.DialogBehavior
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.customview.customView
import com.afollestad.materialdialogs.customview.getCustomView
import io.mosavi.android.base.R
import io.mosavi.android.sdk.model.getStr


typealias permissionReasonCallback = (Boolean) -> Unit


@Retention(AnnotationRetention.SOURCE)
@IntDef(
    PermissionReasonDialog.CAMERA,
    PermissionReasonDialog.ALBUM,
    PermissionReasonDialog.MICROPHONE,
    PermissionReasonDialog.STORAGE,
    PermissionReasonDialog.NOTIFICATION
)
annotation class PermissionType


class PermissionReasonDialog(
    val context: Context,
    private val dialogBehavior: DialogBehavior = MaterialDialog.DEFAULT_BEHAVIOR,
) {

    companion object {
        const val CAMERA = 1
        const val ALBUM = 2
        const val MICROPHONE = 3
        const val STORAGE = 4
        const val NOTIFICATION = 5
        const val WRITE_EXTERNAL_STORAGE = 6
    }

    fun show(@PermissionType permissionType: Int, callback: permissionReasonCallback) {
        var isOk = false
        val dialog = MaterialDialog(context, dialogBehavior).customView(
            R.layout.dialog_permission_reason,
            scrollable = false,
            noVerticalPadding = true,
            horizontalPadding = false,
            dialogWrapContent = false
        ).cornerRadius(16f).noAutoDismiss()

        val customView = dialog.getCustomView()
        val btnCancel = customView.findViewById<TextView>(R.id.btn_cancel)
        val btnDone = customView.findViewById<TextView>(R.id.btn_done)
        val tvReason = customView.findViewById<TextView>(R.id.txt_reason)
        val tvTitle = customView.findViewById<TextView>(R.id.tv_title)
        var reasonText = ""
        var reasonTitle = ""

        when (permissionType) {
            CAMERA -> {
                reasonTitle = getStr(R.string.system_popup_camera_title)
                reasonText = getStr(R.string.system_popup_camera_desc)
            }

            MICROPHONE -> {
                reasonTitle = getStr(R.string.system_popup_microphone_title)
                reasonText = getStr(R.string.system_popup_microphone_desc)
            }

            STORAGE -> {
                reasonTitle = getStr(R.string.system_popup_storage_title)
                reasonText = getStr(R.string.system_popup_storage_desc)
            }

            ALBUM -> {
                reasonTitle = getStr(R.string.system_popup_album_title)
                reasonText = getStr(R.string.system_popup_album_desc)
            }

            NOTIFICATION -> {
                reasonTitle =
                    getStr(R.string.system_popup_notification_title_android)
                reasonText =
                    getStr(R.string.system_popup_notification_desc_android)
            }

            WRITE_EXTERNAL_STORAGE -> {
                reasonTitle =
                    getStr(R.string.se_read_write_permission_title)
                reasonText =
                    getStr(R.string.se_read_write_permission_content)
            }
        }

        tvReason.text = reasonText
        tvTitle.text = reasonTitle

        btnCancel.setOnClickListener {
            isOk = false
            dialog.dismiss()
        }
        btnDone.setOnClickListener {
            isOk = true
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            callback(isOk)
        }
        dialog.show()
    }
}