package io.mosavi.android.base.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Context.CLIPBOARD_SERVICE
import android.os.Build
import android.os.PersistableBundle
import androidx.appcompat.app.AppCompatActivity
import io.mosavi.android.base.R
import io.mosavi.android.base.manager.ActivityManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import com.hjq.toast.Toaster

object ClipboardUtils {

    /**
     * @param isSensitive Marks the clip as sensitive (API 33+) so the system clipboard preview hides it; use for private keys.
     */
    fun write(content: CharSequence?, isSensitive: Boolean = false, onSuccess: (() -> Unit)? = null) {
        val clipboard: ClipboardManager =
            MossSDK.getContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("key", content)
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        clipboard.setPrimaryClip(clip)
        checkWrite(clipboard, content, onSuccess)
    }

    private fun checkWrite(
        clipboard: ClipboardManager,
        content: CharSequence?,
        onSuccess: (() -> Unit)? = null
    ) {
        val clipData = clipboard.primaryClip
        if (clipData == null) {
            val act = ActivityManager.getCurrentActivity()
            if (act is AppCompatActivity) {
                showAlertDialog()
            }
        } else if (clipData.itemCount > 0) {
            val read = clipData.getItemAt(0).coerceToText(MossSDK.getContext())
            if (read != content) {
                showAlertDialog()
            } else {
                if (onSuccess != null) {
                    onSuccess.invoke()
                } else {
                    Toaster.show(getStr(R.string.toast_copy_success))
                }
            }
        }
    }

    private fun showAlertDialog() {
        val act = ActivityManager.getCurrentActivity()
        if (act is AppCompatActivity) {
            act.supportFragmentManager.setFragmentResultListener(
                AlertDialogFragment.REQUEST_KEY, act
            ) { _, bundle ->
                if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                    act.openAppSetting()
                }
            }
            AlertDialogFragment.newInstance(
                R.string.universal_permission_clipboard_popup_title,
                R.string.universal_permission_clipboard_popup_content,
                R.string.universal_cancel_button,
                R.string.scan_qr_code_camera_of_button,
            ).show(act.supportFragmentManager, AlertDialogFragment.TAG)
        }
    }

    fun read(): CharSequence? {
        val clipboard = MossSDK.getContext().getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip
        if (clip == null) {
            showAlertDialog()
            return null
        } else {
            if (clip.itemCount > 0) {
                return clip.getItemAt(0).text
            }
        }
        return null
    }
}