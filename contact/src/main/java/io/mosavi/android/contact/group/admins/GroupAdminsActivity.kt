package io.mosavi.android.contact.group.admins

import android.content.Context
import android.content.Intent
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.eventbus.RemoveGroupManagerEvent
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.adapter.GroupManagersAdapter
import io.mosavi.android.contact.databinding.ActivityGroupAdminsBinding
import io.mosavi.android.base.widget.makeBulletAttributedText
import io.mosavi.android.contact.group.vm.GroupAdminsVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Group.Admins.PATH)
class GroupAdminsActivity : BaseVMActivity<GroupAdminsVM, ActivityGroupAdminsBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null

    var adapter: GroupManagersAdapter? = null

    companion object {
        fun intent(context: Context, groupId: String?): Intent {
            return Intents.Builder().setClass(context, GroupAdminsActivity::class.java)
                .add("groupId", groupId).toIntent()
        }
    }

    override fun obtainViewModel(): GroupAdminsVM {
        return createViewModel<GroupAdminsVM>().value
    }

    override fun obtainViewBinding(): ActivityGroupAdminsBinding {
        return ActivityGroupAdminsBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        binding.groupAdminsToolbar.initToolbar("", false) {
            finish()
        }

        val tips = getString(
            R.string.group_manage_admin_permissions_and_limit_tips,
            RemoteConfigUtils.getChatConfig().groupAdminMaxCount.toString()
        ).split("\n")
        binding.groupAdminsTips.text = makeBulletAttributedText(this, tips)

        val me = UserManager.getCurrentUserProfile()?.pubkey
        val isOwner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey == me

        adapter = GroupManagersAdapter(
            this@GroupAdminsActivity, binding.rvGroupAdmins, groupId, isOwner
        )
        setGroupAdmins(isOwner)
        lifecycleScope.launch { //Call the remove group admin API
            CoroutineEventBus.subscribe(RemoveGroupManagerEvent::class).collect { event ->
                removeGroupManager(event.pubkey)
            }
        }
        lifecycleScope.launch {
            viewModel.uiSharedState.collect {
                when (it) {
                    is UiState.Loading -> {
                        showLoadingDialog()
                    }

                    is UiState.Success -> {
                        dismissLoadingDialog()
                        setGroupAdmins(isOwner)
                    }

                    is UiState.Error -> {
                        dismissLoadingDialog()
                    }

                    else -> {}
                }
            }
        }
        viewModel.load(this, groupId)
    }

    private fun setGroupAdmins(isOwner: Boolean) {
        val admins = GroupMemberRepo.instance.queryAdminsSync(groupId) ?: emptyList()
        adapter?.adapter?.models = buildList {
            // The add entry is always the first item and is no longer hidden at the limit (the adapter renders it grayed out and not clickable)
            if (isOwner) add(EmptyItem(R.string.group_manage_admin_add_member))
            addAll(admins)
        }
    }

    fun removeGroupManager(pubkey: String) {
        viewModel.removeGroupAdmins(groupId, arrayOf(pubkey))
    }

}