package io.mosavi.android.base.util

import androidx.annotation.StringRes
import io.mosavi.android.base.R
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.util.L
import com.hjq.toast.ToastParams
import com.hjq.toast.Toaster
import com.hjq.toast.style.CustomToastStyle

object ToasterExt {

    fun done() {
        show(R.string.universal_done_button)
    }

    fun done(@StringRes id: Int) {
        show(id)
    }

    fun copyPrivateKey() {
        show(R.string.update_toast_private_key_copied)
    }

    fun copySuccess() {
        show(R.string.toast_copy_success)
    }

    fun appLatestVersion() {
        show(R.string.settings_about_v_update_latest_toast)
    }

    fun shareComplete() {
        show(R.string.universal_shared_success_toast)
    }

    fun showCustomContent(content: String) {
        show(content)
    }

    private fun show(stringId: Int) {
        val params = ToastParams()
        params.text = getStr(stringId)
        params.style =
            CustomToastStyle(R.layout.layout_toast_done)
        Toaster.show(
            params
        )
    }

    private fun show(content: String) {
        val params = ToastParams()
        params.text = content
        params.style =
            CustomToastStyle(R.layout.layout_toast_done)
        Toaster.show(
            params
        )
    }

    fun sent() {
        val params = ToastParams()
        params.text =
            getStr(R.string.universal_sent_toast)
        params.style =
            CustomToastStyle(R.layout.layout_toast_done)
        Toaster.show(
            params
        )
    }

    fun save() {
        val params = ToastParams()
        params.text =
            getStr(R.string.universal_save_button)
        params.style =
            CustomToastStyle(R.layout.layout_toast_done)
        Toaster.show(
            params
        )
    }

    fun showIdentifierString(toastKey: String) {
        if (toastKey.isNotEmpty()) {
            val ctx = MossSDK.getContext()
            val strId = ctx.resources.getIdentifier(
                toastKey, "string", ctx.packageName
            )
            L.d(getStr(strId))
            Toaster.show(strId)
        }
    }
}