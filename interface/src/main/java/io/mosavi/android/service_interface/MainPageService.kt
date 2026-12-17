package io.mosavi.android.service_interface

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment

interface MainPageService {

    fun getName(): String

    fun setBadge(map: HashMap<String, Int>)

    fun getBadge(): HashMap<String, Int>

    fun getFragment(insets: Insets): Fragment

    fun fragmentRefresh()

    @DrawableRes
    fun getIcon(): Int

    fun getTitle(): String

    fun onIntent(intent: Intent)

    fun addOnMainBadgeListener(listener: OnMainBadgeListener)

    fun removeOnMainBadgeListener(listener: OnMainBadgeListener)

    fun onDestroy()

    fun onScroll() {}
}