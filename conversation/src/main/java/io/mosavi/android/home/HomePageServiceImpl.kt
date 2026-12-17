package io.mosavi.android.home

import android.content.Intent
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.home.model.HomeScroll
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import com.xiaojinzi.component.anno.ServiceAnno
import java.util.concurrent.ConcurrentLinkedDeque

@ServiceAnno(value = [MainPageService::class], name = [RouterMap.Tab.TAB_HOME])
class HomePageServiceImpl : MainPageService {

    private var listeners = ConcurrentLinkedDeque<OnMainBadgeListener>()
    private var unReadMap = hashMapOf<String, Int>()
    override fun getName(): String {
        return "home"
    }

    override fun setBadge(map: HashMap<String, Int>) {
        unReadMap = map
        listeners.forEach { i ->
            i.onBadgeChange(map)
        }
    }

    override fun getBadge(): HashMap<String, Int> {
        return unReadMap
    }

    override fun getFragment(insets: Insets): Fragment {
        return HomeFragment.newInstance(
            insets = intArrayOf(insets.left, insets.top, insets.right, insets.bottom)
        )
    }

    override fun fragmentRefresh() {

    }

    override fun getIcon(): Int {
        return R.drawable.ic_tab_home
    }

    override fun getTitle(): String {
        return getStr(io.mosavi.android.home.R.string.chats_tab_name)
    }

    override fun onIntent(intent: Intent) {

    }

    override fun addOnMainBadgeListener(listener: OnMainBadgeListener) {
        listeners.add(listener)
    }

    override fun removeOnMainBadgeListener(listener: OnMainBadgeListener) {
        listeners.remove(listener)
    }

    override fun onDestroy() {
        listeners.clear()
    }

    override fun onScroll() {
        super.onScroll()
        CoroutineEventBus.tryPost(HomeScroll())
    }
}