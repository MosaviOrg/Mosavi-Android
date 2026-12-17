package io.mosavi.android.contact.channel

import android.content.Context
import android.content.Intent
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.base.widget.makeBulletAttributedText
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelOwnerTransferVM
import io.mosavi.android.contact.databinding.ActivityGroupTransferBinding
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferAction
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferItem
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Channel transfer action page (info display + three-state actions).
 *
 * Reuses the group's [ActivityGroupTransferBinding] and i18n strings; role branching follows
 * [io.mosavi.android.contact.group.GroupOwnerTransferActivity]:
 * - Owner view: shows the "Withdraw Invitation" button + awaiting-confirmation status + owner tips
 * - Recipient view: shows the "Accept / Decline" buttons + recipient tips
 *
 * The role is determined by `fromOwnerPubkey == current user pubkey` (no channel member table lookup; the channel item's own fields are enough).
 *
 * Channel transfer state sync is handled by `ChannelOwnerTransferEvent`; the page finishes directly after a successful action.
 */
@RouterAnno(
    path = RouterMap.Contact.Channel.Transfer.PATH,
)
class ChannelOwnerTransferActivity :
    BaseVMActivity<ChannelOwnerTransferVM, ActivityGroupTransferBinding>() {

    companion object {
        private const val EXTRA_ITEM = "transferItem"

        fun intent(context: Context, item: ChannelOwnerTransferItem): Intent {
            return Intents.Builder().setClass(context, ChannelOwnerTransferActivity::class.java)
                .add(EXTRA_ITEM, item).toIntent()
        }
    }

    @AttrValueAutowiredAnno
    var transferItem: ChannelOwnerTransferItem? = null

    @AttrValueAutowiredAnno
    var channelId: String? = null

    private val requestKey = UUID.randomUUID().toString()

    override fun obtainViewModel(): ChannelOwnerTransferVM =
        createViewModel<ChannelOwnerTransferVM>().value

    override fun obtainViewBinding(): ActivityGroupTransferBinding =
        ActivityGroupTransferBinding.inflate(layoutInflater)

    override fun loadData() {
        binding.groupManageTransferToolbar.initToolbar(
            0, false
        ) { onBackPressedDispatcher.onBackPressed() }
        val direct = transferItem
        if (direct != null) {
            renderItem(direct)
            return
        }
        // When opened with only a channelId, completing the item needs a DB query, so do it on the IO thread and then render on the main thread
        lifecycleScope.launch {
            val item = withContext(Dispatchers.IO) { buildItemFromChannelId() }
            if (item == null) {
                finish()
                return@launch
            }
            renderItem(item)
        }
    }

    private fun renderItem(item: ChannelOwnerTransferItem) {
        binding.groupManageTransferTitle.setText(R.string.channel_transfer_ownership_transfer_menu)
        binding.groupManageTransferDeadline.text = getStr(
            R.string.channel_transfer_ownership_page_invite_pending_expiry_text,
            TimeUtils.getYYYYMMDDHHmmssByMs(item.expiredAt),
        )

        val mePubkey = UserManager.getCurrentUserProfile()?.pubkey
        val isOwner = mePubkey != null && mePubkey == item.fromOwnerPubkey
        if (isOwner) {
            bindOwnerView(item)
        } else {
            bindRecipientView(item)
        }

        supportFragmentManager.setFragmentResultListener(requestKey, this) { requestKey, bundle ->
            if (requestKey == this@ChannelOwnerTransferActivity.requestKey && bundle.getBoolean(
                    AlertDialogFragment.RESULT_IS_POSITIVE_KEY
                )
            ) {
                viewModel.applyAction(
                    item.channelId, item.applyId, ChannelOwnerTransferAction.CANCEL
                )
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { state ->
                    when (state) {
                        is UiState.Loading -> showLoadingDialog()
                        is UiState.Success -> {
                            dismissLoadingDialog()
                            setResult(RESULT_OK)
                            finish()
                        }

                        is UiState.Error -> {
                            Toaster.show(state.e.message)
                            dismissLoadingDialog()
                            if (state.e.code == ApiError.CHANNEL_OWNER_TRANSFER_INVALIDATE_ERROR) {
                                ChannelOwnerTransferCache.removeCache(item.channelId)
                                CoroutineEventBus.post(
                                    ChannelOwnerTransferEvent(
                                        ChannelOwnerTransferCache.getAllApplies()
                                    )
                                )
                                finish()
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    /**
     * Owner view: shows the recipient info with a single "Withdraw Invitation" button that needs confirmation.
     */
    private fun bindOwnerView(item: ChannelOwnerTransferItem) {
        binding.groupManageTransferConfirm.visible()
        binding.groupManageTransferReject.invisible()
        binding.groupManageTransferStatus.visible()
        binding.groupManageTransferStatus.setText(
            R.string.group_transfer_ownership_menu_status_awaiting_recipient_confirmation
        )
        binding.groupManageTransferConfirm.setText(
            R.string.group_transfer_ownership_page_invite_pending_withdraw_btn
        )
        val tips = getStr(R.string.channel_transfer_ownership_page_invite_pending_tips).split("\n")
        binding.groupManageTransferTips.text = makeBulletAttributedText(this, tips)
        lifecycleScope.launch {
            val recipient = withContext(Dispatchers.IO) {
                ChannelMemberRepo.instance.queryUserDto(item.channelId, item.toOwnerPubkey)
            }
            binding.groupManageTransferUserName.text = recipient?.getShowName(item.toOwnerPubkey)
            binding.groupManageTransferUserAvatar.avatar(item.toOwnerPubkey, recipient?.picture)
            binding.groupManageTransferConfirm.setOnSingleClickListener {
                AlertDialogFragment.newInstance(
                    null,
                    getStr(
                        R.string.channel_transfer_ownership_page_withdraw_invitation_confirm_popup_content,
                        recipient?.getShowName(item.toOwnerPubkey) ?: "",
                    ),
                    R.string.universal_cancel_button,
                    R.string.universal_ok_button,
                    requestKey,
                ).show(supportFragmentManager, AlertDialogFragment.TAG)
            }
        }
    }

    /**
     * Recipient view: shows the channel info with two buttons, "Accept / Decline", which trigger the action directly.
     */
    private fun bindRecipientView(item: ChannelOwnerTransferItem) {
        binding.groupManageTransferUserName.text = item.channelName
        lifecycleScope.launch {
            val memberCount = withContext(Dispatchers.IO) {
                ChannelMetadataRepo.instance.query(item.channelId)?.memberCount ?: 0
            }
            val suffix = getString(io.mosavi.android.base.R.string.universal_count_suffix_format, memberCount)
            val text = "${item.channelName.orEmpty()}$suffix"
            binding.groupManageTransferUserName.text = text
            binding.groupManageTransferUserName.doOnPreDraw {
                try {
                    val layout = binding.groupManageTransferUserName.layout ?: return@doOnPreDraw
                    if (layout.getEllipsisCount(0) > 0) {
                        val end = layout.getEllipsisStart(0) - suffix.length
                        if (end > 0) {
                            val nt = MessageUtil.subString(text, end)
                            binding.groupManageTransferUserName.text = "$nt...$suffix"
                        }
                    }
                } catch (e: Exception) {
                    L.e(e)
                }
            }
        }
        binding.groupManageTransferUserAvatar.avatarChannel(item.channelAvatar)
        binding.groupManageTransferConfirm.visible()
        binding.groupManageTransferReject.visible()
        binding.groupManageTransferStatus.gone()
        binding.groupManageTransferConfirm.setText(
            R.string.group_transfer_ownership_page_invite_pending_accept_btn
        )
        binding.groupManageTransferReject.setText(
            R.string.group_transfer_ownership_page_invite_pending_decline_btn
        )
        val tips = getStr(
            R.string.channel_transfer_ownership_page_invite_pending_tips_recipient
        ).split("\n")
        binding.groupManageTransferTips.text = makeBulletAttributedText(this, tips)
        binding.groupManageTransferConfirm.setOnSingleClickListener {
            viewModel.applyAction(item.channelId, item.applyId, ChannelOwnerTransferAction.ACCEPT)
        }
        binding.groupManageTransferReject.setOnSingleClickListener {
            viewModel.applyAction(item.channelId, item.applyId, ChannelOwnerTransferAction.REJECT)
        }
    }

    /**
     * When opened from the transfer banner at the top of the conversation, only [channelId] is provided; builds [ChannelOwnerTransferItem] from the local cache + member/metadata.
     *
     * `fromOwnerPubkey` is the channel's current owner (channels don't store ownerPubkey separately; the owner is expressed via member role);
     * `createdAt` defaults to 0 (not needed for display here). Returns null if there is no [channelId], no local transfer cache, or the owner can't be found.
     */
    private fun buildItemFromChannelId(): ChannelOwnerTransferItem? {
        val cid = channelId ?: return null
        val res = ChannelOwnerTransferCache.getChannelApply(cid) ?: return null
        val ownerPubkey = ChannelMemberRepo.instance.queryOwner(cid)?.pubkey ?: return null
        val metadata = ChannelMetadataRepo.instance.query(cid)
        val to = ChannelMemberRepo.instance.queryUserDto(
            cid, res.targetPubkey
        )
        val from = ChannelMemberRepo.instance.queryUserDto(
            cid, ownerPubkey
        )
        return ChannelOwnerTransferItem(
            channelId = cid,
            applyId = res.applyId,
            fromOwnerPubkey = ownerPubkey,
            toOwnerPubkey = res.targetPubkey,
            status = res.status,
            createdAt = 0,
            expiredAt = res.expiredAt,
            channelName = metadata?.name,
            channelAvatar = metadata?.picture,
            fromName = from?.getShowName(ownerPubkey),
            toName = to?.getShowName(res.targetPubkey),
        )
    }
}
