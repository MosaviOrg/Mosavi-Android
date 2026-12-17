package io.mosavi.android.contact.group

import android.content.Intent
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.cache.GroupOwnerTransferCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.GroupLeaveFragment
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityGroupMangeBinding
import io.mosavi.android.contact.group.admins.GroupAdminsActivity
import io.mosavi.android.contact.group.vm.GroupManageVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

@RouterAnno(
    path = RouterMap.Contact.Group.Manage.PATH,
)
class GroupManageActivity : BaseVMActivity<GroupManageVM, ActivityGroupMangeBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null

    override fun obtainViewBinding(): ActivityGroupMangeBinding {
        return ActivityGroupMangeBinding.inflate(layoutInflater)
    }

    override fun obtainViewModel(): GroupManageVM {
        return createViewModel<GroupManageVM>().value
    }

    override fun loadData() {
        binding.groupManageToolbar.initToolbar(R.string.group_manage_group_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.groupManageAllowShareTitle.setText(R.string.group_manage_group_allow_sharing)
        binding.groupManageAllowShareDesc.setText(R.string.group_manage_sharing_desc)
        binding.groupManageJoinRequest.setItem(R.string.group_select_join_request_title)
        binding.groupManageDisband.setText(R.string.group_manage_disband)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            binding.groupManageAllowShare.isChecked = it.data.requireReview
                            binding.groupManageAllowShare.setOnCheckedChangeListener { _, isChecked ->
                                showLoadingDialog()
                                viewModel.updateGroupShare(groupId, isChecked, {
                                    dismissLoadingDialog()
                                }, {
                                    dismissLoadingDialog()
                                })
                            }
                            val me = UserManager.getCurrentUserProfile()?.pubkey
                            val owner = GroupMemberRepo.instance.queryGroupOwner(groupId)?.pubkey
                            binding.groupManageTransfer.visible(owner == me)
                            binding.groupManageDisband.visible(owner == me)
                            if (owner == me) { //Show group management options to the owner or group admins
                                binding.groupManageManager.visible(true)
                            } else {
                                GroupMemberRepo.instance.querySync(groupId, me)
                                    ?.let { groupMember ->
                                        binding.groupManageManager.visible(
                                            groupMember.role == GroupMemberRole.ADMIN.value
                                        )
                                    }
                            }

                            binding.groupManageDisband.setOnClickListener { _ ->
                                GroupLeaveFragment.newInstance(
                                    it.data.name, GroupLeaveFragment.TYPE_DISBAND, ConversationRoomType.PRIVATE_GROUP
                                ).show(supportFragmentManager, GroupLeaveFragment.TAG)
                                supportFragmentManager.setFragmentResultListener(
                                    GroupLeaveFragment.REQUEST_KEY, this@GroupManageActivity
                                ) { _, bundle ->
                                    if (bundle.getBoolean(GroupLeaveFragment.IS_LEAVE)) {
                                        viewModel.disbandGroup(groupId, { e ->
                                            Toaster.show(e.message)
                                        }, {
                                            Router.with(this@GroupManageActivity)
                                                .host(RouterMap.App.HOST).path(RouterMap.App.PATH)
                                                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                                .forward {
                                                    this@GroupManageActivity.onBackPressedDispatcher.onBackPressed()
                                                }
                                        })
                                    }

                                }
                            }
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        binding.groupManageManager.setItem(getStr(R.string.group_manage_admin_menu))
        binding.groupManageTransfer.setItem(R.string.group_transfer_ownership_menu)
        binding.groupManageTransfer.setOnSingleClickListener {
            if (isGroupOwnerTransferPending()) {
                startActivity(
                    GroupOwnerTransferActivity.intent(
                        this, groupId,
                    )
                )
            } else {
                Router.with(this).host(RouterMap.Contact.HOST).path(RouterMap.Contact.Select.PATH)
                    .putInt(
                        RouterMap.Contact.Select.Params.TYPE,
                        RouterMap.Contact.Select.Type.SELECT_SINGLE
                    ).putString(
                        RouterMap.Contact.Select.Params.ACTION,
                        RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER
                    ).putString(
                        RouterMap.Contact.Select.Params.GROUP_ID, groupId
                    ).requestCodeRandom().forwardForTargetIntent { intent ->
                        val selected =
                            intent.getStringArrayExtra(RouterMap.Contact.Select.Params.SELECTED_PUBKEYS)
                        if (!selected.isNullOrEmpty()) {
                            showLoadingDialog()
                            val me = UserManager.getCurrentUserProfile()
                            GroupOperateManager.transferGroupOwner(
                                lifecycleScope, me, groupId, selected.getOrNull(0), {
                                    dismissLoadingDialog()
                                }) {
                                showPendingTransfer()
                                dismissLoadingDialog()
                            }
                        }
                    }
            }
        }
        binding.groupManageManager.setOnSingleClickListener {
            startActivity(GroupAdminsActivity.intent(this, groupId))
        }
        binding.groupManageJoinRequest.setOnClickListener {
            Router.with(this).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Group.JoinRequest.PATH).putString(
                    RouterMap.Contact.Group.Params.GROUP_ID, groupId
                ).forward()
        }
        viewModel.load(this, groupId)
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(GroupOwnerTransferEvent::class).collect { event ->
                event.items.forEach { i ->
                    if (groupId == i.groupId) {
                        if (binding.groupManageTransfer.isVisible && i.status == GroupOwnerTransferStatus.ACCEPTED.status) {
                            finish()
                        } else if (i.status == GroupOwnerTransferStatus.REJECTED.status || i.status == GroupOwnerTransferStatus.CANCELED.status || i.status == GroupOwnerTransferStatus.EXPIRED.status) {
                            binding.groupManageTransfer.setContent("")
                        } else if (i.status == GroupOwnerTransferStatus.PENDING.status) {
                            showGroupTransferPendingStatus()
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        showPendingTransfer()
    }

    private fun showPendingTransfer() {
        if (isGroupOwnerTransferPending()) {
            showGroupTransferPendingStatus()
        } else {
            binding.groupManageTransfer.setContent("")
        }
    }

    private fun showGroupTransferPendingStatus() {
        binding.groupManageTransfer.setContent(R.string.group_transfer_ownership_menu_status_awaiting_recipient_confirmation)
        binding.groupManageTransfer.setContentStyle(
            io.mosavi.android.resource.R.color.friend_color3,
            io.mosavi.android.resource.R.dimen.font_body_small
        )
    }

    private fun isGroupOwnerTransferPending(): Boolean {
        return GroupOwnerTransferCache.getGroupApply(groupId)?.let { t ->
            t.status == GroupOwnerTransferStatus.PENDING.status && t.applyId.isNotEmpty()
        } ?: run {
            false
        }
    }

}