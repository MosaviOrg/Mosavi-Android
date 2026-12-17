package io.mosavi.android.contact.channel

import android.content.Context
import android.content.Intent
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.drake.brv.BindingAdapter
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelNotificationVM
import io.mosavi.android.contact.databinding.ActivityChannelNotificationBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactEmptyBinding
import io.mosavi.android.contact.databinding.RecyclerItemGroupOwnerTransferBinding
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.ChannelNoticeItem
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.util.TimeUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class ChannelNotificationActivity :
    BaseVMActivity<ChannelNotificationVM, ActivityChannelNotificationBinding>() {

    companion object {

        private const val OPTION_MENU_DELETE = 1
        private const val OPTION_MENU_NOTICE_ID = "notice_id"

        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, ChannelNotificationActivity::class.java)
                .toIntent()
        }
    }

    private val refreshResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            when (result.resultCode) {
                RESULT_OK -> {
                    viewModel.loadData()
                }
            }
        }

    private val adapter: BindingAdapter by lazy {
        binding.channelNotificationRecycler.linear()
            .divider(io.mosavi.android.resource.R.drawable.bg_home_divider).setup {
                addType<ChannelNoticeItem>(R.layout.recycler_item_group_owner_transfer)
                addType<EmptyItem>(R.layout.recycler_item_contact_empty)
                onBind {
                    when (val m = getModel<Any>()) {
                        is EmptyItem -> {
                            val binding = getBinding<RecyclerItemContactEmptyBinding>()
                            binding.recyclerItemEmpty.setData(
                                io.mosavi.android.resource.R.drawable.ic_empty_content,
                                m.content
                            )
                        }

                        is ChannelNoticeItem -> {
                            val binding = getBinding<RecyclerItemGroupOwnerTransferBinding>()
                            binding.groupOwnerTransferItemName.text = m.content.channelName
                            binding.groupOwnerTransferItemAvatar.avatarChannel(m.content.channelAvatar)
                            binding.groupOwnerTransferItemHint.text = m.content.hint
                            binding.groupOwnerTransferItemTime.text =
                                TimeUtils.getYYYYMMDDHHmmssByMs(m.content.createdAt)
                            binding.groupOwnerTransferItemStatus.text = m.content.statusTxt
                            val sc = when (m.content.status) {
                                ChannelOwnerTransferStatus.PENDING -> io.mosavi.android.resource.R.color.brand_color
                                ChannelOwnerTransferStatus.EXPIRED -> io.mosavi.android.resource.R.color.error_6
                                ChannelOwnerTransferStatus.ACCEPTED -> io.mosavi.android.resource.R.color.brand_color
                                ChannelOwnerTransferStatus.REJECTED -> io.mosavi.android.resource.R.color.error_6
                                ChannelOwnerTransferStatus.CANCELED -> io.mosavi.android.resource.R.color.error_6
                            }
                            binding.groupOwnerTransferItemStatus.setTextColor(getColor(sc))
                        }
                    }
                }
                onCreate {
                    when (itemViewType) {
                        R.layout.recycler_item_group_owner_transfer -> {
                            val binding = getBinding<RecyclerItemGroupOwnerTransferBinding>()
                            binding.root.isLongClickable = true
                            binding.root.setOnCreateContextMenuListener { menu, _, _ ->
                                menu.add(
                                    1, OPTION_MENU_DELETE, 1, R.string.universal_delete
                                ).intent = Intent().putExtra(
                                    OPTION_MENU_NOTICE_ID, getModel<ChannelNoticeItem>().noticeId
                                )
                            }
                        }
                    }
                }
                onClick(R.id.group_owner_transfer_item) {
                    when (val m = getModel<Any>()) {
                        is ChannelNoticeItem -> {
                            val expiredAt = m.content.expiredAt
                            if (m.content.status == ChannelOwnerTransferStatus.PENDING && (System.currentTimeMillis() > expiredAt) && expiredAt != 0L) {
                                conversation(m)
                                m.content.status = ChannelOwnerTransferStatus.EXPIRED
                                val mpk = UserManager.getCurrentUserProfile()?.pubkey
                                viewModel.convertNotices(mpk, m)
                                notifyItemChanged(bindingAdapterPosition)
                            } else if (m.content.status == ChannelOwnerTransferStatus.PENDING) {
                                // Open the transfer details page
                                refreshResult.launch(
                                    ChannelOwnerTransferActivity.intent(
                                        this@ChannelNotificationActivity, m.content,
                                    )
                                )
                            } else {
                                conversation(m)
                            }
                        }
                    }
                }
            }
    }

    private fun conversation(m: ChannelNoticeItem) {
        val room =
            ConversationRoomRepo.instance.safeQuery(m.content.channelId)
        if (room?.chatting == false) {
            Toaster.show(R.string.universal_channel_chat_not_member_toast)
            return
        }
        Router.with(this@ChannelNotificationActivity)
            .host(RouterMap.Conversation.HOST)
            .path(RouterMap.Conversation.Detail.PATH)
            .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP).putString(
                RouterMap.Conversation.Detail.Params.PUBKEY,
                m.content.channelId
            ).putInt(
                RouterMap.Conversation.Detail.Params.TYPE,
                RouterMap.Conversation.Detail.Type.CHANNEL
            ).forward()
    }

    override fun obtainViewModel(): ChannelNotificationVM {
        return createViewModel<ChannelNotificationVM>().value
    }

    override fun obtainViewBinding(): ActivityChannelNotificationBinding {
        return ActivityChannelNotificationBinding.inflate(layoutInflater)
    }

    override fun loadData() {
        binding.channelNotificationToolbar.initToolbar(R.string.contacts_tab_channel_notices_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.channelNotificationToolbar.setRightMenu(getStr(R.string.contacts_tab_group_notices_clear_btn)) {
            val f = AlertDialogFragment.newInstance(
                null,
                R.string.contacts_tab_channel_notices_clear_all_confirm_popup_content,
                R.string.universal_cancel_button,
                R.string.universal_ok_button
            )
            f.show(supportFragmentManager, AlertDialogFragment.TAG)

        }
        supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, this
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                viewModel.deleteChannelNotification(null)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (it.data.isEmpty()) {
                                adapter.models =
                                    mutableListOf(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                            } else {
                                adapter.models = it.data
                            }
                        }

                        is UiState.Error -> {
                            Toaster.show(it.e.message)
                            dismissLoadingDialog()
                            adapter.models =
                                mutableListOf<Any>(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                        }

                        else -> {}
                    }
                }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiDeleteSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            if (it.data == null) {
                                adapter.models =
                                    mutableListOf(EmptyItem(R.string.contacts_tab_group_notices_page_empty_text))
                            } else {
                                val olds = adapter.models?.toMutableList()
                                olds?.removeIf { i -> i is ChannelNoticeItem && i.noticeId == it.data }
                                adapter.models = olds
                            }
                        }

                        is UiState.Error -> {
                            Toaster.show(it.e.message)
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.loadData()
        registerForContextMenu(binding.channelNotificationRecycler)
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(ChannelOwnerTransferEvent::class)
                .collect { event ->
                    viewModel.loadData()
                }
        }
    }

    override fun onContextItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            OPTION_MENU_DELETE -> {
                item.intent?.getStringExtra(OPTION_MENU_NOTICE_ID)?.let {
                    viewModel.deleteChannelNotification(it)
                }
            }
        }
        return true
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }

}
