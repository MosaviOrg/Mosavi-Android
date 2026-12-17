package io.mosavi.android.contact.group

import android.content.Context
import android.content.Intent
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.cache.GroupOwnerTransferCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.GroupOperateManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.GroupOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.base.widget.makeBulletAttributedText
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityGroupTransferBinding
import io.mosavi.android.contact.group.vm.GroupOwnerTransferVM
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.GroupOwnerTransferActionReq
import io.mosavi.android.sdk.model.res.GroupOwnerTransferItem
import io.mosavi.android.sdk.model.res.GroupOwnerTransferRes
import io.mosavi.android.sdk.model.res.GroupOwnerTransferStatus
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.launch
import java.util.UUID

@RouterAnno(
    path = RouterMap.Contact.Group.Transfer.PATH,
)
class GroupOwnerTransferActivity :
    BaseVMActivity<GroupOwnerTransferVM, ActivityGroupTransferBinding>() {

    @AttrValueAutowiredAnno
    var groupId: String? = null

    @AttrValueAutowiredAnno
    var groupOwnerTransferItem: GroupOwnerTransferItem? = null

    var groupOwnerTransfer: GroupOwnerTransferRes? = null

    companion object {
        fun intent(context: Context, groupId: String?): Intent {
            return Intents.Builder().setClass(context, GroupOwnerTransferActivity::class.java)
                .add("groupId", groupId).toIntent()
        }

        fun intent(context: Context, groupOwnerTransferItem: GroupOwnerTransferItem): Intent {
            return Intents.Builder().setClass(context, GroupOwnerTransferActivity::class.java)
                .add("groupOwnerTransferItem", groupOwnerTransferItem).toIntent()
        }
    }

    override fun obtainViewModel(): GroupOwnerTransferVM {
        return createViewModel<GroupOwnerTransferVM>().value
    }

    override fun obtainViewBinding(): ActivityGroupTransferBinding {
        return ActivityGroupTransferBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        binding.groupManageTransferToolbar.initToolbar(0, false) {
            onBackPressedDispatcher.onBackPressed()
        }
        groupOwnerTransfer = if (groupId != null) {
            GroupOwnerTransferCache.getGroupApply(groupId)
        } else if (groupOwnerTransferItem != null) {
            groupOwnerTransferItem?.let { item ->
                groupId = item.groupId
                val cache = GroupOwnerTransferCache.getGroupApply(groupId)
                GroupOwnerTransferRes(
                    null,
                    item.groupId,
                    item.applyId,
                    item.toOwnerPubkey,
                    cache?.expiredAt ?: 0,
                    item.status
                )
            } ?: run { null }
        } else {
            null
        }
        if (groupOwnerTransfer == null) {
            finish()
            return
        }
        val me = UserManager.getCurrentUserProfile()
        val groupMe = GroupMemberRepo.instance.queryDtoSync(groupId, me?.pubkey)
        val rk = UUID.randomUUID().toString()
        if (groupMe?.role == GroupMemberRole.OWNER.value) {
            // The original owner sees the recipient's info
            val pubkey = groupOwnerTransfer?.targetPubkey
            val gm = GroupMemberRepo.instance.queryDtoSync(groupId, pubkey)
            binding.groupManageTransferUserName.text = gm?.getShowName(pubkey)
            binding.groupManageTransferUserAvatar.avatar(pubkey, gm?.picture)
            binding.groupManageTransferConfirm.visible()
            binding.groupManageTransferReject.invisible()
            binding.groupManageTransferStatus.visible()
            binding.groupManageTransferStatus.setText(R.string.group_transfer_ownership_menu_status_awaiting_recipient_confirmation)
            binding.groupManageTransferConfirm.setText(R.string.group_transfer_ownership_page_invite_pending_withdraw_btn)
            val tips = getStr(
                R.string.group_transfer_ownership_page_invite_pending_tips,
            ).split("\n")
            binding.groupManageTransferTips.text = makeBulletAttributedText(this, tips)
            binding.groupManageTransferConfirm.setOnSingleClickListener {
                AlertDialogFragment.newInstance(
                    null, getStr(
                        R.string.group_transfer_ownership_page_withdraw_invitation_confirm_popup_content,
                        gm?.getShowName(gm.pubkey) ?: ""
                    ), R.string.universal_cancel_button, R.string.universal_ok_button, rk
                ).show(supportFragmentManager, AlertDialogFragment.TAG)
            }
            lifecycleScope.launch {
                CoroutineEventBus.subscribeSticky(GroupOwnerTransferEvent::class).collect { event ->
                    event.items.forEach { i ->
                        if (groupId == i.groupId) {
                            if (i.status == GroupOwnerTransferStatus.ACCEPTED.status || i.status == GroupOwnerTransferStatus.REJECTED.status || i.status == GroupOwnerTransferStatus.EXPIRED.status) {
                                finish()
                            }
                        }
                    }
                }
            }
        } else {
            // The recipient sees the group name and member count
            val meta = GroupMetadataRepo.instance.queryDtoSync(groupId)
            val showCount = " (${meta?.count})"
            val text = "${meta?.groupName()}$showCount"

            binding.groupManageTransferUserName.text = text
            binding.groupManageTransferUserName.doOnPreDraw {
                try {
                    val layout = binding.groupManageTransferUserName.layout
                    if (layout.getEllipsisCount(0) > 0) {
                        layout?.getEllipsisStart(0)?.let { p ->
                            val countLength = showCount.length
                            val end = p - countLength
                            if (end > 0) {
                                val nt = MessageUtil.subString(text, end)
                                binding.groupManageTransferUserName.text = "$nt...$showCount"
                            }
                        }
                    }
                } catch (e: Exception) {
                    L.e(e)
                }
            }
            binding.groupManageTransferUserAvatar.avatarGroup(meta?.picture)
            binding.groupManageTransferConfirm.visible()
            binding.groupManageTransferReject.visible()
            binding.groupManageTransferConfirm.setText(R.string.group_transfer_ownership_page_invite_pending_accept_btn)
            binding.groupManageTransferReject.setText(R.string.group_transfer_ownership_page_invite_pending_decline_btn)
            binding.groupManageTransferStatus.gone()
            val tips = getStr(
                R.string.group_transfer_ownership_page_invite_pending_tips_recipient,
            ).split("\n")
            binding.groupManageTransferTips.text = makeBulletAttributedText(this, tips)
            binding.groupManageTransferReject.setOnSingleClickListener {
                handleTransfer(GroupOwnerTransferActionReq.REJECT)
            }
            binding.groupManageTransferConfirm.setOnSingleClickListener {
                handleTransfer(GroupOwnerTransferActionReq.ACCEPT)
            }
        }
        binding.groupManageTransferTitle.setText(R.string.group_transfer_ownership_menu)
        groupOwnerTransfer?.expiredAt?.let { t ->
            if (t != 0L) {
                binding.groupManageTransferDeadline.text = getStr(
                    R.string.group_transfer_ownership_page_invite_pending_expiry_text,
                    TimeUtils.getYYYYMMDDHHmmssByMs(t)
                )
            }
        }
        supportFragmentManager.setFragmentResultListener(
            rk, this
        ) { requestKey, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY) && requestKey == rk) {
                handleTransfer(GroupOwnerTransferActionReq.CANCEL)
            }
        }
        lifecycleScope.launch {
            CoroutineEventBus.subscribeSticky(GroupOwnerTransferEvent::class).collect { event ->
                event.items.forEach { i ->
                    if (groupId == i.groupId) {
                        if (i.status == GroupOwnerTransferStatus.CANCELED.status) {
                            finish()
                        }
                    }
                }
            }
        }
    }

    private fun handleTransfer(action: GroupOwnerTransferActionReq) {
        val me = UserManager.getCurrentUserProfile()
        showLoadingDialog()
        GroupOperateManager.transferApplyGroupOwner(
            lifecycleScope, me, groupId, groupOwnerTransfer?.applyId, action, {
                dismissLoadingDialog()
                setResult(RESULT_OK)
                if (it is ApiError.GroupOwnerTransferInvalidateError) {
                    finish()
                }
            }) {
            dismissLoadingDialog()
            finish()
        }
    }

}