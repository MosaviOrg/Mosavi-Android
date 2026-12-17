package io.mosavi.android.contact.group

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.brv.BindingAdapter
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.GroupOwnerTransferUnreadEvent
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.adapter.ContactAdapter
import io.mosavi.android.contact.databinding.ActivityGroupsBinding
import io.mosavi.android.contact.group.vm.GroupsVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import com.google.android.material.badge.BadgeDrawable
import com.google.android.material.badge.BadgeUtils
import com.google.android.material.badge.ExperimentalBadgeUtils
import kotlinx.coroutines.launch

class GroupsActivity : BaseVMActivity<GroupsVM, ActivityGroupsBinding>() {

    private var adapter: BindingAdapter? = null

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, GroupsActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel(): GroupsVM {
        return createViewModel<GroupsVM>().value
    }

    @OptIn(ExperimentalBadgeUtils::class)
    override fun loadData() {
        binding.groupsToolbar.initToolbar(R.string.contacts_group_chats_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.groupsToolbar.setRightMenu(io.mosavi.android.resource.R.drawable.ic_menu_group_notices) {
            startActivity(GroupOwnerTransferListActivity.intent(this))
        }
        adapter = ContactAdapter(
            RouterMap.Contact.Select.Type.GROUPS,
            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE,
            this,
            binding.groupsRecycler,
            UserManager.getCurrentUserProfile()?.pubkey,
            null,
            null
        ).adapter

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            L.d(it.data.toJson())
                            adapter?.models = it.data
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.load(this)
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(GroupOwnerTransferUnreadEvent::class)
                .collect { event ->
                    binding.groupsToolbar.binding.toolbarMenuImg.post {
                        binding.groupsToolbar.binding.toolbarMenuImg.overlay.clear()
                        if (event.unreadCount > 0) {
                            BadgeDrawable.create(this@GroupsActivity).apply {
                                badgeGravity = BadgeDrawable.TOP_END
                                horizontalOffset = (20).dp2px()
                                verticalOffset = (16).dp2px()
                                backgroundColor =
                                    ContextCompat.getColor(
                                        this@GroupsActivity,
                                        io.mosavi.android.resource.R.color.error_color
                                    )
                                isVisible = true
                                badgeTextColor =
                                    ContextCompat.getColor(
                                        this@GroupsActivity,
                                        io.mosavi.android.resource.R.color.white_1
                                    )
                                setBounds(0, 0, 18.dp2px(), 18.dp2px())
                                BadgeUtils.attachBadgeDrawable(
                                    this,
                                    binding.groupsToolbar.binding.toolbarMenuImg
                                )
                            }
                        }
                    }
                }
        }
    }

    override fun obtainViewBinding(): ActivityGroupsBinding {
        return ActivityGroupsBinding.inflate(layoutInflater)
    }

    override fun getEdge(systemBars: Insets): Insets {
        binding.groupsRecycler.setPadding(0, 0, 0, systemBars.bottom)
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}