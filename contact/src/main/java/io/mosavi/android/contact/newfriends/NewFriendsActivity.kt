package io.mosavi.android.contact.newfriends

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.gone
import io.mosavi.android.contact.R
import io.mosavi.android.contact.add.AddContactActivity
import io.mosavi.android.contact.databinding.ActivityNewFriendsBinding
import io.mosavi.android.search.SearchActivity
import com.google.android.material.tabs.TabLayoutMediator

class NewFriendsActivity : BaseActivity<ActivityNewFriendsBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, NewFriendsActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.root.setBackgroundColor(getColor(io.mosavi.android.resource.R.color.bg_color_container))
        binding.newFriendToolbar.initToolbar(R.string.new_friends_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.newFriendToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_contact_add) {
            startActivity(AddContactActivity.intent(this))
        }
        binding.newFriendSearch.setHint(R.string.contacts_search_bar_desc)
        binding.newFriendSearch.setOnClickListener {
            startActivity(SearchActivity.intent(this))
        }
        val fragments = ArrayList<Fragment>()
        fragments.add(FriendTabFragment.newInstance(true))
//        fragments.add(FriendTabFragment.newInstance(false))
        binding.newFriendPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount(): Int {
                return fragments.size
            }

            override fun createFragment(position: Int): Fragment {
                return fragments[position]
            }
        }
        val tabTitles = listOf(R.string.new_friend_moss, R.string.new_friend_other)
        TabLayoutMediator(binding.newFriendTab, binding.newFriendPager) { tab, position ->
            tab.text = getString(tabTitles[position])
        }.attach()
        binding.newFriendTab.gone()
        binding.newFriendPager.offscreenPageLimit = tabTitles.size
        binding.newFriendPager.registerOnPageChangeCallback(object :
            ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                for (s: Fragment in fragments) {
                    if (fragments.indexOf(s) == position) {
                        binding.newFriendTab.setScrollPosition(position, 0f, true)
                    }
                }
            }
        })
    }

    override fun obtainViewBinding(): ActivityNewFriendsBinding {
        return ActivityNewFriendsBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}