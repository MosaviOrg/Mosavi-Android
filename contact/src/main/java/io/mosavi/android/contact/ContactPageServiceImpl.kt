package io.mosavi.android.contact

import android.content.Intent
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.service_interface.MainPageService
import io.mosavi.android.service_interface.OnMainBadgeListener
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [MainPageService::class], name = [RouterMap.Tab.TAB_CONTACT])
class ContactPageServiceImpl : MainPageService {

    private var listeners = mutableListOf<OnMainBadgeListener>()

    private var newFriendMap = hashMapOf<String, Int>()

    private var fragment: ContactListFragment? = null

    override fun getName(): String {
        return "contact"
    }

    override fun setBadge(map: HashMap<String, Int>) {
        newFriendMap = map
        listeners.forEach {
            it.onBadgeChange(map)
        }
    }

    override fun getBadge(): HashMap<String, Int> {
        return newFriendMap
    }

    override fun getFragment(insets: Insets): Fragment {
        fragment = ContactListFragment.newInstance(
            insets = intArrayOf(insets.left, insets.top, insets.right, insets.bottom)
        )
        return fragment!!
    }

    override fun fragmentRefresh() {
        fragment?.reload()
    }

    override fun getIcon(): Int {
        return R.drawable.ic_tab_contact
    }


    override fun getTitle(): String {
        return getStr(io.mosavi.android.contact.R.string.contacts_tab_name)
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
        fragment?.onDestroy()
        fragment = null
        listeners.clear()
    }
}