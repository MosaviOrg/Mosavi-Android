package io.mosavi.android.home.widget

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.PopupWindow
import androidx.core.widget.PopupWindowCompat
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.getDimensionPixelSizeByAttr
import io.mosavi.android.home.R
import io.mosavi.android.home.model.HomeAddItem
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.kv.MossKVKeys
import io.mosavi.android.toolkit.qr.QRScanActivity
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router

class HomeAddWindow(private val context: Context) : PopupWindow() {

    init {
        isFocusable = true
        contentView = HomeAddWindowView(context)
        width = 148.dp2px()
        height = ViewGroup.LayoutParams.WRAP_CONTENT
        isOutsideTouchable = true
        val items = listOf(
            HomeAddItem.NEW_CHAT, HomeAddItem.ADD_CONTACT, HomeAddItem.NEW_CHANNEL, HomeAddItem.SCAN
        )
        (contentView as HomeAddWindowView).setItem(items) {
            dismiss()
            when (it) {
                HomeAddItem.NEW_CHAT -> {
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_CREATE
                        ).forward()
                }

                HomeAddItem.ADD_CONTACT -> {
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Add.PATH).forward()
                }

                HomeAddItem.SCAN -> {
                    if (MossSDK.hasCallingRoom()) {
                        Toaster.show(R.string.video_call_toast_feature_block)
                        return@setItem
                    }
                    context.startActivity(QRScanActivity.intent(context))
                }

                HomeAddItem.NEW_CHANNEL -> {
                    val key = if (MossKV.getSecretKV()
                            .getBoolean(MossKVKeys.ALREADY_CREATED_CHANNEL_KEY, false)
                    ) {
                        ChannelRoute.CreateOrDetail()
                    } else {
                        ChannelRoute.Intro
                    }
                    Nav3Launcher.launch(context, key)
                }
            }
        }
    }

    fun show(anchor: View) {
        PopupWindowCompat.setOverlapAnchor(this, true)
        val actionbarSize = context.getDimensionPixelSizeByAttr(android.R.attr.actionBarSize)
        PopupWindowCompat.showAsDropDown(
            this, anchor, -(108.dp2px()), actionbarSize - 10.dp2px(), Gravity.NO_GRAVITY
        )
    }

}