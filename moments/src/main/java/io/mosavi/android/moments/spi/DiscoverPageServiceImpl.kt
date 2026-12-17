package io.mosavi.android.moments.spi

import android.content.Intent
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.moments.R
import io.mosavi.android.moments.ui.moments.DiscoverFragment
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [MainPageService::class], name = [RouterMap.Tab.TAB_DISCOVER])
class DiscoverPageServiceImpl : MainPageService {

    private var map = hashMapOf<String, Int>()

    override fun getName(): String {
        return "discover"
    }

    override fun setBadge(map: HashMap<String, Int>) {
        this.map = map
    }

    override fun getBadge(): HashMap<String, Int> {
        return map
    }


    override fun getFragment(insets: Insets): Fragment {
        return DiscoverFragment.newInstance(
            insets = intArrayOf(insets.left, insets.top, insets.right, insets.bottom)
        )
    }

    override fun fragmentRefresh() {

    }

    override fun getIcon(): Int {
        return io.mosavi.android.resource.R.drawable.ic_tab_moments
    }


    override fun getTitle(): String {
        return getStr(R.string.discover_tab_name)
    }

    override fun onIntent(intent: Intent) {

    }

    override fun addOnMainBadgeListener(listener: OnMainBadgeListener) {

    }

    override fun removeOnMainBadgeListener(listener: OnMainBadgeListener) {

    }

    override fun onDestroy() {

    }
}