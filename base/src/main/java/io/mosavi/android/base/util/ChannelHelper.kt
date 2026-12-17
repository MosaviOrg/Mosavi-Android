package io.mosavi.android.base.util

import android.view.Gravity
import androidx.fragment.app.FragmentManager
import io.mosavi.android.base.R
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.sdk.model.getStr

object ChannelHelper {

    fun showBlockMemberDialog(fragmentManager: FragmentManager?) {
        if (fragmentManager == null) return
        val lines =
            getStr(R.string.channel_ban_confirm_popup_content)
        val f = AlertDialogFragment.newInstance(
            R.string.channel_profile_manage_ban_menu,
            lines,
            R.string.universal_cancel_button,
            R.string.universal_ok_button,
            positiveColorRes = io.mosavi.android.resource.R.color.error_color,
            contentGravity = (Gravity.START or Gravity.CENTER_VERTICAL)
        )
        f.show(fragmentManager, AlertDialogFragment.TAG)
    }
}