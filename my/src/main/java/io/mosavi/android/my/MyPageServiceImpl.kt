package io.mosavi.android.my

import android.content.Intent
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [MainPageService::class], name = [RouterMap.Tab.TAB_MY])
class MyPageServiceImpl : MainPageService {

    override fun getName(): String {
        return "my"
    }

    override fun setBadge(map: HashMap<String, Int>) {

    }

    override fun getBadge(): HashMap<String, Int> {
        return hashMapOf()
    }


    override fun getFragment(insets: Insets): Fragment {
        return MyFragment.newInstance(
            insets = intArrayOf(insets.left, insets.top, insets.right, insets.bottom)
        )
    }

    override fun fragmentRefresh() {

    }

    override fun getIcon(): Int {
        return io.mosavi.android.resource.R.drawable.ic_tab_my
    }


    override fun getTitle(): String {
        return getStr(R.string.me_tab_name)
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